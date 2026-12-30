package com.ohansoftwares.ohanrecorder.core

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StudioTest {
    @Test fun qualities() {
        assertEquals(Quality.STANDARD, Quality.of(null))
        assertEquals(Quality.LOSSLESS, Quality.of("LOSSLESS"))
        assertEquals("wav", Quality.LOSSLESS.ext)
        assertEquals(5_760_000, Quality.LOSSLESS.perMinute)
        assertEquals(960_000, Quality.STANDARD.perMinute)
        assertTrue(Quality.VOICE.detail.contains("240 KB"))
    }

    @Test fun wavHeader() {
        val h = ByteBuffer.wrap(Wav.header(48_000, 96_000)).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(44, h.capacity())
        assertEquals("RIFF", String(h.array(), 0, 4))
        assertEquals(36 + 96_000, h.getInt(4))
        assertEquals("WAVE", String(h.array(), 8, 4))
        assertEquals(1, h.getShort(20).toInt()) // PCM
        assertEquals(1, h.getShort(22).toInt()) // mono
        assertEquals(48_000, h.getInt(24))
        assertEquals(96_000, h.getInt(28)) // bytes a second
        assertEquals(16, h.getShort(34).toInt())
        assertEquals("data", String(h.array(), 36, 4))
        assertEquals(96_000, h.getInt(40))
        assertEquals(1000, Wav.lengthMs(96_000, 48_000))
        assertEquals(48_000, Wav.offset(500, 48_000))
    }

    @Test fun peaks() {
        assertEquals(0, Pcm.peak(ShortArray(8), 8))
        assertEquals(32767, Pcm.peak(shortArrayOf(1, Short.MIN_VALUE, 3), 3))
        assertEquals(5, Pcm.peak(shortArrayOf(5, -2, 30000), 2)) // only the samples read
    }

    @Test fun marks() {
        assertEquals(listOf(100L, 2500L), Marks.decode(Marks.encode(listOf(2500, 100))))
        assertEquals(emptyList(), Marks.decode(null))
        assertEquals(listOf(0L, 1500L), Marks.trim(listOf(500, 2000, 3500, 9000), 2000, 3500))
    }

    @Test fun levelsAndTrim() {
        val l = mutableListOf<Float>()
        Levels.add(l, 0, 0.2f); Levels.add(l, 60, 0.5f); Levels.add(l, 350, 0.1f)
        assertEquals(listOf(0.5f, 0.5f, 0.5f, 0.1f), l) // the gap copies the step before
        assertEquals(listOf(0.5f, 0.5f), Levels.trim(l, 100, 300))
        assertEquals(500L to 3000L, Trim.clamp(500, 3000, 10_000))
        assertEquals(9_500L to 10_000L, Trim.clamp(9_800, 20_000, 10_000))
        assertEquals(0L to 400L, Trim.clamp(100, 300, 400)) // shorter than the shortest: keep it all
    }

    @Test fun silence() {
        // 1 s of sound, 3 s quiet, 1 s of sound, 0.5 s quiet.
        val l = List(10) { 0.6f } + List(30) { 0.02f } + List(10) { 0.6f } + List(5) { 0.02f }
        val s = Silence.spans(l)
        assertEquals(listOf(1250L..3750L), s)
        assertEquals(3750L, Silence.skip(2000, s))
        assertNull(Silence.skip(500, s))
        assertNull(Silence.skip(3700, s)) // nearly at the end of the gap anyway

        // A noisy room: the hum sits at 0.4, speech above it. The pause between words is still found.
        val noisy = List(20) { 0.7f } + List(30) { 0.41f } + List(20) { 0.68f } + List(10) { 0.4f }
        assertEquals(listOf(2250L..4750L), Silence.spans(noisy))
        assertTrue(Silence.spans(List(50) { 0.5f }).isEmpty()) // steady sound, no silences
    }

    @Test fun speeds() {
        assertEquals(1.25f, Speeds.next(1f))
        assertEquals(1f, Speeds.next(0.75f))
        assertEquals("1×", Speeds.text(1f)); assertEquals("1.5×", Speeds.text(1.5f)); assertEquals("0.75×", Speeds.text(0.75f))
    }
}
