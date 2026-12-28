package com.hayday.aifarmer.agent

/**
 * Safe, provider-neutral analysis coordinator.
 *
 * It accepts one selected frame, rejects stale/future frames, validates the
 * model response, and returns interpretation only. There is intentionally no
 * gesture, tap, swipe, or game-action dependency in this component.
 */
class MultimodalAgentCoordinator(
    private val provider: MultimodalProvider,
    private val nowMillis: () -> Long = System::currentTimeMillis,
    private val maxFrameAgeMillis: Long = DEFAULT_MAX_FRAME_AGE_MILLIS
) {
    init {
        require(maxFrameAgeMillis > 0) { "Maximum frame age must be positive" }
    }

    fun analyze(request: MultimodalAnalysisRequest): AgentAnalysisResult {
        if (request.userMessage.isBlank()) {
            return AgentAnalysisResult.Rejected(RejectionReason.EMPTY_MESSAGE)
        }
        if (request.frame.imageBytes.isEmpty()) {
            return AgentAnalysisResult.Rejected(RejectionReason.EMPTY_IMAGE)
        }
        if (request.frame.mimeType !in SUPPORTED_IMAGE_TYPES) {
            return AgentAnalysisResult.Rejected(RejectionReason.UNSUPPORTED_IMAGE_TYPE)
        }

        val age = nowMillis() - request.frame.capturedAtMillis
        if (age < 0) return AgentAnalysisResult.Rejected(RejectionReason.FUTURE_FRAME)
        if (age > maxFrameAgeMillis) return AgentAnalysisResult.Rejected(RejectionReason.STALE_FRAME)

        val response = try {
            provider.analyze(request)
        } catch (_: Exception) {
            return AgentAnalysisResult.Failed(FailureReason.PROVIDER_ERROR)
        }

        if (response.interpretation.isBlank() ||
            !response.confidence.isFinite() ||
            response.confidence !in 0.0..1.0 ||
            (response.kind == AgentUnderstandingKind.CLARIFICATION &&
                response.clarificationQuestion.isNullOrBlank())
        ) {
            return AgentAnalysisResult.Failed(FailureReason.INVALID_RESPONSE)
        }
        return AgentAnalysisResult.Success(response)
    }

    companion object {
        const val DEFAULT_MAX_FRAME_AGE_MILLIS = 5_000L
        private val SUPPORTED_IMAGE_TYPES = setOf("image/jpeg", "image/png", "image/webp")
    }
}
