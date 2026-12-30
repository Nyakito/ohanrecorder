package com.ohansoftwares.ohanrecorder

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import com.ohansoftwares.ohanrecorder.core.Silence
import com.ohansoftwares.ohanrecorder.ui.Actions
import com.ohansoftwares.ohanrecorder.ui.RecorderScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class HomeActivity : ComponentActivity() {
    private var takes by mutableStateOf<List<Take>>(emptyList())
    private lateinit var player: Player
    private var askedOnce = false

    private val ask = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        if (r[Manifest.permission.RECORD_AUDIO] == true) RecorderService.send(this, RecorderService.START)
        else Live.problem = "Recording needs the microphone. Allow it to record."
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        player = Player(lifecycleScope)
        // Debug builds only: `--ez widget true` shows the widget as the home screen would, for screenshots.
        if (BuildConfig.DEBUG && intent.getBooleanExtra("widget", false)) { widgetPreview(); return }
        val act = Actions(
            record = ::record,
            pause = { RecorderService.send(this, RecorderService.PAUSE) },
            resume = { RecorderService.send(this, RecorderService.RESUME) },
            stop = { RecorderService.send(this, RecorderService.STOP) },
            mark = { RecorderService.send(this, RecorderService.MARK) },
            rename = { t, name -> player.close(); Library.rename(this, t, name); reload() },
            delete = { t -> Library.delete(this, t); reload() },
            share = { t -> Library.share(this, t) },
            meta = { t, m -> Library.setMeta(this, t, m); reload() },
            export = { t ->
                lifecycleScope.launch {
                    val folder = withContext(Dispatchers.IO) { Library.export(this@HomeActivity, t) }
                    Live.note = if (folder != null) "Saved to $folder" else "Couldn't save it. Try again."
                }
            },
            open = { t -> val l = Library.levels(this, t); player.open(t.file, Silence.spans(l), hasLevels = l.isNotEmpty()) },
            trim = { t, from, to, replace ->
                lifecycleScope.launch {
                    val done = withContext(Dispatchers.IO) { Library.trim(this@HomeActivity, t, from, to, replace) }
                    if (done == null) Live.problem = "Couldn't trim that recording." else Live.problem = null
                    reload()
                }
            },
            quality = { Setup.quality(this) }, setQuality = { Setup.setQuality(this, it) },
            clean = { Setup.clean(this) }, setClean = { Setup.setClean(this, it) },
        )
        setContent {
            // A recording just saved: show it in the list.
            LaunchedEffect(Live.saved, Live.status) { reload() }
            RecorderScreen(takes, player, act)
        }
        opened(intent)
    }

    // The tile, the widget and the icon shortcut all land here to start recording.
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); opened(intent) }

    private fun opened(i: Intent?) {
        if (i?.action != Reach.RECORD) return
        i.action = null // not again after turning the phone or coming back
        if (Live.status == Status.IDLE) record()
    }

    private fun record() {
        player.close()
        val mic = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (mic) { RecorderService.send(this, RecorderService.START); return }
        if (askedOnce && !shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
            return
        }
        askedOnce = true
        val want = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }
        ask.launch(want.toTypedArray())
    }

    private fun reload() {
        lifecycleScope.launch { takes = withContext(Dispatchers.IO) { Library.list(this@HomeActivity) } }
    }

    private fun widgetPreview() {
        val d = resources.displayMetrics.density
        val frame = android.widget.FrameLayout(this).apply { setBackgroundColor(0xFF3A3A3D.toInt()) }
        val column = android.widget.LinearLayout(this).apply { orientation = android.widget.LinearLayout.VERTICAL; setPadding((16 * d).toInt(), (220 * d).toInt(), (16 * d).toInt(), 0) }
        column.addView(Reach.build(this).apply(this, column), android.widget.LinearLayout.LayoutParams((200 * d).toInt(), (76 * d).toInt()))
        frame.addView(column)
        setContentView(frame)
    }

    override fun onResume() { super.onResume(); if (::player.isInitialized) reload() }
    override fun onStop() {
        super.onStop()
        player.pause()
        if (!isChangingConfigurations) AppName.apply(this)
    }
    override fun onDestroy() { super.onDestroy(); player.close() }
}
