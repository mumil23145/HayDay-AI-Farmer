package com.hayday.aifarmer.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SemanticSkillMatcherTest {
    private fun skill(
        id: String,
        intent: String,
        name: String,
        verified: Boolean = true
    ) = SemanticSkill(
        id = id,
        intent = intent,
        displayName = name,
        goalPredicate = "Goal for $name",
        preconditions = emptyList(),
        steps = listOf(AbstractSkillStep(
            action = AbstractAction.WAIT_FOR_STATE_CHANGE,
            targetRole = null,
            preconditions = emptyList(),
            expectedResultRole = null,
            successDescription = "Observed expected result"
        )),
        postconditions = emptyList(),
        failureRecovery = "Ask the user to teach the skill again.",
        evidence = listOf(DemonstrationObservation(
            intent = intent,
            before = SceneObservation("before", 1, emptyList()),
            after = SceneObservation("after", 2, emptyList()),
            actionMeaning = AbstractAction.WAIT_FOR_STATE_CHANGE,
            targetRole = null,
            expectedResultRole = null,
            causalEvidence = "User-confirmed demonstration evidence",
            confidence = 0.9f
        )),
        createdAtMillis = 1,
        verifiedAtMillis = if (verified) 2 else null,
        confidence = if (verified) 0.9f else 0f
    )

    @Test
    fun matchesIntentIgnoringCaseAndPunctuation() {
        val expected = skill("plant-wheat", "plant wheat", "Plant Wheat")
        assertEquals(
            expected,
            SemanticSkillMatcher.findUniqueMatch(listOf(expected), "  PLANT-wheat! ")
        )
    }

    @Test
    fun matchesDisplayNameWhenIntentPhraseDiffers() {
        val expected = skill("plant-wheat", "plant crop wheat", "Plant Wheat")
        assertEquals(
            expected,
            SemanticSkillMatcher.findUniqueMatch(listOf(expected), "plant wheat")
        )
    }

    @Test
    fun ignoresUnverifiedSkills() {
        assertNull(
            SemanticSkillMatcher.findUniqueMatch(
                listOf(skill("draft", "plant wheat", "Plant Wheat", verified = false)),
                "plant wheat"
            )
        )
    }

    @Test
    fun rejectsAmbiguousMatchesInsteadOfGuessing() {
        val first = skill("plant-wheat-a", "plant wheat", "Plant Wheat")
        val second = skill("plant-wheat-b", "plant seeds", "Plant Wheat")
        assertNull(SemanticSkillMatcher.findUniqueMatch(listOf(first, second), "plant wheat"))
    }

    @Test
    fun rejectsBlankOrUnmatchedRequests() {
        val known = skill("plant-wheat", "plant wheat", "Plant Wheat")
        assertNull(SemanticSkillMatcher.findUniqueMatch(listOf(known), "  "))
        assertNull(SemanticSkillMatcher.findUniqueMatch(listOf(known), "harvest wheat"))
    }
}
