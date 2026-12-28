package com.hayday.aifarmer.agent

/** Deterministic in-game chat intents. This is a local command interpreter, not an LLM. */
internal object FarmAssistantChat {
    enum class Kind { HELP, START_TEACHING, FINISH_TEACHING, MARK_START, MARK_END, LABEL_EMPTY, LABEL_GROWING, LABEL_RIPE, REVIEW, SAVE_FRAME, UNKNOWN }
    data class Reply(val kind: Kind, val value: String = "", val message: String)

    fun interpret(raw: String): Reply {
        val text = raw.trim().lowercase()
        if (text.isBlank()) return Reply(Kind.UNKNOWN, message = "اكتب ما تريد تعليمه أو تنفيذه.")
        if (has(text, "help", "مساعدة", "ماذا تستطيع")) return Reply(
            Kind.HELP, message = "أستطيع بدء/إنهاء جلسة تعليم، تسجيل بداية/نهاية فعل، وحفظ وصف للحقل: فارغ أو قمح نامٍ أو قمح ناضج. لا أزرع أو أحصد تلقائياً حالياً."
        )
        if (has(text, "start teaching", "begin teaching", "ابدأ التعليم", "ابدأ جلسة")) return Reply(
            Kind.START_TEACHING, value = raw.substringAfterLast(":", "").trim(),
            message = "سأبدأ جلسة تعليم وأحفظ الإطارات أثناء اللعب."
        )
        if (has(text, "finish teaching", "stop teaching", "انهي التعليم", "أنهي التعليم", "انهاء الجلسة", "إنهاء الجلسة", "أنهي التعليم")) return Reply(
            Kind.FINISH_TEACHING, message = "سأنهي جلسة التعليم الحالية."
        )
        if (has(text, "mark start", "begin action", "بداية الفعل", "ابدأ تسجيل الفعل")) return Reply(
            Kind.MARK_START, value = raw.substringAfter(":", "").trim(), message = "سأسجل علامة بداية للفعل."
        )
        if (has(text, "mark complete", "mark end", "end action", "نهاية الفعل", "اكمل الفعل", "أكمل الفعل")) return Reply(
            Kind.MARK_END, value = raw.substringAfter(":", "").trim(), message = "سأسجل علامة نهاية للفعل."
        )
        if (has(text, "empty plot", "empty field", "حقل فارغ", "أرض فارغة", "ارض فارغة")) return Reply(
            Kind.LABEL_EMPTY, message = "سأحفظ وصفك: الحقل فارغ، مرتبطاً بالإطار الحالي. راجع الوصف لاحقاً قبل استخدامه كتسمية تدريب."
        )
        if (has(text, "growing wheat", "wheat growing", "قمح نام", "القمح نام", "قمح ينمو")) return Reply(
            Kind.LABEL_GROWING, message = "سأحفظ وصفك: قمح نامٍ، مرتبطاً بالإطار الحالي. راجع الوصف لاحقاً قبل استخدامه كتسمية تدريب."
        )
        if (has(text, "ripe wheat", "wheat ripe", "قمح ناضج", "القمح ناضج", "جاهز للحصاد")) return Reply(
            Kind.LABEL_RIPE, message = "سأحفظ وصفك: قمح ناضج، مرتبطاً بالإطار الحالي. راجع الوصف لاحقاً قبل استخدامه كتسمية تدريب."
        )
        if (has(text, "review", "راجع", "مراجعة", "حالة الجلسة")) return Reply(
            Kind.REVIEW, message = "سأعرض حالة جلسة التعليم الحالية."
        )
        if (has(text, "save screenshot", "capture screenshot", "احفظ صورة", "التقط صورة")) return Reply(
            Kind.SAVE_FRAME, message = "سأحفظ الإطار التالي من بث الشاشة."
        )
        return Reply(Kind.UNKNOWN, message = "لم أفهم الطلب بعد. اكتب «مساعدة» لعرض الأوامر المتاحة. لم يتم تنفيذ أي إجراء.")
    }

    private fun has(text: String, vararg phrases: String) = phrases.any { text.contains(it) }
}
