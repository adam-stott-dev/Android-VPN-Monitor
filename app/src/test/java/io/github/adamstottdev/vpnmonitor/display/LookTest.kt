package io.github.adamstottdev.vpnmonitor.display

import io.github.adamstottdev.vpnmonitor.vpn.VpnState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LookTest {
    private val dot = Look(Style.DOT, Look.GREEN)
    private val none = dot.copy(style = Style.NONE)

    @Test fun `stays all the time when there is no limit`() {
        assertEquals(Plan(Slot.PRIMARY, null), dot.plan(none, elapsedMs = 86_400_000, closed = false))
    }

    @Test fun `nothing is shown for the nothing style`() {
        assertEquals(Plan(null, null), none.copy(showSeconds = 5).plan(dot, 9_000, closed = false))
    }

    @Test fun `only a primary style that ends can have a secondary style`() {
        assertFalse(dot.ends)
        assertTrue(dot.copy(showSeconds = 5).ends)
        assertTrue(dot.copy(style = Style.FULLSCREEN).ends)
        assertFalse(none.copy(showSeconds = 5).ends)
    }

    @Test fun `a timed look goes away and asks to be checked when it ends`() {
        val look = dot.copy(showSeconds = 5)
        val secondary = none
        assertEquals(Plan(Slot.PRIMARY, 3_000), look.plan(secondary, 2_000, closed = false))
        assertEquals(Plan(null, null), look.plan(secondary, 5_000, closed = false))
    }

    @Test fun `full screen turns into the secondary style when its time is up or it is closed`() {
        val look = dot.copy(style = Style.FULLSCREEN, showSeconds = 10)
        val secondary = Look(Style.BORDER, Look.RED, Motion.PULSE, opacityPercent = 40)
        assertEquals(Slot.PRIMARY, look.plan(secondary, 9_999, closed = false).slot)
        assertEquals(Slot.SECONDARY, look.plan(secondary, 10_000, closed = false).slot)
        assertEquals(Slot.SECONDARY, look.plan(secondary, 100, closed = true).slot)
    }

    @Test fun `full screen without a limit can always be closed`() {
        val look = dot.copy(style = Style.FULLSCREEN)
        val secondary = look
        assertEquals(Slot.PRIMARY, look.plan(secondary, 3_600_000, closed = false).slot)
        assertNull(look.plan(secondary, 100, closed = true).slot)
    }

    @Test fun `flashing is on for the first half and off for the second`() {
        assertEquals(1f, Motion.FLASH.level(499, 1_000))
        assertEquals(0f, Motion.FLASH.level(500, 1_000))
        assertEquals(1f, Motion.FLASH.level(1_000, 1_000))
        assertEquals(1L, Motion.FLASH.nextFrameIn(499, 1_000))
        assertEquals(500L, Motion.FLASH.nextFrameIn(500, 1_000))
    }

    @Test fun `pulsing fades but never disappears`() {
        val levels = (0L until 1_000L step 10).map { Motion.PULSE.level(it, 1_000) }
        assertEquals(1f, levels.max(), 0.01f)
        assertEquals(0.1f, levels.min(), 0.01f)
    }

    @Test fun `starts green for connected and flashing red for not connected`() {
        assertEquals(Look.GREEN, Look.default(VpnState.CONNECTED).color)
        val off = Look.default(VpnState.DISCONNECTED)
        assertEquals(Look.RED, off.color)
        assertEquals(Motion.FLASH, off.motion)
        assertTrue(off.cycleMs >= 500)
    }

    @Test fun `connected starts as a label and becomes a faint dot after ten seconds`() {
        val primary = Look.default(VpnState.CONNECTED)
        val secondary = Look.default(VpnState.CONNECTED, Slot.SECONDARY)
        assertEquals(Style.LABEL, primary.style)
        assertEquals(Style.DOT, secondary.style)
        assertEquals(5, secondary.opacityPercent)
        assertEquals(Plan(Slot.PRIMARY, 10_000), primary.plan(secondary, 0, closed = false))
        assertEquals(Plan(Slot.SECONDARY, null), primary.plan(secondary, 10_000, closed = false))
    }

    @Test fun `not connected starts as a label with a border and never changes`() {
        val primary = Look.default(VpnState.DISCONNECTED)
        val border = Look.default(VpnState.DISCONNECTED, Slot.PRIMARY_EXTRA)
        assertEquals(Style.LABEL, primary.style)
        assertEquals(Style.BORDER, border.style)
        assertEquals(Motion.STEADY, border.motion)
        assertTrue(primary.gap > border.thickness)
        assertFalse(primary.ends)
        assertEquals(Style.NONE, Look.default(VpnState.DISCONNECTED, Slot.SECONDARY).style)
    }

    @Test fun `starts exactly at the distance set and only drifts a few pixels from it`() {
        assertEquals(0, burnInShift(0, 1080))
        assertEquals(0, burnInShift(SHIFT_EVERY_MS - 1, 1080))
        assertEquals(listOf(0, 2, 4, 2, 0), (0L..4L).map { burnInShift(it * SHIFT_EVERY_MS, 1080) })
    }

    @Test fun `shows everywhere until it is limited to some apps`() {
        assertTrue(dot.showsIn(null))
        assertTrue(dot.showsIn("a.player"))
        val limited = dot.copy(apps = setOf("a.player"))
        assertTrue(limited.showsIn("a.player"))
        assertFalse(limited.showsIn("a.browser"))
        assertFalse(limited.showsIn(null))
    }
}
