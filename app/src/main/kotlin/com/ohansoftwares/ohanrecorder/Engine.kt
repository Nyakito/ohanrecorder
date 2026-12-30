package com.ohansoftwares.ohanrecorder

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import com.ohansoftwares.ohanrecorder.core.Pcm
import com.ohansoftwares.ohanrecorder.core.Quality
import com.ohansoftwares.ohanrecorder.core.Wav
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/** Something that turns the microphone into a file. */
interface Engine {
    /** Throws if the microphone can't be opened. */
    fun start()
    fun pause()
    fun resume()
    /** Finishes the file; false if nothing usable was recorded. */
    fun stop(): Boolean
    /** The loudest sample since the last call, 0 to 32767. */
    fun peak(): Int

    companion object {
        /** [clean] asks the phone for its voice processing: less background noise, steadier loudness. */
        fun of(context: Context, q: Quality, clean: Boolean, out: File): Engine =
            if (q.wav) WavEngine(q.rate, clean, out) else AacEngine(context, q, clean, out)

        fun source(clean: Boolean) = if (clean) MediaRecorder.AudioSource.VOICE_COMMUNICATION else MediaRecorder.AudioSource.MIC
    }
}

/** AAC in an .m4a file, through MediaRecorder. */
class AacEngine(private val context: Context, private val q: Quality, private val clean: Boolean, private val out: File) : Engine {
    private var r: MediaRecorder? = null

    override fun start() {
        val m = MediaRecorder(context)
        try {
            m.setAudioSource(Engine.source(clean))
            m.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            m.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            m.setAudioSamplingRate(q.rate)
            m.setAudioEncodingBitRate(q.bits)
            m.setAudioChannels(1)
            m.setOutputFile(out)
            m.prepare()
            m.start()
        } catch (e: Exception) {
            m.release(); throw e
        }
        r = m
    }

    override fun pause() { runCatching { r?.pause() } }
    override fun resume() { runCatching { r?.resume() } }

    override fun stop(): Boolean {
        val m = r ?: return false
        r = null
        val ok = runCatching { m.stop(); true }.getOrDefault(false) // fails if nothing was recorded
        m.release()
        return ok
    }

    override fun peak(): Int = runCatching { r?.maxAmplitude ?: 0 }.getOrDefault(0)
}

/** 16-bit mono PCM straight from AudioRecord into a WAV file: nothing is thrown away. */
class WavEngine(private val rate: Int, private val clean: Boolean, private val out: File) : Engine {
    private var rec: AudioRecord? = null
    private var worker: Thread? = null
    private var effects = listOf<android.media.audiofx.AudioEffect>()
    @Volatile private var running = false
    @Volatile private var writing = false
    private val loudest = AtomicInteger(0)
    private var bytes = 0L

    @SuppressLint("MissingPermission") // the service only starts after the microphone is allowed
    override fun start() {
        val min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val size = maxOf(min * 4, rate / 5 * 2)
        val a = AudioRecord(Engine.source(clean), rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, size)
        if (a.state != AudioRecord.STATE_INITIALIZED) { a.release(); error("microphone busy") }
        if (clean) effects = listOfNotNull(
            if (NoiseSuppressor.isAvailable()) NoiseSuppressor.create(a.audioSessionId)?.apply { enabled = true } else null,
            if (AutomaticGainControl.isAvailable()) AutomaticGainControl.create(a.audioSessionId)?.apply { enabled = true } else null,
        )
        val file = RandomAccessFile(out, "rw").apply { setLength(0); write(Wav.header(rate, 0)) }
        try { a.startRecording() } catch (e: Exception) { a.release(); file.close(); throw e }
        if (a.recordingState != AudioRecord.RECORDSTATE_RECORDING) { a.release(); file.close(); error("microphone busy") }
        rec = a
        running = true; writing = true
        worker = thread(name = "wav") {
            val buf = ShortArray(rate / 20) // 50 ms
            val raw = ByteArray(buf.size * 2)
            file.use { f ->
                while (running) {
                    val n = a.read(buf, 0, buf.size)
                    if (n <= 0) { Thread.sleep(10); continue }
                    if (!writing) continue
                    loudest.accumulateAndGet(Pcm.peak(buf, n)) { x, y -> maxOf(x, y) }
                    for (i in 0 until n) { raw[2 * i] = (buf[i].toInt() and 0xFF).toByte(); raw[2 * i + 1] = (buf[i].toInt() shr 8).toByte() }
                    f.write(raw, 0, n * 2)
                    bytes += n * 2
                }
                // The sizes in the header are only known now.
                f.seek(0); f.write(Wav.header(rate, bytes))
            }
        }
    }

    // Pausing lets go of the microphone (the privacy dot goes out); the read loop idles meanwhile.
    override fun pause() { writing = false; runCatching { rec?.stop() } }
    override fun resume() { runCatching { rec?.startRecording() }; writing = true }

    override fun stop(): Boolean {
        val a = rec ?: return false
        rec = null
        running = false
        worker?.join(2000)
        runCatching { a.stop() }
        effects.forEach { runCatching { it.release() } }
        a.release()
        return bytes > 0
    }

    override fun peak(): Int = loudest.getAndSet(0)
}
