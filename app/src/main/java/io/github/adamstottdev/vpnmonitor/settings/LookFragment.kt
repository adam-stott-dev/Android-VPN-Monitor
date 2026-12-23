package io.github.adamstottdev.vpnmonitor.settings

import android.content.SharedPreferences
import android.os.Bundle
import androidx.preference.EditTextPreference
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import io.github.adamstottdev.vpnmonitor.R
import io.github.adamstottdev.vpnmonitor.display.Motion
import io.github.adamstottdev.vpnmonitor.display.Stage
import io.github.adamstottdev.vpnmonitor.display.StatusDisplay
import io.github.adamstottdev.vpnmonitor.display.Style
import io.github.adamstottdev.vpnmonitor.vpn.VpnState

/**
 * How one stage of one VPN state looks. While it is open the real status on screen previews that
 * state, so every change shows straight away.
 */
class LookFragment : PreferenceFragmentCompat(), SharedPreferences.OnSharedPreferenceChangeListener {
    private val stage get() = Stage.valueOf(requireArguments().getString(ARG_STAGE)!!)
    private val state get() = VpnState.valueOf(requireArguments().getString(ARG_STATE)!!)

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        Settings(requireContext()).seedLook(state, stage)
        // Every look shares one screen; each saves to its own file.
        preferenceManager.sharedPreferencesName = Settings.lookFile(state, stage)
        setPreferencesFromResource(R.xml.look, rootKey)
        val title = getString(
            when {
                stage.main == Stage.PRIMARY && state == VpnState.CONNECTED -> R.string.primary_connected
                stage.main == Stage.PRIMARY -> R.string.primary_disconnected
                state == VpnState.CONNECTED -> R.string.secondary_connected
                else -> R.string.secondary_disconnected
            },
        )
        addScreenTitle(
            if (stage == stage.main) title
            else getString(R.string.extra_title, title.replaceFirstChar { it.lowercase() }),
        )
        stage.extra?.let { extra ->
            onClick("extra") { (activity as SettingsActivity).openLook(state, extra) }
        }
        if (stage != Stage.PRIMARY) {
            // Only the primary style can be a full-screen message, which has to be closed.
            findPreference<ListPreference>("style")?.apply {
                setEntries(R.array.secondary_names)
                setEntryValues(R.array.secondary_values)
            }
        }
        val standardWords = getString(
            if (state == VpnState.CONNECTED) R.string.vpn_connected else R.string.vpn_disconnected,
        )
        findPreference<EditTextPreference>("text")?.apply {
            summaryProvider = Preference.SummaryProvider<EditTextPreference> { p ->
                p.text?.takeIf { it.isNotBlank() } ?: standardWords
            }
            setOnBindEditTextListener {
                it.isSingleLine = true
                it.hint = standardWords
                it.setSelection(it.text.length)
            }
        }
        onClick("try") { StatusDisplay.playPreview(state) }
        onClick("reset") {
            Settings(requireContext()).resetLook(state, stage)
            // Reload the screen so every row shows its default again.
            preferenceScreen = null
            onCreatePreferences(null, null)
        }
        showRelevant()
    }

    override fun onResume() {
        super.onResume()
        showRelevant() // back from "Also show", which may have changed
        preferenceManager.sharedPreferences?.registerOnSharedPreferenceChangeListener(this)
        StatusDisplay.startPreview(state, stage)
    }

    override fun onPause() {
        preferenceManager.sharedPreferences?.unregisterOnSharedPreferenceChangeListener(this)
        StatusDisplay.stopPreview()
        super.onPause()
    }

    override fun onSharedPreferenceChanged(prefs: SharedPreferences?, key: String?) {
        // Back to a still preview if "Try it" was playing.
        StatusDisplay.startPreview(state, stage)
        showRelevant()
    }

    /** Hides the rows that make no difference to the chosen style. */
    private fun showRelevant() {
        val ctx = context ?: return
        val look = Settings(ctx).look(state, stage)
        val placed = look.style == Style.DOT || look.style == Style.LABEL
        val shown = look.style != Style.NONE

        fun show(key: String, visible: Boolean) {
            findPreference<Preference>(key)?.isVisible = visible
        }
        val extra = stage.extra?.let { Settings(ctx).look(state, it) }
        show("extra", extra != null && shown && look.style != Style.FULLSCREEN)
        findPreference<Preference>("extra")?.summary =
            if (extra == null || extra.style == Style.NONE) getString(R.string.extra_off) else describe(ctx, extra)
        show("color", shown)
        show("opacity", shown)
        show("motion", shown)
        show("cycle", shown && look.motion != Motion.STEADY)
        show("shape", placed)
        show("position", placed)
        show("size", placed)
        show("gap", placed)
        show("thickness", look.style == Style.BORDER)
        show("text", look.style == Style.LABEL || look.style == Style.FULLSCREEN)
        show("try", look.style == Style.FULLSCREEN)
    }

    override fun onDisplayPreferenceDialog(preference: Preference) {
        if (preference is ColorPreference) preference.showDialog(requireContext())
        else super.onDisplayPreferenceDialog(preference)
    }

    companion object {
        private const val ARG_STATE = "state"
        private const val ARG_STAGE = "stage"

        fun forLook(state: VpnState, stage: Stage) = LookFragment().apply {
            arguments = Bundle().apply {
                putString(ARG_STATE, state.name)
                putString(ARG_STAGE, stage.name)
            }
        }
    }
}
