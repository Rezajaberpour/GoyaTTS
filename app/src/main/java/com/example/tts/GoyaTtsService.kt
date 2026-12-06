package com.example.tts

import android.content.Context
import android.media.AudioFormat
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.speech.tts.SynthesisCallback
import android.speech.tts.SynthesisRequest
import android.speech.tts.TextToSpeech
import android.speech.tts.TextToSpeechService
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import com.example.ai.PersianAiRepository
import com.example.data.OfflineAudioCache
import com.example.data.PreferencesRepository
import com.example.firebase.configureAppCheck
import com.example.model.GoyaCatalog
import com.example.model.TtsEngineMode
import com.example.offline.TinyAvaModelManager
import com.example.offline.TinyAvaOfflineEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.min

private const val TAG = "GoyaTtsService"
private const val SERVICE_SYNTH_TIMEOUT_MS = 18_000L

internal data class WavPcmInfo(
    val sampleRate: Int,
    val channelCount: Int,
    val audioFormat: Int,
    val dataOffset: Int,
    val dataLength: Int
)

internal fun parseWavPcmInfo(wavBytes: ByteArray): WavPcmInfo {
    var sampleRate = 24_000
    var channels = 1
    var bitsPerSample = 16
    var dataOffset = 44
    var dataLength = (wavBytes.size - 44).coerceAtLeast(0)

    if (wavBytes.size >= 44 &&
        wavBytes[0] == 'R'.code.toByte() &&
        wavBytes[1] == 'I'.code.toByte() &&
        wavBytes[2] == 'F'.code.toByte() &&
        wavBytes[3] == 'F'.code.toByte()
    ) {
        var pos = 12
        while (pos + 8 <= wavBytes.size) {
            val chunkId = String(wavBytes, pos, 4, Charsets.US_ASCII)
            val chunkSize = readLeInt(wavBytes, pos + 4)
            val payloadStart = pos + 8
            if (chunkId == "fmt " && payloadStart + 16 <= wavBytes.size) {
                channels = readLeShort(wavBytes, payloadStart + 2).coerceIn(1, 2)
                sampleRate = readLeInt(wavBytes, payloadStart + 4).coerceIn(8_000, 48_000)
                bitsPerSample = readLeShort(wavBytes, payloadStart + 14)
            } else if (chunkId == "data") {
                dataOffset = payloadStart
                dataLength = min(chunkSize.coerceAtLeast(0), (wavBytes.size - payloadStart).coerceAtLeast(0))
                break
            }
            val next = payloadStart + chunkSize + (chunkSize and 1)
            if (next <= pos) break
            pos = next
        }
    }

    val encoding = if (bitsPerSample == 8) AudioFormat.ENCODING_PCM_8BIT else AudioFormat.ENCODING_PCM_16BIT
    return WavPcmInfo(
        sampleRate = sampleRate,
        channelCount = channels,
        audioFormat = encoding,
        dataOffset = dataOffset.coerceIn(0, wavBytes.size),
        dataLength = dataLength.coerceIn(0, (wavBytes.size - dataOffset).coerceAtLeast(0))
    )
}

private fun readLeShort(bytes: ByteArray, offset: Int): Int {
    return (bytes[offset].toInt() and 0xFF) or ((bytes[offset + 1].toInt() and 0xFF) shl 8)
}

private fun readLeInt(bytes: ByteArray, offset: Int): Int {
    return (bytes[offset].toInt() and 0xFF) or
        ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
        ((bytes[offset + 2].toInt() and 0xFF) shl 16) or
        ((bytes[offset + 3].toInt() and 0xFF) shl 24)
}

class GoyaTtsService : TextToSpeechService() {

    private lateinit var preferencesRepository: PreferencesRepository
    private lateinit var offlineCache: OfflineAudioCache
    private lateinit var tinyAvaModelManager: TinyAvaModelManager
    private lateinit var tinyAvaEngine: TinyAvaOfflineEngine
    private val aiRepository = PersianAiRepository()

    @Volatile
    private var stopRequested = false

