package com.hayday.aifarmer.agent

/**
 * Conversational entry point for teaching and goal requests.
 *
 * This is a deterministic, offline dialogue/intent layer. It deliberately
 * reports what it can and cannot infer; it is not a generative language model.
 * Task plans are semantic proposals and never contain screen coordinates.
 */
class FarmConversationEngine(
    private val goalParser: FarmGoalParser = FarmGoalParser()
) {
    enum class Kind {
        HELP, START_TEACHING, FINISH_TEACHING, MARK_START, MARK_END,
        LABEL_EMPTY, LABEL_GROWING, LABEL_RIPE, REVIEW, SAVE_FRAME,
        PLAN_TASK, TEACHING_NOTE, CHECK_UNDERSTANDING, REPEAT_SKILL, CLARIFY, UNKNOWN
    }

    data class Reply(
        val kind: Kind,
        val message: String,
        val value: String = "",
        val goal: FarmGoal? = null
    )

    fun interpret(raw: String, teachingActive: Boolean = false): Reply {
        val text = normalizeArabic(raw.trim().lowercase())
        if (text.isBlank()) {
            return Reply(Kind.CLARIFY, "اكتب ما تريد تعليمي إياه أو المهمة التي تريد مني التخطيط لها.")
        }
        if (has(text, "هل فهمتني", "هل فهمت ما فعلته", "هل استوعبت", "did you understand", "do you understand me")) {
            return Reply(
                Kind.CHECK_UNDERSTANDING,
                if (teachingActive)
                    "سجلت إطارات وملاحظات أثناء العرض، لكن هذا لا يثبت أنني فهمت تسلسل الأفعال أو نتائجها. أحتاج مراجعة المشاهدات وربط كل فعل بحالة ما قبلها وما بعدها، ثم أعرض عليك ملخصاً لتؤكده."
                else
                    "لا توجد جلسة تعليم نشطة أراجعها الآن. ابدأ جلسة مشاهدة واعرض العملية أمامي أولاً."
            )
        }
        if (has(text, "كرر العملية", "أعد العملية", "اعمل مثلما فعلت", "نفذ ما علمتك", "repeat the process", "repeat what i did")) {
            return Reply(
                Kind.REPEAT_SKILL,
                "طلبت مني تكرار العملية. لكن تسجيل العرض وحده لا ينشئ مهارة قابلة للتنفيذ، كما أن اكتشاف الحقول والتحكم الفعلي باللعبة غير جاهزين بعد. لن ألمس اللعبة أو أخمّن النقرات. يجب أولاً تأكيد فهم الخطوات والتحقق من الرؤية، ثم إضافة تنفيذ آمن مع فحص النتيجة بعد كل خطوة."
            )
        }
        if (has(text, "مساعدة", "help", "ماذا تستطيع")) {
            return Reply(
                Kind.HELP,
                "يمكنك أن تشرح لي مهمة تريد تعليمي إياها، أو تعرض عليّ طريقة تنفيذها وتكتب ما يحدث. " +
                    "يمكنني حالياً تسجيل جلسة التعليم والملاحظات، وفهم أوامر زراعة القمح وحصاده وتحويلها إلى خطة مبدئية. " +
                    "لا أستطيع بعد تنفيذ اللعب أو الادعاء بأنني تعلمت مهارة من دون التحقق من نتائجها."
            )
        }
        if (has(text, "أنهي التعليم", "انهى التعليم", "انهاء الجلسة", "إنهاء الجلسة",
                "انهي الجلسة", "finish teaching", "stop teaching", "finish demonstration")) {
            return Reply(Kind.FINISH_TEACHING, "سأنهي جلسة التعليم الحالية وأحتفظ بالأدلة والملاحظات المسجلة.")
        }

        val teachingPrefix = listOf(
            "علمني كيف", "علّمني كيف", "اريد ان اعلمك", "أريد أن أعلمك",
            "سأعلمك", "ساعلمك", "راقبني", "شاهد كيف", "راقب كيف", "تعلم مني",
            "teach you how to", "let me teach you", "watch how i"
        ).firstOrNull { text.startsWith(it) }
        if (teachingPrefix != null) {
            val skill = raw.drop(teachingPrefix.length).trim().trimStart(':', '،', ' ')
            return Reply(
                Kind.START_TEACHING,
                if (skill.isBlank()) "سأبدأ وضع التعليم. اشرح لي المهارة التي تريد عرضها."
                else "فهمت أنك تريد تعليمي: «$skill». سأبدأ جلسة مشاهدة لتعرضها أمامي. بعد ذلك سأعيد صياغة ما فهمته لتصححه قبل اعتماد المهارة.",
                skill.ifBlank { "مهارة جديدة" }
            )
        }
        if (has(text, "ابدأ التعليم", "ابدأ جلسة", "بدء التعليم", "start teaching", "begin teaching")) {
            val skill = raw.substringAfter(':', "").trim()
            return Reply(Kind.START_TEACHING, "سأبدأ جلسة التعليم. نفّذ المهارة واشرح لي هدف كل خطوة.", skill.ifBlank { "مهارة جديدة" })
        }
        if (has(text, "بداية الفعل", "ابدأ تسجيل الفعل", "mark start", "begin action")) {
            return Reply(Kind.MARK_START, "سأسجل بداية المرحلة التي وصفتها.", raw.substringAfter(':', "").trim())
        }
        if (has(text, "نهاية الفعل", "أكمل الفعل", "اكمل الفعل", "mark complete", "mark end", "end action")) {
            return Reply(Kind.MARK_END, "سأسجل نهاية المرحلة التي وصفتها.", raw.substringAfter(':', "").trim())
        }
        if (has(text, "حقل فارغ", "الحقل فارغ", "أرض فارغة", "ارض فارغة", "empty plot", "empty field")) {
            return Reply(Kind.LABEL_EMPTY, "سأربط وصف «حقل فارغ» بالإطار الحالي. هذا وصف تعليمي يحتاج مراجعتك، وليس اكتشافاً آلياً مؤكداً.")
        }
        if (has(text, "قمح نام", "القمح نام", "قمح ينمو", "قمح نامٍ", "growing wheat", "wheat growing")) {
            return Reply(Kind.LABEL_GROWING, "سأربط وصف «قمح نامٍ» بالإطار الحالي. سأتعامل معه كحالة مختلفة عن الحقل الفارغ والقمح الناضج.")
        }
        if (has(text, "قمح ناضج", "القمح ناضج", "جاهز للحصاد", "ripe wheat", "wheat ripe")) {
            return Reply(Kind.LABEL_RIPE, "سأربط وصف «قمح ناضج» بالإطار الحالي، باعتباره الحالة التي تسمح بالتفكير في الحصاد.")
        }
        if (has(text, "راجع", "مراجعة", "حالة الجلسة", "review", "session status")) {
            return Reply(Kind.REVIEW, "سأعرض حالة جلسة التعليم الحالية.")
        }
        if (has(text, "احفظ صورة", "التقط صورة", "save screenshot", "capture screenshot")) {
            return Reply(Kind.SAVE_FRAME, "سأطلب حفظ الإطار التالي من بث الشاشة.")
        }

        // During an explicit teaching session, natural-language narration is evidence
        // for the demonstrated skill, not a new command to plan. Explicit controls
        // and field labels above still retain their dedicated intents.
        if (teachingActive && !isQuestionLike(raw, text)) {
            return Reply(
                Kind.TEACHING_NOTE,
                "سأحفظ شرحك مرتبطاً بالإطار الحالي. لم أعتبره قاعدة مؤكدة بعد؛ سأحتاج إلى مراجعته مع المشاهدات وطلب تأكيدك.",
                raw.trim()
            )
        }

        val parsed = goalParser.parse(raw)
        if (parsed.goal != null) {
            return Reply(Kind.PLAN_TASK, buildPlan(parsed.goal), goal = parsed.goal)
        }
        if (parsed.requiresClarification && isTaskLike(text)) {
            val message = when {
                containsSellingIntent(text) ->
                    "فهمت أنك تشير إلى البيع أو المتجر، لكن هذه العملية لم تُدعَم بعد. لم أضع خطة تنفيذ لها. علّمني أولاً كيف تتم عملية البيع."
                has(text, "ازرع", "زراعة", "بذر", "plant", "sow") && !has(text, "قمح", "wheat") ->
                    "فهمت أنك تريد الزراعة، لكن أحتاج معرفة المحصول. القمح هو المحصول الوحيد المحدد في الخطة الحالية."
                else -> parsed.message
            }
            return Reply(Kind.CLARIFY, message)
        }
        return Reply(
            Kind.UNKNOWN,
            "لم أحدد بعد ما تريد تعليمي إياه. اشرح الهدف بكلماتك، مثل: «علمني كيف أزرع القمح»، " +
                "أو اطلب مهمة مدعومة مثل: «ازرع القمح في الحقول الفارغة». لن أنفذ أي إجراء بناءً على تخمين."
        )
    }

    private fun buildPlan(goal: FarmGoal): String {
        val steps = when (goal) {
            FarmGoal.HARVEST_RIPE_WHEAT -> listOf(
                "1. تحديد الحقول التي ثبت أنها تحتوي على قمح ناضج.",
                "2. استبعاد الحقول الفارغة والقمح الذي ما زال ينمو.",
                "3. اقتراح حصاد الحقول الناضجة فقط."
            )
            FarmGoal.PLANT_EMPTY_PLOTS_WITH_WHEAT -> listOf(
                "1. تحديد الحقول التي ثبت أنها فارغة.",
                "2. استبعاد الحقول المزروعة أو الناضجة.",
                "3. اقتراح زراعة القمح في الحقول الفارغة فقط."
            )
            FarmGoal.HARVEST_THEN_PLANT -> listOf(
                "1. تحديد القمح الناضج وحصاده أولاً.",
                "2. إعادة تقييم حالة الحقول بعد الحصاد.",
                "3. زراعة القمح في الحقول الفارغة فقط.",
                "4. ترك القمح النامي دون لمس."
            )
        }
        return "فهمت الهدف: " + goalArabicName(goal) + ".\nالخطة المبدئية:\n" +
            steps.joinToString("\n") +
            "\n\nهذه خطة منطقية وليست تنفيذاً. أحتاج مشاهدات حقول موثوقة والتحقق من كل نتيجة قبل السماح بأي تحكم باللعبة."
    }

    private fun goalArabicName(goal: FarmGoal): String = when (goal) {
        FarmGoal.HARVEST_RIPE_WHEAT -> "حصاد القمح الناضج"
        FarmGoal.PLANT_EMPTY_PLOTS_WITH_WHEAT -> "زراعة القمح في الحقول الفارغة"
        FarmGoal.HARVEST_THEN_PLANT -> "حصاد القمح الناضج ثم زراعة الحقول الفارغة"
    }

    /**
     * During demonstration, preserve explanatory statements as teaching evidence,
     * but let natural questions reach the same general-purpose reasoning provider.
     */
    private fun isQuestionLike(raw: String, normalized: String): Boolean {
        if (raw.contains('?') || raw.contains('؟')) return true
        return has(
            normalized,
            "ماذا", "لماذا", "كيف", "هل", "كم", "متى", "اين", "من ",
            "what ", "why ", "how ", "when ", "where ", "who ", "can you ",
            "could you ", "explain ", "tell me "
        )
    }

    private fun isTaskLike(text: String): Boolean =
        has(text, "احصد", "حصاد", "اجمع", "ازرع", "زراعة", "بذر",
            "harvest", "collect", "plant", "sow") || containsSellingIntent(text)

    private fun containsSellingIntent(text: String): Boolean {
        if (has(text, "بيع", "المتجر", "السوق", "sell", "sale", "shop", "store")) return true
        return text.split(" ").map { it.trim('،', ',', '.', ':', '!', '؟', '?', '(', ')') }.any { it == "بع" || it == "وبع" }
    }

    private fun normalizeArabic(value: String): String =
        value.replace(Regex("[\\u064B-\\u065F\\u0670]"), "")
            .replace('أ', 'ا').replace('إ', 'ا').replace('آ', 'ا')
            .replace('ى', 'ي')

    private fun has(text: String, vararg phrases: String): Boolean =
        phrases.any { text.contains(it) }
}
