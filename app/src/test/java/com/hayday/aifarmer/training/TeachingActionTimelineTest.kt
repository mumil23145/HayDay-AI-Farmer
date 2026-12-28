package com.hayday.aifarmer.training

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TeachingActionTimelineTest {
    @Test fun parsesAndSortsMarkersByElapsedTime() {
        val csv = """marker_index,phase,action_label,elapsed_ms,epoch_ms,frames_captured
1,END,Plant wheat,4200,1700000004200,11
0,START,Plant wheat,1800,1700000001800,5
"""
        val markers = TeachingActionTimeline.parse(csv)
        assertEquals(listOf("START", "END"), markers.map { it.phase })
        assertEquals(listOf(1800L, 4200L), markers.map { it.elapsedMs })
        assertEquals(5, markers.first().framesCaptured)
    }

    @Test fun ignoresMalformedRowsAndKeepsLabels() {
        val csv = """marker_index,phase,action_label,elapsed_ms,epoch_ms,frames_captured
0,START,Select; wheat,1000,1700000001000,3
bad,row
1,PAUSE,ignored,2000,1700000002000,4
"""
        val markers = TeachingActionTimeline.parse(csv)
        assertEquals(1, markers.size)
        assertEquals("Select, wheat", markers.single().label)
    }

    @Test fun emptyTimelineHasClearDescription() {
        assertTrue(TeachingActionTimeline.describe(emptyList()).contains("No action markers"))
    }
}
