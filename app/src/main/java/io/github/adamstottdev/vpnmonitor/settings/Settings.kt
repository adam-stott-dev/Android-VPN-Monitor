package io.github.adamstottdev.vpnmonitor.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.preference.PreferenceManager
import io.github.adamstottdev.vpnmonitor.display.Look
import io.github.adamstottdev.vpnmonitor.display.Motion
import io.github.adamstottdev.vpnmonitor.display.Position
import io.github.adamstottdev.vpnmonitor.display.Shape
import io.github.adamstottdev.vpnmonitor.display.Stage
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

    /** How [state] is shown. Each stage of each state keeps the same keys in a file of its own. */
    fun look(state: VpnState, stage: Stage = Stage.PRIMARY): Look {
        val p = lookPrefs(state, stage)
        val d = defaults(state, stage)
        return Look(
            style = p.enum("style", d.style),
            color = p.getInt("color", d.color),
            motion = p.enum("motion", d.motion),
            cycleMs = (p.getString("cycle", null)?.toLongOrNull() ?: d.cycleMs).coerceAtLeast(500),
            opacityPercent = p.getInt("opacity", d.opacityPercent).coerceIn(1, 100),
            shape = p.enum("shape", d.shape),
            position = p.enum("position", d.position),
            size = p.getInt("size", d.size).coerceIn(5, 150),
            // Early versions kept it as "margin", in whole percents.
            gap = p.getInt("gap", if (p.contains("margin")) p.getInt("margin", 0) * 10 else d.gap).coerceIn(0, 50),
            thickness = p.getInt("thickness", d.thickness).coerceIn(2, 100),
            text = p.getString("text", null)?.trim() ?: d.text,
            showSeconds = p.getString("show_for", null)?.toIntOrNull() ?: d.showSeconds,
        )
    }

    /** Until it has settings of its own, the secondary style only differs from the primary in what it shows. */
    private fun defaults(state: VpnState, stage: Stage) = when (stage) {
        Stage.PRIMARY -> Look.default(state)
        Stage.SECONDARY -> look(state).copy(
            // Early versions had only its style to choose, and kept it with the primary style.
            style = lookPrefs(state, Stage.PRIMARY).enum("afterwards", Look.default(state, stage).style),
            showSeconds = 0,
        )
        else -> Look.default(state, stage)
    }

    /** Writes the defaults of anything not chosen yet, so the settings screen shows them. */
    fun seedLook(state: VpnState, stage: Stage) = write(lookPrefs(state, stage).edit(), look(state, stage)).apply()

    fun resetLook(state: VpnState, stage: Stage) {
        // How long the primary style lasts is set on the screen before, so it stays.
        val look = Look.default(state, stage).copy(showSeconds = look(state, stage).showSeconds)
        write(lookPrefs(state, stage).edit(), look).apply()
        stage.extra?.let { resetLook(state, it) }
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

    /** [listener] must be kept by the caller: SharedPreferences doesn't hold on to it. */
    fun listen(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs.registerOnSharedPreferenceChangeListener(listener)
        for (state in VpnState.entries) {
            for (stage in Stage.entries) lookPrefs(state, stage).registerOnSharedPreferenceChangeListener(listener)
        }
    }

    private fun lookPrefs(state: VpnState, stage: Stage) =
        app.getSharedPreferences(lookFile(state, stage), Context.MODE_PRIVATE)

    private inline fun <reified T : Enum<T>> SharedPreferences.enum(key: String, default: T): T {
        val raw = getString(key, null) ?: return default
        return enumValues<T>().firstOrNull { it.name == raw } ?: default
    }

    companion object {
        const val KEY_MONITORING = "monitoring"
        private const val KEY_SETUP_DONE = "setup_done"

        fun lookFile(state: VpnState, stage: Stage) =
            "look_" + state.name.lowercase() + if (stage == Stage.PRIMARY) "" else "_" + stage.name.lowercase()
    }
}
