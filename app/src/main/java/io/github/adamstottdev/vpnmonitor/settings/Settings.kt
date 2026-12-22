package io.github.adamstottdev.vpnmonitor.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.preference.PreferenceManager
import io.github.adamstottdev.vpnmonitor.display.Look
import io.github.adamstottdev.vpnmonitor.display.Motion
import io.github.adamstottdev.vpnmonitor.display.Position
import io.github.adamstottdev.vpnmonitor.display.Shape
import io.github.adamstottdev.vpnmonitor.display.Style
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

    /** How [state] is shown. Each state keeps the same keys in a file of its own. */
    fun look(state: VpnState): Look {
        val p = lookPrefs(state)
        val d = Look.default(state)
        return Look(
            style = p.enum("style", d.style),
            color = p.getInt("color", d.color),
            motion = p.enum("motion", d.motion),
            cycleMs = (p.getString("cycle", null)?.toLongOrNull() ?: d.cycleMs).coerceAtLeast(500),
            opacityPercent = p.getInt("opacity", d.opacityPercent).coerceIn(10, 100),
            shape = p.enum("shape", d.shape),
            position = p.enum("position", d.position),
            size = p.getInt("size", d.size).coerceIn(5, 150),
            marginPercent = p.getInt("margin", d.marginPercent).coerceIn(0, 20),
            thickness = p.getInt("thickness", d.thickness).coerceIn(2, 100),
            text = p.getString("text", null)?.trim() ?: d.text,
            showSeconds = p.getString("show_for", null)?.toIntOrNull() ?: d.showSeconds,
            afterwards = p.enum("afterwards", d.afterwards),
        )
    }

    /** Writes the defaults of anything not chosen yet, so the settings screen shows them. */
    fun seedLook(state: VpnState) = write(lookPrefs(state).edit(), look(state)).apply()

    fun resetLook(state: VpnState) = write(lookPrefs(state).edit().clear(), Look.default(state)).apply()

    private fun write(e: SharedPreferences.Editor, d: Look) = e
        .putString("style", d.style.name)
        .putInt("color", d.color)
        .putString("motion", d.motion.name)
        .putString("cycle", d.cycleMs.toString())
        .putInt("opacity", d.opacityPercent)
        .putString("shape", d.shape.name)
        .putString("position", d.position.name)
        .putInt("size", d.size)
        .putInt("margin", d.marginPercent)
        .putInt("thickness", d.thickness)
        .putString("text", d.text)
        .putString("show_for", d.showSeconds.toString())
        .putString("afterwards", d.afterwards.name)

    /** [listener] must be kept by the caller: SharedPreferences doesn't hold on to it. */
    fun listen(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs.registerOnSharedPreferenceChangeListener(listener)
        VpnState.entries.forEach { lookPrefs(it).registerOnSharedPreferenceChangeListener(listener) }
    }

    private fun lookPrefs(state: VpnState) = app.getSharedPreferences(lookFile(state), Context.MODE_PRIVATE)

    private inline fun <reified T : Enum<T>> SharedPreferences.enum(key: String, default: T): T {
        val raw = getString(key, null) ?: return default
        return enumValues<T>().firstOrNull { it.name == raw } ?: default
    }

    companion object {
        const val KEY_MONITORING = "monitoring"
        private const val KEY_SETUP_DONE = "setup_done"

        fun lookFile(state: VpnState) = "look_" + state.name.lowercase()
    }
}
