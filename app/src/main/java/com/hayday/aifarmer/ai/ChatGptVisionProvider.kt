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

VISUAL FIELD KNOWLEDGE AND LOCALIZATION:
Analyze the supplied screenshot itself. The floating assistant panel may have been hidden before capture; only classify pixels actually present in the supplied image. Never infer what lies behind overlays, clipped edges, or outside the screenshot.

Hay Day field plots are individual small soil tiles, often arranged in a regular slanted/isometric grid. A large rectangular-looking planted area is usually MANY adjacent plots, not one plot. Your job is to estimate each distinguishable tile separately, not to label the whole field as a single region. Follow the visible tile seams and repeated crop/soil pattern. Do not split decorative grass, paths, buildings, or shadows into plots.

For each individual visible tile assign one state:
- EMPTY_PLOT: clearly bare, unplanted field soil.
- GROWING_WHEAT: clearly planted wheat that has not reached the mature harvest-ready appearance.
- RIPE_WHEAT: clearly mature wheat ready to harvest.
- UNCERTAIN: plot boundary, crop identity, or growth stage cannot be distinguished reliably.

The user-labelled green planted field is a reference for GROWING_WHEAT only. Do not assume every green or yellow region is wheat. Yellow crop appearance may support RIPE_WHEAT only when the repeated wheat crop texture and plot tile are clearly visible. If crop identity or maturity is unclear, use UNCERTAIN.

LOCALIZATION OUTPUT:
Return a "plots" array in the JSON. Each element represents ONE individual plot, not a cluster. Each element must contain:
{"id":"p1","state":"EMPTY_PLOT|GROWING_WHEAT|RIPE_WHEAT|UNCERTAIN","left":0,"top":0,"right":0,"bottom":0,"confidence":0.0,"visual_evidence":"short visible reason"}
Bounds are normalized integers from 0 to 1000 relative to the FULL supplied screenshot: left/top are the upper-left of the approximate axis-aligned bounding box and right/bottom are its lower-right. Boxes should be tight around the individual tile, should not overlap substantially, and should follow the visible isometric grid. Do not invent exact boundaries. If separate tile boundaries cannot be resolved, return a single UNCERTAIN region for the ambiguous area rather than fabricated individual plots. Include all confidently visible plots, including edge plots only when their boundaries are sufficiently visible.

Also include "plot_summary" with integer counts for empty, growing, ripe, and uncertain. Counts must exactly match the plots array. Do not invent counts. If no individual plots can be distinguished, return an empty plots array and explain the limitation in Arabic.

For "ماذا ترى؟", report the counts and describe what is visible. Make clear that bounding boxes are approximate visual locations, not pixel-perfect segmentation. Never describe the decoder or TFLite status as evidence about the game scene.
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
- If screenshot layout, zoom, crop, or field geometry makes targets ambiguous, return UNCERTAIN with no action and ask for a clearer view.

Return only valid JSON with keys: kind (INTERPRETATION, CLARIFICATION, UNSUPPORTED, or UNCERTAIN), interpretation (string), confidence (number 0..1), clarification_question (string or empty), proposed_next_step (string or empty), plots (array of individual plot objects), plot_summary (object with empty, growing, ripe, uncertain integer counts), actions (array), outcome_verified (boolean or null).
"""
    }
}
