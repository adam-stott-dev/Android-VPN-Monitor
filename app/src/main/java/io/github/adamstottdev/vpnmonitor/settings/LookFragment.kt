package io.github.adamstottdev.vpnmonitor.settings

import android.content.SharedPreferences
import android.os.Bundle
import androidx.preference.EditTextPreference
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import io.github.adamstottdev.vpnmonitor.R
import io.github.adamstottdev.vpnmonitor.display.Motion
import io.github.adamstottdev.vpnmonitor.display.StatusDisplay
import io.github.adamstottdev.vpnmonitor.display.Style
import io.github.adamstottdev.vpnmonitor.vpn.VpnState

/**
 * How one VPN state looks. While it is open the real status on screen previews that
 * state, so every change shows straight away.
 */
class LookFragment : PreferenceFragmentCompat(), SharedPreferences.OnSharedPreferenceChangeListener {
    private val state get() = VpnState.valueOf(requireArguments().getString(ARG_STATE)!!)

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        Settings(requireContext()).seedLook(state)
        // Both states share one screen; each saves to its own file.
        preferenceManager.sharedPreferencesName = Settings.lookFile(state)
        setPreferencesFromResource(R.xml.look, rootKey)
        addScreenTitle(
            getString(if (state == VpnState.CONNECTED) R.string.look_connected else R.string.look_disconnected),
        )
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
            Settings(requireContext()).resetLook(state)
            // Reload the screen so every row shows its default again.
            preferenceScreen = null
            onCreatePreferences(null, null)
        }
        showRelevant()
    }

    override fun onResume() {
        super.onResume()
        preferenceManager.sharedPreferences?.registerOnSharedPreferenceChangeListener(this)
        StatusDisplay.startPreview(state)
    }

    override fun onPause() {
        preferenceManager.sharedPreferences?.unregisterOnSharedPreferenceChangeListener(this)
        StatusDisplay.stopPreview()
        super.onPause()
    }

    override fun onSharedPreferenceChanged(prefs: SharedPreferences?, key: String?) {
        // Back to a still preview if "Try it" was playing.
        StatusDisplay.startPreview(state)
        showRelevant()
    }

    /** Hides the rows that make no difference to the chosen style. */
    private fun showRelevant() {
        val ctx = context ?: return
        val look = Settings(ctx).look(state)
        val timed = look.style != Style.NONE && (look.showSeconds > 0 || look.style == Style.FULLSCREEN)
        // What stays afterwards has settings of its own, so show those too.
        val styles = if (timed) setOf(look.style, look.afterwards) else setOf(look.style)
        val shown = look.style != Style.NONE

        fun show(key: String, visible: Boolean) {
            findPreference<Preference>(key)?.isVisible = visible
        }
        show("color", shown)
        show("opacity", shown)
        show("motion", shown)
        show("cycle", shown && look.motion != Motion.STEADY)
        show("shape", Style.DOT in styles || Style.LABEL in styles)
        show("position", Style.DOT in styles || Style.LABEL in styles)
        show("size", Style.DOT in styles || Style.LABEL in styles)
        show("margin", Style.DOT in styles || Style.LABEL in styles)
        show("thickness", Style.BORDER in styles)
        show("text", Style.LABEL in styles || Style.FULLSCREEN in styles)
        show("time_category", shown)
        show("afterwards", timed)
        show("try", shown)
        findPreference<Preference>("try")?.setSummary(
            if (look.style == Style.FULLSCREEN) R.string.try_fullscreen else R.string.try_summary,
        )
    }

    override fun onDisplayPreferenceDialog(preference: Preference) {
        if (preference is ColorPreference) preference.showDialog(requireContext())
        else super.onDisplayPreferenceDialog(preference)
    }

    companion object {
        private const val ARG_STATE = "state"

        fun forState(state: VpnState) = LookFragment().apply {
            arguments = Bundle().apply { putString(ARG_STATE, state.name) }
        }
    }
}
