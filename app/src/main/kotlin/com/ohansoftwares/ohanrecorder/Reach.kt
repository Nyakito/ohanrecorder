package com.ohansoftwares.ohanrecorder

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.RemoteViews

/**
 * One tap to record from outside the app: the Quick Settings tile, the widget and the
 * icon shortcut. Android only lets a visible app start the microphone, so starting goes
 * through the app's screen; stopping goes straight to the recording.
 */
object Reach {
    const val RECORD = "com.ohansoftwares.ohanrecorder.RECORD"

    fun recordIntent(c: Context) = Intent(c, HomeActivity::class.java).setAction(RECORD).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    private fun stopIntent(c: Context) = PendingIntent.getService(c, 21, Intent(c, RecorderService::class.java).setAction(RecorderService.STOP), PendingIntent.FLAG_IMMUTABLE)

    /** Tells the tile and the widget that recording started, paused or stopped. */
    fun changed(c: Context) {
        runCatching { TileService.requestListeningState(c, ComponentName(c, RecordTile::class.java)) }
        runCatching { widgets(c) }
    }

    fun widgets(c: Context) {
        val awm = AppWidgetManager.getInstance(c)
        val ids = awm.getAppWidgetIds(ComponentName(c, RecordWidget::class.java))
        if (ids.isNotEmpty()) awm.updateAppWidget(ids, build(c))
    }

    fun build(c: Context): RemoteViews {
        val v = RemoteViews(c.packageName, R.layout.widget)
        val live = Live.status != Status.IDLE
        v.setImageViewResource(R.id.button, if (live) R.drawable.widget_stop else R.drawable.widget_record)
        v.setContentDescription(R.id.button, if (live) "Stop and save" else "Record")
        v.setTextViewText(R.id.label, when (Live.status) { Status.IDLE -> "Record"; Status.RECORDING -> "Recording"; Status.PAUSED -> "Paused" })
        // The clock counts itself on the home screen; nothing has to wake up each second.
        v.setChronometer(R.id.clock, SystemClock.elapsedRealtime() - Live.elapsed, null, Live.status == Status.RECORDING)
        v.setViewVisibility(R.id.clock, if (live) android.view.View.VISIBLE else android.view.View.GONE)
        v.setViewVisibility(R.id.hint, if (live) android.view.View.GONE else android.view.View.VISIBLE)
        val tap = if (live) stopIntent(c) else PendingIntent.getActivity(c, 20, recordIntent(c), PendingIntent.FLAG_IMMUTABLE)
        v.setOnClickPendingIntent(R.id.root, tap)
        return v
    }
}

class RecordWidget : AppWidgetProvider() {
    override fun onUpdate(c: Context, awm: AppWidgetManager, ids: IntArray) { awm.updateAppWidget(ids, Reach.build(c)) }
}

class RecordTile : TileService() {
    override fun onStartListening() {
        val live = Live.status != Status.IDLE
        qsTile?.apply {
            state = if (live) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            label = if (live) "Stop recording" else "Record"
            if (Build.VERSION.SDK_INT >= 29) subtitle = when (Live.status) { Status.RECORDING -> "Recording"; Status.PAUSED -> "Paused"; else -> null }
            updateTile()
        }
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    override fun onClick() {
        if (Live.status != Status.IDLE) { RecorderService.send(this, RecorderService.STOP); return }
        val open = Reach.recordIntent(this)
        if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE))
        else @Suppress("DEPRECATION") startActivityAndCollapse(open)
    }
}
