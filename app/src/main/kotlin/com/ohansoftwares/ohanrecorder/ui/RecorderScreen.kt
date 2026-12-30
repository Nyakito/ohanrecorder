package com.ohansoftwares.ohanrecorder.ui

import kotlin.math.abs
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
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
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
import com.ohansoftwares.ohanrecorder.Live
import com.ohansoftwares.ohanrecorder.Player
import com.ohansoftwares.ohanrecorder.Status
import com.ohansoftwares.ohanrecorder.Take
import com.ohansoftwares.ohanrecorder.core.Meta
import com.ohansoftwares.ohanrecorder.core.Tags
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.runtime.saveable.rememberSaveable
import com.ohansoftwares.ohanrecorder.core.Clock
import com.ohansoftwares.ohanrecorder.core.Quality
import com.ohansoftwares.ohanrecorder.core.Sizes
import com.ohansoftwares.ohanrecorder.core.Speeds
import com.ohansoftwares.ohanrecorder.core.Trim
import com.ohansoftwares.ohanrecorder.core.Wave
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Date

class Actions(
    val record: () -> Unit, val pause: () -> Unit, val resume: () -> Unit, val stop: () -> Unit, val mark: () -> Unit,
    val rename: (Take, String) -> Unit, val delete: (Take) -> Unit, val share: (Take) -> Unit,
    val meta: (Take, Meta) -> Unit, val export: (Take) -> Unit,
    /** Opens a recording in the player, with what's needed to skip its silences. */
    val open: (Take) -> Unit,
    val trim: (Take, Long, Long, Boolean) -> Unit,
    val quality: () -> Quality, val setQuality: (Quality) -> Unit,
    val clean: () -> Boolean, val setClean: (Boolean) -> Unit,
)

@Composable
fun RecorderScreen(takes: List<Take>, player: Player, act: Actions) {
    var open by remember { mutableStateOf<Take?>(null) }
    var renaming by remember { mutableStateOf<Take?>(null) }
    var deleting by remember { mutableStateOf<Take?>(null) }
    var trimming by remember { mutableStateOf<Take?>(null) }
    var setup by remember { mutableStateOf(false) }
    var tagging by remember { mutableStateOf<Take?>(null) }
    val live = Live.status != Status.IDLE
    // Panels show the newest copy, so a star or tag shows at once.
    fun fresh(t: Take?) = t?.let { o -> takes.firstOrNull { it.file == o.file } ?: o }
    LaunchedEffect(Live.note) { if (Live.note != null) { kotlinx.coroutines.delay(2200); Live.note = null } }

    Box(Modifier.fillMaxSize().background(Black)) {
        AnimatedContent(live, label = "mode", transitionSpec = { fadeIn() togetherWith fadeOut() }) { recording ->
            if (recording) Recording(act)
            else Library(takes, onOpen = { open = it; act.open(it); player.play() }, onRecord = act.record, onSetup = { setup = true })
        }
        Panel(open != null && !live && trimming == null && tagging == null, onClose = { player.pause(); open = null }) {
            fresh(open)?.let { t ->
                PlayerPanel(t, player, onRename = { renaming = t }, onDelete = { deleting = t }, onShare = { act.share(t) }, onTrim = { player.pause(); trimming = t },
                    onStar = { act.meta(t, t.meta.copy(starred = !t.starred)) }, onTags = { tagging = t }, onExport = { act.export(t) })
            }
        }
        Panel(tagging != null, onClose = { tagging = null }, title = "Tags") {
            fresh(tagging)?.let { t -> TagsPanel(t, Tags.all(takes.map { it.meta }), onClose = { tagging = null }) { act.meta(t, t.meta.copy(tags = it)) } }
        }
        Panel(trimming != null, onClose = { player.pause(); trimming = null }, title = "Trim") {
            trimming?.let { t ->
                TrimPanel(t, player) { from, to, replace ->
                    player.close(); act.trim(t, from, to, replace); trimming = null; open = null
                }
            }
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
        Panel(setup, onClose = { setup = false }, title = "Recording") { SetupPanel(act) }

        AnimatedVisibility(Live.note != null, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 12.dp), enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.clip(CircleShape).background(Raised).padding(horizontal = 18.dp, vertical = 10.dp)) { Say(Live.note ?: "", size = 14.sp, weight = 500) }
        }
    }
}

