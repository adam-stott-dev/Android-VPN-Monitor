package io.github.adamstottdev.vpnmonitor.service

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings as AndroidSettings
import android.view.accessibility.AccessibilityEvent

/**
 * Knows which app is open, for styles that only show in some apps. Android tells an accessibility
 * service each time a window opens, and every TV has a screen for turning one on. It can't read
 * what is on screen, and it keeps only the name of the app that is open now.
 */
class AppWatcher : AccessibilityService() {
    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val app = event.packageName?.toString() ?: return
        if (isScreenOf(app, event.className?.toString().orEmpty())) update(app)
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        update(null)
        return super.onUnbind(intent)
    }

    /** False for what opens on top of an app and leaves it open: dialogs, keyboards, volume and overlays. */
    private fun isScreenOf(app: String, window: String): Boolean {
        if (app == SYSTEM_UI) return false
        return try {
            packageManager.getActivityInfo(ComponentName(app, window), 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            // Android hides some apps from this one. Those have no keyboard, so take it as a screen.
            !canSee(app)
        }
    }

    private fun canSee(app: String) = try {
        packageManager.getPackageInfo(app, 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    private fun update(app: String?) {
        if (app == openApp) return
        openApp = app
        onAppChanged?.invoke()
    }

    companion object {
        private const val SYSTEM_UI = "com.android.systemui"

        /** The package name of the app that is open, or null if not known yet. Main thread only. */
        var openApp: String? = null
            private set

        /** Told when [openApp] changes. */
        var onAppChanged: (() -> Unit)? = null

        /** True if the user has turned this on in Accessibility settings. */
        fun isAllowed(context: Context): Boolean {
            val me = ComponentName(context, AppWatcher::class.java)
            return AndroidSettings.Secure
                .getString(context.contentResolver, AndroidSettings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
                .orEmpty().split(':').any { ComponentName.unflattenFromString(it) == me }
        }
    }
}
