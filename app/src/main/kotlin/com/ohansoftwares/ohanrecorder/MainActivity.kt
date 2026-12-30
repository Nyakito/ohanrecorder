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

class MainActivity : ComponentActivity() {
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
        val act = Actions(
            record = ::record,
            pause = { RecorderService.send(this, RecorderService.PAUSE) },
            resume = { RecorderService.send(this, RecorderService.RESUME) },
            stop = { RecorderService.send(this, RecorderService.STOP) },
            mark = { RecorderService.send(this, RecorderService.MARK) },
            rename = { t, name -> player.close(); Library.rename(this, t, name); reload() },
            delete = { t -> Library.delete(this, t); reload() },
            share = { t -> Library.share(this, t) },
            open = { t -> val l = Library.levels(this, t); player.open(t.file, Silence.spans(l), hasLevels = l.isNotEmpty()) },
            trim = { t, from, to, replace ->
                lifecycleScope.launch {
                    val done = withContext(Dispatchers.IO) { Library.trim(this@MainActivity, t, from, to, replace) }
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
        lifecycleScope.launch { takes = withContext(Dispatchers.IO) { Library.list(this@MainActivity) } }
    }

    override fun onResume() { super.onResume(); reload() }
    override fun onStop() { super.onStop(); player.pause() }
    override fun onDestroy() { super.onDestroy(); player.close() }
}
