package io.github.adamstottdev.vpnmonitor

import android.app.Application
import android.os.PowerManager
import io.github.adamstottdev.updater.AppUpdater
import io.github.adamstottdev.updater.BackgroundPrompt
import io.github.adamstottdev.updater.PromptGate
import io.github.adamstottdev.updater.UpdaterConfig
import io.github.adamstottdev.vpnmonitor.display.StatusDisplay

class VpnMonitorApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppUpdater.init(
            this,
            UpdaterConfig(
                owner = "adam-stott-dev",
                repo = "Android-VPN-Monitor",
                assetPattern = Regex("""vpn-monitor-.*\.apk"""),
                backgroundPrompt = BackgroundPrompt.BANNER,
            ),
        )
        // Update messages never compete with a full-screen VPN warning.
        AppUpdater.promptGate = PromptGate {
            !StatusDisplay.isFullScreenShowing && getSystemService(PowerManager::class.java).isInteractive
        }
        StatusDisplay.init(this)
    }
}
