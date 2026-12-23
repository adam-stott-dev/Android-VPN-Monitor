package io.github.adamstottdev.vpnmonitor.settings

import android.app.Activity
import android.content.Context
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceFragmentCompat
import io.github.adamstottdev.vpnmonitor.R
import io.github.adamstottdev.vpnmonitor.display.Look
import io.github.adamstottdev.vpnmonitor.display.Slot
import io.github.adamstottdev.vpnmonitor.display.Style
import io.github.adamstottdev.vpnmonitor.vpn.VpnState

/** Android 15 draws apps behind the status and navigation bars. */
internal fun Activity.keepClearOfSystemBars() {
    ViewCompat.setOnApplyWindowInsetsListener(findViewById(android.R.id.content)) { v, insets ->
        val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
        v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
        WindowInsetsCompat.CONSUMED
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

/** Such as "Full-screen message, steady, then dot, flashing, top right". */
internal fun describe(context: Context, state: VpnState): String {
    val primary = describe(context, state, Slot.PRIMARY)
    val settings = Settings(context)
    if (!settings.look(state, Slot.PRIMARY).ends || settings.look(state, Slot.SECONDARY).style == Style.NONE) return primary
    return context.getString(
        R.string.look_then, primary, describe(context, state, Slot.SECONDARY).replaceFirstChar { it.lowercase() },
    )
}

/** Such as "Border around the screen, flashing + label with words, steady, top left". */
internal fun describe(context: Context, state: VpnState, slot: Slot): String {
    val look = Settings(context).look(state, slot)
    val extra = slot.extra?.let { Settings(context).look(state, it) }
    if (extra == null || extra.style == Style.NONE || look.style == Style.NONE || look.style == Style.FULLSCREEN) {
        return describe(context, look)
    }
    return context.getString(
        R.string.look_with, describe(context, look), describe(context, extra).replaceFirstChar { it.lowercase() },
    )
}

/** Such as "Dot, flashing, top right". */
internal fun describe(context: Context, look: Look): String {
    fun name(names: Int, values: Int, value: String) =
        context.resources.getStringArray(names).getOrNull(context.resources.getStringArray(values).indexOf(value)).orEmpty()

    val parts = mutableListOf(name(R.array.style_names, R.array.style_values, look.style.name))
    if (look.style != Style.NONE) parts += name(R.array.motion_names, R.array.motion_values, look.motion.name)
    if (look.style == Style.DOT || look.style == Style.LABEL) {
        parts += name(R.array.position_names, R.array.position_values, look.position.name)
    }
    if (look.style != Style.NONE && look.apps.isNotEmpty()) parts += context.getString(R.string.look_in_apps)
    return parts.mapIndexed { i, s -> if (i == 0) s else s.lowercase() }.joinToString(", ")
}
