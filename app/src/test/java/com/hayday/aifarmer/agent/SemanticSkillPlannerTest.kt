package com.hayday.aifarmer.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SemanticSkillPlannerTest {
    private fun skill(verified: Boolean = true) = SemanticSkill(
        id = "plant-wheat",
        intent = "plant wheat",
        displayName = "Plant Wheat",
        goalPredicate = "Empty plot becomes growing wheat",
        preconditions = listOf(SemanticPrecondition(SemanticRole.EMPTY_PLOT)),
        steps = listOf(
            AbstractSkillStep(
                action = AbstractAction.APPLY_TO_TARGET,
                targetRole = SemanticRole.EMPTY_PLOT,
                preconditions = listOf(SemanticPrecondition(SemanticRole.EMPTY_PLOT)),
                expectedResultRole = SemanticRole.GROWING_WHEAT,
                successDescription = "The target plot is now growing wheat."
            )
        ),
        postconditions = listOf(SemanticPrecondition(SemanticRole.GROWING_WHEAT)),
        failureRecovery = "Ask the user to demonstrate the task again.",
        evidence = listOf(
            DemonstrationObservation(
                intent = "plant wheat",
                before = SceneObservation("before", 100, emptyList()),
                after = SceneObservation("after", 200, emptyList()),
                actionMeaning = AbstractAction.APPLY_TO_TARGET,
                targetRole = SemanticRole.EMPTY_PLOT,
                expectedResultRole = SemanticRole.GROWING_WHEAT,
                causalEvidence = "User-confirmed before and after observations.",
                confidence = 0.9f
            )
        ),
        createdAtMillis = 100,
        verifiedAtMillis = if (verified) 300 else null,
        confidence = if (verified) 0.9f else 0f
    )

    private fun scene(
        timestamp: Long = 1_000,
        includeRegion: Boolean = true,
        confidence: Float = 0.95f,
        role: SemanticRole = SemanticRole.EMPTY_PLOT
    ) = SceneObservation(
        sceneId = "current-farm-view",
        timestampMillis = timestamp,
        entities = listOf(
            SemanticEntity(
                id = "plot-current-17",
                role = role,
                observedRegion = if (includeRegion) NormalizedRegion(0.1f, 0.2f, 0.3f, 0.4f) else null,
                confidence = confidence
            )
        )
    )

    private val planner = SemanticSkillPlanner()

    @Test
    fun buildsTargetsFromFreshCurrentSceneRatherThanSavedCoordinates() {
        val result = planner.plan(skill(), scene(), nowMillis = 1_500)

        assertTrue(result is SemanticSkillPlanner.Result.Ready)
        val ready = result as SemanticSkillPlanner.Result.Ready
        assertEquals("current-farm-view", ready.sceneId)
        assertEquals("plot-current-17", ready.steps.single().targets.single().entityId)
        assertEquals(
            NormalizedRegion(0.1f, 0.2f, 0.3f, 0.4f),
            ready.steps.single().targets.single().region
        )
    }

    @Test
    fun rejectsUnverifiedSkill() {
        val result = planner.plan(skill(verified = false), scene(), 1_500)
        assertTrue(result is SemanticSkillPlanner.Result.Rejected)
    }

    @Test
    fun rejectsStaleScene() {
        val result = planner.plan(skill(), scene(timestamp = 100), nowMillis = 5_000)
        assertTrue(result is SemanticSkillPlanner.Result.Rejected)
    }

    @Test
    fun rejectsLowConfidenceTarget() {
        val result = planner.plan(skill(), scene(confidence = 0.4f), nowMillis = 1_500)
        assertTrue(result is SemanticSkillPlanner.Result.Rejected)
    }

    @Test
    fun rejectsMissingRequiredRole() {
        val result = planner.plan(
            skill(),
            scene(role = SemanticRole.GROWING_WHEAT),
            nowMillis = 1_500
        )
        assertTrue(result is SemanticSkillPlanner.Result.Rejected)
    }

    @Test
    fun rejectsTargetWithoutFreshVisualRegion() {
        val result = planner.plan(skill(), scene(includeRegion = false), nowMillis = 1_500)
        assertTrue(result is SemanticSkillPlanner.Result.Rejected)
    }

    @Test
    fun rejectsSceneTimestampInFuture() {
        val result = planner.plan(skill(), scene(timestamp = 2_000), nowMillis = 1_500)
        assertTrue(result is SemanticSkillPlanner.Result.Rejected)
    }
}
