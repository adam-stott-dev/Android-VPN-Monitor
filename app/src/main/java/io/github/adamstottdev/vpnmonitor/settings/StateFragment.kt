package io.github.adamstottdev.vpnmonitor.settings

import android.content.SharedPreferences
import android.os.Bundle
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import io.github.adamstottdev.vpnmonitor.R
import io.github.adamstottdev.vpnmonitor.display.Stage
import io.github.adamstottdev.vpnmonitor.display.StatusDisplay
import io.github.adamstottdev.vpnmonitor.display.Style
import io.github.adamstottdev.vpnmonitor.vpn.VpnState

/** What happens in one VPN state: leads to its primary style and optional secondary style, and sets the time between them. */
class StateFragment : PreferenceFragmentCompat(), SharedPreferences.OnSharedPreferenceChangeListener {
    private val state get() = VpnState.valueOf(requireArguments().getString(ARG_STATE)!!)

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        // From here on they are separate: changing one leaves the others as they are.
        for (stage in Stage.entries) Settings(requireContext()).seedLook(state, stage)
        // How long the primary style lasts is saved with the rest of it.
        preferenceManager.sharedPreferencesName = Settings.lookFile(state, Stage.PRIMARY)
        setPreferencesFromResource(R.xml.state, rootKey)
        addScreenTitle(
            getString(if (state == VpnState.CONNECTED) R.string.look_connected else R.string.look_disconnected),
        )
        onClick("primary") { (activity as SettingsActivity).openLook(state, Stage.PRIMARY) }
        onClick("secondary") { (activity as SettingsActivity).openLook(state, Stage.SECONDARY) }
        onClick("try") { StatusDisplay.playPreview(state) }
    }

    override fun onResume() {
        super.onResume()
        preferenceManager.sharedPreferences?.registerOnSharedPreferenceChangeListener(this)
        refresh()
    }

    override fun onPause() {
        preferenceManager.sharedPreferences?.unregisterOnSharedPreferenceChangeListener(this)
        StatusDisplay.stopPreview()
        super.onPause()
    }

    override fun onSharedPreferenceChanged(prefs: SharedPreferences?, key: String?) = refresh()

    private fun refresh() {
        val ctx = context ?: return
        val primary = Settings(ctx).look(state, Stage.PRIMARY)
        val secondary = Settings(ctx).look(state, Stage.SECONDARY)
        findPreference<Preference>("primary")?.summary = describe(ctx, state, Stage.PRIMARY)
        findPreference<Preference>("try")?.isVisible = primary.style != Style.NONE
        findPreference<Preference>("show_for")?.isVisible = primary.style != Style.NONE
        findPreference<Preference>("secondary")?.apply {
            isVisible = primary.style != Style.NONE
            isEnabled = primary.ends
            summary = when {
                !primary.ends -> getString(R.string.secondary_unused)
                secondary.style == Style.NONE -> getString(R.string.secondary_off)
                else -> describe(ctx, state, Stage.SECONDARY)
            }
        }
    }

    companion object {
        private const val ARG_STATE = "state"

        fun forState(state: VpnState) = StateFragment().apply {
            arguments = Bundle().apply { putString(ARG_STATE, state.name) }
        }
    }
}
