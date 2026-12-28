package com.hayday.aifarmer.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MultimodalAgentCoordinatorTest {
    private val validResponse = MultimodalAnalysisResponse(
        kind = AgentUnderstandingKind.INTERPRETATION,
        interpretation = "Three visible plots appear to contain growing wheat.",
        confidence = 0.82
    )

    private fun request(
        message: String = "What do you see?",
        capturedAt: Long = 9_000L,
        bytes: ByteArray = byteArrayOf(1, 2, 3),
        mimeType: String = "image/jpeg"
    ) = MultimodalAnalysisRequest(
        userMessage = message,
        frame = MultimodalFrame(7, capturedAt, mimeType, bytes)
    )

    @Test fun acceptsFreshFrameAndReturnsInterpretationOnly() {
        var calls = 0
        val coordinator = MultimodalAgentCoordinator(
            provider = MultimodalProvider { calls++; validResponse },
            nowMillis = { 10_000L }
        )
        val result = coordinator.analyze(request())
        assertTrue(result is AgentAnalysisResult.Success)
        assertEquals(1, calls)
    }

    @Test fun rejectsStaleFrameBeforeProviderCall() {
        var calls = 0
        val coordinator = MultimodalAgentCoordinator(
            provider = MultimodalProvider { calls++; validResponse },
            nowMillis = { 20_000L }
        )
        val result = coordinator.analyze(request(capturedAt = 10_000L))
        assertEquals(AgentAnalysisResult.Rejected(RejectionReason.STALE_FRAME), result)
        assertEquals(0, calls)
    }

    @Test fun rejectsFutureFrameBeforeProviderCall() {
        var calls = 0
        val coordinator = MultimodalAgentCoordinator(
            provider = MultimodalProvider { calls++; validResponse },
            nowMillis = { 9_000L }
        )
        val result = coordinator.analyze(request(capturedAt = 9_001L))
        assertEquals(AgentAnalysisResult.Rejected(RejectionReason.FUTURE_FRAME), result)
        assertEquals(0, calls)
    }

    @Test fun rejectsEmptyMessageAndImage() {
        val coordinator = MultimodalAgentCoordinator(
            provider = MultimodalProvider { validResponse },
            nowMillis = { 10_000L }
        )
        assertEquals(
            AgentAnalysisResult.Rejected(RejectionReason.EMPTY_MESSAGE),
            coordinator.analyze(request(message = " "))
        )
        assertEquals(
            AgentAnalysisResult.Rejected(RejectionReason.EMPTY_IMAGE),
            coordinator.analyze(request(bytes = byteArrayOf()))
        )
    }

    @Test fun rejectsUnsupportedImageType() {
        val coordinator = MultimodalAgentCoordinator(
            provider = MultimodalProvider { validResponse },
            nowMillis = { 10_000L }
        )
        assertEquals(
            AgentAnalysisResult.Rejected(RejectionReason.UNSUPPORTED_IMAGE_TYPE),
            coordinator.analyze(request(mimeType = "image/gif"))
        )
    }

    @Test fun convertsProviderExceptionToFailure() {
        val coordinator = MultimodalAgentCoordinator(
            provider = MultimodalProvider { error("network unavailable") },
            nowMillis = { 10_000L }
        )
        assertEquals(
            AgentAnalysisResult.Failed(FailureReason.PROVIDER_ERROR),
            coordinator.analyze(request())
        )
    }

    @Test fun rejectsMalformedModelResponse() {
        val coordinator = MultimodalAgentCoordinator(
            provider = MultimodalProvider {
                MultimodalAnalysisResponse(
                    kind = AgentUnderstandingKind.CLARIFICATION,
                    interpretation = "The field state is unclear.",
                    confidence = 1.4
                )
            },
            nowMillis = { 10_000L }
        )
        assertEquals(
            AgentAnalysisResult.Failed(FailureReason.INVALID_RESPONSE),
            coordinator.analyze(request())
        )
    }

    @Test fun clarificationMustContainQuestion() {
        val coordinator = MultimodalAgentCoordinator(
            provider = MultimodalProvider {
                MultimodalAnalysisResponse(
                    kind = AgentUnderstandingKind.CLARIFICATION,
                    interpretation = "The crop is unclear.",
                    confidence = 0.4
                )
            },
            nowMillis = { 10_000L }
        )
        assertEquals(
            AgentAnalysisResult.Failed(FailureReason.INVALID_RESPONSE),
            coordinator.analyze(request())
        )
    }
}
