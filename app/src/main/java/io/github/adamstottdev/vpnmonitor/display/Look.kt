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

/** The primary style shows when the VPN changes. An optional secondary style replaces it once its time is up or it's closed. */
enum class Stage { PRIMARY, SECONDARY }

/** Everything about how one stage of one VPN state is shown. Each has its own. */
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
    /** Gap from the screen edge, as a percent of the screen's shorter side. */
    val marginPercent: Int = 3,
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

        fun default(state: VpnState, stage: Stage = Stage.PRIMARY) = when (state) {
            VpnState.CONNECTED ->
                Look(if (stage == Stage.PRIMARY) Style.DOT else Style.NONE, GREEN, opacityPercent = 80)
            VpnState.DISCONNECTED -> Look(Style.DOT, RED, motion = Motion.FLASH)
        }
    }
}

/** What to draw now, and when to look again (null: not until something changes). */
data class Plan(val look: Look?, val nextInMs: Long?)

/** Decides what to show for a state that began [elapsedMs] ago with this look as its primary style. */
fun Look.plan(secondary: Look, elapsedMs: Long, closed: Boolean): Plan {
    if (style == Style.NONE) return Plan(null, null)
    val limitMs = showSeconds * 1000L
    val over = closed || (limitMs > 0 && elapsedMs >= limitMs)
    if (!over) return Plan(this, if (limitMs > 0) limitMs - elapsedMs else null)
    // A full-screen message can't follow itself: it would be impossible to close.
    if (secondary.style == Style.NONE || secondary.style == Style.FULLSCREEN) return Plan(null, null)
    return Plan(secondary, null)
}
