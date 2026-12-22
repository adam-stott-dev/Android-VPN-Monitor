package io.github.adamstottdev.vpnmonitor.display

import io.github.adamstottdev.vpnmonitor.vpn.VpnState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LookTest {
    private val dot = Look(Style.DOT, Look.GREEN)

    @Test fun `stays all the time when there is no limit`() {
        assertEquals(Plan(dot, null), dot.plan(elapsedMs = 86_400_000, closed = false))
    }

    @Test fun `nothing is shown for the nothing style`() {
        val look = dot.copy(style = Style.NONE, showSeconds = 5, afterwards = Style.DOT)
        assertEquals(Plan(null, null), look.plan(0, closed = false))
    }

    @Test fun `a timed look goes away and asks to be checked when it ends`() {
        val look = dot.copy(showSeconds = 5)
        assertEquals(Plan(look, 3_000), look.plan(2_000, closed = false))
        assertEquals(Plan(null, null), look.plan(5_000, closed = false))
    }

    @Test fun `full screen turns into what comes afterwards when its time is up or it is closed`() {
        val look = dot.copy(style = Style.FULLSCREEN, showSeconds = 10, afterwards = Style.BORDER)
        assertEquals(Style.FULLSCREEN, look.plan(9_999, closed = false).look?.style)
        assertEquals(Style.BORDER, look.plan(10_000, closed = false).look?.style)
        assertEquals(Style.BORDER, look.plan(100, closed = true).look?.style)
    }

    @Test fun `full screen without a limit can always be closed`() {
        val look = dot.copy(style = Style.FULLSCREEN, afterwards = Style.FULLSCREEN)
        assertEquals(look, look.plan(3_600_000, closed = false).look)
        assertNull(look.plan(100, closed = true).look)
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
}
