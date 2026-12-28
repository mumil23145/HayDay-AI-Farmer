package com.hayday.aifarmer.agent

/**
 * A reusable skill learned from a user demonstration.
 *
 * Coordinates are normalized to the captured frame and are evidence only;
 * future execution must resolve semantic targets again before acting.
 */
data class LearnedSkill(
    val id: String,
    val userIntent: String,
    val displayName: String,
    val steps: List<DemonstrationStep>,
    val createdAtMillis: Long,
    val verifiedAtMillis: Long? = null,
    val successfulReplays: Int = 0,
    val confidence: Float = 0f
) {
    init {
        require(id.isNotBlank())
        require(userIntent.isNotBlank())
        require(displayName.isNotBlank())
        require(steps.isNotEmpty())
        require(confidence in 0f..1f)
        require(successfulReplays >= 0)
    }

    val isVerified: Boolean get() = verifiedAtMillis != null && successfulReplays > 0
}

data class DemonstrationStep(
    val sequence: Int,
    val action: DemonstratedAction,
    val normalizedX: Float,
    val normalizedY: Float,
    val screenWidth: Int,
    val screenHeight: Int,
    val beforeState: String?,
    val afterState: String?,
    val elapsedMillis: Long
) {
    init {
        require(sequence >= 0)
        require(normalizedX in 0f..1f && normalizedY in 0f..1f)
        require(screenWidth > 0 && screenHeight > 0)
        require(elapsedMillis >= 0)
    }
}

enum class DemonstratedAction { TAP, LONG_PRESS, SWIPE, TEXT_INPUT, WAIT }

/** Explicit teaching state machine. It never performs game actions itself. */
sealed class SkillTeachingState {
    data object Idle : SkillTeachingState()
    data class AwaitingDemonstration(val skillId: String, val intent: String, val displayName: String) : SkillTeachingState()
    data class Recording(val skillId: String, val intent: String, val displayName: String, val startedAtMillis: Long) : SkillTeachingState()
    data class AwaitingVerification(val draft: LearnedSkill) : SkillTeachingState()
    data class Learned(val skill: LearnedSkill) : SkillTeachingState()
    data class NeedsMoreTeaching(val skillId: String, val reason: String) : SkillTeachingState()
}

class SkillTeachingSession {
    var state: SkillTeachingState = SkillTeachingState.Idle
        private set

    fun requestTeaching(skillId: String, intent: String, displayName: String): SkillTeachingState {
        require(skillId.isNotBlank() && intent.isNotBlank() && displayName.isNotBlank())
        state = SkillTeachingState.AwaitingDemonstration(skillId, intent, displayName)
        return state
    }

    fun beginRecording(nowMillis: Long): SkillTeachingState {
        val pending = state as? SkillTeachingState.AwaitingDemonstration
            ?: error("A teaching request must be active before recording")
        require(nowMillis >= 0)
        state = SkillTeachingState.Recording(pending.skillId, pending.intent, pending.displayName, nowMillis)
        return state
    }

    fun finishRecording(steps: List<DemonstrationStep>, nowMillis: Long): SkillTeachingState {
        val recording = state as? SkillTeachingState.Recording
            ?: error("No demonstration is currently being recorded")
        require(nowMillis >= recording.startedAtMillis)
        require(steps.isNotEmpty()) { "A demonstration must contain at least one observed action" }
        require(steps.map { it.sequence } == steps.indices.toList()) { "Demonstration steps must be sequential" }
        val draft = LearnedSkill(
            id = recording.skillId,
            userIntent = recording.intent,
            displayName = recording.displayName,
            steps = steps,
            createdAtMillis = recording.startedAtMillis
        )
        state = SkillTeachingState.AwaitingVerification(draft)
        return state
    }

    fun verifyReplay(success: Boolean, nowMillis: Long): SkillTeachingState {
        val pending = state as? SkillTeachingState.AwaitingVerification
            ?: error("There is no recorded skill awaiting verification")
        state = if (success) {
            SkillTeachingState.Learned(
                pending.draft.copy(
                    verifiedAtMillis = nowMillis,
                    successfulReplays = 1,
                    confidence = 0.6f
                )
            )
        } else {
            SkillTeachingState.NeedsMoreTeaching(
                pending.draft.id,
                "The replay did not reproduce the expected visual result. Request another demonstration."
            )
        }
        return state
    }

    fun cancel(): SkillTeachingState {
        state = SkillTeachingState.Idle
        return state
    }
}
