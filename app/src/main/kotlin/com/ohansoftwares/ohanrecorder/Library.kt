package com.ohansoftwares.ohanrecorder

import android.content.Context
import android.content.Intent
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.os.Environment
import androidx.core.content.FileProvider
import com.ohansoftwares.ohanrecorder.core.Levels
import com.ohansoftwares.ohanrecorder.core.Marks
import com.ohansoftwares.ohanrecorder.core.Meta
import com.ohansoftwares.ohanrecorder.core.Names
import com.ohansoftwares.ohanrecorder.core.Quality
import com.ohansoftwares.ohanrecorder.core.Wav
import com.ohansoftwares.ohanrecorder.core.Wave
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** One saved recording. */
data class Take(val file: File, val title: String, val length: Long, val bytes: Long, val at: Long, val wave: List<Float>, val marks: List<Long> = emptyList(), val meta: Meta = Meta()) {
    val starred get() = meta.starred
    val tags get() = meta.tags
    val lossless get() = file.extension == "wav"
}

/** The recording settings, kept between visits. */
object Setup {
    private fun prefs(c: Context) = c.getSharedPreferences("setup", Context.MODE_PRIVATE)
    fun quality(c: Context) = Quality.of(prefs(c).getString("quality", null))
    fun setQuality(c: Context, q: Quality) = prefs(c).edit().putString("quality", q.name).apply()
    /** Noise reduction and level control, for voice. */
    fun clean(c: Context) = prefs(c).getBoolean("clean", false)
    fun setClean(c: Context, on: Boolean) = prefs(c).edit().putBoolean("clean", on).apply()
}

/** The recordings folder: listing, renaming, deleting and sharing. */
object Library {
    private val lengths = HashMap<String, Long>() // path + modified → duration, so the list is fast
    private var lengthsRead = false
    /** Lengths kept between visits too: reading each file's length on every open is slow. */
    private fun lengthsFile(c: Context) = File(c.filesDir, "lengths.tsv")

    fun dir(c: Context): File = File(c.getExternalFilesDir(Environment.DIRECTORY_RECORDINGS) ?: c.filesDir, "").also { it.mkdirs() }
    private fun waves(c: Context) = File(c.filesDir, "waves").also { it.mkdirs() }
    fun waveFile(c: Context, f: File) = File(waves(c), f.name + ".wave")
    /** Loudness every 100 ms, for skipping silence and trimming. */
    fun levelsFile(c: Context, f: File) = File(waves(c), f.name + ".levels")
    fun marksFile(c: Context, f: File) = File(waves(c), f.name + ".marks")
    /** The star and tags. */
    fun metaFile(c: Context, f: File) = File(waves(c), f.name + ".meta")
    private fun sidecars(c: Context, f: File) = listOf(waveFile(c, f), levelsFile(c, f), marksFile(c, f), metaFile(c, f))
    fun levels(c: Context, t: Take): List<Float> = runCatching { Wave.decode(levelsFile(c, t.file).readBytes()) }.getOrDefault(emptyList())

    fun names(c: Context): Set<String> = files(c).map { it.nameWithoutExtension }.toSet()

    private fun files(c: Context) = dir(c).listFiles { f -> f.isFile && (f.name.endsWith(".m4a") || f.name.endsWith(".wav")) && !f.name.startsWith(".") }.orEmpty().toList()

    @Synchronized fun list(c: Context): List<Take> {
        // A half-written file left by a recording the system killed can't be played; clear it once nothing is recording.
        if (Live.status == Status.IDLE) dir(c).listFiles { f -> f.name.endsWith(".part") && System.currentTimeMillis() - f.lastModified() > 60_000 }?.forEach { it.delete() }
        return takes(c)
    }

