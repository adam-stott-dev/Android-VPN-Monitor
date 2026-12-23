package io.github.adamstottdev.vpnmonitor.settings

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings as AndroidSettings
import android.view.View
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.annotation.RequiresApi
import androidx.appcompat.app.AppCompatActivity
import io.github.adamstottdev.updater.AppUpdater
import io.github.adamstottdev.vpnmonitor.R
import io.github.adamstottdev.vpnmonitor.display.StatusDisplay
import io.github.adamstottdev.vpnmonitor.service.AppWatcher
import io.github.adamstottdev.vpnmonitor.vpn.VpnState

/**
 * First-run setup guide: one screen per step, each with a button that opens the right
 * Android screen and a tick once it's done. Steps this device has no screen for are left
 * out, except showing over other apps: the app is no use without it, so that one says so.
 */
class SetupActivity : AppCompatActivity() {
    private enum class Step { WELCOME, OVERLAY, NOTIFICATIONS, BATTERY, APPS, UPDATES, FINISH }

    /** A permission step: what it's for, how to check it, and how to open its screen. */
    private class Permission(
        val title: Int,
        val body: Int,
        val optional: Boolean,
        val granted: () -> Boolean,
        /** Null if this device has no screen for it. */
        val open: (() -> Unit)?,
    )

    /** True when opened to limit a style to some apps: only that step shows. */
    private val onlyApps by lazy { intent.getBooleanExtra(EXTRA_ONLY_APPS, false) }

    /** The permissions this device needs and has a screen for, in order. */
    private val permissions by lazy {
        if (onlyApps) return@lazy mapOf(Step.APPS to apps())
        buildMap {
            put(Step.OVERLAY, overlay())
            put(Step.NOTIFICATIONS, notifications())
            put(Step.BATTERY, battery())
            if (Settings(this@SetupActivity).limitsApps) put(Step.APPS, apps())
            put(Step.UPDATES, updates())
        }.filterValues { it.open != null || !it.optional }
    }
    private val steps by lazy {
        if (onlyApps) listOf(Step.APPS)
        else Step.entries.filter { it == Step.WELCOME || it == Step.FINISH || it in permissions }
    }
    private var index = 0

    /** Steps whose button was pressed. */
    private val tried = mutableSetOf<Step>()

    private lateinit var stepCount: TextView
    private lateinit var title: TextView
    private lateinit var body: TextView
    private lateinit var status: TextView
    private lateinit var action: Button
    private lateinit var next: Button

    private val main = Handler(Looper.getMainLooper())

    /** Android can take a moment to pass a permission on, so keep checking until it's there. */
    private val poll = object : Runnable {
        override fun run() {
            val p = permissions[current] ?: return
            if (p.granted()) render() else main.postDelayed(this, 1_000)
        }
    }

