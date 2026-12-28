package com.hayday.aifarmer.training

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TeachingNotesTest {
    @Test fun parsesNotesAndRestoresSanitizedCommas() {
        val notes = TeachingNotes.parse(
            "note_index,label,frame_index,frame_filename,annotation_elapsed_ms,epoch_ms\\n" +
                "0,empty_plot,2,frame_00002.jpg,1500,1700000000000\\n" +
                "1,growing_wheat,3,frame_00003.jpg,2500,1700000001000\\n"
        )
        assertEquals(2, notes.size)
        assertEquals("empty_plot", notes[0].label)
        assertEquals("frame_00003.jpg", notes[1].frameFilename)
    }

    @Test fun skipsMalformedRowsAndUnsafeFilenames() {
        val notes = TeachingNotes.parse(
            "header\\n0,ripe_wheat,1,../frame.jpg,100,200\\n" +
                "bad,row\\n1,,2,frame_00002.jpg,100,200\\n"
        )
        assertTrue(notes.isEmpty())
    }

    @Test fun describesNotesAsUnverifiedUserInput() {
        val note = TeachingNote(0, "growing_wheat", 4, "frame_00004.jpg", 65000, 1000)
        assertTrue(TeachingNotes.describe(listOf(note)).contains("needs manual review"))
        assertTrue(TeachingNotes.describe(emptyList()).contains("No conversational field notes"))
    }
}
