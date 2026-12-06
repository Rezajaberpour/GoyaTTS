@file:OptIn(PublicPreviewAPI::class)

package com.example.ai

import android.util.Log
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
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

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

class PersianAiRepository {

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

    private fun buildReadingAidConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = readingAidSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryReadingAidModel by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildReadingAidConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackReadingAidModel by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildReadingAidConfig(ThinkingLevel.MINIMAL)
        )
    }

    private val primaryTransformModel by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = generationConfig {
                maxOutputTokens = 2048
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.LOW
                }
            }
        )
    }

    private val fallbackTransformModel by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = generationConfig {
                maxOutputTokens = 2048
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.MINIMAL
                }
            }
        )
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
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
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

    suspend fun generateReadingAid(persianText: String): ReadingAidInfo {
        val prompt = """
            Analyze the following Persian (Farsi) text for accessibility, reading clarity, and learner engagement.
            Provide:
            1. The Persian text enriched with subtle harakat/ezafe vowel hints where helpful for accurate pronunciation.
            2. Clean phonetic Latin transliteration.
            3. Natural English translation.
            4. One concise pronunciation or stress tip in English.

            Text:
            $persianText
        """.trimIndent()

        val jsonString = runWithFallback(primaryReadingAidModel, fallbackReadingAidModel) { model, _ ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }

        if (jsonString.isBlank()) {
            throw IllegalStateException("Model returned empty reading aid response.")
        }

        val json = JSONObject(jsonString)
        return ReadingAidInfo(
            persianWithEzafeHints = json.optString("persianWithEzafeHints", persianText),
            transliteration = json.optString("transliteration", ""),
            englishTranslation = json.optString("englishTranslation", ""),
            pronunciationNote = json.optString("pronunciationNote", "")
        )
    }

    suspend fun transformInputToAccessiblePersian(
        inputText: String,
        simplifyForAccessibility: Boolean
    ): String {
        val instruction = if (simplifyForAccessibility) {
            """
            Rewrite or translate the input below into clear, warm, natural everyday Persian (Farsi) that is effortless to read aloud and listen to.
            Return ONLY the final Persian text with proper punctuation, no explanations or quotation marks.
            Input:
            $inputText
            """.trimIndent()
        } else {
            """
            Translate or polish the input below into eloquent, natural Persian (Farsi) suitable for expressive text-to-speech narration.
            Return ONLY the final Persian text with proper punctuation, no explanations or quotation marks.
            Input:
            $inputText
            """.trimIndent()
        }

        val result = runWithFallback(primaryTransformModel, fallbackTransformModel) { model, _ ->
            val buffer = StringBuilder()
            model.generateContentStream(instruction).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString().trim()
        }

        if (result.isBlank()) {
            throw IllegalStateException("Model returned empty Persian text.")
        }
        return result
    }
}