/** Tap a tag to take it off; type to add, with the ones you've used before a tap away. */
@Composable
private fun TagsPanel(t: Take, known: List<String>, onClose: () -> Unit, onChange: (List<String>) -> Unit) {
    var typed by remember(t.file) { mutableStateOf("") }
    fun add() { if (typed.isNotBlank()) { onChange(Tags.add(t.tags, typed)); typed = "" } }
    Say(t.title, size = 15.sp, color = Grey, lines = 1)
    Spacer(Modifier.height(14.dp))
    Field(typed, { typed = it }, "Add a tag, like work or lecture", lead = Icons.TAG, onDone = ::add, autoFocus = t.tags.isEmpty())
    if (t.tags.isNotEmpty()) {
        Spacer(Modifier.height(14.dp))
        Caption("On this recording", Modifier.padding(start = 6.dp, bottom = 8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            t.tags.forEach { tag ->
                Row(Modifier.press("Remove $tag", sink = 0.94f) { onChange(Tags.remove(t.tags, tag)) }.background(White, CircleShape).padding(start = 14.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Say(tag, size = 14.sp, weight = 500, color = Black)
                    Spacer(Modifier.width(6.dp))
                    Icon(Icons.CLOSE, size = 14.dp, color = Black)
                }
            }
        }
    }
    val others = known.filter { k -> t.tags.none { Tags.fold(it) == Tags.fold(k) } && Tags.matches(typed, k, emptyList()) }.take(12)
    if (others.isNotEmpty()) {
        Spacer(Modifier.height(14.dp))
        Caption("Used before", Modifier.padding(start = 6.dp, bottom = 8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            others.forEach { tag ->
                Box(Modifier.press("Add $tag", sink = 0.94f) { onChange(Tags.add(t.tags, tag)); typed = "" }.background(Raised, CircleShape).padding(horizontal = 14.dp, vertical = 8.dp)) {
                    Say(tag, size = 14.sp, weight = 500)
                }
            }
        }
    }
    Spacer(Modifier.height(18.dp))
    Pill(if (typed.isNotBlank()) "Add" else "Done", Modifier.fillMaxWidth()) { if (typed.isNotBlank()) add() else onClose() }
}

@Composable
private fun Chip(text: String, on: Boolean, onClick: () -> Unit) {
    Box(Modifier.press(text, sink = 0.94f, onClick = onClick).background(if (on) White else Card, CircleShape).padding(horizontal = 16.dp, vertical = 9.dp)) {
        Say(text, size = 14.sp, weight = 500, color = if (on) Black else Grey)
    }
}

@Composable
private fun SetupPanel(act: Actions) {
    var q by remember { mutableStateOf(act.quality()) }
    var clean by remember { mutableStateOf(act.clean()) }
    Caption("Quality", Modifier.padding(start = 6.dp, bottom = 4.dp))
    Quality.entries.forEach { option ->
        Item(option.label, option.detail, onClick = { q = option; act.setQuality(option) }) {
            if (option == q) Icon(Icons.CHECK, size = 20.dp) else Spacer(Modifier.size(20.dp))
        }
    }
    Spacer(Modifier.height(8.dp))
    Rule()
    Spacer(Modifier.height(8.dp))
    Item("Clean up voice", "Less background noise and steadier loudness, using the phone's voice processing. Best for talks, not music.") {
        Spacer(Modifier.width(12.dp))
        Toggle(clean) { clean = it; act.setClean(it) }
    }
    Spacer(Modifier.height(8.dp))
    Say("Applies to the next recording.", Modifier.padding(horizontal = 6.dp), size = 13.sp, color = Faint)
}

@Composable
private fun Library(takes: List<Take>, onOpen: (Take) -> Unit, onRecord: () -> Unit, onSetup: () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(Modifier.fillMaxWidth().height(72.dp).padding(start = 20.dp, end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                DotText("Recorder", Modifier.weight(1f), size = 30.sp)
                if (takes.isNotEmpty()) { Say("${takes.size}", color = Faint, size = 14.sp); Spacer(Modifier.width(12.dp)) }
                RoundButton(Icons.SETTINGS, "Recording settings", size = 44.dp, onClick = onSetup)
            }
            Live.problem?.let { Say(it, Modifier.padding(horizontal = 20.dp, vertical = 8.dp), color = Red, size = 14.sp) }
            var query by rememberSaveable { mutableStateOf("") }
            var only by rememberSaveable { mutableStateOf<String?>(null) } // null: all; STAR: starred; else a tag
            val tags = remember(takes) { Tags.all(takes.map { it.meta }) }
            if (only != null && only != STAR && tags.none { Tags.fold(it) == Tags.fold(only!!) }) only = null
            if (only == STAR && takes.none { it.starred }) only = null
            val shown = remember(takes, query, only) {
                takes.filter { t ->
                    (only == null || (only == STAR && t.starred) || (only != STAR && t.tags.any { Tags.fold(it) == Tags.fold(only!!) })) &&
                        Tags.matches(query, t.title, t.tags, when_.format(Date(t.at)))
                }
            }
            if (takes.size >= 3) Field(query, { query = it }, "Search names, tags and dates", Modifier.padding(horizontal = 16.dp), lead = Icons.SEARCH)
            if (tags.isNotEmpty() || takes.any { it.starred }) {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 10.dp)) {
                    item { Chip("All", only == null) { only = null } }
                    if (takes.any { it.starred }) item { Chip("Starred", only == STAR) { only = if (only == STAR) null else STAR } }
                    items(tags) { tag -> Chip(tag, only == tag) { only = if (only == tag) null else tag } }
                }
            }
            if (takes.size >= 3 || tags.isNotEmpty()) Spacer(Modifier.height(12.dp))
            if (takes.isEmpty()) Empty("SILENCE", "Tap the red dot to make your first recording.", Modifier.padding(top = 80.dp))
            else if (shown.isEmpty()) Empty("NO MATCH", if (query.isNotBlank()) "Nothing matches “${query.trim()}”." else "Nothing here.", Modifier.padding(top = 60.dp))
            else LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 160.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(shown, key = { it.file.path }) { t -> TakeRow(t) { onOpen(t) } }
            }
        }
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Black).navigationBarsPadding().padding(vertical = 20.dp), contentAlignment = Alignment.Center) {
            RecordButton(onRecord)
        }
    }
}

