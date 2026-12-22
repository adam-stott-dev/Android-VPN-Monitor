package io.github.adamstottdev.vpnmonitor.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.adamstottdev.vpnmonitor.settings.Settings

/** Starts monitoring when the device boots or the app is updated. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED ->
                if (Settings(context).monitoring) MonitorService.start(context)
        }
    }
}
