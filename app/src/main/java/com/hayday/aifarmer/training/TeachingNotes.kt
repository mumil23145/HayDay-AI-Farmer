package com.hayday.aifarmer.training

import java.io.File

/** A user's conversational description tied to a captured frame; it is not a verified label. */
internal data class TeachingNote(
    val index: Int,
    val label: String,
    val frameIndex: Int,
    val frameFilename: String,
    val elapsedMs: Long,
    val epochMs: Long
)

internal object TeachingNotes {
    fun parse(csv: String): List<TeachingNote> = csv.lineSequence()
        .drop(1)
        .mapNotNull { line ->
            val columns = line.trim().split(',', limit = 6)
            if (columns.size != 6) return@mapNotNull null
            val index = columns[0].toIntOrNull() ?: return@mapNotNull null
            val frameIndex = columns[2].toIntOrNull() ?: return@mapNotNull null
            val filename = columns[3].trim()
            val elapsed = columns[4].toLongOrNull() ?: return@mapNotNull null
            val epoch = columns[5].toLongOrNull() ?: return@mapNotNull null
            if (index < 0 || frameIndex < 0 || elapsed < 0L || epoch < 0L) return@mapNotNull null
            if (!Regex("frame_[0-9]{5}\\.jpg").matches(filename)) return@mapNotNull null
            val label = columns[1].trim().replace(';', ',')
            if (label.isBlank()) return@mapNotNull null
            TeachingNote(index, label, frameIndex, filename, elapsed, epoch)
        }
        .sortedWith(compareBy<TeachingNote> { it.elapsedMs }.thenBy { it.index })
        .toList()

    fun read(file: File): List<TeachingNote> =
        if (file.isFile) runCatching { parse(file.readText()) }.getOrDefault(emptyList())
        else emptyList()

    fun describe(notes: List<TeachingNote>, limit: Int = 8): String {
        if (notes.isEmpty()) return "No conversational field notes were saved."
        val visible = notes.take(limit).map { note ->
            val seconds = note.elapsedMs / 1000L
            val time = "%02d:%02d".format(seconds / 60L, seconds % 60L)
            "$time • ${note.label} • ${note.frameFilename} • needs manual review"
        }
        val remainder = notes.size - visible.size
        return (visible + if (remainder > 0) listOf("…and $remainder more note(s)") else emptyList())
            .joinToString("\\n")
    }
}
