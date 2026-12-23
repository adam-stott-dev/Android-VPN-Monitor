package io.github.adamstottdev.vpnmonitor.settings

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceScreen
import io.github.adamstottdev.updater.AppUpdater
import io.github.adamstottdev.vpnmonitor.display.Slot
import io.github.adamstottdev.vpnmonitor.service.MonitorService
import io.github.adamstottdev.vpnmonitor.vpn.VpnState

class SettingsActivity : AppCompatActivity(), PreferenceFragmentCompat.OnPreferenceStartScreenCallback {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        keepClearOfSystemBars()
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

    fun openLook(state: VpnState, slot: Slot) = open(LookFragment.forLook(state, slot))

    private fun open(fragment: Fragment) {
        supportFragmentManager.beginTransaction()
            .replace(android.R.id.content, fragment)
            .addToBackStack(null)
            .commit()
    }
}
