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

    fun open(f: File) {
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
        m.start()
        playing = true
        ticker?.cancel()
        ticker = scope.launch { while (isActive && playing) { position = m.currentPosition.toLong(); delay(50) } }
    }

    fun pause() {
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

    fun close() {
        ticker?.cancel()
        mp?.release()
        mp = null
        file = null
        playing = false
        position = 0; length = 0
    }
}
