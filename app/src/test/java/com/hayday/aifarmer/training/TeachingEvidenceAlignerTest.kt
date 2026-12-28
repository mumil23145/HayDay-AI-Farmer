package com.hayday.aifarmer.training

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TeachingEvidenceAlignerTest {
    private fun marker(index: Int, phase: String, label: String, time: Long) =
        TeachingActionMarker(index, phase, label, time, 0)

    private fun frame(index: Int, time: Long) =
        TeachingFrameTimestamp(index, "frame_${index}.jpg", time)

    @Test fun pairsMatchingStartAndEndAndSelectsBoundaryFrames() {
        val result = TeachingEvidenceAligner.align(
            listOf(marker(0, "START", "Plant wheat", 200), marker(1, "END", "Plant wheat", 500)),
            listOf(frame(0, 100), frame(1, 200), frame(2, 499), frame(3, 500), frame(4, 700))
        )
        val window = result.windows.single()
        assertEquals(0, window.beforeFrame?.index)
        assertEquals(3, window.afterFrame?.index)
        assertEquals(EvidenceWindowStatus.READY_FOR_SEMANTIC_REVIEW, window.status)
    }

    @Test fun reportsUnmatchedMarkersWithoutGuessing() {
        val result = TeachingEvidenceAligner.align(
            listOf(marker(0, "START", "Plant", 100), marker(1, "END", "Harvest", 200)),
            listOf(frame(0, 50), frame(1, 300))
        )
        assertTrue(result.windows.isEmpty())
        assertEquals(1, result.unmatchedStarts.size)
        assertEquals(1, result.unmatchedEnds.size)
    }

    @Test fun reportsMissingFramesAtEitherBoundary() {
        val beforeMissing = TeachingEvidenceAligner.align(
            listOf(marker(0, "START", "A", 100), marker(1, "END", "A", 200)),
            listOf(frame(0, 200))
        ).windows.single()
        assertNull(beforeMissing.beforeFrame)
        assertEquals(EvidenceWindowStatus.MISSING_BEFORE_FRAME, beforeMissing.status)

        val afterMissing = TeachingEvidenceAligner.align(
            listOf(marker(0, "START", "A", 100), marker(1, "END", "A", 200)),
            listOf(frame(0, 50))
        ).windows.single()
        assertNull(afterMissing.afterFrame)
        assertEquals(EvidenceWindowStatus.MISSING_AFTER_FRAME, afterMissing.status)
    }

    @Test fun parsesTheActualFramesCsvSchemaAndSkipsMalformedRows() {
        val frames = TeachingEvidenceAligner.parseFrames(
            "frame_index,filename,elapsed_ms,epoch_ms\n0,frame_00000.jpg,150,1234\nbad,row\n1,frame_00001.jpg,300,1384\n"
        )
        assertEquals(listOf(150L, 300L), frames.map { it.elapsedMs })
    }

    @Test fun noCompletePairProducesNoSemanticClaim() {
        val result = TeachingEvidenceAligner.align(
            listOf(marker(0, "START", "Plant", 100)),
            listOf(frame(0, 50), frame(1, 200))
        )
        assertTrue(result.windows.isEmpty())
        assertEquals(1, result.unmatchedStarts.size)
        assertTrue(TeachingEvidenceAligner.describe(result).contains("No complete action windows"))
    }
}