    private fun takes(c: Context): List<Take> {
        if (!lengthsRead) {
            lengthsRead = true
            runCatching { lengthsFile(c).readLines().forEach { l -> val i = l.lastIndexOf('\t'); if (i > 0) l.substring(i + 1).toLongOrNull()?.let { lengths[l.substring(0, i)] = it } } }
        }
        val keys = ArrayList<String>()
        var learnt = false
        val out = files(c).sortedByDescending { it.lastModified() }.map { f ->
            val key = f.path + f.lastModified() + ":" + f.length() // a trim that replaces keeps the time but not the size
            keys += key
            val len = lengths.getOrPut(key) { learnt = true; duration(f) }
            val wave = runCatching { Wave.decode(waveFile(c, f).readBytes()) }.getOrDefault(emptyList())
            val marks = runCatching { Marks.decode(marksFile(c, f).takeIf { it.exists() }?.readText()) }.getOrDefault(emptyList())
            val meta = runCatching { Meta.decode(metaFile(c, f).takeIf { it.exists() }?.readText()) }.getOrDefault(Meta())
            Take(f, f.nameWithoutExtension, len, f.length(), f.lastModified(), wave, marks, meta)
        }
        // Only the recordings still here are kept, so the file never grows past the list.
        if (learnt || lengths.size != keys.size) {
            lengths.keys.retainAll(keys.toSet())
            runCatching { lengthsFile(c).writeText(keys.joinToString("") { "$it\t${lengths[it]}\n" }) }
        }
        return out
    }

    fun setMeta(c: Context, t: Take, m: Meta) {
        val f = metaFile(c, t.file)
        if (m.empty) f.delete() else f.writeText(m.encode())
    }

