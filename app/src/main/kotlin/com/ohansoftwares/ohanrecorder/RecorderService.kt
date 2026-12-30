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
import com.ohansoftwares.ohanrecorder.core.Levels
import com.ohansoftwares.ohanrecorder.core.Marks
import com.ohansoftwares.ohanrecorder.core.Names
import com.ohansoftwares.ohanrecorder.core.Quality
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
    /** A short note at the top of the screen, such as where an export went. */
    var note by mutableStateOf<String?>(null)
    /** Bookmarks in the recording under way, in ms. */
    val marks = mutableStateListOf<Long>()
    var quality by mutableStateOf(Quality.STANDARD)
    const val RECENT = 96
}

/**
 * Records in a foreground service, so it keeps going with the screen off or the app
 * closed, in the quality chosen in settings (AAC in .m4a, or lossless WAV).
 */
class RecorderService : Service() {
    private var recorder: Engine? = null
    private var pending: File? = null
    private var name: String = ""
    private var ext: String = "m4a"
    private val levels = ArrayList<Float>()
    private val fine = ArrayList<Float>() // every 100 ms, for skipping silence and trimming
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
            MARK -> mark()
            STOP -> stop()
        }
        return START_NOT_STICKY
    }

    private fun start() {
        if (recorder != null) return
        val dir = Library.dir(this)
        val q = Setup.quality(this)
        name = Names.fresh(LocalDateTime.now(), Library.names(this))
        ext = q.ext
        val f = File(dir, ".$name.$ext.part")
        pending = f
        Live.quality = q
        Live.marks.clear()
        startForeground(ID, note(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        val r = Engine.of(this, q, Setup.clean(this), f)
        try {
            r.start()
        } catch (e: Exception) {
            f.delete()
            Live.problem = "Couldn't start recording. Another app may be using the microphone; if not, try another quality."
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }
        recorder = r
        levels.clear(); fine.clear(); Live.recent.clear()
        before = 0; since = SystemClock.elapsedRealtime()
        Live.elapsed = 0; Live.status = Status.RECORDING; Live.pausedForCall = false; Live.problem = null
        tick = scope.launch { loop() }
        Reach.changed(this)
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
                val l = Level.of(r.peak())
                levels += l
                Live.recent += l
                if (Live.recent.size > Live.RECENT) Live.recent.removeRange(0, Live.recent.size - Live.RECENT)
                Live.elapsed = before + SystemClock.elapsedRealtime() - since
                Levels.add(fine, Live.elapsed, l)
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
        r.pause()
        before += SystemClock.elapsedRealtime() - since
        Live.elapsed = before
        Live.status = Status.PAUSED
        Live.pausedForCall = forCall
        refreshNote()
        Reach.changed(this)
    }

    private fun resume() {
        val r = recorder ?: return
        if (Live.status != Status.PAUSED) return
        r.resume()
        since = SystemClock.elapsedRealtime()
        Live.status = Status.RECORDING
        Live.pausedForCall = false
        refreshNote()
        Reach.changed(this)
    }

    /** Flags this moment; shown in the player as a place to jump to. */
    private fun mark() {
        if (recorder == null) return
        val at = Live.elapsed
        if (Live.marks.lastOrNull()?.let { at - it < 1000 } == true) return // a double tap is one mark
        Live.marks += at
        refreshNote()
    }

    private fun stop() {
        tick?.cancel()
        val r = recorder
        recorder = null
        val f = pending
        val ok = r?.stop() ?: false
        if (f != null) {
            if (ok) {
                val done = File(f.parentFile, "$name.$ext")
                if (f.renameTo(done)) {
                    runCatching { Library.waveFile(this, done).writeBytes(Wave.encode(Wave.fit(levels, 400))) }
                    runCatching { Library.levelsFile(this, done).writeBytes(Wave.encode(fine)) }
                    if (Live.marks.isNotEmpty()) runCatching { Library.marksFile(this, done).writeText(Marks.encode(Live.marks.toList())) }
                    Live.saved = done
                }
            } else f.delete()
        }
        Live.marks.clear()
        Live.status = Status.IDLE
        Live.elapsed = 0
        Live.pausedForCall = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
        Reach.changed(this)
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
            .setContentText(Clock.text(Live.elapsed) + (if (Live.marks.isEmpty()) "" else " · ${Live.marks.size} bookmark${if (Live.marks.size == 1) "" else "s"}"))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setCategory(Notification.CATEGORY_SERVICE)
            .setContentIntent(open)
            .setColor(0xFFD71921.toInt())
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        if (recording) b.addAction(Notification.Action.Builder(null, "Pause", action(PAUSE, 1)).build())
        else b.addAction(Notification.Action.Builder(null, "Resume", action(RESUME, 2)).build())
        b.addAction(Notification.Action.Builder(null, "Bookmark", action(MARK, 4)).build())
        b.addAction(Notification.Action.Builder(null, "Stop and save", action(STOP, 3)).build())
        return b.build()
    }

    companion object {
        const val START = "start"; const val PAUSE = "pause"; const val RESUME = "resume"; const val STOP = "stop"; const val MARK = "mark"
        private const val CHANNEL = "recording.v2"
        private const val ID = 7

        fun send(context: Context, action: String) {
            val i = Intent(context, RecorderService::class.java).setAction(action)
            if (action == START) context.startForegroundService(i) else context.startService(i)
        }
    }
}
