package com.ohansoftwares.ohanrecorder.core

import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RecTest {
    @Test fun clock() {
        assertEquals("00:07", Clock.text(7_900))
        assertEquals("12:03", Clock.text(723_000))
        assertEquals("1:02:03", Clock.text(3_723_000))
        assertEquals("00:07.4", Clock.live(7_450))
    }

    @Test fun levels() {
        assertEquals(0f, Level.of(0))
        assertEquals(1f, Level.of(32767))
        val quiet = Level.of(300); val loud = Level.of(12000)
        assertTrue(quiet > 0.1f && quiet < loud && loud < 1f, "$quiet $loud")
    }

    @Test fun waveFitsAndRoundTrips() {
        assertEquals(listOf(0.9f, 0.5f), Wave.fit(listOf(0.1f, 0.9f, 0.5f, 0.2f), 2))
        assertEquals(4, Wave.fit(listOf(0.3f), 4).size)
        val l = listOf(0f, 0.5f, 1f)
        assertEquals(l.map { kotlin.math.round(it * 255) }, Wave.decode(Wave.encode(l)).map { kotlin.math.round(it * 255) })
    }

    @Test fun names() {
        val at = LocalDateTime.of(2026, 12, 30, 10, 42)
        assertEquals("Recording 2026-12-30 10.42", Names.fresh(at, emptySet()))
        assertEquals("Recording 2026-12-30 10.42 (2)", Names.fresh(at, setOf("Recording 2026-12-30 10.42")))
        assertEquals("Team call notes", Names.clean("  Team / call: notes "))
        assertNull(Names.clean(" ... "))
        assertEquals("a (3)", Names.unique("a", setOf("a", "a (2)")))
    }

    @Test fun sizesAndCalls() {
        assertEquals("820 KB", Sizes.text(820_000))
        assertEquals("4.2 MB", Sizes.text(4_200_000))
        assertTrue(Calls.busy(2)); assertTrue(!Calls.busy(0))
    }
}
