package io.github.adamstottdev.vpnmonitor.display

import android.annotation.SuppressLint
import android.app.AppOpsManager
import android.content.Context
import android.content.SharedPreferences
import android.graphics.PixelFormat
import android.graphics.Point
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings as AndroidSettings
import android.util.Log
import android.view.Gravity
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import io.github.adamstottdev.updater.AppUpdater
import io.github.adamstottdev.vpnmonitor.service.AppWatcher
import io.github.adamstottdev.vpnmonitor.settings.Settings
import io.github.adamstottdev.vpnmonitor.vpn.VpnState
import kotlin.math.min

/**
 * The one thing on screen: shows the current VPN state over every app, or a preview
 * while its settings are open. Call it from the main thread.
 */
@SuppressLint("StaticFieldLeak") // only ever holds the application context
object StatusDisplay {
    private const val TAG = "StatusDisplay"

    private lateinit var app: Context
    private lateinit var settings: Settings
    private val wm by lazy { app.getSystemService(WindowManager::class.java) }
    private val handler = Handler(Looper.getMainLooper())
    private val refresh = Runnable { refresh() }
    /** What is on screen now: the main style, and the one shown with it. */
    private var mainView: StatusView? = null
    private var extraView: StatusView? = null

    /** A state being shown: since when, and whether its full-screen message was closed. */
    private class Showing(val state: VpnState, val since: Long = SystemClock.elapsedRealtime()) {
        var closed = false
        val elapsed get() = SystemClock.elapsedRealtime() - since
    }

    private var actual: Showing? = null
    private var preview: Showing? = null
    /** Which slot a still preview shows, along with the one it shares the screen with. */
    private var previewSlot = Slot.PRIMARY
    /** True when the preview should play for real (timing and full screen) instead of holding still. */
    private var previewPlays = false

    var isFullScreenShowing = false
        private set

