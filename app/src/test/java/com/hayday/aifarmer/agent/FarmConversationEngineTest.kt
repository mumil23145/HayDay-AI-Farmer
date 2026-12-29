package com.hayday.aifarmer.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FarmConversationEngineTest {
    private val engine = FarmConversationEngine()

    @Test
    fun startsDemonstrationWhenUserSaysTeachMeHow() {
        val reply = engine.interpret("علمني كيف أزرع القمح")

        assertEquals(FarmConversationEngine.Kind.START_TEACHING, reply.kind)
        assertTrue(reply.value.contains("أزرع القمح"))
        assertTrue(reply.message.contains("جلسة مشاهدة"))
    }

    @Test
    fun turnsArabicTaskRequestIntoAnExplainablePlan() {
        val reply = engine.interpret("ازرع القمح في الحقول الفارغة")

        assertEquals(FarmConversationEngine.Kind.PLAN_TASK, reply.kind)
        assertEquals(FarmGoal.PLANT_EMPTY_PLOTS_WITH_WHEAT, reply.goal)
        assertTrue(reply.message.contains("الحقول التي ثبت أنها فارغة"))
        assertTrue(reply.message.contains("ليست تنفيذاً"))
    }

    @Test
    fun plansHarvestBeforeReplantingAndProtectsGrowingWheat() {
        val reply = engine.interpret("احصد القمح الناضج ثم ازرع القمح")

        assertEquals(FarmConversationEngine.Kind.PLAN_TASK, reply.kind)
        assertEquals(FarmGoal.HARVEST_THEN_PLANT, reply.goal)
        assertTrue(reply.message.indexOf("حصاده أولاً") < reply.message.indexOf("زراعة القمح"))
        assertTrue(reply.message.contains("ترك القمح النامي دون لمس"))
    }

    @Test
    fun recognizesArabicHamzaFormsInTaskCommands() {
        val harvest = engine.interpret("أحصد القمح الناضج")
        val plant = engine.interpret("أزرع القمح في الحقول الفارغة")

        assertEquals(FarmConversationEngine.Kind.PLAN_TASK, harvest.kind)
        assertEquals(FarmGoal.HARVEST_RIPE_WHEAT, harvest.goal)
        assertEquals(FarmConversationEngine.Kind.PLAN_TASK, plant.kind)
        assertEquals(FarmGoal.PLANT_EMPTY_PLOTS_WITH_WHEAT, plant.goal)
    }

    @Test
    fun doesNotMistakeArabicAfterForSelling() {
        val reply = engine.interpret("ازرع القمح بعد الحصاد")

        assertEquals(FarmConversationEngine.Kind.PLAN_TASK, reply.kind)
        assertEquals(FarmGoal.HARVEST_THEN_PLANT, reply.goal)
    }

    @Test
    fun asksForCropWhenArabicHamzaFormOmitsCrop() {
        val reply = engine.interpret("أزرع الحقول الفارغة")

        assertEquals(FarmConversationEngine.Kind.CLARIFY, reply.kind)
        assertTrue(reply.message.contains("معرفة المحصول"))
    }

    @Test
    fun doesNotPretendUnsupportedSellingIsReady() {
        val reply = engine.interpret("احصد القمح وبع المحصول للزوار")

        assertEquals(FarmConversationEngine.Kind.CLARIFY, reply.kind)
        assertTrue(reply.message.contains("لم تُدعَم بعد"))
        assertTrue(reply.message.contains("لم أضع خطة تنفيذ لها"))
    }

    @Test
    fun requestsCropClarificationInsteadOfGuessing() {
        val reply = engine.interpret("ازرع الحقول الفارغة")

        assertEquals(FarmConversationEngine.Kind.CLARIFY, reply.kind)
        assertTrue(reply.message.contains("معرفة المحصول"))
    }

    @Test
    fun retainsManualFieldTeachingLabels() {
        assertEquals(FarmConversationEngine.Kind.LABEL_EMPTY, engine.interpret("هذا حقل فارغ").kind)
        assertEquals(FarmConversationEngine.Kind.LABEL_GROWING, engine.interpret("هذا قمح نامٍ").kind)
        assertEquals(FarmConversationEngine.Kind.LABEL_RIPE, engine.interpret("هذا قمح ناضج").kind)
    }

    @Test
    fun savesFreeFormExplanationOnlyInsideAnActiveTeachingSession() {
        val text = "بعد أن ينضج القمح أحصده ثم أزرع الحقل مرة أخرى"

        val duringTeaching = engine.interpret(text, teachingActive = true)
        val outsideTeaching = engine.interpret(text, teachingActive = false)

        assertEquals(FarmConversationEngine.Kind.TEACHING_NOTE, duringTeaching.kind)
        assertEquals(text, duringTeaching.value)
        assertTrue(duringTeaching.message.contains("لم أعتبره قاعدة مؤكدة"))
        assertTrue(outsideTeaching.kind != FarmConversationEngine.Kind.TEACHING_NOTE)
    }

    @Test
    fun generalQuestionsDuringTeachingAreNotCapturedAsTeachingNotes() {
        val reply = engine.interpret("لماذا يحتاج القمح إلى الماء؟", teachingActive = true)

        assertEquals(FarmConversationEngine.Kind.UNKNOWN, reply.kind)
    }

    @Test
    fun understandingCheckDoesNotClaimThatCapturedFramesProveUnderstanding() {
        val reply = engine.interpret("هل فهمتني؟", teachingActive = true)

        assertEquals(FarmConversationEngine.Kind.CHECK_UNDERSTANDING, reply.kind)
        assertTrue(reply.message.contains("لا يثبت أنني فهمت"))
        assertTrue(reply.message.contains("لتؤكده"))
    }

    @Test
    fun repeatRequestDoesNotPretendThatTeachingCanAlreadyBeExecuted() {
        val reply = engine.interpret("كرر العملية")

        assertEquals(FarmConversationEngine.Kind.REPEAT_SKILL, reply.kind)
        assertTrue(reply.message.contains("لا ينشئ مهارة قابلة للتنفيذ"))
        assertTrue(reply.message.contains("لن ألمس اللعبة"))
    }

    @Test
    fun unknownRequestsDoNotProduceAnAction() {
        val reply = engine.interpret("افعل شيئاً في المزرعة")

        assertEquals(FarmConversationEngine.Kind.UNKNOWN, reply.kind)
        assertTrue(reply.message.contains("لن أنفذ أي إجراء"))
    }
}