private const val STAR = "\u0000star"

private val when_ = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)

private fun about(t: Take) = buildList {
    add(when_.format(Date(t.at)))
    add(Sizes.text(t.bytes))
    if (t.lossless) add("WAV")
    if (t.marks.isNotEmpty()) add("${t.marks.size} bookmark${if (t.marks.size == 1) "" else "s"}")
}.joinToString(" · ")

@Composable
private fun TakeRow(t: Take, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().card(22.dp).press(t.title, sink = 0.98f, onClick = onClick).padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (t.starred) { Icon(Icons.STAR, size = 15.dp, color = White); Spacer(Modifier.width(6.dp)) }
                Say(t.title, Modifier.weight(1f, fill = false), size = 16.sp, weight = 500, lines = 1)
            }
            Spacer(Modifier.height(2.dp))
            Say(about(t), size = 13.sp, color = Grey, lines = 1)
            if (t.tags.isNotEmpty()) Say(t.tags.joinToString("  ") { "#$it" }, size = 13.sp, color = Faint, lines = 1)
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
    // A short "Bookmarked" after each mark.
    var flagged by remember { mutableStateOf(false) }
    LaunchedEffect(Live.marks.size) { if (Live.marks.isNotEmpty()) { flagged = true; delay(1200); flagged = false } }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().height(72.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(if (paused) Faint else Red.copy(alpha = blink)))
            Spacer(Modifier.width(10.dp))
            Caption(if (!paused) "Recording" else if (Live.pausedForCall) "Paused for a call" else "Paused", color = if (paused) Grey else White)
            Spacer(Modifier.weight(1f))
            Say(Live.quality.label + if (Live.quality.wav) " · WAV" else "", size = 13.sp, color = Faint)
        }
        Spacer(Modifier.weight(1f))
        DotText(Clock.live(Live.elapsed), size = 64.sp, color = if (paused) Grey else White)
        Spacer(Modifier.height(10.dp))
        Say(
            when {
                flagged -> "Bookmarked at ${Clock.text(Live.marks.lastOrNull() ?: 0)}"
                Live.marks.isNotEmpty() -> "${Live.marks.size} bookmark${if (Live.marks.size == 1) "" else "s"}"
                else -> " "
            },
            size = 14.sp, color = if (flagged) White else Grey,
        )
        Spacer(Modifier.height(26.dp))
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
            RoundButton(Icons.FLAG, "Bookmark this moment", size = 68.dp, on = flagged, onClick = act.mark)
        }
        Spacer(Modifier.height(28.dp))
    }
}

