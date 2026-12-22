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
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import io.github.adamstottdev.updater.AppUpdater
import io.github.adamstottdev.vpnmonitor.R
import io.github.adamstottdev.vpnmonitor.display.StatusDisplay
import io.github.adamstottdev.vpnmonitor.vpn.VpnState

/**
 * First-run setup guide: one screen per step, each with a button that opens the
 * right Android screen. Where the device has no screen for a permission (common on
 * Android TV), it says so and shows the adb command instead, and notices by
 * itself when the command has been run.
 */
class SetupActivity : AppCompatActivity() {
    private enum class Step { WELCOME, OVERLAY, NOTIFICATIONS, BATTERY, UPDATES, FINISH }

    /** A permission step: what it is for, how to check it, how to open its screen, and the adb fallback. */
    private class Permission(
        val title: Int,
        val body: Int,
        val optional: Boolean,
        val granted: () -> Boolean,
        val open: () -> Boolean,
        val adb: String,
    )

    private val steps by lazy {
        val tv = packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
        // TVs don't show ordinary notifications.
        val notifications = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !tv
        Step.entries.filter { it != Step.NOTIFICATIONS || notifications }
    }
    private var index = 0

    /** Steps whose button was pressed but the permission is still off: show the adb way too. */
    private val tried = mutableSetOf<Step>()
    /** Steps where the device had no screen at all. */
    private val noScreen = mutableSetOf<Step>()

    private lateinit var stepCount: TextView
    private lateinit var title: TextView
    private lateinit var body: TextView
    private lateinit var status: TextView
    private lateinit var adbPanel: View
    private lateinit var adbIntro: TextView
    private lateinit var adbCommand: TextView
    private lateinit var action: Button
    private lateinit var next: Button

    private val main = Handler(Looper.getMainLooper())

    /** While the adb panel shows, check every few seconds so a command run from a computer is noticed. */
    private val poll = object : Runnable {
        override fun run() {
            val p = permission(current) ?: return
            if (p.granted()) render() else main.postDelayed(this, 2_000)
        }
    }

