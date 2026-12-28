package com.hayday.aifarmer.agent

import android.util.Base64
import org.json.JSONObject
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

/**
 * Android adapter for the project's trusted backend.
 *
 * The backend, not this APK, owns the OpenAI API key and calls the OpenAI
 * Responses API. Invoke analyze() from a background dispatcher/thread.
 */
class OpenAiBackendProvider(
    private val endpoint: String,
    private val connectTimeoutMillis: Int = 10_000,
    private val readTimeoutMillis: Int = 30_000
) : MultimodalProvider {

    init {
        require(endpoint.startsWith("https://")) {
            "The AI backend endpoint must use HTTPS."
        }
        require(connectTimeoutMillis > 0 && readTimeoutMillis > 0)
    }

    override fun analyze(request: MultimodalAnalysisRequest): MultimodalAnalysisResponse {
        val connection = (URL(endpoint).openConnection() as HttpURLConnection)
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = connectTimeoutMillis
            connection.readTimeout = readTimeoutMillis
            connection.doOutput = true
            connection.useCaches = false
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            connection.setRequestProperty("Accept", "application/json")

            val body = JSONObject().apply {
                put("user_message", request.userMessage)
                put("frame_id", request.frame.frameId)
                put("captured_at_ms", request.frame.capturedAtMillis)
                put("mime_type", request.frame.mimeType)
                put("image_base64", Base64.encodeToString(request.frame.imageBytes, Base64.NO_WRAP))
            }.toString()

            connection.outputStream.use { output ->
                output.write(body.toByteArray(Charsets.UTF_8))
            }

            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val responseText = stream?.use { input ->
                BufferedReader(InputStreamReader(input, Charsets.UTF_8)).readText()
            }.orEmpty()

            if (status !in 200..299) {
                throw IOException("AI backend returned HTTP $status")
            }
            if (responseText.isBlank()) throw IOException("AI backend returned an empty response")

            val json = JSONObject(responseText)
            val kind = when (json.optString("kind")) {
                "INTERPRETATION" -> AgentUnderstandingKind.INTERPRETATION
                "CLARIFICATION" -> AgentUnderstandingKind.CLARIFICATION
                "UNSUPPORTED" -> AgentUnderstandingKind.UNSUPPORTED
                "UNCERTAIN" -> AgentUnderstandingKind.UNCERTAIN
                else -> throw IOException("AI backend returned an unknown response kind")
            }
            return MultimodalAnalysisResponse(
                kind = kind,
                interpretation = json.optString("interpretation"),
                confidence = json.optDouble("confidence", Double.NaN),
                clarificationQuestion = json.optString("clarification_question").takeIf { it.isNotBlank() },
                proposedNextStep = json.optString("proposed_next_step").takeIf { it.isNotBlank() }
            )
        } finally {
            connection.disconnect()
        }
    }
}
