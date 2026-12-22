package io.github.adamstottdev.vpnmonitor.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import io.github.adamstottdev.vpnmonitor.R
import io.github.adamstottdev.vpnmonitor.display.StatusDisplay
import io.github.adamstottdev.vpnmonitor.settings.Settings
import io.github.adamstottdev.vpnmonitor.settings.SettingsActivity
import io.github.adamstottdev.vpnmonitor.vpn.VpnState
import io.github.adamstottdev.vpnmonitor.vpn.VpnWatcher

/** Always-on background service: watches the VPN and hands its state to [StatusDisplay]. */
class MonitorService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var watcher: VpnWatcher
    private var screenOn = true
    private val confirmLost = Runnable { apply(VpnState.DISCONNECTED) }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            screenOn = intent.action == Intent.ACTION_SCREEN_ON
            watcher.polling = screenOn
            // Coming back to the screen counts as news, so timed messages show again.
            StatusDisplay.setActual(if (screenOn) state else null)
        }
    }

    override fun onCreate() {
        super.onCreate()
        startInForeground()
        screenOn = getSystemService(PowerManager::class.java).isInteractive
        registerReceiver(
            screenReceiver,
            IntentFilter(Intent.ACTION_SCREEN_ON).apply { addAction(Intent.ACTION_SCREEN_OFF) },
        )
        watcher = VpnWatcher(this, ::onVpn)
        watcher.start()
        watcher.polling = screenOn
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int) = START_STICKY

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        handler.removeCallbacks(confirmLost)
        watcher.stop()
        unregisterReceiver(screenReceiver)
        state = null
        StatusDisplay.setActual(null)
        super.onDestroy()
    }

    /** A drop can be held back for a few seconds, as VPNs reconnect when they change server. */
    private fun onVpn(new: VpnState) {
        handler.removeCallbacks(confirmLost)
        val waitMs = Settings(this).dropDelaySeconds * 1000L
        if (new == VpnState.DISCONNECTED && state == VpnState.CONNECTED && waitMs > 0) {
            handler.postDelayed(confirmLost, waitMs)
        } else {
            apply(new)
        }
    }

    private fun apply(new: VpnState) {
        if (new == state) return
        Log.i(TAG, "VPN is $new")
        state = new
        startInForeground()
        if (screenOn) StatusDisplay.setActual(new)
        onStateChanged?.invoke()
    }

    private fun startInForeground() {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.channel_name), NotificationManager.IMPORTANCE_LOW)
                .apply { setShowBadge(false) },
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, SettingsActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val connected = state == VpnState.CONNECTED
        val notification = Notification.Builder(this, CHANNEL)
            .setSmallIcon(if (connected) R.drawable.ic_vpn_on else R.drawable.ic_vpn_off)
            .setContentTitle(getString(labelOf(state)))
            .apply { state?.let { setColor(Settings(this@MonitorService).look(it).color) } }
            .setContentIntent(open)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        private const val TAG = "MonitorService"
        private const val CHANNEL = "status"
        private const val NOTIFICATION_ID = 1

        /** The VPN's state, or null while monitoring is off. Main thread only. */
        var state: VpnState? = null
            private set

        /** Told when [state] changes, for the settings screen. */
        var onStateChanged: (() -> Unit)? = null

        fun labelOf(state: VpnState?) = when (state) {
            VpnState.CONNECTED -> R.string.vpn_connected
            VpnState.DISCONNECTED -> R.string.vpn_disconnected
            null -> R.string.vpn_checking
        }

        fun start(context: Context) {
            context.startForegroundService(Intent(context, MonitorService::class.java))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, MonitorService::class.java))
        }
    }
}
