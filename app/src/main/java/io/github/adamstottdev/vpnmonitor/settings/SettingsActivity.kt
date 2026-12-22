package io.github.adamstottdev.vpnmonitor.settings

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceScreen
import io.github.adamstottdev.updater.AppUpdater
import io.github.adamstottdev.vpnmonitor.display.Stage
import io.github.adamstottdev.vpnmonitor.service.MonitorService
import io.github.adamstottdev.vpnmonitor.vpn.VpnState

class SettingsActivity : AppCompatActivity(), PreferenceFragmentCompat.OnPreferenceStartScreenCallback {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Android 15 draws apps behind the status and navigation bars.
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(android.R.id.content)) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            WindowInsetsCompat.CONSUMED
        }
        val settings = Settings(this)
        if (settings.monitoring) MonitorService.start(this)
        if (savedInstanceState == null) {
            if (!settings.setupDone) SetupActivity.start(this)
            supportFragmentManager.beginTransaction()
                .replace(android.R.id.content, SettingsFragment())
                .commit()
        }
    }

    override fun onResume() {
        super.onResume()
        // Offer a new version, if the daily check found one (once each time the app starts),
        // but not on top of the setup guide.
        if (Settings(this).setupDone) AppUpdater.showIfAvailable(this)
    }

    /** Opens a sub-menu; Back returns to the main list. */
    override fun onPreferenceStartScreen(caller: PreferenceFragmentCompat, pref: PreferenceScreen): Boolean {
        open(SettingsFragment.forScreen(pref.key))
        return true
    }

    fun openState(state: VpnState) = open(StateFragment.forState(state))

    fun openLook(state: VpnState, stage: Stage) = open(LookFragment.forLook(state, stage))

    private fun open(fragment: Fragment) {
        supportFragmentManager.beginTransaction()
            .replace(android.R.id.content, fragment)
            .addToBackStack(null)
            .commit()
    }
}
