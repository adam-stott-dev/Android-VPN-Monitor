package io.github.adamstottdev.vpnmonitor.display

import io.github.adamstottdev.vpnmonitor.vpn.VpnState
import kotlin.math.PI
import kotlin.math.cos

enum class Style { NONE, DOT, LABEL, BORDER, FULLSCREEN }
enum class Shape { CIRCLE, RING, SQUARE }
enum class Position { TOP_LEFT, TOP, TOP_RIGHT, LEFT, RIGHT, BOTTOM_LEFT, BOTTOM, BOTTOM_RIGHT }

enum class Motion {
    STEADY, FLASH, PULSE;

    /** How strongly to draw the colour (0 to 1), [elapsedMs] into the animation. */
    fun level(elapsedMs: Long, cycleMs: Long): Float {
        val phase = (elapsedMs % cycleMs).toFloat() / cycleMs
        return when (this) {
            STEADY -> 1f
            FLASH -> if (phase < 0.5f) 1f else 0f
            PULSE -> 0.55f + 0.45f * cos(2 * PI * phase).toFloat()
        }
    }

    /** Milliseconds until the next frame is needed, or null when nothing moves. */
    fun nextFrameIn(elapsedMs: Long, cycleMs: Long): Long? = when (this) {
        STEADY -> null
        FLASH -> (cycleMs / 2) - elapsedMs % (cycleMs / 2)
        PULSE -> 50L // smooth enough, and light on slow TV boxes
    }
}

/**
 * The places a [Look] can fill in each VPN state. The primary style shows when the VPN changes,
 * and an optional secondary style replaces it once its time is up or it's closed. Each can have
 * an extra one that shows at the same time.
 */
enum class Slot {
    PRIMARY, PRIMARY_EXTRA, SECONDARY, SECONDARY_EXTRA;

    /** The one that can show at the same time as this, or null if this is that one. */
    val extra: Slot?
        get() = when (this) {
            PRIMARY -> PRIMARY_EXTRA
            SECONDARY -> SECONDARY_EXTRA
            else -> null
        }

    /** The primary or secondary style this belongs to. */
    val main: Slot
        get() = when (this) {
            PRIMARY, PRIMARY_EXTRA -> PRIMARY
            SECONDARY, SECONDARY_EXTRA -> SECONDARY
        }
}

/** Everything about how one [Slot] of one VPN state is shown. Each has its own. */
data class Look(
    val style: Style,
    val color: Int,
    val motion: Motion = Motion.STEADY,
    /** One full flash or pulse. Never under 500 ms: faster flashing can trigger seizures. */
    val cycleMs: Long = 1_000,
    val opacityPercent: Int = 100,
    val shape: Shape = Shape.CIRCLE,
    val position: Position = Position.TOP_RIGHT,
    /** Dot or label height, as tenths of a percent of the screen's shorter side. */
    val size: Int = 30,
    /** Gap from the screen edge, as tenths of a percent of the screen's shorter side. */
    val gap: Int = 30,
    /** Border thickness, as tenths of a percent of the screen's shorter side. */
    val thickness: Int = 10,
    /** Own wording for the label and full-screen message; empty for the standard one. */
    val text: String = "",
    /** How long the primary style lasts after the VPN changes; 0 for all the time. */
    val showSeconds: Int = 0,
) {
    /** Whether a primary style like this can end, and so have a secondary style. */
    val ends get() = style == Style.FULLSCREEN || (style != Style.NONE && showSeconds > 0)

    companion object {
        const val GREEN = 0xFF00C853.toInt()
        const val RED = 0xFFFF1744.toInt()

        fun default(state: VpnState, slot: Slot = Slot.PRIMARY): Look {
            val look = when (state) {
                VpnState.CONNECTED ->
                    Look(if (slot == Slot.PRIMARY) Style.DOT else Style.NONE, GREEN, opacityPercent = 80)
                VpnState.DISCONNECTED -> Look(Style.DOT, RED, motion = Motion.FLASH)
            }
            // Off, and in another corner so that it doesn't land on top of the main one.
            return if (slot == slot.main) look else look.copy(style = Style.NONE, position = Position.TOP_LEFT)
        }
    }
}

/** What to draw now, and when to look again (null: not until something changes). */
data class Plan(val slot: Slot?, val nextInMs: Long?)

/** Decides what to show for a state that began [elapsedMs] ago with this look as its primary style. */
fun Look.plan(secondary: Look, elapsedMs: Long, closed: Boolean): Plan {
    if (style == Style.NONE) return Plan(null, null)
    val limitMs = showSeconds * 1000L
    val over = closed || (limitMs > 0 && elapsedMs >= limitMs)
    if (!over) return Plan(Slot.PRIMARY, if (limitMs > 0) limitMs - elapsedMs else null)
    // A full-screen message can't follow itself: it would be impossible to close.
    if (secondary.style == Style.NONE || secondary.style == Style.FULLSCREEN) return Plan(null, null)
    return Plan(Slot.SECONDARY, null)
}

/** How often [burnInShift] changes. */
const val SHIFT_EVERY_MS = 60_000L

/**
 * How many pixels further from the edge to sit after [elapsedMs] on screen, so that the status
 * doesn't mark OLED screens. It starts exactly where it was set, and stays within a few pixels
 * (4 at 1080p) so that the distance never looks wrong.
 */
fun burnInShift(elapsedMs: Long, shortSide: Int): Int {
    val step = maxOf(1, shortSide / 540)
    return when ((elapsedMs / SHIFT_EVERY_MS) % 4) {
        0L -> 0
        2L -> step * 2
        else -> step
    }
}
