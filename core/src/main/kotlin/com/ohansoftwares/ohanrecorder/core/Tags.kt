package com.ohansoftwares.ohanrecorder.core

import java.text.Normalizer

/** A recording's star and tags, kept in a small file next to it. */
data class Meta(val starred: Boolean = false, val tags: List<String> = emptyList()) {
    val empty get() = !starred && tags.isEmpty()

    /** "star" on the first line when starred, then one tag a line. */
    fun encode(): String = (if (starred) "star\n" else "\n") + tags.joinToString("\n")

    companion object {
        fun decode(s: String?): Meta {
            val lines = s.orEmpty().lines()
            return Meta(lines.firstOrNull()?.trim() == "star", Tags.clean(lines.drop(1)))
        }
    }
}

object Tags {
    private const val LONGEST = 24

    /** Lower case without accents, so "Réunion" finds "reunion". */
    fun fold(s: String): String = Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase()

    /** Trimmed, a leading # dropped, no blanks, no repeats whatever their case. */
    fun clean(tags: List<String>): List<String> {
        val seen = HashSet<String>()
        return tags.map { it.trim().trimStart('#').trim().replace(Regex("\\s+"), " ").take(LONGEST).trim() }
            .filter { it.isNotEmpty() && seen.add(fold(it)) }
    }

    /** What someone typed in the tag box: "work, Lecture #3" → [work, Lecture #3]. Commas separate. */
    fun typed(text: String): List<String> = clean(text.split(','))

    fun add(tags: List<String>, text: String) = clean(tags + typed(text))
    fun remove(tags: List<String>, tag: String) = tags.filterNot { fold(it) == fold(tag) }

    /** Every word of [query] appears in the title, a tag, or the date words. */
    fun matches(query: String, title: String, tags: List<String>, extra: String = ""): Boolean {
        val words = fold(query).split(Regex("\\s+")).map { it.trimStart('#') }.filter { it.isNotEmpty() }
        if (words.isEmpty()) return true
        val hay = fold(title + "\n" + tags.joinToString("\n") + "\n" + extra)
        return words.all { it in hay }
    }

    /** All tags in use, most used first, then A to Z. */
    fun all(metas: List<Meta>): List<String> {
        val count = LinkedHashMap<String, Pair<String, Int>>()
        metas.flatMap { it.tags }.forEach { t -> val k = fold(t); count[k] = (count[k]?.first ?: t) to ((count[k]?.second ?: 0) + 1) }
        return count.values.sortedWith(compareBy<Pair<String, Int>>({ -it.second }, { fold(it.first) })).map { it.first }
    }
}
