package io.github.adamstottdev.vpnmonitor.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.preference.PreferenceManager
import io.github.adamstottdev.vpnmonitor.display.Look
import io.github.adamstottdev.vpnmonitor.display.Slot
import io.github.adamstottdev.vpnmonitor.vpn.VpnState

/** Typed access to everything the user can change on the settings screens. */
class Settings(context: Context) {
    private val app = context.applicationContext
    private val prefs: SharedPreferences = PreferenceManager.getDefaultSharedPreferences(app)

    val monitoring get() = prefs.getBoolean(KEY_MONITORING, true)
    val dropDelaySeconds get() = prefs.getString("drop_delay", null)?.toIntOrNull() ?: 2
    val protectScreen get() = prefs.getBoolean("protect_screen", true)

    /** True once the first-run setup guide was finished or skipped. */
    var setupDone: Boolean
        get() = prefs.getBoolean(KEY_SETUP_DONE, false)
        set(value) = prefs.edit().putBoolean(KEY_SETUP_DONE, value).apply()

    /** How [state] is shown. Each slot of each state keeps the same keys in a file of its own. */
    fun look(state: VpnState, slot: Slot = Slot.PRIMARY): Look {
        val p = lookPrefs(state, slot)
        val d = Look.default(state, slot)
        return Look(
            style = p.enum("style", d.style),
            // Every style saves its defaults, so the old red has to be swapped for the new one.
            color = p.getInt("color", d.color).let { if (it == Look.OLD_RED) Look.RED else it },
            motion = p.enum("motion", d.motion),
            cycleMs = (p.getString("cycle", null)?.toLongOrNull() ?: d.cycleMs).coerceAtLeast(500),
            opacityPercent = p.getInt("opacity", d.opacityPercent).coerceIn(1, 100),
            shape = p.enum("shape", d.shape),
            position = p.enum("position", d.position),
            size = p.getInt("size", d.size).coerceIn(5, 150),
            gap = p.getInt("gap", d.gap).coerceIn(0, 50),
            thickness = p.getInt("thickness", d.thickness).coerceIn(2, 100),
            text = p.getString("text", null)?.trim() ?: d.text,
            showSeconds = p.getString("show_for", null)?.toIntOrNull() ?: d.showSeconds,
            apps = p.getStringSet("apps", null)?.toSet() ?: d.apps,
        )
    }

    /** Whether any style is limited to some apps, which needs AppWatcher. */
    val limitsApps get() = VpnState.entries.any { state -> Slot.entries.any { look(state, it).apps.isNotEmpty() } }

    /** Writes the defaults of anything not chosen yet, so the settings screen shows them. */
    fun seedLook(state: VpnState, slot: Slot) = write(lookPrefs(state, slot).edit(), look(state, slot)).apply()

    fun resetLook(state: VpnState, slot: Slot) {
        // How long the primary style lasts is set on the screen before, so it stays.
        val look = Look.default(state, slot).copy(showSeconds = look(state, slot).showSeconds)
        write(lookPrefs(state, slot).edit(), look).apply()
        slot.extra?.let { resetLook(state, it) }
    }

    private fun write(e: SharedPreferences.Editor, d: Look) = e
        .putString("style", d.style.name)
        .putInt("color", d.color)
        .putString("motion", d.motion.name)
        .putString("cycle", d.cycleMs.toString())
        .putInt("opacity", d.opacityPercent)
        .putString("shape", d.shape.name)
        .putString("position", d.position.name)
        .putInt("size", d.size)
        .putInt("gap", d.gap)
        .putInt("thickness", d.thickness)
        .putString("text", d.text)
        .putString("show_for", d.showSeconds.toString())
        .putStringSet("apps", d.apps)

    /** [listener] must be kept by the caller: SharedPreferences doesn't hold on to it. */
    fun listen(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs.registerOnSharedPreferenceChangeListener(listener)
        for (state in VpnState.entries) {
            for (slot in Slot.entries) lookPrefs(state, slot).registerOnSharedPreferenceChangeListener(listener)
        }
    }

    private fun lookPrefs(state: VpnState, slot: Slot) =
        app.getSharedPreferences(lookFile(state, slot), Context.MODE_PRIVATE)

    private inline fun <reified T : Enum<T>> SharedPreferences.enum(key: String, default: T): T {
        val raw = getString(key, null) ?: return default
        return enumValues<T>().firstOrNull { it.name == raw } ?: default
    }

    companion object {
        const val KEY_MONITORING = "monitoring"
        private const val KEY_SETUP_DONE = "setup_done"

        fun lookFile(state: VpnState, slot: Slot) =
            "look_" + state.name.lowercase() + if (slot == Slot.PRIMARY) "" else "_" + slot.name.lowercase()
    }
}
