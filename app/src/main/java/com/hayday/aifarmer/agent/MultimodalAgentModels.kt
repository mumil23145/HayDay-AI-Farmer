package com.hayday.aifarmer.agent

/**
 * Provider-neutral input for one explicitly selected screenshot.
 * The image bytes are supplied by the capture layer; this model does not capture
 * screens, upload data, or perform game interactions.
 */
data class MultimodalFrame(
    val frameId: Long,
    val capturedAtMillis: Long,
    val mimeType: String,
    val imageBytes: ByteArray,
    val width: Int = 0,
    val height: Int = 0
)

data class MultimodalAnalysisRequest(
    val userMessage: String,
    val frame: MultimodalFrame? = null,
    val knownSkills: List<String> = emptyList()
)

enum class AgentUnderstandingKind {
    INTERPRETATION,
    CLARIFICATION,
    UNSUPPORTED,
    UNCERTAIN
}

enum class ProposedGestureType { TAP, SWIPE }

data class ProposedGameGesture(
    val type: ProposedGestureType,
    val x: Int,
    val y: Int,
    val endX: Int? = null,
    val endY: Int? = null,
    val durationMillis: Long = 400L,
    val confidence: Double,
    val reason: String,
    val expectedOutcome: String
)

enum class WheatPlotState { EMPTY_PLOT, GROWING_WHEAT, RIPE_WHEAT, UNCERTAIN }

/**
 * A plot localization returned by the multimodal vision model.
 * Coordinates are normalized to 0..1000 relative to the supplied screenshot.
 * Bounds are descriptive estimates, never treated as pixel-perfect segmentation.
 */
data class DetectedWheatPlot(
    val id: String,
    val state: WheatPlotState,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val confidence: Double,
    val visualEvidence: String
) {
    val centerX: Int get() = (left + right) / 2
    val centerY: Int get() = (top + bottom) / 2
}

data class MultimodalAnalysisResponse(
    val kind: AgentUnderstandingKind,
    val interpretation: String,
    val confidence: Double,
    val clarificationQuestion: String? = null,
    val proposedNextStep: String? = null,
    val suggestedActions: List<ProposedGameGesture> = emptyList(),
    val detectedPlots: List<DetectedWheatPlot> = emptyList(),
    val outcomeVerified: Boolean? = null
)

/** Implementations may call a remote multimodal model. No action API is exposed. */
fun interface MultimodalProvider {
    fun analyze(request: MultimodalAnalysisRequest): MultimodalAnalysisResponse
}

sealed class AgentAnalysisResult {
    data class Success(val response: MultimodalAnalysisResponse) : AgentAnalysisResult()
    data class Rejected(val reason: RejectionReason) : AgentAnalysisResult()
    data class Failed(val reason: FailureReason) : AgentAnalysisResult()
}

enum class RejectionReason { EMPTY_MESSAGE, EMPTY_IMAGE, UNSUPPORTED_IMAGE_TYPE, STALE_FRAME, FUTURE_FRAME }
enum class FailureReason { PROVIDER_ERROR, INVALID_RESPONSE }