/**
 * Levels as columns of dots, mirrored above and below the middle.
 * [played] lights bars up to that fraction (for playback); [now] marks the right edge red;
 * [keep] dims everything outside it (for trimming). [rowsPerHeight] sets the dot size.
 */
@Composable
fun Bars(
    levels: List<Float>, modifier: Modifier, lit: Color = White, played: Float? = null, now: Boolean = false,
    rowsPerHeight: Float = 24f, keep: ClosedFloatingPointRange<Float>? = null,
) {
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
            val f = (i + 0.5f) / n
            val c = when {
                keep != null -> if (f in keep) (if (played != null && f <= played) White else Grey) else Raised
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

/** Bookmarks as dots above the waveform, where they fall in the recording. */
@Composable
private fun MarkDots(marks: List<Long>, length: Long, modifier: Modifier) {
    Canvas(modifier) {
        marks.forEach { m ->
            val x = (m.toFloat() / length.coerceAtLeast(1)).coerceIn(0f, 1f) * size.width
            drawCircle(White, size.height / 2, Offset(x, size.height / 2))
        }
    }
}

/** A round button with a word in it, for speed and skip silence. */
@Composable
private fun WordButton(text: String, label: String, on: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier.size(52.dp).clip(CircleShape).press(label, enabled = enabled, onClick = onClick).background(if (on) White else Raised, CircleShape),
        contentAlignment = Alignment.Center,
    ) { Say(text, size = 14.sp, weight = 500, color = if (!enabled) Faint else if (on) Black else White, lines = 1) }
}

/** An icon button with its name under it. */
@Composable
private fun Labelled(icon: String, text: String, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        RoundButton(icon, text, size = 52.dp, onClick = onClick)
        Spacer(Modifier.height(6.dp))
        Say(text, size = 12.sp, color = Grey)
    }
}

