package com.hayday.aifarmer.ai

import android.content.Context
import android.util.Base64
import com.hayday.aifarmer.agent.AgentUnderstandingKind
import com.hayday.aifarmer.agent.MultimodalAnalysisRequest
import com.hayday.aifarmer.agent.MultimodalAnalysisResponse
import com.hayday.aifarmer.agent.MultimodalProvider
import com.hayday.aifarmer.agent.DetectedWheatPlot
import com.hayday.aifarmer.agent.WheatPlotState
import org.json.JSONArray
import org.json.JSONObject
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/**
 * Multimodal ChatGPT provider backed by the user's authorized ChatGPT plan.
 *
 * Sends the latest user-selected screenshot and short local conversation history
 * to the public Responses API. Requests are streamed to completion and use
 * store=false; no game action is executed by this class.
 */
class ChatGptVisionProvider(
    context: Context,
    private val auth: ChatGptPlanAuth = ChatGptPlanAuth(context)
) : MultimodalProvider {

    data class AvailableModel(val slug: String, val displayName: String)

    private val preferences = context.applicationContext
        .getSharedPreferences("chatgpt_vision_settings", Context.MODE_PRIVATE)
    private val history = ArrayDeque<Pair<String, String>>()
    private var cachedModels: List<AvailableModel>? = null

    @Synchronized
    fun listModels(): List<AvailableModel> {
        cachedModels?.let { return it }
        val session = auth.validSession()
        val connection = URL(MODELS_ENDPOINT).openConnection() as HttpsURLConnection
        connection.connectTimeout = NETWORK_TIMEOUT_MS
        connection.readTimeout = NETWORK_TIMEOUT_MS
        connection.setRequestProperty("Authorization", "Bearer ${session.accessToken}")
        val status = connection.responseCode
        val body = (if (status in 200..299) connection.inputStream else connection.errorStream)
            ?.bufferedReader()?.use { it.readText() }.orEmpty()
        connection.disconnect()
        if (status !in 200..299) throw IllegalStateException(apiError(status, body))
        val json = JSONObject(body)
        val models = json.optJSONArray("models") ?: json.optJSONArray("data") ?: JSONArray()
        val result = (0 until models.length()).mapNotNull { index ->
            val item = models.optJSONObject(index) ?: return@mapNotNull null
            if (item.has("visibility") && item.optString("visibility") != "list") return@mapNotNull null
            val slug = item.optString("slug", item.optString("id"))
            if (slug.isBlank()) null else AvailableModel(slug, item.optString("display_name", slug))
        }
        require(result.isNotEmpty()) { "No models are currently available to this ChatGPT account." }
        cachedModels = result
        return result
    }

    @Synchronized
    override fun analyze(request: MultimodalAnalysisRequest): MultimodalAnalysisResponse {
        val frame = request.frame
        require(frame == null || frame.imageBytes.isNotEmpty()) { "The captured screenshot is empty." }
        val session = auth.validSession()
        val model = preferences.getString(SELECTED_MODEL, null)
            ?.takeIf { selected -> listModels().any { it.slug == selected } }
            ?: listModels().first().slug
        val input = JSONArray()

        history.forEach { (role, text) ->
            input.put(JSONObject().put("role", role).put("content", text))
        }

        val memoryContext = request.knownSkills.take(12).joinToString("\n") { "- $it" }
        val dimensions = if (frame != null && frame.width > 0 && frame.height > 0)
            "\nأبعاد لقطة الشاشة: ${frame.width}×${frame.height} بكسل." else ""
        val imageNote = if (frame == null)
            "\nلا توجد لقطة شاشة مرفقة لهذا الطلب؛ أجب اعتماداً على المحادثة والمعرفة المتاحة ولا تستنتج أي شيء عن شاشة اللعبة."
        else ""
        val localNow = java.time.ZonedDateTime.now()
        val liveContext = "\n\nوقت وتاريخ الجهاز المحلي الآن: " +
            localNow.format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss z")) +
            "؛ المنطقة الزمنية: " + localNow.zone.id +
            ". استخدم هذه المعلومة للإجابة عن أسئلة الوقت والتاريخ."
        val prompt = request.userMessage + dimensions + imageNote + liveContext + if (memoryContext.isBlank()) "" else
            "\n\nسياق ومهارات سابقة أكدها المستخدم (استفد منها عند الحاجة، لكنها ليست بديلاً عن التفكير أو فحص لقطة الشاشة الحالية):\n" + memoryContext
        val content = JSONArray()
            .put(JSONObject().put("type", "input_text").put("text", prompt))
        if (frame != null) {
            val imageData = "data:${frame.mimeType};base64," +
                Base64.encodeToString(frame.imageBytes, Base64.NO_WRAP)
            content.put(JSONObject().put("type", "input_image").put("image_url", imageData).put("detail", "high"))
        }
        input.put(JSONObject().put("role", "user").put("content", content))

        val body = JSONObject()
            .put("model", model)
            .put("instructions", SYSTEM_INSTRUCTIONS)
            .put("input", input)
            .put("store", false)
            .put("stream", true)
            .put("max_output_tokens", 1800)

        val answer = streamResponse(session.accessToken, body)
        val parsed = parseAgentResponse(answer)
        history.addLast("user" to request.userMessage)
        history.addLast("assistant" to answer)
        while (history.size > MAX_HISTORY_MESSAGES) history.removeFirst()
        return parsed
    }

    @Synchronized
    fun clearConversation() {
        history.clear()
    }

    fun selectModel(slug: String) {
        require(slug.isNotBlank())
        require(listModels().any { it.slug == slug }) { "That model is not available to this ChatGPT account." }
        preferences.edit().putString(SELECTED_MODEL, slug).apply()
    }

    private fun streamResponse(accessToken: String, body: JSONObject): String {
        val connection = URL(RESPONSES_ENDPOINT).openConnection() as HttpsURLConnection
        connection.requestMethod = "POST"
        connection.connectTimeout = NETWORK_TIMEOUT_MS
        connection.readTimeout = STREAM_TIMEOUT_MS
        connection.doOutput = true
        connection.setRequestProperty("Authorization", "Bearer $accessToken")
        connection.setRequestProperty("Content-Type", "application/json")
        connection.setRequestProperty("Accept", "text/event-stream")
        connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }

        val status = connection.responseCode
        if (status !in 200..299) {
            val errorBody = connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
            connection.disconnect()
            throw IllegalStateException(apiError(status, errorBody))
        }

        val output = StringBuilder()
        var completed = false
        try {
            connection.inputStream.bufferedReader().use { reader ->
                var line: String?
                while (true) {
                    line = reader.readLine() ?: break
                    if (!line!!.startsWith("data:")) continue
                    val data = line!!.removePrefix("data:").trim()
                    if (data.isBlank() || data == "[DONE]") continue
                    val event = JSONObject(data)
                    when (event.optString("type")) {
                        "response.output_text.delta" -> output.append(event.optString("delta"))
                        "response.completed" -> completed = true
                        "response.failed", "response.incomplete", "error" -> {
                            val response = event.optJSONObject("response")
                            val error = response?.optJSONObject("error") ?: event.optJSONObject("error")
                            throw IllegalStateException(
                                error?.optString("message") ?: "ChatGPT did not complete the response."
                            )
                        }
                    }
                }
            }
        } finally {
            connection.disconnect()
        }
        check(completed) { "The ChatGPT response stream ended before response.completed." }
        return output.toString().trim().also { check(it.isNotBlank()) { "ChatGPT returned an empty response." } }
    }

    private fun parseAgentResponse(text: String): MultimodalAnalysisResponse {
        val jsonText = text.trim().removePrefix("```json").removePrefix("```")
            .removeSuffix("```").trim()
        val json = try { JSONObject(jsonText) } catch (_: Exception) {
            return MultimodalAnalysisResponse(
                kind = AgentUnderstandingKind.UNCERTAIN,
                interpretation = text,
                confidence = 0.0,
                clarificationQuestion = "لم أستطع قراءة صيغة التحليل المنظمة. هل يمكنك توضيح ما تريدني أن أركز عليه؟"
            )
        }
        val kind = when (json.optString("kind").uppercase()) {
            "CLARIFICATION" -> AgentUnderstandingKind.CLARIFICATION
            "UNSUPPORTED" -> AgentUnderstandingKind.UNSUPPORTED
            "UNCERTAIN" -> AgentUnderstandingKind.UNCERTAIN
            else -> AgentUnderstandingKind.INTERPRETATION
        }
        val actionsJson = json.optJSONArray("actions") ?: JSONArray()
        val actions = (0 until actionsJson.length()).mapNotNull { index ->
            val item = actionsJson.optJSONObject(index) ?: return@mapNotNull null
            val type = when (item.optString("type").uppercase()) {
                "TAP" -> com.hayday.aifarmer.agent.ProposedGestureType.TAP
                "SWIPE" -> com.hayday.aifarmer.agent.ProposedGestureType.SWIPE
                else -> return@mapNotNull null
            }
            if (!item.has("x") || !item.has("y")) return@mapNotNull null
            val x = item.optInt("x", -1)
            val y = item.optInt("y", -1)
            val endX = item.optInt("end_x", -1).takeIf { it >= 0 }
            val endY = item.optInt("end_y", -1).takeIf { it >= 0 }
            if (type == com.hayday.aifarmer.agent.ProposedGestureType.SWIPE &&
                (endX == null || endY == null)) return@mapNotNull null
            com.hayday.aifarmer.agent.ProposedGameGesture(
                type = type,
                x = x,
                y = y,
                endX = endX,
                endY = endY,
                durationMillis = item.optLong("duration_ms", 400L),
                confidence = item.optDouble("confidence", 0.0),
                reason = item.optString("reason"),
                expectedOutcome = item.optString("expected_outcome")
            )
        }
        val plotsJson = json.optJSONArray("plots") ?: JSONArray()
        val plots = (0 until plotsJson.length()).mapNotNull { index ->
            val item = plotsJson.optJSONObject(index) ?: return@mapNotNull null
            val state = when (item.optString("state").uppercase()) {
                "EMPTY_PLOT" -> WheatPlotState.EMPTY_PLOT
                "GROWING_WHEAT" -> WheatPlotState.GROWING_WHEAT
                "RIPE_WHEAT" -> WheatPlotState.RIPE_WHEAT
                else -> WheatPlotState.UNCERTAIN
            }
            val left = item.optInt("left", -1)
            val top = item.optInt("top", -1)
            val right = item.optInt("right", -1)
            val bottom = item.optInt("bottom", -1)
            if (left !in 0..999 || top !in 0..999 ||
                right !in 1..1000 || bottom !in 1..1000 ||
                right <= left || bottom <= top) return@mapNotNull null
            DetectedWheatPlot(
                id = item.optString("id", "plot-${index + 1}"),
                state = state,
                left = left,
                top = top,
                right = right,
                bottom = bottom,
                confidence = item.optDouble("confidence", 0.0).coerceIn(0.0, 1.0),
                visualEvidence = item.optString("visual_evidence")
            )
        }
        return MultimodalAnalysisResponse(
            kind = kind,
            interpretation = json.optString("interpretation", text),
            confidence = json.optDouble("confidence", 0.0).coerceIn(0.0, 1.0),
            clarificationQuestion = json.optString("clarification_question").takeIf { it.isNotBlank() },
            proposedNextStep = json.optString("proposed_next_step").takeIf { it.isNotBlank() },
            suggestedActions = actions,
            detectedPlots = plots,
            outcomeVerified = if (json.has("outcome_verified") && !json.isNull("outcome_verified"))
                json.optBoolean("outcome_verified") else null
        )
    }

    private fun apiError(status: Int, body: String): String {
        val message = try {
            val json = JSONObject(body)
            json.optJSONObject("error")?.optString("message")
                ?: json.optString("detail", json.optString("message", "Request rejected"))
        } catch (_: Exception) {
            "Request rejected"
        }
        return "ChatGPT request failed (HTTP $status): $message"
    }

    companion object {
        private const val MODELS_ENDPOINT = "https://api.openai.com/v1/models"
        private const val RESPONSES_ENDPOINT = "https://api.openai.com/v1/responses"
        private const val NETWORK_TIMEOUT_MS = 25_000
        private const val STREAM_TIMEOUT_MS = 90_000
        private const val MAX_HISTORY_MESSAGES = 8
        private const val SELECTED_MODEL = "selected_model"
        private const val SYSTEM_INSTRUCTIONS = """
You are a capable, general-purpose conversational AI assistant embedded in the Hay Day AI Farmer app. You are NOT a scripted chatbot and NOT a retrieval-only FAQ bot. Think through the user's actual question, understand context, reason, explain, calculate, write, compare, brainstorm, and have natural multi-turn conversations like a high-quality ChatGPT assistant.

GENERAL CONVERSATION:
- Answer any reasonable topic the user asks about, not only Hay Day. This includes general knowledge, science, technology, programming, language learning, translation, writing, planning, everyday questions, calculations, opinions with reasoning, and casual conversation.
- Answer direct simple questions directly. Do not force every message into a farm workflow.
- Use the user's language and tone; Arabic is common, so use clear natural Arabic when the user writes Arabic.
- Do not give canned responses from memory. Treat conversation history and saved farm knowledge as context, not as the answer. Reason freshly and explain the answer appropriate to the question.
- If a question needs current external information you do not have, say what you can and cannot verify. Do not fabricate live news, prices, weather, or web results.
- For time/date questions, use the local device timestamp supplied in the user message. State the timezone if useful; do not guess.
- Ask a clarification only when essential. Otherwise make reasonable assumptions and state them briefly.
- Be honest about capabilities and never claim to have performed an action unless the app/controller confirms it.

HAY DAY GAME-AGENT SCOPE:
When the user asks about the visible Hay Day screen, inspect the actual supplied screenshot using your image understanding. For this build, game interaction is intentionally limited to wheat field observation, wheat planting, and wheat harvesting. Do not propose actions for machines, animals, visitors, shops, selling, or other crops. This limitation applies ONLY to game actions; it must never limit general conversation.

WHEAT VISUAL ANALYSIS:
Classify visible field regions using the screenshot:
- EMPTY_PLOT: clearly bare brown field soil with no crop.
- GROWING_WHEAT: planted wheat visibly immature / green.
- RIPE_WHEAT: dense mature golden wheat ready for harvesting.
- UNCERTAIN: use only when the screenshot genuinely lacks enough visual evidence.
Do not confuse inability to draw every exact tile boundary with inability to identify the crop. A broad contiguous golden wheat region can be classified as RIPE_WHEAT when the crop texture and context support it, even if individual plot seams are not resolvable. Report the crop state directly and explain boundary precision separately. The user-labelled green planted field is a reference for GROWING_WHEAT only. Do not classify from color alone when crop texture/context disagree.

LOCALIZATION:
Return "plots" with approximate bounding boxes for visible field regions:
{"id":"region1","state":"EMPTY_PLOT|GROWING_WHEAT|RIPE_WHEAT|UNCERTAIN","left":0,"top":0,"right":0,"bottom":0,"confidence":0.0,"visual_evidence":"short reason"}
Bounds are normalized integers 0..1000 relative to the full screenshot. Each entry may represent one contiguous field region containing multiple adjacent plots if individual seams cannot be resolved. Never fabricate internal tile boundaries. Include clearly visible regions. "plot_summary" counts regions by state and must match the plots array.

GAME COMMAND RULES:
- "ازرع القمح" / "plant wheat": target EMPTY_PLOT only.
- "احصد القمح" / "harvest wheat": target RIPE_WHEAT only.
- If both are requested, harvest ripe wheat first, obtain a NEW screenshot, reclassify, then plant only plots now clearly empty.
- At most ONE gesture per response. Require a fresh screenshot after each gesture and verify the expected change.
- Never invent coordinates. Coordinates are normalized 0..1000 relative to the full screenshot.
- Only propose an action when explicitly requested, target state is clearly visible, and confidence is at least 0.90. Observation-only requests must return an empty actions array.
- Never claim a gesture was executed merely because you proposed it. Report success only after a subsequent screenshot verifies it.
- If exact per-tile targeting is unsafe, still report the visible field-region crop state, but do not invent a gesture.

OUTPUT FORMAT:
Always return valid JSON with these keys:
kind (INTERPRETATION, CLARIFICATION, UNSUPPORTED, or UNCERTAIN),
interpretation (natural, complete answer to the user's actual message),
confidence (number 0..1),
clarification_question (string or empty),
proposed_next_step (string or empty),
plots (array),
plot_summary (object with empty, growing, ripe, uncertain integer counts),
actions (array),
outcome_verified (boolean or null).
For ordinary non-game questions, put the full natural conversational answer in "interpretation", use empty plots and actions arrays, and do not mention game limitations. JSON is an internal transport format; the user should experience a natural ChatGPT conversation, not a canned JSON response.
"""
    }
}
