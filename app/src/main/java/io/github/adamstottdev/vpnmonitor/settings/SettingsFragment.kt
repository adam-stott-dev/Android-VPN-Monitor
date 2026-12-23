package io.github.adamstottdev.vpnmonitor.settings

import android.os.Bundle
import android.os.PowerManager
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
import io.github.adamstottdev.vpnmonitor.display.StatusDisplay
import io.github.adamstottdev.vpnmonitor.service.MonitorService
import io.github.adamstottdev.vpnmonitor.vpn.VpnState

/** The main settings list and its plain sub-menus. [StateFragment] has the ones for each VPN state. */
class SettingsFragment : PreferenceFragmentCompat() {

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.preferences, rootKey)
        if (rootKey != null) addScreenTitle(preferenceScreen.title)

        onClick("problem") { SetupActivity.start(requireContext()) }
        onClick("setup_guide") { SetupActivity.start(requireContext()) }
        onClick("look_connected") { (activity as SettingsActivity).openState(VpnState.CONNECTED) }
        onClick("look_disconnected") { (activity as SettingsActivity).openState(VpnState.DISCONNECTED) }
        onClick("updates_check") { AppUpdater.checkNow(requireContext()) }
        onClick("updates_permission") {
            if (!AppUpdater.canInstall(requireContext()) && !AppUpdater.openInstallPermissionScreen(requireContext())) {
                Toast.makeText(requireContext(), R.string.updates_permission_no_screen, Toast.LENGTH_LONG).show()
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
        val canShow = StatusDisplay.canShow()

        findPreference<PreferenceCategory>("problem_category")?.isVisible = !canShow
        findPreference<Preference>(Settings.KEY_MONITORING)?.summary =
            getString(if (settings.monitoring) MonitorService.labelOf(MonitorService.state) else R.string.monitoring_off)
        findPreference<Preference>("look_connected")?.summary = describe(ctx, VpnState.CONNECTED)
        findPreference<Preference>("look_disconnected")?.summary = describe(ctx, VpnState.DISCONNECTED)

        findPreference<Preference>("status_overlay")?.summary =
            getString(if (canShow) R.string.allowed else R.string.overlay_missing)
        findPreference<Preference>("status_battery")?.summary =
            if (ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName)) {
                getString(R.string.battery_ok)
            } else {
                getString(R.string.battery_missing)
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
            else getString(R.string.updates_permission_missing)
    }

    companion object {
        /** The settings sub-menu whose key is [key]. */
        fun forScreen(key: String) = SettingsFragment().apply {
            arguments = Bundle().apply { putString(ARG_PREFERENCE_ROOT, key) }
        }
    }
}
