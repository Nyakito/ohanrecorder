package com.ohansoftwares.ohanrecorder

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.media.MediaRecorder
import android.os.IBinder
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.ohansoftwares.ohanrecorder.core.Calls
import com.ohansoftwares.ohanrecorder.core.Clock
import com.ohansoftwares.ohanrecorder.core.Level
import com.ohansoftwares.ohanrecorder.core.Names
import com.ohansoftwares.ohanrecorder.core.Wave
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDateTime

enum class Status { IDLE, RECORDING, PAUSED }

/** What is being recorded right now; the screen and the notification both read this. */
object Live {
    var status by mutableStateOf(Status.IDLE)
    var elapsed by mutableLongStateOf(0L)
    var pausedForCall by mutableStateOf(false)
    /** The last few seconds of levels, for the moving waveform. */
    val recent = mutableStateListOf<Float>()
    /** The newest saved recording, so the list can show it. */
    var saved by mutableStateOf<File?>(null)
    var problem by mutableStateOf<String?>(null)
    const val RECENT = 96
}

/**
 * Records in a foreground service, so it keeps going with the screen off or the app
 * closed. AAC in an .m4a file, mono, 48 kHz, 128 kbit/s: clear voice at about 1 MB a minute.
 */
class RecorderService : Service() {
    private var recorder: MediaRecorder? = null
    private var pending: File? = null
    private var name: String = ""
    private val levels = ArrayList<Float>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var tick: Job? = null
    private var since = 0L // elapsedRealtime when the current run started
    private var before = 0L // time recorded before the current run

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            START -> start()
            PAUSE -> pause(forCall = false)
            RESUME -> resume()
            STOP -> stop()
        }
        return START_NOT_STICKY
    }

    private fun start() {
        if (recorder != null) return
        val dir = Library.dir(this)
        name = Names.fresh(LocalDateTime.now(), Library.names(this))
        val f = File(dir, ".$name.m4a.part")
        pending = f
        startForeground(ID, note(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        val r = MediaRecorder(this)
        try {
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioSamplingRate(48_000)
            r.setAudioEncodingBitRate(128_000)
            r.setAudioChannels(1)
            r.setOutputFile(f)
            r.prepare()
            r.start()
        } catch (e: Exception) {
            r.release()
            Live.problem = "The microphone is busy. Close other apps using it and try again."
            stopSelf()
            return
        }
        recorder = r
        levels.clear(); Live.recent.clear()
        before = 0; since = SystemClock.elapsedRealtime()
        Live.elapsed = 0; Live.status = Status.RECORDING; Live.pausedForCall = false; Live.problem = null
        tick = scope.launch { loop() }
    }

    private suspend fun loop() {
        val audio = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        var lastNote = 0L
        var lastShown = Live.status to Live.pausedForCall
        while (scope.isActive) {
            val r = recorder ?: return
            // Pause for a phone call and carry on when it ends.
            val busy = Calls.busy(audio.mode)
            if (busy && Live.status == Status.RECORDING) pause(forCall = true)
            else if (!busy && Live.status == Status.PAUSED && Live.pausedForCall) resume()

            if (Live.status == Status.RECORDING) {
                val l = Level.of(runCatching { r.maxAmplitude }.getOrDefault(0))
                levels += l
                Live.recent += l
                if (Live.recent.size > Live.RECENT) Live.recent.removeRange(0, Live.recent.size - Live.RECENT)
                Live.elapsed = before + SystemClock.elapsedRealtime() - since
            }
            // The notification shows whole seconds: update it once a second, or when the state changes.
            val shown = Live.status to Live.pausedForCall
            if (shown != lastShown || (Live.status == Status.RECORDING && Live.elapsed - lastNote >= 1000)) { lastNote = Live.elapsed; lastShown = shown; refreshNote() }
            delay(60)
        }
    }

    private fun pause(forCall: Boolean) {
        val r = recorder ?: return
        if (Live.status != Status.RECORDING) return
        runCatching { r.pause() }
        before += SystemClock.elapsedRealtime() - since
        Live.elapsed = before
        Live.status = Status.PAUSED
        Live.pausedForCall = forCall
        refreshNote()
    }

    private fun resume() {
        val r = recorder ?: return
        if (Live.status != Status.PAUSED) return
        runCatching { r.resume() }
        since = SystemClock.elapsedRealtime()
        Live.status = Status.RECORDING
        Live.pausedForCall = false
        refreshNote()
    }

    private fun stop() {
        tick?.cancel()
        val r = recorder
        recorder = null
        val f = pending
        var ok = false
        if (r != null) {
            ok = runCatching { r.stop(); true }.getOrDefault(false) // fails if nothing was recorded
            r.release()
        }
        if (f != null) {
            if (ok) {
                val done = File(f.parentFile, "$name.m4a")
                if (f.renameTo(done)) {
                    runCatching { Library.waveFile(this, done).writeBytes(Wave.encode(Wave.fit(levels, 400))) }
                    Live.saved = done
                }
            } else f.delete()
        }
        Live.status = Status.IDLE
        Live.elapsed = 0
        Live.pausedForCall = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        if (recorder != null) stop()
        scope.cancel()
        super.onDestroy()
    }

    private fun refreshNote() = (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(ID, note())

    private fun note(): Notification {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        // Default importance (silent) so it shows on the lock screen: a recording can be paused or stopped without unlocking.
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.deleteNotificationChannel("recording")
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "Recording", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Shown while recording, also on the lock screen"
                    setShowBadge(false); setSound(null, null); enableVibration(false)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                },
            )
        }
        fun action(a: String, code: Int) = PendingIntent.getService(this, code, Intent(this, RecorderService::class.java).setAction(a), PendingIntent.FLAG_IMMUTABLE)
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        val recording = Live.status != Status.PAUSED
        val b = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.note_icon)
            .setContentTitle(if (recording) "Recording" else if (Live.pausedForCall) "Paused for a call" else "Paused")
            .setContentText(Clock.text(Live.elapsed))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setCategory(Notification.CATEGORY_SERVICE)
            .setContentIntent(open)
            .setColor(0xFFD71921.toInt())
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        if (recording) b.addAction(Notification.Action.Builder(null, "Pause", action(PAUSE, 1)).build())
        else b.addAction(Notification.Action.Builder(null, "Resume", action(RESUME, 2)).build())
        b.addAction(Notification.Action.Builder(null, "Stop and save", action(STOP, 3)).build())
        return b.build()
    }

    companion object {
        const val START = "start"; const val PAUSE = "pause"; const val RESUME = "resume"; const val STOP = "stop"
        private const val CHANNEL = "recording.v2"
        private const val ID = 7

        fun send(context: Context, action: String) {
            val i = Intent(context, RecorderService::class.java).setAction(action)
            if (action == START) context.startForegroundService(i) else context.startService(i)
        }
    }
}