    private val current get() = steps[index]

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_setup)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(android.R.id.content)) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            WindowInsetsCompat.CONSUMED
        }
        stepCount = findViewById(R.id.step_count)
        title = findViewById(R.id.title)
        body = findViewById(R.id.body)
        status = findViewById(R.id.status)
        adbPanel = findViewById(R.id.adb_panel)
        adbIntro = findViewById(R.id.adb_intro)
        adbCommand = findViewById(R.id.adb_command)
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
            Step.FINISH -> StatusDisplay.playPreview(VpnState.DISCONNECTED)
            else -> {
                val p = permission(step) ?: return
                if (!p.open()) noScreen += step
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
            else -> go(index + 1)
        }
    }

    private fun render() {
        main.removeCallbacks(poll)
        val step = current
        val numbered = steps.filter { it != Step.WELCOME && it != Step.FINISH }
        stepCount.text = numbered.indexOf(step).takeIf { it >= 0 }
            ?.let { getString(R.string.setup_step_of, it + 1, numbered.size) } ?: ""
        stepCount.visibility = if (stepCount.text.isEmpty()) View.GONE else View.VISIBLE
        adbPanel.visibility = View.GONE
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
            Step.FINISH -> {
                renderFinish()
                focus = next
            }
            else -> {
                val p = permission(step)!!
                title.setText(p.title)
                body.setText(p.body)
                if (p.granted()) {
                    showStatus(R.string.setup_allowed, true)
                    action.visibility = View.GONE
                    next.setText(R.string.setup_next)
                    focus = next
                } else {
                    showStatus(if (p.optional) R.string.setup_not_allowed_optional else R.string.setup_not_allowed, false)
                    action.setText(if (step in tried) R.string.setup_open_again else R.string.setup_open_settings)
                    next.setText(R.string.setup_skip)
                    if (step in tried) {
                        adbPanel.visibility = View.VISIBLE
                        adbIntro.setText(if (step in noScreen) R.string.setup_no_screen else R.string.setup_cant_find)
                        adbCommand.text = p.adb
                        if (step in noScreen) {
                            action.visibility = View.GONE
                            focus = next
                        }
                        main.postDelayed(poll, 2_000)
                    }
                }
            }
        }
        focus.requestFocus()
    }

    private fun renderFinish() {
        title.setText(R.string.setup_finish_title)
        val missing = mutableListOf<String>()
        body.text = steps.mapNotNull { permission(it) }.joinToString("\n") { p ->
            val ok = p.granted()
            if (!ok) missing += p.adb
            val state = when {
                ok -> R.string.setup_summary_on
                p.optional -> R.string.setup_summary_off_optional
                else -> R.string.setup_summary_off
            }
            (if (ok) "✓  " else "✗  ") + getString(p.title) + ": " + getString(state)
        }
        status.setText(R.string.setup_finish_body)
        status.setTextColor(0xFFCCCCCC.toInt())
        action.setText(R.string.setup_test)
        // The test needs to be able to draw on screen.
        action.visibility = if (AndroidSettings.canDrawOverlays(this)) View.VISIBLE else View.GONE
        next.setText(R.string.setup_finish)
        if (missing.isNotEmpty()) {
            adbPanel.visibility = View.VISIBLE
            adbIntro.setText(R.string.setup_finish_adb)
            adbCommand.text = missing.joinToString("\n")
        }
    }

    private fun showStatus(text: Int, ok: Boolean) {
        status.setText(text)
        status.setTextColor(if (ok) OK else WARN)
    }

    private fun permission(step: Step): Permission? = when (step) {
        Step.OVERLAY -> Permission(
            title = R.string.setup_overlay_title,
            body = R.string.setup_overlay_body,
            optional = false,
            granted = { AndroidSettings.canDrawOverlays(this) },
            open = {
                openFirst(
                    Intent(AndroidSettings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")),
                    Intent(AndroidSettings.ACTION_MANAGE_OVERLAY_PERMISSION),
                )
            },
            adb = "adb shell appops set $packageName SYSTEM_ALERT_WINDOW allow",
        )
        Step.NOTIFICATIONS -> Permission(
            title = R.string.setup_notifications_title,
            body = R.string.setup_notifications_body,
            optional = true,
            granted = { checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED },
            open = {
                // Android only asks a couple of times; after that, open the app's own settings.
                if (Step.NOTIFICATIONS !in tried) {
                    requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0)
                    true
                } else {
                    openFirst(
                        Intent(AndroidSettings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(AndroidSettings.EXTRA_APP_PACKAGE, packageName),
                    )
                }
            },
            adb = "adb shell pm grant $packageName android.permission.POST_NOTIFICATIONS",
        )
        Step.BATTERY -> Permission(
            title = R.string.setup_battery_title,
            body = R.string.setup_battery_body,
            optional = true,
            granted = { getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName) },
            open = { openBatteryScreen() },
            adb = "adb shell dumpsys deviceidle whitelist +$packageName",
        )
        Step.UPDATES -> Permission(
            title = R.string.setup_updates_title,
            body = R.string.setup_updates_body,
            optional = true,
            granted = { AppUpdater.canInstall(this) },
            open = { AppUpdater.openInstallPermissionScreen(this) },
            adb = AppUpdater.adbGrantCommand(this),
        )
        else -> null
    }

    @SuppressLint("BatteryLife")
    private fun openBatteryScreen() = openFirst(
        Intent(AndroidSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")),
        Intent(AndroidSettings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
    )

    /** Opens the first of [intents] that this device has a screen for. False if it has none. */
    private fun openFirst(vararg intents: Intent): Boolean {
        for (i in intents) {
            try {
                startActivity(i)
                return true
            } catch (_: ActivityNotFoundException) {
            } catch (_: SecurityException) {
            }
        }
        return false
    }

    companion object {
        private const val STATE_INDEX = "index"
        private const val OK = 0xFF81C784.toInt()
        private const val WARN = 0xFFFFB74D.toInt()

        fun start(context: Context) {
            context.startActivity(Intent(context, SetupActivity::class.java))
        }
    }
}
