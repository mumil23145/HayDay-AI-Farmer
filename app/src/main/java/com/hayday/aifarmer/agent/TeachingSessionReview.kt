package com.hayday.aifarmer.agent

/**
 * Builds a human-readable review of captured teaching evidence.
 *
 * Notes are user explanations linked to frame files. This formatter does not
 * infer action semantics or promote notes to verified skills.
 */
object TeachingSessionReview {
    data class Note(val label: String, val frameFilename: String)
    data class ActionMarker(
        val phase: String,
        val label: String,
        val elapsedMillis: Long,
        val frameCount: Int
    )
    data class ActionSpan(
        val label: String,
        val startElapsedMillis: Long,
        val endElapsedMillis: Long,
        val startFrameCount: Int,
        val endFrameCount: Int
    ) {
        val durationMillis: Long get() = endElapsedMillis - startElapsedMillis
        val frameDelta: Int get() = endFrameCount - startFrameCount
    }

    /**
     * Pairs each END marker with the earliest unmatched START of the same
     * normalized label. Unmatched boundaries remain visible in the raw review.
     */
    fun pairActionMarkers(markers: List<ActionMarker>): List<ActionSpan> {
        val pending = mutableMapOf<String, MutableList<ActionMarker>>()
        val spans = mutableListOf<ActionSpan>()
        markers.forEach { marker ->
            val key = marker.label.trim().lowercase()
            if (marker.phase == "START") {
                pending.getOrPut(key) { mutableListOf() }.add(marker)
            } else if (marker.phase == "END") {
                val starts = pending[key]
                val start = starts?.firstOrNull()
                if (start != null && marker.elapsedMillis >= start.elapsedMillis &&
                    marker.frameCount >= start.frameCount
                ) {
                    starts.removeAt(0)
                    spans += ActionSpan(
                        marker.label, start.elapsedMillis, marker.elapsedMillis,
                        start.frameCount, marker.frameCount
                    )
                }
            }
        }
        return spans
    }

    fun parseActionMarkers(csv: String): List<ActionMarker> =
        csv.lineSequence()
            .drop(1)
            .mapNotNull { line ->
                if (line.isBlank()) return@mapNotNull null
                val columns = line.split(',', limit = 6)
                if (columns.size < 6) return@mapNotNull null
                val phase = columns[1].trim().uppercase()
                val label = columns[2].trim()
                val elapsed = columns[3].trim().toLongOrNull() ?: return@mapNotNull null
                val frames = columns[5].trim().toIntOrNull() ?: return@mapNotNull null
                if (phase !in setOf("START", "END") || label.isBlank() || elapsed < 0L || frames < 0) null
                else ActionMarker(phase, label, elapsed, frames)
            }
            .toList()

    fun parseNotes(csv: String): List<Note> {
        return csv.lineSequence()
            .drop(1) // CSV header
            .mapNotNull { line ->
                if (line.isBlank()) return@mapNotNull null
                val columns = line.split(',', limit = 6)
                if (columns.size < 4) return@mapNotNull null
                val label = columns[1].trim()
                val frame = columns[3].trim()
                if (label.isBlank() || frame.isBlank()) null else Note(label, frame)
            }
            .toList()
    }

    fun format(
        skillName: String,
        frameCount: Int,
        markerCount: Int,
        notes: List<Note>,
        markers: List<ActionMarker> = emptyList()
    ): String {
        require(frameCount >= 0 && markerCount >= 0)
        val noteLines = notes.takeLast(MAX_NOTES_IN_REVIEW).mapIndexed { index, note ->
            "${index + 1}. ${note.label} ← ${note.frameFilename}"
        }
        val markerLines = markers.takeLast(MAX_MARKERS_IN_REVIEW).mapIndexed { index, marker ->
            "${index + 1}. ${marker.phase}: ${marker.label} (بعد ${marker.frameCount} إطاراً، ${marker.elapsedMillis} ms)"
        }
        val spans = pairActionMarkers(markers)
        return buildString {
            append("مراجعة جلسة التعليم: ").append(skillName).append('\n')
            append("الإطارات المحفوظة: ").append(frameCount)
            append(" | علامات الأفعال: ").append(markerCount)
            append(" | الشروحات: ").append(notes.size)
            if (noteLines.isNotEmpty()) {
                append("\nالشروحات المرتبطة بالإطارات:\n")
                append(noteLines.joinToString("\n"))
            } else {
                append("\nلم تُسجّل شروحات نصية مرتبطة بالإطارات.")
            }
            if (markerLines.isNotEmpty()) {
                append("\nعلامات بداية/نهاية الأفعال المسجلة:\n")
                append(markerLines.joinToString("\n"))
            } else {
                append("\nلم تُسجّل علامات بداية أو نهاية للأفعال.")
            }
            if (spans.isNotEmpty()) {
                append("\nالأفعال ذات البداية والنهاية المتطابقتين:\n")
                spans.takeLast(MAX_MARKERS_IN_REVIEW).forEach { span ->
                    append("• ").append(span.label)
                        .append(": ").append(span.durationMillis).append(" ms")
                        .append("، فرق الإطارات ").append(span.frameDelta).append('\n')
                }
            } else if (markers.isNotEmpty()) {
                append("\nلم تتوفر علامات بداية ونهاية متطابقة لحساب مدة الفعل.")
            }
            append("\nهذه أدلة للمراجعة فقط؛ لم تُستنتج مهارة مؤكدة ولم تُحفظ كمهارة قابلة للتنفيذ.")
            if (notes.size > MAX_NOTES_IN_REVIEW) {
                append("\nعُرضت أحدث ").append(MAX_NOTES_IN_REVIEW).append(" ملاحظات فقط.")
            }
            if (markers.size > MAX_MARKERS_IN_REVIEW) {
                append("\nعُرضت أحدث ").append(MAX_MARKERS_IN_REVIEW).append(" علامات فقط.")
            }
        }
    }

    private const val MAX_NOTES_IN_REVIEW = 8
    private const val MAX_MARKERS_IN_REVIEW = 8
}
