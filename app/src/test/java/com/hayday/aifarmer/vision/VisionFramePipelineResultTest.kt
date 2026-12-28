package com.hayday.aifarmer.vision

import org.junit.Assert.assertEquals
import org.junit.Test

class VisionFramePipelineResultTest {
    @Test
    fun reportsUnavailableInsteadOfZeroWhenDecoderIsMissing() {
        val result = VisionFramePipeline.Result(
            width = 1080,
            height = 2400,
            detectedPlots = 0,
            modelAvailable = true,
            inferenceExecuted = true,
            outputTensorCount = 2,
            modelStatus = "raw inference OK; segmentation decoder pending",
            decoderAvailable = false
        )

        assertEquals("unavailable (decoder pending)", result.plotDetectionStatus)
    }

    @Test
    fun reportsDetectionCountWhenDecoderIsAvailable() {
        val result = VisionFramePipeline.Result(
            width = 1080,
            height = 2400,
            detectedPlots = 7,
            modelAvailable = true,
            inferenceExecuted = true,
            outputTensorCount = 2,
            modelStatus = "detector supplied",
            decoderAvailable = true
        )

        assertEquals("7", result.plotDetectionStatus)
    }
}