@Composable
private fun PlayerPanel(t: Take, player: Player, onRename: () -> Unit, onDelete: () -> Unit, onShare: () -> Unit, onTrim: () -> Unit,
    onStar: () -> Unit, onTags: () -> Unit, onExport: () -> Unit) {
    Row(verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f)) {
            Say(t.title, size = 22.sp, weight = 500, lines = 2)
            Say(about(t), size = 13.sp, color = Grey)
            if (t.tags.isNotEmpty()) Say(t.tags.joinToString("  ") { "#$it" }, size = 13.sp, color = Faint, lines = 1)
        }
        Spacer(Modifier.width(12.dp))
        RoundButton(Icons.STAR, if (t.starred) "Unstar" else "Star", size = 44.dp, on = t.starred, onClick = onStar)
    }
    Spacer(Modifier.height(20.dp))
    val len = player.length.coerceAtLeast(1)
    var width by remember { mutableStateOf(1f) }
    if (t.marks.isNotEmpty()) MarkDots(t.marks, len, Modifier.fillMaxWidth().height(6.dp)) else Spacer(Modifier.height(6.dp))
    Spacer(Modifier.height(4.dp))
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
    if (t.marks.isNotEmpty()) {
        Spacer(Modifier.height(12.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(t.marks) { i, m ->
                Row(
                    Modifier.clip(CircleShape).press("Bookmark ${i + 1}", sink = 0.94f) { player.seek(m); if (!player.playing) player.play() }
                        .background(Raised, CircleShape).padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.FLAG, size = 14.dp, color = Grey, stroke = 2f)
                    Spacer(Modifier.width(6.dp))
                    Say(Clock.text(m), size = 14.sp, weight = 500)
                }
            }
        }
    }
    Spacer(Modifier.height(18.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
        WordButton(Speeds.text(player.speed), "Speed", on = player.speed != 1f) { player.nextSpeed() }
        RoundButton(Icons.BACK10, "Back 10 seconds", size = 52.dp) { player.skip(-10_000) }
        RoundButton(if (player.playing) Icons.PAUSE else Icons.PLAY, if (player.playing) "Pause" else "Play", size = 72.dp, on = true) { player.toggle() }
        RoundButton(Icons.AHEAD10, "Ahead 10 seconds", size = 52.dp) { player.skip(10_000) }
        WordButton("Skip", "Skip silence", on = player.skipSilence, enabled = player.canSkip) { player.toggleSkip() }
    }
    val why = when {
        player.skipSilence -> "Skipping silences"
        !player.measured -> "Skip silence works on recordings made from version 0.2"
        !player.canSkip -> "No silences to skip in this one"
        else -> null
    }
    if (why != null) {
        Spacer(Modifier.height(8.dp))
        Say(why, Modifier.fillMaxWidth(), size = 12.sp, color = if (player.skipSilence) Grey else Faint, align = TextAlign.Center)
    }
    Spacer(Modifier.height(22.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        Labelled(Icons.SCISSORS, "Trim", onTrim)
        Labelled(Icons.TAG, "Tags", onTags)
        Labelled(Icons.EDIT, "Rename", onRename)
        Labelled(Icons.SHARE, "Share", onShare)
        Labelled(Icons.DOWNLOAD, "Save", onExport)
        Labelled(Icons.TRASH, "Delete", onDelete)
    }
}

/** Drag the two handles to keep the part between them. */
@Composable
private fun TrimPanel(t: Take, player: Player, onSave: (Long, Long, Boolean) -> Unit) {
    val len = t.length.coerceAtLeast(1)
    var from by remember(t) { mutableLongStateOf(0L) }
    var to by remember(t) { mutableLongStateOf(len) }
    var width by remember { mutableStateOf(1f) }
    Say(t.title, size = 15.sp, color = Grey, lines = 1)
    Spacer(Modifier.height(18.dp))
    Box(
        Modifier.fillMaxWidth().height(110.dp)
            .onSizeChanged { width = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(t) {
                // Each drag moves whichever handle it started nearest to.
                var moving = 0
                detectDragGestures(
                    onDragStart = { o -> val at = o.x / width * len; moving = if (abs(at - from) <= abs(at - to)) 0 else 1 },
                ) { c, _ ->
                    val at = (c.position.x / width * len).toLong()
                    val (a, b) = if (moving == 0) Trim.clamp(at, to, len) else Trim.clamp(from, at, len)
                    from = a; to = b
                }
            },
    ) {
        Bars(
            Wave.fit(t.wave.ifEmpty { List(64) { 0.2f } }, 64), Modifier.fillMaxSize().padding(vertical = 12.dp),
            keep = (from.toFloat() / len)..(to.toFloat() / len),
            played = if (player.playing) player.position.toFloat() / len else null,
        )
        Canvas(Modifier.fillMaxSize()) {
            for (x in listOf(from.toFloat() / len * size.width, to.toFloat() / len * size.width)) {
                drawLine(White, Offset(x, 0f), Offset(x, size.height), strokeWidth = 2.dp.toPx())
                drawCircle(White, 6.dp.toPx(), Offset(x, 6.dp.toPx()))
                drawCircle(White, 6.dp.toPx(), Offset(x, size.height - 6.dp.toPx()))
            }
        }
    }
    Spacer(Modifier.height(10.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        DotText(Clock.text(from), size = 18.sp)
        Say("  to  ", size = 14.sp, color = Faint)
        DotText(Clock.text(to), size = 18.sp)
        Spacer(Modifier.weight(1f))
        Say("Keeps ${Clock.text(to - from)}", size = 14.sp, color = Grey)
    }
    Spacer(Modifier.height(16.dp))
    Pill(if (player.playing) "Stop" else "Hear it", Modifier.fillMaxWidth(), dark = true) { if (player.playing) player.pause() else player.playRange(from, to) }
    Spacer(Modifier.height(10.dp))
    val changed = from > 0 || to < len
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Pill("Save as new", Modifier.weight(1f), enabled = changed) { onSave(from, to, false) }
        Pill("Replace", Modifier.weight(1f), dark = true, enabled = changed) { onSave(from, to, true) }
    }
}
