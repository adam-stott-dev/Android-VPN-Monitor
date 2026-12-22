package io.github.adamstottdev.vpnmonitor.settings

import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings as AndroidSettings
import android.text.format.DateUtils
import android.widget.Toast
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.SwitchPreferenceCompat
import io.github.adamstottdev.updater.AppUpdater
import io.github.adamstottdev.vpnmonitor.BuildConfig
import io.github.adamstottdev.vpnmonitor.R
import io.github.adamstottdev.vpnmonitor.display.Look
import io.github.adamstottdev.vpnmonitor.display.Style
import io.github.adamstottdev.vpnmonitor.service.MonitorService
import io.github.adamstottdev.vpnmonitor.vpn.VpnState

/** The main settings list and its plain sub-menus. [LookFragment] has the ones for how each state looks. */
class SettingsFragment : PreferenceFragmentCompat() {

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.preferences, rootKey)
        if (rootKey != null) addScreenTitle(preferenceScreen.title)

        onClick("problem") { SetupActivity.start(requireContext()) }
        onClick("setup_guide") { SetupActivity.start(requireContext()) }
        onClick("look_connected") { (activity as SettingsActivity).openLook(VpnState.CONNECTED) }
        onClick("look_disconnected") { (activity as SettingsActivity).openLook(VpnState.DISCONNECTED) }
        onClick("updates_check") { AppUpdater.checkNow(requireContext()) }
        onClick("updates_permission") {
            if (!AppUpdater.canInstall(requireContext()) && !AppUpdater.openInstallPermissionScreen(requireContext())) {
                Toast.makeText(requireContext(), R.string.updates_permission_adb, Toast.LENGTH_LONG).show()
            }
        }

        findPreference<SwitchPreferenceCompat>(Settings.KEY_MONITORING)?.setOnPreferenceChangeListener { _, on ->
            if (on == true) MonitorService.start(requireContext()) else MonitorService.stop(requireContext())
            view?.post { refresh() }
            true
        }
        findPreference<ListPreference>("updates_check_every")?.apply {
            val ctx = requireContext()
            value = if (!AppUpdater.isAutoCheckEnabled(ctx)) "0" else AppUpdater.checkIntervalHours(ctx).toString()
            setOnPreferenceChangeListener { _, v ->
                val hours = (v as String).toLong()
                if (hours > 0) AppUpdater.setCheckIntervalHours(ctx, hours)
                AppUpdater.setAutoCheckEnabled(ctx, hours > 0)
                true
            }
        }
        findPreference<ListPreference>("updates_remind")?.apply {
            val ctx = requireContext()
            value = AppUpdater.reminderIntervalHours(ctx).toString()
            setOnPreferenceChangeListener { _, v ->
                AppUpdater.setReminderIntervalHours(ctx, (v as String).toLong())
                true
            }
        }
    }

    override fun onResume() {
        super.onResume()
        MonitorService.onStateChanged = { refresh() }
        refresh()
    }

    override fun onPause() {
        MonitorService.onStateChanged = null
        super.onPause()
    }

    private fun refresh() {
        val ctx = context ?: return
        val settings = Settings(ctx)
        val canShow = AndroidSettings.canDrawOverlays(ctx)

        findPreference<PreferenceCategory>("problem_category")?.isVisible = !canShow
        findPreference<Preference>(Settings.KEY_MONITORING)?.summary =
            getString(if (settings.monitoring) MonitorService.labelOf(MonitorService.state) else R.string.monitoring_off)
        findPreference<Preference>("look_connected")?.summary = describe(settings.look(VpnState.CONNECTED))
        findPreference<Preference>("look_disconnected")?.summary = describe(settings.look(VpnState.DISCONNECTED))

        findPreference<Preference>("status_overlay")?.summary =
            if (canShow) getString(R.string.allowed) else getString(R.string.overlay_missing, ctx.packageName)
        findPreference<Preference>("status_battery")?.summary =
            if (ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName)) {
                getString(R.string.battery_ok)
            } else {
                getString(R.string.battery_missing, ctx.packageName)
            }
        refreshUpdates()
    }

    private fun refreshUpdates() {
        val ctx = context ?: return
        val available = AppUpdater.availableUpdate(ctx)
        findPreference<Preference>("version")?.summary =
            if (available != null) getString(R.string.version_update_available, BuildConfig.VERSION_NAME, available.version)
            else BuildConfig.VERSION_NAME
        val last = AppUpdater.lastCheckTime(ctx)
        val error = AppUpdater.lastError(ctx)
        findPreference<Preference>("updates_check")?.summary = when {
            available != null -> getString(R.string.updates_available, available.version)
            error != null -> getString(R.string.updates_failed, error)
            last > 0 -> getString(
                R.string.updates_last_checked,
                DateUtils.getRelativeTimeSpanString(last, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS),
            )
            else -> getString(R.string.updates_never_checked)
        }
        findPreference<Preference>("updates_permission")?.summary =
            if (AppUpdater.canInstall(ctx)) getString(R.string.allowed)
            else getString(R.string.updates_permission_missing, AppUpdater.adbGrantCommand(ctx))
    }

    /** Such as "Dot, flashing, top right". */
    private fun describe(look: Look): String {
        fun name(names: Int, values: Int, value: String) =
            resources.getStringArray(names).getOrNull(resources.getStringArray(values).indexOf(value)).orEmpty()

        val parts = mutableListOf(name(R.array.style_names, R.array.style_values, look.style.name))
        if (look.style != Style.NONE) parts += name(R.array.motion_names, R.array.motion_values, look.motion.name)
        if (look.style == Style.DOT || look.style == Style.LABEL) {
            parts += name(R.array.position_names, R.array.position_values, look.position.name)
        }
        return parts.mapIndexed { i, s -> if (i == 0) s else s.lowercase() }.joinToString(", ")
    }

    companion object {
        /** The settings sub-menu whose key is [key]. */
        fun forScreen(key: String) = SettingsFragment().apply {
            arguments = Bundle().apply { putString(ARG_PREFERENCE_ROOT, key) }
        }
    }
}

/** There is no title bar, so each sub-menu says which one it is. */
internal fun PreferenceFragmentCompat.addScreenTitle(text: CharSequence?) {
    preferenceScreen.addPreference(PreferenceCategory(requireContext()).apply {
        title = text
        order = -1
        isIconSpaceReserved = false
    })
}

internal fun PreferenceFragmentCompat.onClick(key: String, action: () -> Unit) {
    findPreference<Preference>(key)?.setOnPreferenceClickListener {
        action()
        true
    }
}
