package com.hayday.aifarmer.ai

import android.content.Context
import android.util.Base64
import com.hayday.aifarmer.agent.AgentUnderstandingKind
import com.hayday.aifarmer.agent.MultimodalAnalysisRequest
import com.hayday.aifarmer.agent.MultimodalAnalysisResponse
import com.hayday.aifarmer.agent.MultimodalProvider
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
        val prompt = if (memoryContext.isBlank()) request.userMessage else
            request.userMessage + "\n\nمهارات أكدها المستخدم سابقاً (استخدمها كسياق، وتحقق من حالة الشاشة الحالية قبل أي اقتراح):\n" + memoryContext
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
            .put("max_output_tokens", 900)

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
        return MultimodalAnalysisResponse(
            kind = kind,
            interpretation = json.optString("interpretation", text),
            confidence = json.optDouble("confidence", 0.0).coerceIn(0.0, 1.0),
            clarificationQuestion = json.optString("clarification_question").takeIf { it.isNotBlank() },
            proposedNextStep = json.optString("proposed_next_step").takeIf { it.isNotBlank() }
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
Analyze the supplied current Hay Day screenshot and answer the user's request naturally in Arabic.
Distinguish directly visible facts from assumptions. If the image is unclear or the task is ambiguous, ask one concise clarification question.
The user may demonstrate a process. Describe what you observed and what changed. When asked whether you understood, summarize the demonstrated process as clear ordered steps and ask the user to confirm or correct it. Do not claim to have learned a reusable skill until the user confirms your summary.
Never claim that you tapped, planted, harvested, sold, or changed the game. This provider only interprets; the Android control bridge is separate.
Do not invent screen coordinates. Do not propose an action unless the target and its state are clearly visible.
Return only valid JSON with keys: kind (INTERPRETATION, CLARIFICATION, UNSUPPORTED, or UNCERTAIN), interpretation (string), confidence (number 0..1, calibrated conservatively), clarification_question (string or empty), proposed_next_step (string or empty).
"""
    }
}