    /**
     * Copies a recording into the phone's shared Recordings folder (Music before Android 12),
     * where music players and file apps find it. Returns the folder, or null if it failed.
     */
    fun export(c: Context, t: Take): String? = runCatching {
        val folder = (if (android.os.Build.VERSION.SDK_INT >= 31) Environment.DIRECTORY_RECORDINGS else Environment.DIRECTORY_MUSIC) + "/OhanRecorder"
        val cr = c.contentResolver
        val v = android.content.ContentValues().apply {
            put(android.provider.MediaStore.Audio.Media.DISPLAY_NAME, t.file.name)
            put(android.provider.MediaStore.Audio.Media.MIME_TYPE, if (t.lossless) "audio/wav" else "audio/mp4")
            put(android.provider.MediaStore.Audio.Media.RELATIVE_PATH, folder)
            put(android.provider.MediaStore.Audio.Media.TITLE, t.title)
            put(android.provider.MediaStore.Audio.Media.IS_PENDING, 1)
        }
        val uri = cr.insert(android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, v)!!
        try {
            cr.openOutputStream(uri, "w")!!.use { out -> t.file.inputStream().use { it.copyTo(out) } }
            cr.update(uri, android.content.ContentValues().apply { put(android.provider.MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) { cr.delete(uri, null, null); throw e }
        folder
    }.onFailure { android.util.Log.w("OhanRecorder", "export failed", it) }.getOrNull()

    private fun duration(f: File): Long = runCatching {
        MediaMetadataRetriever().use { it.setDataSource(f.path); it.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLong() ?: 0L }
    }.getOrDefault(0L)

    /** Renames a recording; returns the new file, or null if the name can't be used. */
    fun rename(c: Context, t: Take, typed: String): File? {
        val clean = Names.clean(typed) ?: return null
        if (clean == t.title) return t.file
        val name = Names.unique(clean, names(c) - t.title)
        val to = File(t.file.parentFile, "$name.${t.file.extension}")
        val modified = t.file.lastModified()
        if (!t.file.renameTo(to)) return null
        to.setLastModified(modified) // keep its place in the list
        sidecars(c, t.file).zip(sidecars(c, to)).forEach { (a, b) -> a.renameTo(b) }
        return to
    }

    fun delete(c: Context, t: Take) {
        t.file.delete()
        sidecars(c, t.file).forEach { it.delete() }
    }

    /**
     * Keeps [from]..[to] ms of a recording, without re-encoding. With [replace] the original is
     * swapped for the shorter one; otherwise it's saved next to it as "… (trimmed)". Returns the result.
     */
    fun trim(c: Context, t: Take, from: Long, to: Long, replace: Boolean): File? {
        val tmp = File(t.file.parentFile, ".trim.${t.file.extension}.part")
        val ok = runCatching { if (t.lossless) trimWav(t.file, tmp, from, to) else trimAac(t.file, tmp, from, to) }
            .onFailure { android.util.Log.w("OhanRecorder", "trim failed", it) }.getOrDefault(false)
        if (!ok) { tmp.delete(); return null }
        val levels = levels(c, t)
        val cutLevels = Levels.trim(levels, from, to)
        val cutWave = if (cutLevels.isNotEmpty()) Wave.fit(cutLevels, 400) else {
            val n = t.wave.size; val len = t.length.coerceAtLeast(1)
            t.wave.subList((from * n / len).toInt().coerceIn(0, n), (to * n / len).toInt().coerceIn(0, n))
        }
        val cutMarks = Marks.trim(t.marks, from, to)
        val dest = if (replace) t.file else File(t.file.parentFile, Names.unique("${t.title} (trimmed)", names(c)) + "." + t.file.extension)
        val modified = t.file.lastModified()
        // A rename over the original swaps it in one step, so a failure leaves the original as it was.
        if (!tmp.renameTo(dest)) { tmp.delete(); return null }
        if (replace) dest.setLastModified(modified) // the same recording, so it keeps its place
        sidecars(c, dest).forEach { it.delete() }
        runCatching { waveFile(c, dest).writeBytes(Wave.encode(cutWave)) }
        if (cutLevels.isNotEmpty()) runCatching { levelsFile(c, dest).writeBytes(Wave.encode(cutLevels)) }
        if (cutMarks.isNotEmpty()) runCatching { marksFile(c, dest).writeText(Marks.encode(cutMarks)) }
        return dest
    }

    /** Copies the AAC frames between the two times into a new .m4a. Every AAC frame starts cleanly, so the cut is exact to about 20 ms. */
    private fun trimAac(src: File, out: File, from: Long, to: Long): Boolean {
        val ex = MediaExtractor()
        try {
            ex.setDataSource(src.path)
            val track = (0 until ex.trackCount).firstOrNull { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true } ?: return false
            ex.selectTrack(track)
            val format = ex.getTrackFormat(track)
            val mux = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val outTrack = mux.addTrack(format)
            mux.start()
            val size = if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) else 64 * 1024
            val buf = ByteBuffer.allocate(size)
            val info = MediaCodec.BufferInfo()
            ex.seekTo(from * 1000, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            var first = -1L
            var wrote = 0
            while (true) {
                val n = ex.readSampleData(buf, 0)
                if (n < 0) break
                val at = ex.sampleTime
                if (at > to * 1000) break
                if (at >= from * 1000 - 1000) {
                    if (first < 0) first = at
                    info.set(0, n, at - first, if (ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                    mux.writeSampleData(outTrack, buf, info)
                    wrote++
                }
                ex.advance()
            }
            mux.stop(); mux.release()
            return wrote > 0
        } finally { ex.release() }
    }

    /** Copies whole samples between the two times into a new WAV file. */
    private fun trimWav(src: File, out: File, from: Long, to: Long): Boolean {
        RandomAccessFile(src, "r").use { f ->
            val head = ByteArray(Wav.HEADER).also { f.readFully(it) }
            val b = ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN)
            val rate = b.getInt(24)
            val data = f.length() - Wav.HEADER
            val a = Wav.offset(from, rate).coerceIn(0, data)
            val e = Wav.offset(to, rate).coerceIn(a, data)
            RandomAccessFile(out, "rw").use { o ->
                o.setLength(0)
                o.write(Wav.header(rate, e - a))
                f.seek(Wav.HEADER + a)
                val chunk = ByteArray(64 * 1024)
                var left = e - a
                while (left > 0) {
                    val n = f.read(chunk, 0, minOf(chunk.size.toLong(), left).toInt())
                    if (n <= 0) break
                    o.write(chunk, 0, n); left -= n
                }
            }
            return e > a
        }
    }

    fun share(c: Context, t: Take) {
        val uri = FileProvider.getUriForFile(c, c.packageName + ".files", t.file)
        val send = Intent(Intent.ACTION_SEND).setType(if (t.lossless) "audio/wav" else "audio/mp4").putExtra(Intent.EXTRA_STREAM, uri).putExtra(Intent.EXTRA_TITLE, t.title)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        c.startActivity(Intent.createChooser(send, t.title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
