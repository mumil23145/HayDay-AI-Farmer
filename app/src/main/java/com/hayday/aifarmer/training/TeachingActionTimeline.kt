package com.hayday.aifarmer.training

import java.io.File

/** User-entered timing hints attached to a live demonstration, never executable actions. */
internal data class TeachingActionMarker(
    val index: Int,
    val phase: String,
    val label: String,
    val elapsedMs: Long,
    val framesCaptured: Int
)

internal object TeachingActionTimeline {
    fun parse(csv: String): List<TeachingActionMarker> {
        return csv.lineSequence()
            .drop(1)
            .mapNotNull { line ->
                val columns = line.trim().split(',', limit = 6)
                if (columns.size < 6) return@mapNotNull null
                val phase = columns[1].trim().uppercase()
                if (phase != "START" && phase != "END") return@mapNotNull null
                val index = columns[0].toIntOrNull() ?: return@mapNotNull null
                val elapsed = columns[3].toLongOrNull() ?: return@mapNotNull null
                val frames = columns[5].toIntOrNull() ?: return@mapNotNull null
                if (elapsed < 0L || frames < 0) return@mapNotNull null
                TeachingActionMarker(
                    index = index,
                    phase = phase,
                    label = columns[2].trim().replace(';', ',').ifBlank { "Unnamed action" },
                    elapsedMs = elapsed,
                    framesCaptured = frames
                )
            }
            .sortedWith(compareBy<TeachingActionMarker> { it.elapsedMs }.thenBy { it.index })
            .toList()
    }

    fun read(file: File): List<TeachingActionMarker> =
        if (file.isFile) runCatching { parse(file.readText()) }.getOrDefault(emptyList())
        else emptyList()

    fun describe(markers: List<TeachingActionMarker>): String {
        if (markers.isEmpty()) return "No action markers were recorded."
        return markers.joinToString("\n") { marker ->
            val seconds = marker.elapsedMs / 1000L
            val timestamp = "%02d:%02d".format(seconds / 60L, seconds % 60L)
            val frame = if (marker.framesCaptured == 0) "before first frame" else "around frame ${marker.framesCaptured - 1}"
            "${timestamp}  ${marker.phase}: ${marker.label}  •  ${frame}"
        }
    }
}
