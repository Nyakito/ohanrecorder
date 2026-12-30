package com.ohansoftwares.ohanrecorder

import android.media.AudioAttributes
import android.media.MediaPlayer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import com.ohansoftwares.ohanrecorder.core.Silence
import com.ohansoftwares.ohanrecorder.core.Speeds
import java.io.File

/** Plays one recording at a time, with its position as state for the screen. */
class Player(private val scope: CoroutineScope) {
    private var mp: MediaPlayer? = null
    private var ticker: Job? = null

    var file by mutableStateOf<File?>(null)
        private set
    var playing by mutableStateOf(false)
        private set
    var position by mutableLongStateOf(0L)
        private set
    var length by mutableLongStateOf(0L)
        private set
    /** 0.5× to 2×; kept for the next recording too. */
    var speed by mutableStateOf(1f)
        private set
    var skipSilence by mutableStateOf(false)
        private set
    /** Quiet stretches in the open recording; empty when it has no fine levels. */
    private var silent: List<LongRange> = emptyList()
    val canSkip get() = silent.isNotEmpty()
    /** Whether the open recording has the loudness needed to look for silences at all. */
    var measured by mutableStateOf(false)
        private set
    /** When set, playback stops here (for hearing a trim before saving it). */
    private var until: Long? = null

    fun open(f: File, quiet: List<LongRange> = emptyList(), hasLevels: Boolean = false) {
        silent = quiet
        measured = hasLevels
        if (quiet.isEmpty()) skipSilence = false
        if (file == f) return
        close()
        val m = MediaPlayer()
        runCatching {
            m.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            m.setDataSource(f.path)
            m.prepare()
        }.onFailure { m.release(); return }
        m.setOnCompletionListener { playing = false; position = length; ticker?.cancel() }
        mp = m
        file = f
        length = m.duration.toLong()
        position = 0
    }

    fun toggle() { if (playing) pause() else play() }

    fun play() {
        val m = mp ?: return
        if (position >= length - 50) m.seekTo(0)
        // Setting the speed also starts playback, so it's set here rather than when chosen.
        runCatching { m.playbackParams = m.playbackParams.setSpeed(speed) }.onFailure { m.start() }
        if (!m.isPlaying) m.start()
        playing = true
        ticker?.cancel()
        ticker = scope.launch {
            while (isActive && playing) {
                position = m.currentPosition.toLong()
                if (skipSilence) Silence.skip(position, silent)?.let { to -> m.seekTo(to, MediaPlayer.SEEK_CLOSEST); position = to }
                until?.let { u -> if (position >= u) { until = null; pause() } }
                delay(50)
            }
        }
    }

    private fun pauseOnly() {
        mp?.pause()
        playing = false
        ticker?.cancel()
        mp?.let { position = it.currentPosition.toLong() }
    }

    fun seek(ms: Long) {
        val m = mp ?: return
        val t = ms.coerceIn(0, length)
        m.seekTo(t, MediaPlayer.SEEK_CLOSEST)
        position = t
    }

    fun skip(by: Long) = seek(position + by)

    fun nextSpeed() {
        speed = Speeds.next(speed)
        val m = mp ?: return
        if (playing) runCatching { m.playbackParams = m.playbackParams.setSpeed(speed) }
    }

    fun toggleSkip() { skipSilence = !skipSilence }

    /** Plays [from]..[to] once. */
    fun playRange(from: Long, to: Long) { seek(from); until = to; play() }

    fun pause() {
        until = null
        pauseOnly()
    }

    fun close() {
        ticker?.cancel()
        mp?.release()
        mp = null
        file = null
        playing = false
        position = 0; length = 0
    }
}
