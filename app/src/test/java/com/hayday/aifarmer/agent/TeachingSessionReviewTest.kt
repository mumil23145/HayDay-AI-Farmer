package com.hayday.aifarmer.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TeachingSessionReviewTest {
    @Test
    fun parsesUserNotesAndTheirLinkedFrames() {
        val csv = """
            note_index,label,frame_index,frame_filename,annotation_elapsed_ms,epoch_ms
            0,شرح المستخدم: أضغط على الحقل,2,frame_00002.jpg,1000,1700000000000
            1,growing_wheat,3,frame_00003.jpg,1500,1700000000500
        """.trimIndent()

        val notes = TeachingSessionReview.parseNotes(csv)

        assertEquals(2, notes.size)
        assertEquals("شرح المستخدم: أضغط على الحقل", notes[0].label)
        assertEquals("frame_00002.jpg", notes[0].frameFilename)
    }

    @Test
    fun parsesActionMarkersAndTheirFramePositions() {
        val csv = """
            marker_index,phase,action_label,elapsed_ms,epoch_ms,frames_captured
            0,START,plant wheat,1000,1700000000000,4
            1,END,plant wheat,2500,1700000001500,9
            2,INVALID,ignored,3000,1700000002000,10
        """.trimIndent()

        val markers = TeachingSessionReview.parseActionMarkers(csv)

        assertEquals(2, markers.size)
        assertEquals("START", markers[0].phase)
        assertEquals("plant wheat", markers[0].label)
        assertEquals(4, markers[0].frameCount)
        assertEquals("END", markers[1].phase)
    }

    @Test
    fun reviewShowsActionBoundariesWithoutClaimingCausality() {
        val summary = TeachingSessionReview.format(
            "plant wheat", 12, 2, emptyList(),
            listOf(
                TeachingSessionReview.ActionMarker("START", "plant wheat", 4),
                TeachingSessionReview.ActionMarker("END", "plant wheat", 9)
            )
        )

        assertTrue(summary.contains("START: plant wheat"))
        assertTrue(summary.contains("END: plant wheat"))
        assertTrue(summary.contains("لم تُستنتج مهارة مؤكدة"))
    }

    @Test
    fun reviewExplainsEvidenceIsNotYetALearnedSkill() {
        val summary = TeachingSessionReview.format(
            "plant wheat", 12, 2,
            listOf(TeachingSessionReview.Note("growing_wheat", "frame_00004.jpg"))
        )

        assertTrue(summary.contains("plant wheat"))
        assertTrue(summary.contains("الإطارات المحفوظة: 12"))
        assertTrue(summary.contains("growing_wheat"))
        assertTrue(summary.contains("frame_00004.jpg"))
        assertTrue(summary.contains("لم تُستنتج مهارة مؤكدة"))
    }

    @Test
    fun emptyReviewIsStillHonestAndReadable() {
        val summary = TeachingSessionReview.format("new skill", 0, 0, emptyList())

        assertTrue(summary.contains("لم تُسجّل شروحات نصية"))
        assertTrue(summary.contains("لم تُستنتج مهارة مؤكدة"))
    }
}
