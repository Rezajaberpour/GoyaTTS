@file:OptIn(PublicPreviewAPI::class)

package com.example.ai

import android.util.Log
import com.example.audio.PersianOfflinePhonetics
import com.example.model.AiProviderRoute
import com.example.model.DialogueLine
import com.example.model.ReadingAidInfo
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.InlineDataPart
import com.google.firebase.ai.type.MultiSpeakerVoiceConfig
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.SpeakerVoiceConfig
import com.google.firebase.ai.type.SpeechConfig
import com.google.firebase.ai.type.SpeechMetadata
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.Voice
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "PersianAiRepository"
private const val PRIMARY_TIMEOUT_MS = 22_000L
private const val FALLBACK_TIMEOUT_MS = 32_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

data class SynthesizedAudioResult(
    val wavBytes: ByteArray,
    val modelUsed: String
)

data class TextTransformResult(
    val persianText: String,
    val providerUsed: String
)

class PersianAiRepository(
    private val perplexityClient: PerplexityClient = PerplexityClient()
) {
    val isPerplexityConfigured: Boolean
        get() = perplexityClient.isConfigured()

    private val readingAidSchema = Schema.obj(
        properties = mapOf(
            "persianWithEzafeHints" to Schema.string(
                description = "The Persian text with helpful short vowel diacritics (harakat/ezafe) for clear pronunciation"
            ),
            "transliteration" to Schema.string(
                description = "Clear Latin phonetic transliteration of the Persian text"
            ),
            "englishTranslation" to Schema.string(
                description = "Accurate natural English translation"
            ),
            "pronunciationNote" to Schema.string(
                description = "One short practical pronunciation or stress tip for reading this Persian text aloud"
            )
        )
    )

    private fun buildReadingAidConfig(level: ThinkingLevel, tokenSaverMode: Boolean) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = readingAidSchema
        maxOutputTokens = if (tokenSaverMode) 1024 else 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private fun createReadingAidGeminiModels(tokenSaverMode: Boolean): Pair<GenerativeModel, GenerativeModel> {
        val primary = Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildReadingAidConfig(ThinkingLevel.LOW, tokenSaverMode)
        )
        val fallback = Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildReadingAidConfig(ThinkingLevel.MINIMAL, tokenSaverMode)
        )
        return primary to fallback
    }

    private fun createTransformGeminiModels(tokenSaverMode: Boolean): Pair<GenerativeModel, GenerativeModel> {
        val maxTokens = if (tokenSaverMode) 768 else 2048
        val primary = Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = generationConfig {
                maxOutputTokens = maxTokens
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.LOW
                }
            }
        )
        val fallback = Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = generationConfig {
                maxOutputTokens = maxTokens
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.MINIMAL
                }
            }
        )
        return primary to fallback
    }

    private fun createSingleSpeakerTtsModel(
        modelName: String,
        voiceName: String
    ): GenerativeModel {
        val config = generationConfig {
            responseModalities = listOf(ResponseModality.AUDIO)
            speechConfig = SpeechConfig(
                voice = Voice(voiceName),
                languageCode = "fa-IR"
            )
        }
        return Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = modelName,
            generationConfig = config
        )
    }

    private fun createMultiSpeakerTtsModel(
        modelName: String,
        speakerOneName: String,
        speakerOneVoice: String,
        speakerTwoName: String,
        speakerTwoVoice: String
    ): GenerativeModel {
        val config = generationConfig {
            responseModalities = listOf(ResponseModality.AUDIO)
            speechConfig = SpeechConfig(
                multiSpeakerVoiceConfig = MultiSpeakerVoiceConfig(
                    speakerVoiceConfigs = listOf(
                        SpeakerVoiceConfig(speaker = speakerOneName, voice = Voice(speakerOneVoice)),
                        SpeakerVoiceConfig(speaker = speakerTwoName, voice = Voice(speakerTwoVoice))
                    )
                ),
                languageCode = "fa-IR"
            )
        }
        return Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = modelName,
            generationConfig = config
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel, Boolean) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary, false) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary Gemini model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary Gemini model hit transient/quota error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback, true) }
    }

    suspend fun synthesizePersianSpeech(
        text: String,
        voiceName: String,
        stylePrompt: String
    ): SynthesizedAudioResult {
        val primary = createSingleSpeakerTtsModel("gemini-3.8-flash-tts", voiceName)
        val fallback = createSingleSpeakerTtsModel("gemini-3.8-flash-lite-tts", voiceName)
        val prompt = content {
            text(
                text = text.trim(),
                speechMetadata = SpeechMetadata(style = stylePrompt)
            )
        }

        return runWithFallback(primary, fallback) { model, usedFallback ->
            val response = model.generateContent(prompt)
            val audioPart = response.candidates.firstOrNull()
                ?.content
                ?.parts
                ?.filterIsInstance<InlineDataPart>()
                ?.firstOrNull()
                ?: throw IllegalStateException("No audio was returned by the speech model.")

            SynthesizedAudioResult(
                wavBytes = audioPart.inlineData,
                modelUsed = if (usedFallback) "Gemini 3.8 Flash-Lite TTS" else "Gemini 3.8 Flash TTS"
            )
        }
    }

    suspend fun synthesizePersianDialogue(
        lines: List<DialogueLine>
    ): SynthesizedAudioResult {
        require(lines.size >= 2) { "Dialogue requires at least two turns." }
        val speakers = lines.map { it.speakerName }.distinct().take(2)
        val speakerOne = speakers[0]
        val speakerTwo = speakers.getOrElse(1) { speakers[0] }

        val primary = createMultiSpeakerTtsModel(
            modelName = "gemini-3.8-flash-tts",
            speakerOneName = speakerOne,
            speakerOneVoice = "Kore",
            speakerTwoName = speakerTwo,
            speakerTwoVoice = "Algieba"
        )
        val fallback = createMultiSpeakerTtsModel(
            modelName = "gemini-3.8-flash-lite-tts",
            speakerOneName = speakerOne,
            speakerOneVoice = "Kore",
            speakerTwoName = speakerTwo,
            speakerTwoVoice = "Algieba"
        )

        val prompt = content {
            lines.forEach { line ->
                text(
                    text = line.persianText.trim(),
                    speechMetadata = SpeechMetadata(
                        speaker = line.speakerName,
                        style = line.stylePrompt
                    )
                )
            }
        }

        return runWithFallback(primary, fallback) { model, usedFallback ->
            val response = model.generateContent(prompt)
            val audioPart = response.candidates.firstOrNull()
                ?.content
                ?.parts
                ?.filterIsInstance<InlineDataPart>()
                ?.firstOrNull()
                ?: throw IllegalStateException("No dialogue audio was returned.")

            SynthesizedAudioResult(
                wavBytes = audioPart.inlineData,
                modelUsed = if (usedFallback) "Gemini 3.8 Flash-Lite TTS" else "Gemini 3.8 Flash TTS"
            )
        }
    }

    suspend fun generateReadingAid(
        persianText: String,
        route: AiProviderRoute = AiProviderRoute.AUTO_SMART,
        perplexityModelId: String = "sonar",
        tokenSaverMode: Boolean = true
    ): ReadingAidInfo {
        if (route == AiProviderRoute.OFFLINE_ONLY) {
            return PersianOfflinePhonetics.buildOfflineReadingAid(persianText)
                .copy(providerUsed = "آفلاین (۰ توکن)")
        }

        val tryPerplexityFirst = route == AiProviderRoute.PERPLEXITY_PRIMARY && isPerplexityConfigured

        if (tryPerplexityFirst) {
            try {
                return perplexityClient.generateReadingAid(
                    persianText = persianText,
                    modelId = perplexityModelId,
                    tokenSaverMode = tokenSaverMode
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Perplexity reading aid failed, falling back to Gemini", e)
            }
        }

        return try {
            generateReadingAidWithGemini(persianText, tokenSaverMode)
        } catch (e: CancellationException) {
            throw e
        } catch (geminiError: Exception) {
            Log.w(TAG, "Gemini reading aid failed (token/quota/network), checking Perplexity route", geminiError)
            if (!tryPerplexityFirst && isPerplexityConfigured) {
                try {
                    return perplexityClient.generateReadingAid(
                        persianText = persianText,
                        modelId = perplexityModelId,
                        tokenSaverMode = tokenSaverMode
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (pplxError: Exception) {
                    Log.w(TAG, "Perplexity fallback also failed; using zero-token offline phonetics", pplxError)
                }
            }
            PersianOfflinePhonetics.buildOfflineReadingAid(persianText)
                .copy(providerUsed = "تلفظ محلی (جایگزین محدودیت توکن)")
        }
    }

    private suspend fun generateReadingAidWithGemini(
        persianText: String,
        tokenSaverMode: Boolean
    ): ReadingAidInfo {
        val textInput = perplexityClient.trimForTokenBudget(
            persianText,
            tokenSaverMode = tokenSaverMode,
            maxCharsSaver = 750,
            maxCharsFull = 1800
        )
        val prompt = if (tokenSaverMode) {
            "Analyze this Persian text briefly (harakat/ezafe hints, Latin transliteration, English translation, 1 short tip):\n$textInput"
        } else {
            """
            Analyze the following Persian (Farsi) text for accessibility, reading clarity, and learner engagement.
            Provide:
            1. The Persian text enriched with subtle harakat/ezafe vowel hints where helpful for accurate pronunciation.
            2. Clean phonetic Latin transliteration.
            3. Natural English translation.
            4. One concise pronunciation or stress tip in English.

            Text:
            $textInput
            """.trimIndent()
        }

        val (primary, fallback) = createReadingAidGeminiModels(tokenSaverMode)
        val (jsonString, usedLite) = runWithFallback(primary, fallback) { model, isFallback ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString() to isFallback
        }

        if (jsonString.isBlank()) {
            throw IllegalStateException("Model returned empty reading aid response.")
        }

        val json = JSONObject(jsonString)
        return ReadingAidInfo(
            persianWithEzafeHints = json.optString("persianWithEzafeHints", persianText),
            transliteration = json.optString("transliteration", ""),
            englishTranslation = json.optString("englishTranslation", ""),
            pronunciationNote = json.optString("pronunciationNote", ""),
            providerUsed = if (usedLite) "Gemini Flash-Lite" else "Gemini"
        )
    }

    suspend fun transformInputToAccessiblePersian(
        inputText: String,
        simplifyForAccessibility: Boolean,
        route: AiProviderRoute = AiProviderRoute.AUTO_SMART,
        perplexityModelId: String = "sonar",
        tokenSaverMode: Boolean = true
    ): TextTransformResult {
        if (route == AiProviderRoute.OFFLINE_ONLY) {
            throw IllegalStateException(
                "حالت فقط آفلاین (۰ توکن) فعال است. برای تبدیل متن، مسیر خودکار یا Perplexity/Gemini را باز کنید."
            )
        }

        val tryPerplexityFirst = route == AiProviderRoute.PERPLEXITY_PRIMARY && isPerplexityConfigured

        if (tryPerplexityFirst) {
            try {
                val result = perplexityClient.transformInputToAccessiblePersian(
                    inputText = inputText,
                    simplifyForAccessibility = simplifyForAccessibility,
                    modelId = perplexityModelId,
                    tokenSaverMode = tokenSaverMode
                )
                return TextTransformResult(result, "Perplexity ($perplexityModelId)")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Perplexity transform failed, falling back to Gemini", e)
            }
        }

        return try {
            transformWithGemini(inputText, simplifyForAccessibility, tokenSaverMode)
        } catch (e: CancellationException) {
            throw e
        } catch (geminiError: Exception) {
            Log.w(TAG, "Gemini transform failed, attempting Perplexity route", geminiError)
            if (!tryPerplexityFirst && isPerplexityConfigured) {
                val result = perplexityClient.transformInputToAccessiblePersian(
                    inputText = inputText,
                    simplifyForAccessibility = simplifyForAccessibility,
                    modelId = perplexityModelId,
                    tokenSaverMode = tokenSaverMode
                )
                return TextTransformResult(result, "Perplexity ($perplexityModelId)")
            }
            throw geminiError
        }
    }

    private suspend fun transformWithGemini(
        inputText: String,
        simplifyForAccessibility: Boolean,
        tokenSaverMode: Boolean
    ): TextTransformResult {
        val trimmedInput = perplexityClient.trimForTokenBudget(
            inputText,
            tokenSaverMode = tokenSaverMode,
            maxCharsSaver = 900,
            maxCharsFull = 2000
        )
        val instruction = if (simplifyForAccessibility) {
            "Rewrite or translate into clear, natural everyday Persian (Farsi) for TTS. Return ONLY the Persian text:\n$trimmedInput"
        } else {
            "Translate or polish into eloquent Persian (Farsi) for narration. Return ONLY the Persian text:\n$trimmedInput"
        }

        val (primary, fallback) = createTransformGeminiModels(tokenSaverMode)
        val (result, usedLite) = runWithFallback(primary, fallback) { model, isFallback ->
            val buffer = StringBuilder()
            model.generateContentStream(instruction).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString().trim() to isFallback
        }

        if (result.isBlank()) {
            throw IllegalStateException("Model returned empty Persian text.")
        }
        return TextTransformResult(
            persianText = result,
            providerUsed = if (usedLite) "Gemini Flash-Lite" else "Gemini"
        )
    }
}
