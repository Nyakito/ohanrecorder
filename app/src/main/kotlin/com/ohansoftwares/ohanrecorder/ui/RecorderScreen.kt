package com.ohansoftwares.ohanrecorder.ui

import kotlin.math.roundToInt
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ohansoftwares.ohanrecorder.Library
import com.ohansoftwares.ohanrecorder.Live
import com.ohansoftwares.ohanrecorder.Player
import com.ohansoftwares.ohanrecorder.Status
import com.ohansoftwares.ohanrecorder.Take
import com.ohansoftwares.ohanrecorder.core.Clock
import com.ohansoftwares.ohanrecorder.core.Sizes
import com.ohansoftwares.ohanrecorder.core.Wave
import java.text.DateFormat
import java.util.Date

class Actions(
    val record: () -> Unit, val pause: () -> Unit, val resume: () -> Unit, val stop: () -> Unit,
    val rename: (Take, String) -> Unit, val delete: (Take) -> Unit, val share: (Take) -> Unit,
)

@Composable
fun RecorderScreen(takes: List<Take>, player: Player, act: Actions) {
    var open by remember { mutableStateOf<Take?>(null) }
    var renaming by remember { mutableStateOf<Take?>(null) }
    var deleting by remember { mutableStateOf<Take?>(null) }
    val live = Live.status != Status.IDLE

    Box(Modifier.fillMaxSize().background(Black)) {
        AnimatedContent(live, label = "mode", transitionSpec = { fadeIn() togetherWith fadeOut() }) { recording ->
            if (recording) Recording(act) else Library(takes, onOpen = { open = it; player.open(it.file); player.play() }, onRecord = act.record)
        }
        Panel(open != null && !live, onClose = { player.pause(); open = null }) {
            open?.let { t -> PlayerPanel(t, player, onRename = { renaming = t }, onDelete = { deleting = t }, onShare = { act.share(t) }) }
        }
        Panel(renaming != null, onClose = { renaming = null }, title = "Rename") {
            var name by remember(renaming) { mutableStateOf(renaming?.title ?: "") }
            Field(name, { name = it }, "Name", autoFocus = true, onDone = { renaming?.let { act.rename(it, name) }; renaming = null; open = null })
            Spacer(Modifier.height(16.dp))
            Pill("Save", Modifier.fillMaxWidth()) { renaming?.let { act.rename(it, name) }; renaming = null; open = null }
        }
        Panel(deleting != null, onClose = { deleting = null }, title = "Delete?") {
            Say("${deleting?.title ?: ""} will be deleted from this phone.", color = Grey)
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Pill("Keep", Modifier.weight(1f), dark = true) { deleting = null }
                Pill("Delete", Modifier.weight(1f), danger = true) { deleting?.let(act.delete); player.close(); deleting = null; open = null }
            }
        }
    }
}

@Composable
private fun Library(takes: List<Take>, onOpen: (Take) -> Unit, onRecord: () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(Modifier.fillMaxWidth().height(72.dp).padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                DotText("Recorder", Modifier.weight(1f), size = 30.sp)
                if (takes.isNotEmpty()) Say("${takes.size}", color = Faint, size = 14.sp)
            }
            Live.problem?.let { Say(it, Modifier.padding(horizontal = 20.dp, vertical = 8.dp), color = Red, size = 14.sp) }
            if (takes.isEmpty()) Empty("SILENCE", "Tap the red dot to make your first recording.", Modifier.padding(top = 80.dp))
            else LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 160.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(takes, key = { it.file.path }) { t -> TakeRow(t) { onOpen(t) } }
            }
        }
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Black).navigationBarsPadding().padding(vertical = 20.dp), contentAlignment = Alignment.Center) {
            RecordButton(onRecord)
        }
    }
}

private val when_ = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)

@Composable
private fun TakeRow(t: Take, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().card(22.dp).press(t.title, sink = 0.98f, onClick = onClick).padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Say(t.title, size = 16.sp, weight = 500, lines = 1)
            Spacer(Modifier.height(2.dp))
            Say("${when_.format(Date(t.at))} · ${Sizes.text(t.bytes)}", size = 13.sp, color = Grey, lines = 1)
            Spacer(Modifier.height(10.dp))
            Bars(Wave.fit(t.wave, 44).let { w -> val top = w.maxOrNull() ?: 0f; if (top > 0.05f) w.map { it / top } else w }, Modifier.fillMaxWidth().height(30.dp), lit = Grey, rowsPerHeight = 10f)
        }
        Spacer(Modifier.width(16.dp))
        DotText(Clock.text(t.length), size = 18.sp)
    }
}

/** The record button: a white ring around a red dot. */
@Composable
private fun RecordButton(onClick: () -> Unit) {
    Box(Modifier.size(84.dp).clip(CircleShape).border(3.dp, White, CircleShape).press("Record", sink = 0.9f, onClick = onClick), contentAlignment = Alignment.Center) {
        Box(Modifier.size(60.dp).clip(CircleShape).background(Red))
    }
}

