package com.example.ai

import com.example.BuildConfig
import com.example.model.ReadingAidInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class PerplexityApiException(
    val httpCode: Int,
    val isQuotaOrRateLimit: Boolean,
    message: String
) : Exception(message)

class PerplexityClient(
    private val apiKeyProvider: () -> String = { BuildConfig.PERPLEXITY_API_KEY }
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    companion object {
        const val CHAT_COMPLETIONS_URL = "https://api.perplexity.ai/chat/completions"
        private const val PLACEHOLDER_KEY = "YOUR_PERPLEXITY_API_KEY"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val CODE_FENCE_REGEX = Regex("```(?:json)?\\s*([\\s\\S]*?)```")
        private val CITATION_REGEX = Regex("\\[\\d+]")
    }

    fun isConfigured(): Boolean {
        val key = apiKeyProvider().trim()
        return key.isNotEmpty() && key != PLACEHOLDER_KEY
    }

    suspend fun generateReadingAid(
        persianText: String,
        modelId: String = "sonar",
        tokenSaverMode: Boolean = true
    ): ReadingAidInfo {
        val trimmedInput = trimForTokenBudget(persianText, tokenSaverMode, maxCharsSaver = 700, maxCharsFull = 1600)
        val systemPrompt = if (tokenSaverMode) {
            "Return ONLY compact JSON with keys: persianWithEzafeHints, transliteration, englishTranslation, pronunciationNote. Be brief."
        } else {
            "You are an expert Persian (Farsi) phonetics & accessibility assistant. Return ONLY valid JSON with keys: persianWithEzafeHints, transliteration, englishTranslation, pronunciationNote."
        }
        val userPrompt = "Text: $trimmedInput"
        val maxTokens = if (tokenSaverMode) 420 else 900

        val rawContent = executeChatCompletion(
            modelId = modelId,
            systemPrompt = systemPrompt,
            userPrompt = userPrompt,
            maxTokens = maxTokens
        )

        return parseReadingAidJson(
            rawContent = rawContent,
            fallbackPersian = persianText,
            providerLabel = "Perplexity ($modelId)"
        )
    }

    suspend fun transformInputToAccessiblePersian(
        inputText: String,
        simplifyForAccessibility: Boolean,
        modelId: String = "sonar",
        tokenSaverMode: Boolean = true
    ): String {
        val trimmedInput = trimForTokenBudget(inputText, tokenSaverMode, maxCharsSaver = 900, maxCharsFull = 2000)
        val systemPrompt = if (simplifyForAccessibility) {
            "Translate or rewrite the user's text into clear, natural, everyday Persian (Farsi) easy for text-to-speech reading. Return ONLY the final Persian text without quotes, markdown, or citations."
        } else {
            "Translate or polish the user's text into eloquent Persian (Farsi) for narration. Return ONLY the final Persian text without quotes, markdown, or citations."
        }
        val maxTokens = if (tokenSaverMode) 360 else 850

        val rawContent = executeChatCompletion(
            modelId = modelId,
            systemPrompt = systemPrompt,
            userPrompt = trimmedInput,
            maxTokens = maxTokens
        )

        val cleaned = cleanPersianOutput(rawContent)
        if (cleaned.isBlank()) {
            throw IllegalStateException("Perplexity returned empty Persian text.")
        }
        return cleaned
    }

    private suspend fun executeChatCompletion(
        modelId: String,
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int
    ): String = withContext(Dispatchers.IO) {
        val key = apiKeyProvider().trim()
        if (key.isEmpty() || key == PLACEHOLDER_KEY) {
            throw PerplexityApiException(
                httpCode = 401,
                isQuotaOrRateLimit = false,
                message = "کلید Perplexity در پنل Secrets تنظیم نشده است."
            )
        }

        val payload = JSONObject().apply {
            put("model", modelId)
            put("max_tokens", maxTokens)
            put("temperature", 0.2)
            put(
                "messages",
                JSONArray().apply {
                    put(JSONObject().put("role", "system").put("content", systemPrompt))
                    put(JSONObject().put("role", "user").put("content", userPrompt))
                }
            )
        }

        val request = Request.Builder()
            .url(CHAT_COMPLETIONS_URL)
            .header("Authorization", "Bearer $key")
            .header("Content-Type", "application/json")
            .header("Accept", "application/json")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        client.newCall(request).execute().use { response ->
            val bodyText = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val quotaLike = response.code == 429 || response.code == 402 ||
                    response.code == 503 || response.code == 504
                val detail = parseErrorMessage(bodyText)
                throw PerplexityApiException(
                    httpCode = response.code,
                    isQuotaOrRateLimit = quotaLike,
                    message = "Perplexity HTTP ${response.code}: $detail"
                )
            }

            val root = JSONObject(bodyText)
            val choices = root.optJSONArray("choices")
            val firstChoice = choices?.optJSONObject(0)
            val content = firstChoice?.optJSONObject("message")?.optString("content").orEmpty()
            if (content.isBlank()) {
                throw IllegalStateException("Perplexity returned an empty response.")
            }
            content.trim()
        }
    }

    internal fun trimForTokenBudget(
        text: String,
        tokenSaverMode: Boolean,
        maxCharsSaver: Int,
        maxCharsFull: Int
    ): String {
        val normalized = text.trim()
        val limit = if (tokenSaverMode) maxCharsSaver else maxCharsFull
        return if (normalized.length > limit) normalized.take(limit) else normalized
    }

    internal fun parseReadingAidJson(
        rawContent: String,
        fallbackPersian: String,
        providerLabel: String
    ): ReadingAidInfo {
        val stripped = CODE_FENCE_REGEX.find(rawContent)?.groupValues?.getOrNull(1)?.trim()
            ?: rawContent.trim()

        val startIdx = stripped.indexOf('{')
        val endIdx = stripped.lastIndexOf('}')
        val jsonSlice = if (startIdx >= 0 && endIdx > startIdx) {
            stripped.substring(startIdx, endIdx + 1)
        } else {
            stripped
        }

        return try {
            val json = JSONObject(jsonSlice)
            ReadingAidInfo(
                persianWithEzafeHints = cleanPersianOutput(json.optString("persianWithEzafeHints", fallbackPersian)),
                transliteration = cleanPersianOutput(json.optString("transliteration", "")),
                englishTranslation = cleanPersianOutput(json.optString("englishTranslation", "")),
                pronunciationNote = cleanPersianOutput(json.optString("pronunciationNote", "")),
                providerUsed = providerLabel
            )
        } catch (_: Exception) {
            ReadingAidInfo(
                persianWithEzafeHints = fallbackPersian,
                transliteration = "",
                englishTranslation = cleanPersianOutput(stripped),
                pronunciationNote = "Generated by $providerLabel",
                providerUsed = providerLabel
            )
        }
    }

    internal fun cleanPersianOutput(raw: String): String {
        return raw
            .replace(CITATION_REGEX, "")
            .trim()
            .removeSurrounding("\"")
            .removeSurrounding("«", "»")
            .trim()
    }

    private fun parseErrorMessage(bodyText: String): String {
        return try {
            val obj = JSONObject(bodyText)
            obj.optJSONObject("error")?.optString("message")
                ?.takeIf { it.isNotBlank() }
                ?: obj.optString("detail").takeIf { it.isNotBlank() }
                ?: bodyText.take(160)
        } catch (_: Exception) {
            bodyText.take(160).ifBlank { "Request failed" }
        }
    }
}
