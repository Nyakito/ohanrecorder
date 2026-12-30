package com.ohansoftwares.ohanrecorder.core

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.roundToInt

object Clock {
    /** "00:07", "12:03", "1:02:03". */
    fun text(ms: Long): String {
        val s = (ms.coerceAtLeast(0) / 1000)
        val h = s / 3600; val m = (s / 60) % 60; val sec = s % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%02d:%02d".format(m, sec)
    }

    /** With tenths, for the live timer: "00:07.4". */
    fun live(ms: Long): String = text(ms) + "." + ((ms.coerceAtLeast(0) / 100) % 10)
}

object Level {
    /**
     * A microphone amplitude (0 to 32767, as MediaRecorder gives it) as 0 to 1 on a
     * decibel scale, so quiet speech still shows and shouting doesn't flatten everything.
     */
    fun of(amplitude: Int, floorDb: Double = -50.0): Float {
        if (amplitude <= 0) return 0f
        val db = 20 * log10(amplitude / 32767.0)
        return ((db - floorDb) / -floorDb).coerceIn(0.0, 1.0).toFloat()
    }
}

object Wave {
    /** Shrinks or stretches levels to [n] bars, keeping the loudest in each bucket. */
    fun fit(levels: List<Float>, n: Int): List<Float> {
        if (n <= 0) return emptyList()
        if (levels.isEmpty()) return List(n) { 0f }
        return List(n) { i ->
            val from = i * levels.size / n
            val to = max(from + 1, (i + 1) * levels.size / n)
            levels.subList(from, to.coerceAtMost(levels.size)).max()
        }
    }

    /** Levels as bytes, for the small file kept next to each recording. */
    fun encode(levels: List<Float>): ByteArray = ByteArray(levels.size) { (levels[it].coerceIn(0f, 1f) * 255).roundToInt().toByte() }
    fun decode(b: ByteArray): List<Float> = b.map { (it.toInt() and 0xFF) / 255f }
}

object Names {
    private val stamp = DateTimeFormatter.ofPattern("yyyy-MM-dd HH.mm")

    /** A new recording's name: "Recording 2026-12-30 10.42", made unique against [taken]. */
    fun fresh(at: LocalDateTime, taken: Set<String>): String = unique("Recording ${at.format(stamp)}", taken)

    /** What someone typed, made safe as a file name, or null when nothing usable is left. */
    fun clean(typed: String): String? {
        val s = typed.replace(Regex("[\\\\/:*?\"<>|\\x00-\\x1F]"), " ").replace(Regex("\\s+"), " ").trim().trimStart('.')
        return s.take(80).trim().ifEmpty { null }
    }

    fun unique(name: String, taken: Set<String>): String {
        if (name !in taken) return name
        var k = 2
        while ("$name ($k)" in taken) k++
        return "$name ($k)"
    }
}

object Sizes {
    /** "820 KB", "4.2 MB", "1.1 GB". */
    fun text(bytes: Long): String = when {
        bytes < 1000 -> "$bytes B"
        bytes < 1_000_000 -> "${(bytes / 1000.0).roundToInt()} KB"
        bytes < 1_000_000_000 -> "%.1f MB".format(java.util.Locale.ROOT, bytes / 1_000_000.0)
        else -> "%.1f GB".format(java.util.Locale.ROOT, bytes / 1_000_000_000.0)
    }
}

/** Phone call state as AudioManager reports it, for pausing during calls. */
object Calls {
    // AudioManager.MODE_RINGTONE = 1, MODE_IN_CALL = 2, MODE_IN_COMMUNICATION = 3, MODE_CALL_SCREENING = 4.
    fun busy(mode: Int) = mode in 1..4
}
