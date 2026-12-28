package com.hayday.aifarmer.training

/** A captured frame timestamp from the live teaching session manifest. */
internal data class TeachingFrameTimestamp(
    val index: Int,
    val filename: String,
    val elapsedMs: Long
)

internal enum class EvidenceWindowStatus {
    READY_FOR_SEMANTIC_REVIEW,
    MISSING_BEFORE_FRAME,
    MISSING_AFTER_FRAME,
    MISSING_BOTH_FRAMES
}

/**
 * A time-aligned window around a user-labelled action.
 * This is temporal association only: it does not establish causation.
 */
internal data class TeachingEvidenceWindow(
    val label: String,
    val start: TeachingActionMarker,
    val end: TeachingActionMarker,
    val beforeFrame: TeachingFrameTimestamp?,
    val afterFrame: TeachingFrameTimestamp?,
    val status: EvidenceWindowStatus
)

internal data class TeachingEvidenceAlignment(
    val windows: List<TeachingEvidenceWindow>,
    val unmatchedStarts: List<TeachingActionMarker>,
    val unmatchedEnds: List<TeachingActionMarker>
)

internal object TeachingEvidenceAligner {
    fun parseFrames(csv: String): List<TeachingFrameTimestamp> =
        csv.lineSequence().drop(1).mapNotNull { line ->
            val columns = line.trim().split(',', limit = 4)
            if (columns.size < 4) return@mapNotNull null
            val index = columns[0].toIntOrNull() ?: return@mapNotNull null
            val elapsed = columns[2].toLongOrNull() ?: return@mapNotNull null
            if (index < 0 || elapsed < 0L || columns[1].isBlank()) return@mapNotNull null
            TeachingFrameTimestamp(index, columns[1].trim(), elapsed)
        }.sortedWith(compareBy<TeachingFrameTimestamp> { it.elapsedMs }.thenBy { it.index })
            .toList()

    fun align(
        markers: List<TeachingActionMarker>,
        frames: List<TeachingFrameTimestamp>
    ): TeachingEvidenceAlignment {
        val active = mutableMapOf<String, MutableList<TeachingActionMarker>>()
        val unmatchedEnds = mutableListOf<TeachingActionMarker>()
        val pairs = mutableListOf<Pair<TeachingActionMarker, TeachingActionMarker>>()

        markers.sortedWith(compareBy<TeachingActionMarker> { it.elapsedMs }.thenBy { it.index })
            .forEach { marker ->
                val label = marker.label.trim().lowercase()
                if (marker.phase == "START") {
                    active.getOrPut(label) { mutableListOf() }.add(marker)
                } else if (marker.phase == "END") {
                    val starts = active[label]
                    if (starts.isNullOrEmpty()) {
                        unmatchedEnds += marker
                    } else {
                        val start = starts.removeAt(0)
                        if (marker.elapsedMs >= start.elapsedMs) pairs += start to marker
                        else {
                            active.getOrPut(label) { mutableListOf() }.add(start)
                            unmatchedEnds += marker
                        }
                    }
                }
            }

        val unmatchedStarts = active.values.flatten().sortedBy { it.elapsedMs }
        val orderedFrames = frames.sortedWith(compareBy<TeachingFrameTimestamp> { it.elapsedMs }.thenBy { it.index })
        val windows = pairs.map { (start, end) ->
            val before = orderedFrames.lastOrNull { it.elapsedMs < start.elapsedMs }
            val after = orderedFrames.firstOrNull { it.elapsedMs >= end.elapsedMs }
            val status = when {
                before == null && after == null -> EvidenceWindowStatus.MISSING_BOTH_FRAMES
                before == null -> EvidenceWindowStatus.MISSING_BEFORE_FRAME
                after == null -> EvidenceWindowStatus.MISSING_AFTER_FRAME
                else -> EvidenceWindowStatus.READY_FOR_SEMANTIC_REVIEW
            }
            TeachingEvidenceWindow(start.label, start, end, before, after, status)
        }
        return TeachingEvidenceAlignment(
            windows = windows,
            unmatchedStarts = unmatchedStarts,
            unmatchedEnds = unmatchedEnds
        )
    }

    fun describe(alignment: TeachingEvidenceAlignment): String {
        if (alignment.windows.isEmpty() && alignment.unmatchedStarts.isEmpty() &&
            alignment.unmatchedEnds.isEmpty()
        ) return "No complete action windows could be aligned."

        val lines = alignment.windows.map { window ->
            val before = window.beforeFrame?.let { "${it.filename} (${it.elapsedMs} ms)" } ?: "missing"
            val after = window.afterFrame?.let { "${it.filename} (${it.elapsedMs} ms)" } ?: "missing"
            val status = when (window.status) {
                EvidenceWindowStatus.READY_FOR_SEMANTIC_REVIEW -> "frames aligned; semantic observations still required"
                EvidenceWindowStatus.MISSING_BEFORE_FRAME -> "missing frame before action"
                EvidenceWindowStatus.MISSING_AFTER_FRAME -> "missing frame after action"
                EvidenceWindowStatus.MISSING_BOTH_FRAMES -> "missing before and after frames"
            }
            "${window.label}: before=$before; after=$after; $status"
        }
        val warnings = buildList {
            if (alignment.unmatchedStarts.isNotEmpty()) add("${alignment.unmatchedStarts.size} unmatched START marker(s)")
            if (alignment.unmatchedEnds.isNotEmpty()) add("${alignment.unmatchedEnds.size} unmatched END marker(s)")
        }
        val noPairs = if (alignment.windows.isEmpty()) listOf("No complete action windows could be aligned.") else emptyList()
        return (noPairs + lines + warnings).joinToString("\n") +
            "\n\nTime alignment is not proof of causation. No semantic change is inferred from timestamps alone."
    }
}