    // Kept in a field: SharedPreferences only holds listeners weakly.
    private val onSettingChanged = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> refreshSoon() }

    fun init(context: Context) {
        app = context.applicationContext
        settings = Settings(app)
        settings.listen(onSettingChanged)
        AppWatcher.onAppChanged = ::refresh
        // Appear as soon as the permission is given, without reopening the app.
        app.getSystemService(AppOpsManager::class.java)
            .startWatchingMode(AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, app.packageName) { _, _ -> refreshSoon() }
    }

    /** True if the user has allowed showing over other apps. */
    fun canShow() = AndroidSettings.canDrawOverlays(app)

    /** Shows [state] from now on; null shows nothing (monitoring off, or the screen is off). */
    fun setActual(state: VpnState?) {
        actual = state?.let { Showing(it) }
        refresh()
    }

    /** Shows how [slot] of [state] looks while the user edits it. Full screen waits for [playPreview]. */
    fun startPreview(state: VpnState, slot: Slot) {
        preview = Showing(state)
        previewSlot = slot
        previewPlays = false
        refresh()
    }

    /** Runs [state] exactly as it would happen for real. */
    fun playPreview(state: VpnState) {
        preview = Showing(state)
        previewPlays = true
        refresh()
    }

    fun stopPreview() {
        preview = null
        refresh()
    }

    private fun refreshSoon() {
        handler.removeCallbacks(refresh)
        handler.post(refresh)
    }

    private fun refresh() {
        handler.removeCallbacks(refresh)
        val now = preview ?: actual
        if (now == null || !canShow()) return remove()

        val editing = preview != null && !previewPlays
        val plan = if (editing) Plan(previewSlot.main, null)
        else settings.look(now.state, Slot.PRIMARY)
            .plan(settings.look(now.state, Slot.SECONDARY), now.elapsed, now.closed)
        val slot = plan.slot ?: return remove()
        val main = settings.look(now.state, slot)
        if (main.style == Style.NONE || (editing && main.style == Style.FULLSCREEN)) return remove()
        // A full-screen message covers everything else.
        val extra = slot.extra?.let { settings.look(now.state, it) }
            ?.takeIf { it.style != Style.NONE && main.style != Style.FULLSCREEN }

        val showMain = belongsHere(main)
        val showExtra = extra != null && belongsHere(extra)

        if (!showMain) {
            removeView(mainView)
            mainView = null
        }
        // Windows stack in the order they're added, and the extra one belongs on top.
        if (!showExtra || (showMain && mainView == null)) {
            removeView(extraView)
            extraView = null
        }
        // Holds still while editing, so that the preview shows the distance exactly as set.
        val shift = if (settings.protectScreen && !editing) burnInShift(now.elapsed, shortSide()) else 0
        if (showMain) mainView = put(mainView, main, now, shift)
        if (extra != null && showExtra) extraView = put(extraView, extra, now, shift)
        isFullScreenShowing = mainView != null && main.style == Style.FULLSCREEN

        val shifts = settings.protectScreen && !editing &&
            listOfNotNull(main, extra).any { it.style == Style.DOT || it.style == Style.LABEL }
        listOfNotNull(plan.nextInMs, if (shifts) SHIFT_EVERY_MS else null).minOrNull()
            ?.let { handler.postDelayed(refresh, it) }
    }

    /**
     * Whether the app that is open is one [look] shows in. Previews always show. So does everything
     * until the user lets this app see which one is open: too much is better than a missed warning.
     */
    private fun belongsHere(look: Look) =
        preview != null || look.showsIn(AppWatcher.openApp) || !AppWatcher.isAllowed(app)

    /** Shows [look] in [existing] or a new window, and returns the one now on screen. */
    private fun put(existing: StatusView?, look: Look, showing: Showing, shift: Int): StatusView? {
        val v = existing ?: StatusView(app, ::close)
        v.show(look, showing.state, showing.since)
        val params = layout(v, look, shift)
        val fullScreen = look.style == Style.FULLSCREEN
        if (fullScreen) AppUpdater.dismissPrompts()
        return try {
            if (existing != null) wm.updateViewLayout(v, params) else wm.addView(v, params)
            if (fullScreen) v.requestFocus()
            v
        } catch (e: RuntimeException) {
            // The permission can be taken away at any moment.
            Log.w(TAG, "Couldn't show the status", e)
            existing
        }
    }

    private fun close() {
        (preview ?: actual)?.closed = true
        refresh()
    }

    private fun remove() {
        isFullScreenShowing = false
        removeView(extraView)
        removeView(mainView)
        extraView = null
        mainView = null
    }

    private fun removeView(v: StatusView?) {
        if (v == null) return
        try {
            wm.removeViewImmediate(v)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Couldn't remove the status", e)
        }
    }

    private fun layout(v: StatusView, look: Look, shift: Int): LayoutParams {
        val shortSide = shortSide()
        val size = v.windowSize(shortSide)
        // Only the full-screen message takes the remote and touches; the rest never get in the way.
        val input = if (look.style == Style.FULLSCREEN) 0
        else LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_NOT_TOUCHABLE
        return LayoutParams(
            size?.first ?: LayoutParams.MATCH_PARENT,
            size?.second ?: LayoutParams.MATCH_PARENT,
            LayoutParams.TYPE_APPLICATION_OVERLAY,
            input or LayoutParams.FLAG_LAYOUT_IN_SCREEN or LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT,
        ).apply {
            title = "VPN status"
            windowAnimations = 0
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                fitInsetsTypes = 0
                layoutInDisplayCutoutMode = LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            if (size != null) {
                gravity = gravityOf(look.position)
                // The same gap from both edges in a corner; a centred side stays centred.
                val gap = shortSide * look.gap / 1000 + shift
                x = if (gravity and Gravity.HORIZONTAL_GRAVITY_MASK == Gravity.CENTER_HORIZONTAL) 0 else gap
                y = if (gravity and Gravity.VERTICAL_GRAVITY_MASK == Gravity.CENTER_VERTICAL) 0 else gap
            }
        }
    }

    private fun shortSide(): Int {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return wm.maximumWindowMetrics.bounds.let { min(it.width(), it.height()) }
        }
        val p = Point()
        @Suppress("DEPRECATION")
        wm.defaultDisplay.getRealSize(p)
        return min(p.x, p.y)
    }

    private fun gravityOf(p: Position) = when (p) {
        Position.TOP_LEFT -> Gravity.TOP or Gravity.LEFT
        Position.TOP -> Gravity.TOP or Gravity.CENTER_HORIZONTAL
        Position.TOP_RIGHT -> Gravity.TOP or Gravity.RIGHT
        Position.LEFT -> Gravity.CENTER_VERTICAL or Gravity.LEFT
        Position.RIGHT -> Gravity.CENTER_VERTICAL or Gravity.RIGHT
        Position.BOTTOM_LEFT -> Gravity.BOTTOM or Gravity.LEFT
        Position.BOTTOM -> Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        Position.BOTTOM_RIGHT -> Gravity.BOTTOM or Gravity.RIGHT
    }
}
