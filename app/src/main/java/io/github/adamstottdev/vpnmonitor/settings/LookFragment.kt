package io.github.adamstottdev.vpnmonitor.settings

import android.content.SharedPreferences
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.preference.EditTextPreference
import androidx.preference.ListPreference
import androidx.preference.MultiSelectListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import io.github.adamstottdev.vpnmonitor.R
import io.github.adamstottdev.vpnmonitor.display.Motion
import io.github.adamstottdev.vpnmonitor.display.Slot
import io.github.adamstottdev.vpnmonitor.display.StatusDisplay
import io.github.adamstottdev.vpnmonitor.display.Style
import io.github.adamstottdev.vpnmonitor.service.AppWatcher
import io.github.adamstottdev.vpnmonitor.vpn.VpnState
import kotlin.concurrent.thread

/**
 * How one slot of one VPN state looks. While it is open the real status on screen previews that
 * state, so every change shows straight away.
 */
class LookFragment : PreferenceFragmentCompat(), SharedPreferences.OnSharedPreferenceChangeListener {
    private val slot get() = Slot.valueOf(requireArguments().getString(ARG_SLOT)!!)
    private val state get() = VpnState.valueOf(requireArguments().getString(ARG_STATE)!!)

    /** Every app to choose from, once they have loaded. */
    private var apps: List<InstalledApp>? = null

    /** Asks to see which app is open, then carries on to the list of apps unless that was skipped. */
    private val askThenChooseApps = registerForActivityResult(StartActivityForResult()) {
        if (AppWatcher.isAllowed(requireContext())) findPreference<Preference>("apps")?.let(::onDisplayPreferenceDialog)
    }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        Settings(requireContext()).seedLook(state, slot)
        // Every look shares one screen; each saves to its own file.
        preferenceManager.sharedPreferencesName = Settings.lookFile(state, slot)
        setPreferencesFromResource(R.xml.look, rootKey)
        val title = getString(
            when {
                slot.main == Slot.PRIMARY && state == VpnState.CONNECTED -> R.string.primary_connected
                slot.main == Slot.PRIMARY -> R.string.primary_disconnected
                state == VpnState.CONNECTED -> R.string.secondary_connected
                else -> R.string.secondary_disconnected
            },
        )
        addScreenTitle(
            if (slot == slot.main) title
            else getString(R.string.extra_title, title.replaceFirstChar { it.lowercase() }),
        )
        slot.extra?.let { extra ->
            onClick("extra") { (activity as SettingsActivity).openLook(state, extra) }
        }
        if (slot != Slot.PRIMARY) {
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
        fillApps()
        onClick("apps_permission") { startActivity(SetupActivity.forApps(requireContext())) }
        onClick("try") { StatusDisplay.playPreview(state) }
        onClick("reset") {
            Settings(requireContext()).resetLook(state, slot)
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
        StatusDisplay.startPreview(state, slot)
    }

    override fun onPause() {
        preferenceManager.sharedPreferences?.unregisterOnSharedPreferenceChangeListener(this)
        StatusDisplay.stopPreview()
        super.onPause()
    }

    override fun onSharedPreferenceChanged(prefs: SharedPreferences?, key: String?) {
        // Back to a still preview if "Try it" was playing.
        StatusDisplay.startPreview(state, slot)
        showRelevant()
    }

    private fun needsAppsPermission() =
        Settings(requireContext()).look(state, slot).apps.isNotEmpty() && !AppWatcher.isAllowed(requireContext())

    /** Offers the installed apps, loading them the first time. */
    private fun fillApps() {
        val installed = apps
        if (installed == null) {
            val activity = requireActivity()
            thread {
                val loaded = installedApps(activity.applicationContext)
                activity.runOnUiThread {
                    apps = loaded
                    if (context != null) fillApps()
                }
            }
            return
        }
        findPreference<MultiSelectListPreference>("apps")?.apply {
            // One that was uninstalled stays in the list, so that it can be taken off.
            val gone = values.filter { v -> installed.none { it.packageName == v } }
            entries = (installed.map { it.label } + gone).toTypedArray()
            entryValues = (installed.map { it.packageName } + gone).toTypedArray()
            summaryProvider = Preference.SummaryProvider<MultiSelectListPreference> { p ->
                p.entryValues.indices.filter { p.entryValues[it] in p.values }.joinToString(", ") { p.entries[it] }
                    .ifEmpty { getString(R.string.apps_all) }
            }
            isEnabled = true
        }
    }

    /** Hides the rows that make no difference to the chosen style. */
    private fun showRelevant() {
        val ctx = context ?: return
        val look = Settings(ctx).look(state, slot)
        val placed = look.style == Style.DOT || look.style == Style.LABEL
        val shown = look.style != Style.NONE

        fun show(key: String, visible: Boolean) {
            findPreference<Preference>(key)?.isVisible = visible
        }
        val extra = slot.extra?.let { Settings(ctx).look(state, it) }
        show("extra", extra != null && shown && look.style != Style.FULLSCREEN)
        findPreference<Preference>("extra")?.summary =
            if (extra == null || extra.style == Style.NONE) getString(R.string.extra_off) else describe(ctx, extra)
        show("apps", shown)
        show("apps_permission", shown && needsAppsPermission())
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
        when {
            preference is ColorPreference -> preference.showDialog(requireContext())
            preference.key == "apps" && !AppWatcher.isAllowed(requireContext()) ->
                askThenChooseApps.launch(SetupActivity.forApps(requireContext()))
            else -> super.onDisplayPreferenceDialog(preference)
        }
    }

    companion object {
        private const val ARG_STATE = "state"
        private const val ARG_SLOT = "slot"

        fun forLook(state: VpnState, slot: Slot) = LookFragment().apply {
            arguments = Bundle().apply {
                putString(ARG_STATE, state.name)
                putString(ARG_SLOT, slot.name)
            }
        }
    }
}