@Composable
private fun Recording(act: Actions) {
    val paused = Live.status == Status.PAUSED
    val blink by rememberInfiniteTransition(label = "blink").animateFloat(1f, 0.25f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "b")
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().height(72.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(if (paused) Faint else Red.copy(alpha = blink)))
            Spacer(Modifier.width(10.dp))
            Caption(if (!paused) "Recording" else if (Live.pausedForCall) "Paused for a call" else "Paused", color = if (paused) Grey else White)
        }
        Spacer(Modifier.weight(1f))
        DotText(Clock.live(Live.elapsed), size = 64.sp, color = if (paused) Grey else White)
        Spacer(Modifier.height(40.dp))
        // The newest sound enters on the right.
        val recent = Live.recent.toList()
        Bars(List(Live.RECENT - recent.size) { 0f } + recent, Modifier.fillMaxWidth().height(160.dp), lit = if (paused) Grey else White, now = !paused)
        Spacer(Modifier.weight(1f))
        Say("Keeps recording with the screen off.", size = 13.sp, color = Faint, align = TextAlign.Center)
        Spacer(Modifier.height(24.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            RoundButton(if (paused) Icons.PLAY else Icons.PAUSE, if (paused) "Resume" else "Pause", size = 68.dp) { if (paused) act.resume() else act.pause() }
            Box(Modifier.size(84.dp).clip(CircleShape).background(White).press("Stop and save", sink = 0.9f, onClick = act.stop), contentAlignment = Alignment.Center) {
                Box(Modifier.size(26.dp).clip(RoundedCornerShape(5.dp)).background(Red))
            }
            Spacer(Modifier.size(68.dp))
        }
        Spacer(Modifier.height(28.dp))
    }
}

/**
 * Levels as columns of dots, mirrored above and below the middle.
 * [played] lights bars up to that fraction (for playback); [now] marks the right edge red.
 */
@Composable
/** [rowsPerHeight] sets the dot size: fewer, bigger dots for small waves. */
fun Bars(levels: List<Float>, modifier: Modifier, lit: Color = White, played: Float? = null, now: Boolean = false, rowsPerHeight: Float = 24f) {
    Canvas(modifier) {
        val n = levels.size.coerceAtLeast(1)
        val pitch = size.width / n
        val r = (pitch * 0.32f).coerceAtMost(size.height / rowsPerHeight)
        val rows = ((size.height / (r * 2.6f)).toInt() / 2).coerceAtLeast(1)
        val step = size.height / 2 / rows
        val mid = size.height / 2
        levels.forEachIndexed { i, l ->
            val x = (i + 0.5f) * pitch
            val k = (l * rows).roundToInt().coerceIn(0, rows)
            val c = when {
                played != null -> if (i.toFloat() / n <= played) White else Faint
                now && i == n - 1 && l > 0 -> Red
                else -> lit
            }
            drawCircle(if (k == 0) Raised else c, r, Offset(x, mid))
            for (j in 1..k) {
                drawCircle(c, r, Offset(x, mid - j * step))
                drawCircle(c, r, Offset(x, mid + j * step))
            }
        }
    }
}

@Composable
private fun PlayerPanel(t: Take, player: Player, onRename: () -> Unit, onDelete: () -> Unit, onShare: () -> Unit) {
    Say(t.title, size = 22.sp, weight = 500, lines = 2)
    Say(when_.format(Date(t.at)) + " · " + Sizes.text(t.bytes), size = 13.sp, color = Grey)
    Spacer(Modifier.height(24.dp))
    val len = player.length.coerceAtLeast(1)
    var width by remember { mutableStateOf(1f) }
    Bars(
        Wave.fit(t.wave.ifEmpty { List(64) { 0.2f } }, 64), played = player.position.toFloat() / len,
        modifier = Modifier.fillMaxWidth().height(96.dp)
            .onSizeChanged { width = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(t) { detectTapGestures { player.seek((it.x / width * len).toLong()) } }
            .pointerInput(t) { detectHorizontalDragGestures { c, _ -> player.seek((c.position.x / width * len).toLong()) } },
    )
    Spacer(Modifier.height(10.dp))
    Row {
        DotText(Clock.text(player.position), size = 18.sp)
        Spacer(Modifier.weight(1f))
        DotText(Clock.text(player.length), size = 18.sp, color = Grey)
    }
    Spacer(Modifier.height(18.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
        RoundButton(Icons.BACK10, "Back 10 seconds", size = 56.dp) { player.skip(-10_000) }
        RoundButton(if (player.playing) Icons.PAUSE else Icons.PLAY, if (player.playing) "Pause" else "Play", size = 76.dp, on = true) { player.toggle() }
        RoundButton(Icons.AHEAD10, "Ahead 10 seconds", size = 56.dp) { player.skip(10_000) }
    }
    Spacer(Modifier.height(22.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Pill("Rename", Modifier.weight(1f), dark = true, onClick = onRename)
        Pill("Share", Modifier.weight(1f), dark = true, onClick = onShare)
        Pill("Delete", Modifier.weight(1f), dark = true, onClick = onDelete)
    }
}
