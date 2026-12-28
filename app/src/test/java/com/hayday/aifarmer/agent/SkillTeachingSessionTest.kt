package com.hayday.aifarmer.agent

import org.junit.Assert.*
import org.junit.Test

class SkillTeachingSessionTest {
    private fun step(sequence: Int) = DemonstrationStep(
        sequence = sequence,
        action = DemonstratedAction.TAP,
        normalizedX = 0.5f,
        normalizedY = 0.5f,
        screenWidth = 1080,
        screenHeight = 2400,
        beforeState = "empty_plot",
        afterState = "seed_selector",
        elapsedMillis = sequence * 250L
    )

    @Test fun skillIsNotLearnedUntilReplayIsVerified() {
        val session = SkillTeachingSession()
        session.requestTeaching("plant_wheat", "plant wheat", "Plant wheat")
        session.beginRecording(1000)
        val pending = session.finishRecording(listOf(step(0), step(1)), 2000)
        assertTrue(pending is SkillTeachingState.AwaitingVerification)
        val learned = session.verifyReplay(true, 3000) as SkillTeachingState.Learned
        assertTrue(learned.skill.isVerified)
        assertEquals(1, learned.skill.successfulReplays)
    }

    @Test fun failedReplayRequestsMoreTeaching() {
        val session = SkillTeachingSession()
        session.requestTeaching("harvest_wheat", "harvest wheat", "Harvest wheat")
        session.beginRecording(100)
        session.finishRecording(listOf(step(0)), 500)
        val result = session.verifyReplay(false, 900)
        assertTrue(result is SkillTeachingState.NeedsMoreTeaching)
    }

    @Test(expected = IllegalStateException::class)
    fun cannotRecordWithoutTeachingRequest() {
        SkillTeachingSession().beginRecording(100)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsEmptyDemonstration() {
        val session = SkillTeachingSession()
        session.requestTeaching("plant_wheat", "plant wheat", "Plant wheat")
        session.beginRecording(100)
        session.finishRecording(emptyList(), 200)
    }
}