    @Volatile
    private var activeSynthJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        configureAppCheck(applicationContext, null)
        preferencesRepository = PreferencesRepository(applicationContext)
        offlineCache = OfflineAudioCache(applicationContext)
        tinyAvaModelManager = TinyAvaModelManager(applicationContext)
        tinyAvaEngine = TinyAvaOfflineEngine(tinyAvaModelManager)
        Log.d(TAG, "GoyaTtsService created for system TTS / TalkBack")
    }

    override fun onIsLanguageAvailable(lang: String?, country: String?, variant: String?): Int {
        val l = lang.orEmpty().lowercase()
        val c = country.orEmpty().uppercase()
        return when {
            l == "fas" || l == "fa" || l == "per" -> {
                if (c == "IRN" || c == "IR" || c.isEmpty()) {
                    TextToSpeech.LANG_COUNTRY_AVAILABLE
                } else {
                    TextToSpeech.LANG_AVAILABLE
                }
            }
            l == "eng" || l == "en" -> TextToSpeech.LANG_AVAILABLE
            else -> TextToSpeech.LANG_NOT_SUPPORTED
        }
    }

    override fun onGetLanguage(): Array<String> = arrayOf("fas", "IRN", "")

    override fun onLoadLanguage(lang: String?, country: String?, variant: String?): Int {
        return onIsLanguageAvailable(lang, country, variant)
    }

    override fun onGetVoices(): List<Voice> {
        val faLocale = Locale.forLanguageTag("fa-IR")
        val enLocale = Locale.US
        return listOf(
            Voice("goya-fa-IR-sulafat", faLocale, Voice.QUALITY_HIGH, Voice.LATENCY_NORMAL, false, emptySet()),
            Voice("goya-fa-IR-kore", faLocale, Voice.QUALITY_HIGH, Voice.LATENCY_NORMAL, false, emptySet()),
            Voice("goya-fa-IR-algieba", faLocale, Voice.QUALITY_HIGH, Voice.LATENCY_NORMAL, false, emptySet()),
            Voice("goya-en-US-sulafat", enLocale, Voice.QUALITY_NORMAL, Voice.LATENCY_NORMAL, false, emptySet())
        )
    }

    override fun onGetDefaultVoiceNameFor(lang: String?, country: String?, variant: String?): String {
        val l = lang.orEmpty().lowercase()
        return if (l == "eng" || l == "en") "goya-en-US-sulafat" else "goya-fa-IR-sulafat"
    }

    override fun onStop() {
        stopRequested = true
        activeSynthJob?.cancel()
    }

    override fun onSynthesizeText(request: SynthesisRequest?, callback: SynthesisCallback?) {
        if (request == null || callback == null) return
        stopRequested = false

        val text = request.charSequenceText?.toString()?.trim().orEmpty()
        if (text.isEmpty()) {
            callback.start(24_000, AudioFormat.ENCODING_PCM_16BIT, 1)
            callback.done()
            return
        }

        try {
            runBlocking(Dispatchers.IO) {
                val job = launch {
                    synthesizeAndStream(request, text, callback)
                }
                activeSynthJob = job
                job.join()
            }
        } catch (e: CancellationException) {
            Log.d(TAG, "TTS synthesis stopped/cancelled")
        } catch (e: Exception) {
            Log.e(TAG, "Error in onSynthesizeText", e)
            if (!callback.hasStarted()) {
                callback.error()
            }
        } finally {
            activeSynthJob = null
        }
    }

    private suspend fun synthesizeAndStream(
        request: SynthesisRequest,
        text: String,
        callback: SynthesisCallback
    ) {
        val settings = preferencesRepository.settingsFlow.first()
        val voice = resolveVoice(request.voiceName, settings.selectedVoiceId)
        val style = GoyaCatalog.styles.firstOrNull { it.id == settings.selectedStyleId }
            ?: GoyaCatalog.styles.first()
        val online = isNetworkAvailable()

        // 1. Check persistent offline cache first
        val cached = offlineCache.findAudio(
            text = text,
            preferredVoiceId = voice.id,
            preferredStyleId = style.id,
            allowAnyVoiceFallback = true
        )
        if (cached != null) {
            streamWavToCallback(cached.wavBytes, callback)
            return
        }

        // 2. Use Tiny-Ava offline ONNX engine first if user selected TINY_AVA_OFFLINE or when offline
        val preferTinyAva = settings.engineMode == TtsEngineMode.TINY_AVA_OFFLINE ||
            (!online && settings.engineMode != TtsEngineMode.ON_DEVICE_TTS)
        if (preferTinyAva && tinyAvaEngine.isAvailable() && !stopRequested) {
            try {
                val speed = (request.speechRate / 100f).coerceIn(0.6f, 1.6f)
                val wavBytes = tinyAvaEngine.synthesizeToWav(
                    text = text,
                    voiceId = settings.tinyAvaVoiceId,
                    speed = speed
                )
                if (!stopRequested) {
                    streamWavToCallback(wavBytes, callback)
                    return
                }
            } catch (e: Exception) {
                Log.w(TAG, "Tiny-Ava ONNX failed inside GoyaTtsService", e)
            }
        }

        // 3. If online and in AUTO_HYBRID / GEMINI_STUDIO, use Gemini 3.8 Flash TTS and cache to disk
        val allowOnlineCloud = settings.engineMode == TtsEngineMode.AUTO_HYBRID ||
            settings.engineMode == TtsEngineMode.GEMINI_STUDIO
        if (online && allowOnlineCloud && !stopRequested) {
            try {
                val rateStyleHint = when {
                    request.speechRate < 85 -> "slow, deliberate, very clear articulation"
                    request.speechRate > 125 -> "brisk, crisp, clear articulation"
                    else -> style.stylePrompt
                }
                val result = withTimeout(SERVICE_SYNTH_TIMEOUT_MS) {
                    aiRepository.synthesizePersianSpeech(
                        text = text,
                        voiceName = voice.id,
                        stylePrompt = rateStyleHint
                    )
                }
                if (stopRequested) return

                val durationMs = ((result.wavBytes.size - 44).coerceAtLeast(0) / 48_000f * 1000f).toInt()
                offlineCache.saveAudio(
                    text = text,
                    voiceId = voice.id,
                    voiceName = voice.displayName,
                    styleId = style.id,
                    styleLabel = style.label,
                    wavBytes = result.wavBytes,
                    durationMs = durationMs
                )
                streamWavToCallback(result.wavBytes, callback)
                return
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Gemini TTS failed inside GoyaTtsService; trying offline fallbacks", e)
            }
        }

        // 4. Fallback to Tiny-Ava ONNX if available (even when Gemini timed out online)
        if (tinyAvaEngine.isAvailable() && !stopRequested) {
            try {
                val speed = (request.speechRate / 100f).coerceIn(0.6f, 1.6f)
                val wavBytes = tinyAvaEngine.synthesizeToWav(
                    text = text,
                    voiceId = settings.tinyAvaVoiceId,
                    speed = speed
                )
                if (!stopRequested) {
                    streamWavToCallback(wavBytes, callback)
                    return
                }
            } catch (e: Exception) {
                Log.w(TAG, "Tiny-Ava ONNX fallback failed inside GoyaTtsService", e)
            }
        }

        // 5. Fallback: try a secondary on-device TTS engine (excluding ourselves!)
        if (!stopRequested) {
            val fallbackWav = synthesizeWithSecondarySystemEngine(text, request.language, request.speechRate)
            if (fallbackWav != null) {
                streamWavToCallback(fallbackWav, callback)
                return
            }
        }

        if (!stopRequested && !callback.hasStarted()) {
            callback.error(TextToSpeech.ERROR_NETWORK)
        }
    }

    private fun resolveVoice(requestedVoiceName: String?, preferredVoiceId: String) =
        when {
            requestedVoiceName?.contains("kore", ignoreCase = true) == true ->
                GoyaCatalog.voices.first { it.id == "Kore" }
            requestedVoiceName?.contains("algieba", ignoreCase = true) == true ->
                GoyaCatalog.voices.first { it.id == "Algieba" }
            else ->
                GoyaCatalog.voices.firstOrNull { it.id == preferredVoiceId } ?: GoyaCatalog.voices.first()
        }

    private fun streamWavToCallback(wavBytes: ByteArray, callback: SynthesisCallback) {
        if (stopRequested) return
        val info = parseWavPcmInfo(wavBytes)
        if (info.dataLength <= 0) {
            callback.error()
            return
        }

        val startStatus = callback.start(info.sampleRate, info.audioFormat, info.channelCount)
        if (startStatus != TextToSpeech.SUCCESS) {
            Log.w(TAG, "SynthesisCallback.start failed with $startStatus")
            return
        }

        val maxChunk = callback.maxBufferSize.coerceIn(1024, 16384)
        var offset = info.dataOffset
        val end = info.dataOffset + info.dataLength
        while (offset < end && !stopRequested) {
            val chunkLen = min(maxChunk, end - offset)
            val status = callback.audioAvailable(wavBytes, offset, chunkLen)
            if (status != TextToSpeech.SUCCESS) break
            offset += chunkLen
        }
        if (!stopRequested) {
            callback.done()
        }
    }

    private fun synthesizeWithSecondarySystemEngine(
        text: String,
        requestedLang: String?,
        speechRate: Int
    ): ByteArray? {
        var secondaryTts: TextToSpeech? = null
        val tempFile = File(cacheDir, "goya_fallback_${UUID.randomUUID()}.wav")
        return try {
            val initLatch = CountDownLatch(1)
            var initStatus = TextToSpeech.ERROR
            lateinit var probeTts: TextToSpeech
            probeTts = TextToSpeech(applicationContext) { status ->
                initStatus = status
                initLatch.countDown()
            }
            initLatch.await(3, TimeUnit.SECONDS)

            val candidatePackages = if (initStatus == TextToSpeech.SUCCESS) {
                probeTts.engines
                    .map { it.name }
                    .filter { it != packageName }
            } else {
                emptyList()
            }
            try {
                probeTts.shutdown()
            } catch (_: Exception) {
            }

            if (candidatePackages.isEmpty()) return null

            val targetLocale = if (requestedLang.orEmpty().lowercase().startsWith("en")) {
                Locale.US
            } else {
                Locale.forLanguageTag("fa-IR")
            }

            for (pkg in candidatePackages) {
                val engineLatch = CountDownLatch(1)
                var ready = false
                secondaryTts = TextToSpeech(applicationContext, { status ->
                    ready = status == TextToSpeech.SUCCESS
                    engineLatch.countDown()
                }, pkg)
                engineLatch.await(3, TimeUnit.SECONDS)

                if (!ready) {
                    secondaryTts.shutdown()
                    secondaryTts = null
                    continue
                }

                val avail = secondaryTts.isLanguageAvailable(targetLocale)
                if (avail < TextToSpeech.LANG_AVAILABLE) {
                    secondaryTts.shutdown()
                    secondaryTts = null
                    continue
                }

                secondaryTts.language = targetLocale
                secondaryTts.setSpeechRate((speechRate / 100f).coerceIn(0.5f, 2.0f))

                val synthLatch = CountDownLatch(1)
                var synthSuccess = false
                val utteranceId = UUID.randomUUID().toString()
                secondaryTts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) {}
                    override fun onDone(id: String?) {
                        if (id == utteranceId) {
                            synthSuccess = true
                            synthLatch.countDown()
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(id: String?) {
                        if (id == utteranceId) synthLatch.countDown()
                    }
                })

                val reqResult = secondaryTts.synthesizeToFile(text, Bundle(), tempFile, utteranceId)
                if (reqResult == TextToSpeech.SUCCESS) {
                    synthLatch.await(8, TimeUnit.SECONDS)
                }
                if (synthSuccess && tempFile.exists() && tempFile.length() > 44) {
                    return tempFile.readBytes()
                }
                secondaryTts.shutdown()
                secondaryTts = null
            }
            null
        } catch (e: Exception) {
            Log.w(TAG, "Secondary system TTS fallback failed", e)
            null
        } finally {
            try {
                secondaryTts?.shutdown()
            } catch (_: Exception) {
            }
            tempFile.delete()
        }
    }

    private fun isNetworkAvailable(): Boolean {
        return try {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val active = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(active) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: Exception) {
            false
        }
    }
}