    private val current get() = steps[index]

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_setup)
        keepClearOfSystemBars()
        stepCount = findViewById(R.id.step_count)
        title = findViewById(R.id.title)
        body = findViewById(R.id.body)
        status = findViewById(R.id.status)
        action = findViewById(R.id.action)
        next = findViewById(R.id.next)

        index = savedInstanceState?.getInt(STATE_INDEX, 0)?.coerceIn(0, steps.lastIndex) ?: 0
        action.setOnClickListener { onAction() }
        next.setOnClickListener { onNext() }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (index > 0) go(index - 1) else finish()
            }
        })
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_INDEX, index)
    }

    override fun onResume() {
        super.onResume()
        render() // back from a settings screen: show whether it worked
    }

    override fun onPause() {
        main.removeCallbacks(poll)
        StatusDisplay.stopPreview()
        super.onPause()
    }

    private fun go(to: Int) {
        StatusDisplay.stopPreview()
        index = to.coerceIn(0, steps.lastIndex)
        render()
    }

    private fun onAction() {
        when (val step = current) {
            Step.WELCOME -> go(index + 1)
            Step.FINISH ->
                if (StatusDisplay.canShow()) StatusDisplay.playPreview(VpnState.DISCONNECTED)
                else go(steps.indexOf(Step.OVERLAY))
            else -> {
                permissions.getValue(step).open?.invoke()
                tried += step
                render()
            }
        }
    }

    private fun onNext() {
        when (current) {
            Step.WELCOME, Step.FINISH -> { // "Set up later" or "Finish"
                Settings(this).setupDone = true
                finish()
            }
            else -> if (onlyApps) finish() else go(index + 1)
        }
    }

    private fun render() {
        main.removeCallbacks(poll)
        val step = current
        stepCount.text = permissions.keys.indexOf(step).takeIf { it >= 0 && !onlyApps }
            ?.let { getString(R.string.setup_step_of, it + 1, permissions.size) } ?: ""
        stepCount.visibility = if (stepCount.text.isEmpty()) View.GONE else View.VISIBLE
        action.visibility = View.VISIBLE
        status.visibility = View.VISIBLE
        var focus: View = action

        when (step) {
            Step.WELCOME -> {
                title.setText(R.string.setup_welcome_title)
                body.setText(R.string.setup_welcome_body)
                status.visibility = View.GONE
                action.setText(R.string.setup_start)
                next.setText(R.string.setup_later)
            }
            Step.FINISH -> focus = renderFinish()
            else -> {
                val p = permissions.getValue(step)
                title.setText(p.title)
                body.setText(p.body)
                if (p.granted()) {
                    showStatus(R.string.setup_allowed, OK)
                    action.visibility = View.GONE
                    next.setText(if (onlyApps) R.string.setup_finish else R.string.setup_next)
                    focus = next
                } else {
                    showStatus(if (p.optional) R.string.setup_not_allowed_optional else R.string.setup_not_allowed, WARN)
                    action.setText(if (step in tried) R.string.setup_open_again else R.string.setup_open_settings)
                    next.setText(R.string.setup_skip)
                    if (p.open == null) {
                        action.visibility = View.GONE
                        focus = next
                    }
                    main.postDelayed(poll, 1_000)
                }
            }
        }
        focus.requestFocus()
    }

    /** Fills in the last screen and returns the button to start on. */
    private fun renderFinish(): View {
        body.text = permissions.values.joinToString("\n") { p ->
            val ok = p.granted()
            val state = when {
                ok -> R.string.setup_summary_on
                p.optional -> R.string.setup_summary_off_optional
                else -> R.string.setup_summary_off
            }
            (if (ok) "✓  " else "✗  ") + getString(p.title) + ": " + getString(state)
        }
        next.setText(R.string.setup_finish)
        if (!StatusDisplay.canShow()) {
            title.setText(R.string.setup_missing_title)
            showStatus(R.string.setup_missing_body, WARN)
            action.setText(R.string.setup_back_to_overlay)
            return action
        }
        title.setText(R.string.setup_finish_title)
        showStatus(R.string.setup_finish_body, PLAIN)
        action.setText(R.string.setup_test)
        return next
    }

    private fun showStatus(text: Int, color: Int) {
        status.setText(text)
        status.setTextColor(color)
    }

    private fun overlay(): Permission {
        val open = opener(
            Intent(AndroidSettings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")),
            Intent(AndroidSettings.ACTION_MANAGE_OVERLAY_PERMISSION),
        )
        return Permission(
            title = R.string.setup_overlay_title,
            body = if (open != null) R.string.setup_overlay_body else R.string.setup_overlay_no_screen,
            optional = false,
            granted = { StatusDisplay.canShow() },
            open = open,
        )
    }

    private fun notifications(): Permission {
        val tv = packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
        return Permission(
            title = R.string.setup_notifications_title,
            body = R.string.setup_notifications_body,
            optional = true,
            granted = { checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED },
            // TVs don't show ordinary notifications, and older Android versions don't ask.
            open = if (tv || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) null else ::askForNotifications,
        )
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun askForNotifications() {
        // Android only asks a couple of times; after that, open the app's own settings.
        if (Step.NOTIFICATIONS !in tried) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0)
        } else {
            tryOpen(
                Intent(AndroidSettings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(AndroidSettings.EXTRA_APP_PACKAGE, packageName),
            )
        }
    }

    @SuppressLint("BatteryLife")
    private fun battery() = Permission(
        title = R.string.setup_battery_title,
        body = R.string.setup_battery_body,
        optional = true,
        granted = { getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName) },
        open = opener(
            Intent(AndroidSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")),
            Intent(AndroidSettings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
        ),
    )

    private fun apps(): Permission {
        val direct = opener(Intent(AndroidSettings.ACTION_ACCESSIBILITY_SETTINGS))
        return Permission(
            title = R.string.setup_apps_title,
            body = if (direct != null) R.string.setup_apps_body else R.string.setup_apps_body_menu,
            optional = true,
            granted = { AppWatcher.isAllowed(this) },
            // Some TVs, such as the SHIELD, have the screen but only let their own menu open it.
            open = direct ?: opener(Intent(AndroidSettings.ACTION_SETTINGS)),
        )
    }

    private fun updates() = Permission(
        title = R.string.setup_updates_title,
        body = R.string.setup_updates_body,
        optional = true,
        granted = { AppUpdater.canInstall(this) },
        open = {
            if (!AppUpdater.openInstallPermissionScreen(this)) {
                Toast.makeText(this, R.string.updates_permission_no_screen, Toast.LENGTH_LONG).show()
            }
        },
    )

    /** Opens the first of [intents] this device has a real screen for, or null if it has none. */
    private fun opener(vararg intents: Intent): (() -> Unit)? {
        val usable = intents.filter(::hasScreen)
        return if (usable.isEmpty()) null else { { usable.any(::tryOpen) } }
    }

    /** TVs answer for screens they don't have with an empty stand-in that closes straight away. */
    private fun hasScreen(intent: Intent): Boolean {
        val screen = intent.resolveActivity(packageManager) ?: return false
        return !screen.className.contains("Stub")
    }

    private fun tryOpen(intent: Intent): Boolean = try {
        startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }

    companion object {
        private const val STATE_INDEX = "index"
        private const val EXTRA_ONLY_APPS = "only_apps"
        private const val OK = 0xFF81C784.toInt()
        private const val WARN = 0xFFFFB74D.toInt()
        private const val PLAIN = 0xFFCCCCCC.toInt()

        fun start(context: Context) {
            context.startActivity(Intent(context, SetupActivity::class.java))
        }

        /** Opens just the step that lets styles show only in some apps. */
        fun forApps(context: Context) =
            Intent(context, SetupActivity::class.java).putExtra(EXTRA_ONLY_APPS, true)
    }
}
