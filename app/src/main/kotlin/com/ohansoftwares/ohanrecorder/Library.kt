package com.ohansoftwares.ohanrecorder

import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.os.Environment
import androidx.core.content.FileProvider
import com.ohansoftwares.ohanrecorder.core.Names
import com.ohansoftwares.ohanrecorder.core.Wave
import java.io.File

/** One saved recording. */
data class Take(val file: File, val title: String, val length: Long, val bytes: Long, val at: Long, val wave: List<Float>)

/** The recordings folder: listing, renaming, deleting and sharing. */
object Library {
    private val lengths = HashMap<String, Long>() // path + modified → duration, so the list is fast

    fun dir(c: Context): File = File(c.getExternalFilesDir(Environment.DIRECTORY_RECORDINGS) ?: c.filesDir, "").also { it.mkdirs() }
    private fun waves(c: Context) = File(c.filesDir, "waves").also { it.mkdirs() }
    fun waveFile(c: Context, f: File) = File(waves(c), f.name + ".wave")

    fun names(c: Context): Set<String> = files(c).map { it.nameWithoutExtension }.toSet()

    private fun files(c: Context) = dir(c).listFiles { f -> f.isFile && f.name.endsWith(".m4a") && !f.name.startsWith(".") }.orEmpty().toList()

    fun list(c: Context): List<Take> {
        // A half-written file left by a recording the system killed can't be played; clear it once nothing is recording.
        if (Live.status == Status.IDLE) dir(c).listFiles { f -> f.name.endsWith(".part") && System.currentTimeMillis() - f.lastModified() > 60_000 }?.forEach { it.delete() }
        return takes(c)
    }

    private fun takes(c: Context): List<Take> = files(c).sortedByDescending { it.lastModified() }.map { f ->
        val key = f.path + f.lastModified()
        val len = lengths.getOrPut(key) { duration(f) }
        val wave = runCatching { Wave.decode(waveFile(c, f).readBytes()) }.getOrDefault(emptyList())
        Take(f, f.nameWithoutExtension, len, f.length(), f.lastModified(), wave)
    }

    private fun duration(f: File): Long = runCatching {
        MediaMetadataRetriever().use { it.setDataSource(f.path); it.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLong() ?: 0L }
    }.getOrDefault(0L)

    /** Renames a recording; returns the new file, or null if the name can't be used. */
    fun rename(c: Context, t: Take, typed: String): File? {
        val clean = Names.clean(typed) ?: return null
        if (clean == t.title) return t.file
        val name = Names.unique(clean, names(c) - t.title)
        val to = File(t.file.parentFile, "$name.m4a")
        val modified = t.file.lastModified()
        if (!t.file.renameTo(to)) return null
        to.setLastModified(modified) // keep its place in the list
        waveFile(c, t.file).renameTo(waveFile(c, to))
        return to
    }

    fun delete(c: Context, t: Take) {
        t.file.delete()
        waveFile(c, t.file).delete()
    }

    fun share(c: Context, t: Take) {
        val uri = FileProvider.getUriForFile(c, c.packageName + ".files", t.file)
        val send = Intent(Intent.ACTION_SEND).setType("audio/mp4").putExtra(Intent.EXTRA_STREAM, uri).putExtra(Intent.EXTRA_TITLE, t.title)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        c.startActivity(Intent.createChooser(send, t.title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
