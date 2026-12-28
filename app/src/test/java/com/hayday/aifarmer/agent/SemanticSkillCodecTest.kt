package com.hayday.aifarmer.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SemanticSkillCodecTest {
    private fun sampleSkill(): SemanticSkill {
        val before = SceneObservation(
            "scene-before", 100,
            listOf(SemanticEntity(
                id = "plot-1",
                role = SemanticRole.EMPTY_PLOT,
                visualAttributes = mapOf("texture" to "brown", "shape" to "diamond"),
                observedRegion = NormalizedRegion(0.1f, 0.2f, 0.3f, 0.4f),
                confidence = 0.93f
            )),
            setOf("near:road")
        )
        val after = SceneObservation(
            "scene-after", 300,
            listOf(SemanticEntity(
                id = "plot-1", role = SemanticRole.GROWING_WHEAT,
                visualAttributes = mapOf("crop" to "wheat"), confidence = 0.89f
            ))
        )
        val evidence = DemonstrationObservation(
            intent = "plant wheat",
            before = before,
            after = after,
            actionMeaning = AbstractAction.APPLY_TO_TARGET,
            targetRole = SemanticRole.EMPTY_PLOT,
            expectedResultRole = SemanticRole.GROWING_WHEAT,
            causalEvidence = "The same tracked plot changed state after the demonstrated sequence.",
            confidence = 0.87f,
            observedInputHint = "user interaction occurred during interval"
        )
        return SemanticSkill(
            id = "plant-wheat",
            intent = "plant wheat",
            displayName = "Plant wheat",
            goalPredicate = "All selected empty plots become growing wheat",
            preconditions = listOf(SemanticPrecondition(SemanticRole.EMPTY_PLOT, 0.8f)),
            steps = listOf(AbstractSkillStep(
                AbstractAction.APPLY_TO_TARGET,
                SemanticRole.EMPTY_PLOT,
                listOf(SemanticPrecondition(SemanticRole.EMPTY_PLOT)),
                SemanticRole.GROWING_WHEAT,
                "The selected plot is observed as growing wheat"
            )),
            postconditions = listOf(SemanticPrecondition(SemanticRole.GROWING_WHEAT, 0.8f)),
            failureRecovery = "Ask the user to demonstrate again if the seed option or result is uncertain.",
            evidence = listOf(evidence),
            createdAtMillis = 100,
            verifiedAtMillis = 500,
            confidence = 0.84f
        )
    }

    @Test
    fun roundTripsAllSemanticSkillFields() {
        val original = sampleSkill()
        val decoded = SemanticSkillCodec.decode(SemanticSkillCodec.encode(listOf(original))).single()
        assertEquals(original, decoded)
    }

    @Test
    fun supportsEmptyArchives() {
        assertTrue(SemanticSkillCodec.decode(SemanticSkillCodec.encode(emptyList())).isEmpty())
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsInvalidArchiveHeader() {
        SemanticSkillCodec.decode(byteArrayOf(1, 2, 3, 4))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsDuplicateSkillIds() {
        val skill = sampleSkill()
        SemanticSkillCodec.encode(listOf(skill, skill))
    }

    @Test
    fun preservesUnverifiedDraftStatus() {
        val draft = sampleSkill().copy(verifiedAtMillis = null, confidence = 0f)
        val decoded = SemanticSkillCodec.decode(SemanticSkillCodec.encode(listOf(draft))).single()
        assertNull(decoded.verifiedAtMillis)
        assertEquals(0f, decoded.confidence)
    }
}
