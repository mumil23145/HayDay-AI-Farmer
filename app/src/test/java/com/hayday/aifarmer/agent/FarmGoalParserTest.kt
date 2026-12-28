package com.hayday.aifarmer.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FarmGoalParserTest {
    private val parser = FarmGoalParser()

    @Test
    fun parsesArabicPlantWheatRequest() {
        val result = parser.parse("ازرع كل الحقول قمحاً")
        assertEquals(FarmGoal.PLANT_EMPTY_PLOTS_WITH_WHEAT, result.goal)
        assertEquals("wheat", result.crop)
        assertFalse(result.requiresClarification)
    }

    @Test
    fun parsesEnglishHarvestThenPlantRequest() {
        val result = parser.parse("Harvest ripe wheat and plant wheat in empty plots")
        assertEquals(FarmGoal.HARVEST_THEN_PLANT, result.goal)
        assertFalse(result.requiresClarification)
    }

    @Test
    fun asksForCropWhenPlantingRequestOmitsCrop() {
        val result = parser.parse("ازرع الحقول الفارغة")
        assertTrue(result.requiresClarification)
        assertEquals(null, result.goal)
    }

    @Test
    fun rejectsCombinedHarvestAndUnsupportedSellingCommandInsteadOfPartiallyParsingIt() {
        val result = parser.parse("احصد القمح وبع الفائض")
        assertTrue(result.requiresClarification)
        assertEquals(null, result.goal)
        assertTrue(result.message.contains("Selling"))
    }

    @Test
    fun asksForClarificationOnArabicNegatedHarvestCommand() {
        val result = parser.parse("لا تحصد القمح")
        assertTrue(result.requiresClarification)
        assertEquals(null, result.goal)
    }

    @Test
    fun asksForClarificationOnEnglishNegatedPlantCommand() {
        val result = parser.parse("do not plant wheat")
        assertTrue(result.requiresClarification)
        assertEquals(null, result.goal)
    }

    @Test
    fun rejectsUnrecognizedOrEmptyCommands() {
        assertTrue(parser.parse("").requiresClarification)
        assertTrue(parser.parse("open the shop and sell items").requiresClarification)
    }
}
