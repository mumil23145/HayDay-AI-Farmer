package com.hayday.aifarmer.agent

/**
 * Builds a human-readable review of captured teaching evidence.
 *
 * Notes are user explanations linked to frame files. This formatter does not
 * infer action semantics or promote notes to verified skills.
 */
object TeachingSessionReview {
    data class Note(val label: String, val frameFilename: String)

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
        notes: List<Note>
    ): String {
        require(frameCount >= 0 && markerCount >= 0)
        val noteLines = notes.takeLast(MAX_NOTES_IN_REVIEW).mapIndexed { index, note ->
            "${index + 1}. ${note.label} ← ${note.frameFilename}"
        }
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
            append("\n\nهذه أدلة للمراجعة فقط؛ لم تُستنتج مهارة مؤكدة ولم تُحفظ كمهارة قابلة للتنفيذ.")
            if (notes.size > MAX_NOTES_IN_REVIEW) {
                append("\nعُرضت أحدث ").append(MAX_NOTES_IN_REVIEW).append(" ملاحظات فقط.")
            }
        }
    }

    private const val MAX_NOTES_IN_REVIEW = 8
}
