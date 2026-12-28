package com.hayday.aifarmer.agent

/**
 * Builds a semantic, screen-grounded proposal from a verified skill and a fresh
 * scene observation. It never produces tap coordinates or dispatches gestures.
 */
class SemanticSkillPlanner(
    private val minimumEntityConfidence: Float = 0.75f,
    private val maximumObservationAgeMillis: Long = 2_000L
) {
    init {
        require(minimumEntityConfidence.isFinite() && minimumEntityConfidence in 0f..1f)
        require(maximumObservationAgeMillis >= 0L)
    }

    data class Target(
        val entityId: String,
        val role: SemanticRole,
        val region: NormalizedRegion,
        val confidence: Float
    )

    data class Step(
        val index: Int,
        val action: AbstractAction,
        val targets: List<Target>,
        val expectedResultRole: SemanticRole?,
        val successDescription: String
    )

    sealed class Result {
        data class Ready(val skillId: String, val sceneId: String, val steps: List<Step>) : Result()
        data class Rejected(val reason: String) : Result()
    }

    fun plan(skill: SemanticSkill, scene: SceneObservation, nowMillis: Long): Result {
        if (!skill.isVerified) return reject("The skill has not been verified.")
        if (skill.confidence < minimumEntityConfidence) {
            return reject("The saved skill confidence is below the execution threshold.")
        }
        val age = nowMillis - scene.timestampMillis
        if (nowMillis < 0L || age < 0L || age > maximumObservationAgeMillis) {
            return reject("The current scene is missing, from the future, or stale.")
        }
        if (scene.entities.map { it.id }.distinct().size != scene.entities.size) {
            return reject("The current scene contains duplicate entity IDs.")
        }
        if (scene.entities.any { !it.confidence.isFinite() || it.confidence !in 0f..1f }) {
            return reject("The current scene contains invalid confidence values.")
        }

        val reliableEntities = scene.entities.filter { it.confidence >= minimumEntityConfidence }
        val failedPrecondition = skill.preconditions.firstOrNull { condition ->
            reliableEntities.none {
                it.role == condition.role && it.confidence >= condition.minimumConfidence
            }
        }
        if (failedPrecondition != null) {
            return reject("Required scene precondition is not visible: ${failedPrecondition.role}.")
        }

        val steps = mutableListOf<Step>()
        skill.steps.forEachIndexed { index, skillStep ->
            if (skillStep.action == AbstractAction.UNKNOWN) {
                return reject("The skill contains an unknown action at step ${index + 1}.")
            }
            val missingStepCondition = skillStep.preconditions.firstOrNull { condition ->
                reliableEntities.none {
                    it.role == condition.role && it.confidence >= condition.minimumConfidence
                }
            }
            if (missingStepCondition != null) {
                return reject(
                    "Step ${index + 1} precondition is not visible: ${missingStepCondition.role}."
                )
            }

            val targets = if (skillStep.targetRole == null) {
                emptyList()
            } else {
                reliableEntities.filter { it.role == skillStep.targetRole }.map { entity ->
                    val region = entity.observedRegion
                        ?: return reject("A current visual region is missing for target ${entity.id}.")
                    Target(entity.id, entity.role, region, entity.confidence)
                }
            }
            if (skillStep.action in setOf(AbstractAction.SELECT_OPTION, AbstractAction.APPLY_TO_TARGET) &&
                targets.isEmpty()
            ) {
                return reject("Step ${index + 1} has no reliable target of role ${skillStep.targetRole}.")
            }

            steps += Step(
                index = index,
                action = skillStep.action,
                targets = targets,
                expectedResultRole = skillStep.expectedResultRole,
                successDescription = skillStep.successDescription
            )
        }
        return Result.Ready(skill.id, scene.sceneId, steps)
    }

    private fun reject(reason: String) = Result.Rejected(reason)
}
