package com.ohansoftwares.ohanrecorder.core

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max

/** How a recording is made. AAC for everyday use; lossless keeps every sample, in a WAV file. */
enum class Quality(val label: String, val wav: Boolean, val rate: Int, val bits: Int) {
    VOICE("Voice", false, 16_000, 32_000),
    STANDARD("Standard", false, 48_000, 128_000),
    HIGH("High", false, 48_000, 256_000),
    LOSSLESS("Lossless", true, 48_000, 16);

    val ext get() = if (wav) "wav" else "m4a"

    /** Roughly how much a minute takes, in bytes. */
    val perMinute: Long get() = if (wav) rate * 2L * 60 else bits / 8L * 60

    val detail: String get() = when (this) {
        VOICE -> "Talks and notes · about ${Sizes.text(perMinute)} a minute"
        STANDARD -> "Clear and compact · about ${Sizes.text(perMinute)} a minute"
        HIGH -> "Music and detail · about ${Sizes.text(perMinute)} a minute"
        LOSSLESS -> "WAV, every sample kept · about ${Sizes.text(perMinute)} a minute"
    }

    companion object {
        fun of(name: String?) = entries.firstOrNull { it.name == name } ?: STANDARD
    }
}

/** 16-bit mono PCM in a WAV file. */
object Wav {
    const val HEADER = 44

    fun header(rate: Int, dataBytes: Long, channels: Int = 1, bits: Int = 16): ByteArray {
        val block = channels * bits / 8
        return ByteBuffer.allocate(HEADER).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt((36 + dataBytes).coerceAtMost(UInt.MAX_VALUE.toLong()).toInt())
            put("WAVE".toByteArray())
            put("fmt ".toByteArray()); putInt(16); putShort(1); putShort(channels.toShort())
            putInt(rate); putInt(rate * block); putShort(block.toShort()); putShort(bits.toShort())
            put("data".toByteArray()); putInt(dataBytes.coerceAtMost(UInt.MAX_VALUE.toLong()).toInt())
        }.array()
    }

    /** The byte offset of [ms] into the samples, on a whole sample. */
    fun offset(ms: Long, rate: Int, block: Int = 2): Long = ms * rate / 1000 * block

    fun lengthMs(dataBytes: Long, rate: Int, block: Int = 2): Long = dataBytes / block * 1000 / rate
}

object Pcm {
    /** The loudest sample in the first [n] of [buf], as MediaRecorder's maxAmplitude would give it. */
    fun peak(buf: ShortArray, n: Int): Int {
        var m = 0
        for (i in 0 until n.coerceAtMost(buf.size)) m = max(m, abs(buf[i].toInt()))
        return m.coerceAtMost(32767)
    }
}

/** Moments flagged while recording, in milliseconds from the start. */
object Marks {
    fun encode(marks: List<Long>) = marks.joinToString("\n")
    fun decode(s: String?): List<Long> = s.orEmpty().lines().mapNotNull { it.trim().toLongOrNull() }.filter { it >= 0 }.sorted()

    /** After trimming to [from]..[to], the marks that are left, counted from the new start. */
    fun trim(marks: List<Long>, from: Long, to: Long) = marks.filter { it in from..to }.map { it - from }
}

/**
 * Loudness every [STEP] ms through a recording, finer than the waveform, for skipping silence
 * and for redrawing the waveform after a trim.
 */
object Levels {
    const val STEP = 100L

    /** Keeps the loudest level in each step; steps with no sample copy the one before. */
    fun add(into: MutableList<Float>, atMs: Long, level: Float) {
        val i = (atMs / STEP).toInt()
        val last = into.lastOrNull() ?: 0f
        while (into.size <= i) into += if (into.size == i) 0f else last
        into[i] = max(into[i], level)
    }

    fun trim(levels: List<Float>, from: Long, to: Long): List<Float> {
        val a = (from / STEP).toInt().coerceIn(0, levels.size)
        val b = ((to + STEP - 1) / STEP).toInt().coerceIn(a, levels.size)
        return levels.subList(a, b)
    }
}

object Silence {
    /** A little above the room's own hum: the level that 10% of the recording is quieter than. */
    fun threshold(levels: List<Float>): Float {
        if (levels.isEmpty()) return 0.12f
        val floor = levels.sorted()[levels.size / 10]
        return (floor + 0.06f).coerceIn(0.12f, 0.7f)
    }

    /**
     * Stretches quieter than [quiet] (by default, just above the recording's own noise floor)
     * lasting at least [minMs], as start..end in ms. A little sound is kept on each side, so words aren't clipped.
     */
    fun spans(levels: List<Float>, quiet: Float? = null, minMs: Long = 1200, keepMs: Long = 250): List<LongRange> {
        if (quiet == null) {
            // Steady sound all through (music, a fan) has nothing quieter to skip to.
            val sorted = levels.sorted()
            if (sorted.isEmpty() || sorted[sorted.size * 9 / 10] - sorted[sorted.size / 10] < 0.12f) return emptyList()
            return spans(levels, threshold(levels), minMs, keepMs)
        }
        val out = ArrayList<LongRange>()
        var start = -1
        for (i in 0..levels.size) {
            val silent = i < levels.size && levels[i] < quiet
            if (silent && start < 0) start = i
            if (!silent && start >= 0) {
                val a = start * Levels.STEP + keepMs; val b = i * Levels.STEP - keepMs
                if (i * Levels.STEP - start * Levels.STEP >= minMs && b > a) out += a..b
                start = -1
            }
        }
        return out
    }

    /** Where to jump to from [ms], or null to keep playing. */
    fun skip(ms: Long, spans: List<LongRange>): Long? = spans.firstOrNull { ms in it && it.last - ms > 150 }?.last
}

object Trim {
    const val SHORTEST = 500L

    /** A start and end that make sense for a recording [length] ms long. */
    fun clamp(start: Long, end: Long, length: Long): Pair<Long, Long> {
        val e = end.coerceIn(SHORTEST.coerceAtMost(length), length)
        val s = start.coerceIn(0, (e - SHORTEST).coerceAtLeast(0))
        return s to e
    }
}

/** Playback speeds, in the order the button steps through them. */
object Speeds {
    val ALL = listOf(1f, 1.25f, 1.5f, 2f, 0.5f, 0.75f)
    fun next(s: Float) = ALL[(ALL.indexOf(s).coerceAtLeast(0) + 1) % ALL.size]
    fun text(s: Float) = (if (s % 1f == 0f) "${s.toInt()}" else "$s".trimEnd('0')) + "×"
}
