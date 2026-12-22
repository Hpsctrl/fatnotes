package com.fatnotes.app

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

object GeminiClient {
    // Same order as the web app: fast free models first. See App.tsx for the
    // measured speed of each model. The list is tried again per model when one
    // model is rate-limited.
    val MODEL_PREFERENCE = listOf(
        "gemini-3.8-flash",
        "gemini-3.5-flash-lite",
        "gemini-4-hydrogen",
        "gemini-helium",
        "gemini-3.6-flash",
        "gemini-3.5-flash",
        "gemini-3.7-flash",
        "gemini-3.1-flash-lite",
        "gemini-3-flash-preview",
        "gemini-2.5-flash",
        "gemini-2.5-flash-lite",
        "gemini-2.0-flash",
        "gemini-1.5-flash",
    )

    // Gemma models have large free daily limits, so they are the last fallback.
    val GEMMA_FALLBACK = listOf(
        "gemma-4-31b-it",
        "gemma-4-26b-a4b-it",
    )

    // Built-in key from the web app. The user can set a personal key in Settings.
    val DEFAULT_API_KEY: String = String(
        Base64.decode("QVEuQWI4Uk42SVUyTllxZmFrcVlzejlxM2V1M1RnVmZwbDNiMFFNRkZqXzB3T2xRaGh1Unc=", Base64.DEFAULT),
        Charsets.UTF_8
    ).trim()

    fun prettyName(id: String): String =
        id.split('-', '_').mapIndexed { index, word ->
            when {
                word.isEmpty() -> word
                word.all { it.isDigit() || it == '.' } -> word
                index == 0 && word.equals("gemini", true) -> "Gemini"
                else -> word.replaceFirstChar { it.uppercase() }
            }
        }.joinToString(" ")

    // Thinking models can spend many seconds on hidden reasoning. Lite, Gemma
    // and older models do not accept this option, so they are sent as-is.
    private fun acceptsThinkingOff(model: String): Boolean =
        model.startsWith("gemini-") && !model.contains("lite") && !model.contains("2.0") && !model.contains("1.5")

    suspend fun generate(
        apiKey: String,
        prompt: String,
        attachments: List<Pair<String, String>>,
        onStatus: (String) -> Unit,
        onModel: (String) -> Unit
    ): String = withContext(Dispatchers.IO) {
        val candidates = MODEL_PREFERENCE + GEMMA_FALLBACK
        var lastError = ""
        var rateLimited = false

        for (model in candidates) {
            onStatus("Trying ${prettyName(model)}…")
            val baseConfig = JSONObject().put("temperature", 0.2)
            val configs = mutableListOf<JSONObject>()
            if (acceptsThinkingOff(model)) {
                configs.add(JSONObject(baseConfig.toString()).put("thinkingConfig", JSONObject().put("thinkingBudget", 0)))
            }
            configs.add(baseConfig)

            for ((index, config) in configs.withIndex()) {
                val body = JSONObject()
                    .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", buildParts(prompt, attachments))))
                    .put("generationConfig", config)

                val (code, json) = request(apiKey, model, body.toString())

                if (code == 200) {
                    val text = extractText(json)
                    if (text.isNotBlank()) {
                        onModel(model)
                        return@withContext text
                    }
                    lastError = "Gemini returned an empty response."
                    break
                }

                val message = json.optJSONObject("error")?.optString("message").orEmpty()
                    .ifBlank { "Gemini API error ($code)." }

                // The model rejected the thinking option: retry the same model
                // with the plain request.
                if (code == 400 && index == 0 && configs.size > 1) continue

                lastError = message
                if (code == 429) rateLimited = true
                val freeTierBlock = code == 403 &&
                    Regex("quota|rate|limit|billing|free tier|not available", RegexOption.IGNORE_CASE).containsMatchIn(message)
                val retryable = code == 0 || code == 429 || code == 404 || code >= 500 || freeTierBlock
                if (!retryable) throw IOException(message)
                break
            }
        }

        throw IOException(
            if (rateLimited) "Gemini rate limit hit on every free model tried. Wait for the daily reset (midnight US Pacific time), or add your own key in Settings."
            else lastError.ifBlank { "Gemini API error." }
        )
    }

    private fun buildParts(prompt: String, attachments: List<Pair<String, String>>): JSONArray {
        val parts = JSONArray()
        for ((mime, data) in attachments) {
            parts.put(JSONObject().put("inlineData", JSONObject().put("mimeType", mime).put("data", data)))
        }
        parts.put(JSONObject().put("text", prompt))
        return parts
    }

    private fun request(apiKey: String, model: String, body: String): Pair<Int, JSONObject> {
        val conn = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey")
            .openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.connectTimeout = 20_000
        conn.readTimeout = 180_000
        conn.doOutput = true
        conn.setRequestProperty("Content-Type", "application/json")
        return try {
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
            val json = try { JSONObject(text) } catch (_: Exception) { JSONObject() }
            code to json
        } catch (e: IOException) {
            // Network failure: try the next model.
            0 to JSONObject().put("error", JSONObject().put("message", e.message ?: "Network error"))
        } finally {
            conn.disconnect()
        }
    }

    private fun extractText(json: JSONObject): String {
        val parts = json.optJSONArray("candidates")?.optJSONObject(0)
            ?.optJSONObject("content")?.optJSONArray("parts") ?: return ""
        val sb = StringBuilder()
        for (i in 0 until parts.length()) {
            val part = parts.optJSONObject(i) ?: continue
            if (part.optBoolean("thought", false)) continue
            sb.append(part.optString("text", ""))
        }
        return sb.toString()
    }
}
