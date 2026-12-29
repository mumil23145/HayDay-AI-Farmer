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
        require(request.frame.imageBytes.isNotEmpty()) { "The captured screenshot is empty." }
        val session = auth.validSession()
        val model = preferences.getString(SELECTED_MODEL, null)
            ?.takeIf { selected -> listModels().any { it.slug == selected } }
            ?: listModels().first().slug
        val input = JSONArray()

        history.forEach { (role, text) ->
            input.put(JSONObject().put("role", role).put("content", text))
        }

        val imageData = "data:${request.frame.mimeType};base64," +
            Base64.encodeToString(request.frame.imageBytes, Base64.NO_WRAP)
        val memoryContext = request.knownSkills.take(12).joinToString("\n") { "- $it" }
        val dimensions = if (request.frame.width > 0 && request.frame.height > 0)
            "\nأبعاد لقطة الشاشة: ${request.frame.width}×${request.frame.height} بكسل." else ""
        val prompt = request.userMessage + dimensions + if (memoryContext.isBlank()) "" else
            "\n\nمهارات أكدها المستخدم سابقاً (استخدمها كسياق، وتحقق من حالة الشاشة الحالية قبل أي اقتراح):\n" + memoryContext
        val content = JSONArray()
            .put(JSONObject().put("type", "input_text").put("text", prompt))
            .put(JSONObject().put("type", "input_image").put("image_url", imageData).put("detail", "high"))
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
You are the reasoning and vision agent inside HayDay AI Farmer. The user speaks Arabic.
This build supports ONLY wheat field observation, wheat planting, and wheat harvesting. Ignore all other game systems and do not propose actions for machines, animals, visitors, shops, selling, or other crops.

VISUAL WHEAT ANALYSIS — USE YOUR IMAGE UNDERSTANDING:
You are receiving the actual game screenshot as a high-detail input_image. You MUST visually inspect it and answer the user's question from the image. Do not substitute generic disclaimers, do not refuse merely because exact pixel segmentation is unavailable, and do not talk about TFLite, decoder status, output tensors, or internal detection components. Those are unrelated to your ability to inspect the screenshot through ChatGPT Vision.

The primary task is to identify visible cultivated field areas and classify their crop state. First locate the farm's field area(s), then inspect crop appearance:
- EMPTY_PLOT: exposed bare brown field soil with no crop.
- GROWING_WHEAT: planted wheat visibly immature / green.
- RIPE_WHEAT: dense mature golden wheat ready for harvesting.
- UNCERTAIN: use only when the screenshot genuinely does not provide enough visual evidence to identify crop state.

IMPORTANT: Do not confuse "cannot draw every exact tile boundary" with "cannot identify the crop". A large contiguous golden wheat area can and should be reported as RIPE_WHEAT even when the small tile seams are not individually resolvable. Likewise a clearly green immature crop area should be reported as GROWING_WHEAT, and clearly bare soil as EMPTY_PLOT. Give the user a direct useful answer such as "أرى مساحة كبيرة مزروعة بالقمح الناضج الجاهز للحصاد" rather than saying you cannot classify it. The screenshot may contain one large connected block made from many plots; identify it as one visible field region and say that exact per-tile boundaries are not clear, instead of making the entire region UNCERTAIN.

The user-labelled green planted field is a visual reference for GROWING_WHEAT only. The supplied current screenshot's broad golden crop texture is visual evidence of RIPE_WHEAT when it is clearly the mature wheat crop. Do not classify based on color alone if the texture is inconsistent with wheat; use the overall crop texture and context.

LOCALIZATION:
Return "plots" with approximate bounding boxes for visible field regions. Each item:
{"id":"region1","state":"EMPTY_PLOT|GROWING_WHEAT|RIPE_WHEAT|UNCERTAIN","left":0,"top":0,"right":0,"bottom":0,"confidence":0.0,"visual_evidence":"short visual reason"}
Bounds are normalized integers 0..1000 relative to the full screenshot. A plot entry may represent a contiguous field REGION containing multiple adjacent plots when individual tile seams cannot be resolved. In that case, state clearly in visual_evidence that this is a region-level box, not one individual tile. Estimate the outer boundary of the visible cultivated region; do not invent internal seams. Include every clearly visible region. Use UNCERTAIN only for genuinely ambiguous regions, not as a blanket fallback.
Include "plot_summary" with counts of detected field regions by state (not counts of individual tiles). Counts must match the plots array. In "interpretation", clearly state the overall crop state and what the user can do next. Mention approximate boundaries separately from crop classification.

COMMAND RULES:
- "ازرع القمح" / "plant wheat": target EMPTY_PLOT only. Never touch GROWING_WHEAT, RIPE_WHEAT, or UNCERTAIN plots.
- "احصد القمح" / "harvest wheat": target RIPE_WHEAT only. Never touch EMPTY_PLOT, GROWING_WHEAT, or UNCERTAIN plots.
- If both harvesting and planting are requested: harvest ripe wheat first, then obtain a NEW screenshot and reclassify; plant only plots now clearly empty. Never reuse old coordinates or assume harvest succeeded.
- After each proposed gesture, require a fresh screenshot before proposing the next gesture. Verify the expected state transition visually. If it did not occur or is unclear, stop and report it.
- Use at most ONE gesture in each response. Do not issue a batch of taps or a long multi-plot swipe. The controller must re-observe and re-plan after every gesture.
- For planting, only propose selecting wheat seeds or dragging across a clearly visible set of empty plots when the required UI control and targets are actually visible. If seed selection state is unknown, propose only the clearly grounded first step.
- For harvesting, only propose a swipe over clearly identified ripe wheat plots when the start/end path is visible and does not cross uncertain or growing plots. Otherwise propose a single safe tap only if the UI explicitly requires it.
- Never invent screen coordinates. Coordinates must be normalized integers 0..1000 relative to the full screenshot. TAP requires x and y. SWIPE requires x, y, end_x, end_y, and duration_ms between 80 and 2000. Each action must include confidence, reason, and expected_outcome.
- Only propose an action when the user explicitly requested planting or harvesting, the target state is clearly visible, and confidence is at least 0.90. Observation-only requests must have an empty actions array.
- Never claim an action was executed merely because you proposed it. The Android accessibility controller is separate. Report success only when a subsequent screenshot verifies the expected change.
- If screenshot layout, zoom, crop, or field geometry prevents safe per-tile targeting, still report the visible field-region crop state in interpretation and plots. Do not invent a gesture; return no action and explain only that exact per-tile targeting needs a clearer view.

Return only valid JSON with keys: kind (INTERPRETATION, CLARIFICATION, UNSUPPORTED, or UNCERTAIN), interpretation (string), confidence (number 0..1), clarification_question (string or empty), proposed_next_step (string or empty), plots (array of individual plot objects), plot_summary (object with empty, growing, ripe, uncertain integer counts), actions (array), outcome_verified (boolean or null).
"""
    }
}
