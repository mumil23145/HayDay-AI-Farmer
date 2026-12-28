package com.hayday.aifarmer.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FarmAssistantChatTest {
    @Test fun understandsArabicTeachingAndFieldLabels() {
        assertEquals(FarmAssistantChat.Kind.START_TEACHING, FarmAssistantChat.interpret("ابدأ جلسة تعليم").kind)
        assertEquals(FarmAssistantChat.Kind.LABEL_EMPTY, FarmAssistantChat.interpret("هذا حقل فارغ").kind)
        assertEquals(FarmAssistantChat.Kind.LABEL_GROWING, FarmAssistantChat.interpret("هذا قمح نامٍ").kind)
        assertEquals(FarmAssistantChat.Kind.LABEL_RIPE, FarmAssistantChat.interpret("هذا قمح ناضج").kind)
        assertEquals(FarmAssistantChat.Kind.FINISH_TEACHING, FarmAssistantChat.interpret("أنهي التعليم").kind)
    }

    @Test fun understandsEnglishAndActionMarkers() {
        assertEquals(FarmAssistantChat.Kind.HELP, FarmAssistantChat.interpret("help").kind)
        assertEquals(FarmAssistantChat.Kind.MARK_START, FarmAssistantChat.interpret("mark start: plant wheat").kind)
        assertEquals(FarmAssistantChat.Kind.MARK_END, FarmAssistantChat.interpret("mark complete: plant wheat").kind)
        assertEquals(FarmAssistantChat.Kind.SAVE_FRAME, FarmAssistantChat.interpret("save screenshot").kind)
    }

    @Test fun unsupportedRequestsDoNotBecomeActions() {
        val reply = FarmAssistantChat.interpret("sell all my wheat")
        assertEquals(FarmAssistantChat.Kind.UNKNOWN, reply.kind)
        assertTrue(reply.message.contains("لم أفهم"))
    }
}
