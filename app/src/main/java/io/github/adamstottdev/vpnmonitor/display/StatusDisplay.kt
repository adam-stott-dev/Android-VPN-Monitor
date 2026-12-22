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
    private const val SHIFT_EVERY_MS = 60_000L

    private lateinit var app: Context
    private lateinit var settings: Settings
    private val handler = Handler(Looper.getMainLooper())
    private val refresh = Runnable { refresh() }
    private var view: StatusView? = null

    /** A state being shown: since when, and whether its full-screen message was closed. */
    private class Showing(val state: VpnState, val since: Long = SystemClock.elapsedRealtime()) {
        var closed = false
        val elapsed get() = SystemClock.elapsedRealtime() - since
    }

    private var actual: Showing? = null
    private var preview: Showing? = null
    /** Which stage a still preview shows. */
    private var previewStage = Stage.PRIMARY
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

    /** Shows how [stage] of [state] looks while the user edits it. Full screen waits for [playPreview]. */
    fun startPreview(state: VpnState, stage: Stage) {
        preview = Showing(state)
        previewStage = stage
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
        val look = settings.look(now.state, if (editing) previewStage else Stage.PRIMARY)
        val plan = when {
            !editing -> look.plan(settings.look(now.state, Stage.SECONDARY), now.elapsed, now.closed)
            look.style == Style.FULLSCREEN || look.style == Style.NONE -> Plan(null, null)
            else -> Plan(look, null)
        }
        val current = plan.look ?: return remove()
        put(current, now)

        val shifts = settings.protectScreen && current.style in listOf(Style.DOT, Style.LABEL)
        listOfNotNull(plan.nextInMs, if (shifts) SHIFT_EVERY_MS else null).minOrNull()
            ?.let { handler.postDelayed(refresh, it) }
    }

    private fun put(look: Look, showing: Showing) {
        val wm = app.getSystemService(WindowManager::class.java)
        val existing = view
        val v = existing ?: StatusView(app, ::close)
        val params = layout(wm, v, look, showing.state)
        v.show(look, showing.state)
        val fullScreen = look.style == Style.FULLSCREEN
        if (fullScreen) AppUpdater.dismissPrompts()
        try {
            if (existing != null) wm.updateViewLayout(v, params) else wm.addView(v, params)
            view = v
            isFullScreenShowing = fullScreen
            if (fullScreen) v.requestFocus()
        } catch (e: RuntimeException) {
            // The permission can be taken away at any moment.
            Log.w(TAG, "Couldn't show the status", e)
        }
    }

    private fun close() {
        (preview ?: actual)?.closed = true
        refresh()
    }

    private fun remove() {
        isFullScreenShowing = false
        val v = view ?: return
        view = null
        try {
            app.getSystemService(WindowManager::class.java).removeViewImmediate(v)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Couldn't remove the status", e)
        }
    }

    private fun layout(wm: WindowManager, v: StatusView, look: Look, state: VpnState): LayoutParams {
        val shortSide = shortSide(wm)
        val size = v.windowSize(look, state, shortSide)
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
                val margin = shortSide * look.marginPercent / 100
                val (dx, dy) = if (settings.protectScreen) burnInShift(shortSide) else 0 to 0
                // x and y push away from the edge; along a centred edge they just nudge.
                x = (if (gravity and Gravity.HORIZONTAL_GRAVITY_MASK == Gravity.CENTER_HORIZONTAL) 0 else margin) + dx
                y = (if (gravity and Gravity.VERTICAL_GRAVITY_MASK == Gravity.CENTER_VERTICAL) 0 else margin) + dy
            }
        }
    }

    /** Moves the status by a few pixels each minute so it doesn't mark OLED screens. */
    private fun burnInShift(shortSide: Int): Pair<Int, Int> {
        val step = shortSide / 180
        return when ((SystemClock.elapsedRealtime() / SHIFT_EVERY_MS) % 4) {
            0L -> 0 to 0
            1L -> step to 0
            2L -> step to step
            else -> 0 to step
        }
    }

    private fun shortSide(wm: WindowManager): Int {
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
