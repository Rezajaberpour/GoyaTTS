package com.example.tts

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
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
import com.example.audio.PersianOfflinePhonetics
import com.example.audio.WavPcmUtils
import com.example.data.OfflineAudioCache
import com.example.data.PreferencesRepository
import com.example.firebase.configureAppCheck
import com.example.model.GoyaCatalog
import com.example.model.TtsEngineMode
import com.example.offline.PersianG2pTokenizer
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
import java.util.concurrent.atomic.AtomicBoolean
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
    val meta = WavPcmUtils.parseHeader(wavBytes)
    return WavPcmInfo(
        sampleRate = meta.sampleRate,
        channelCount = meta.channelCount,
        audioFormat = meta.audioFormat,
        dataOffset = meta.dataOffset,
        dataLength = meta.dataLength
    )
}

class GoyaTtsService : TextToSpeechService() {

    private lateinit var preferencesRepository: PreferencesRepository
    private lateinit var offlineCache: OfflineAudioCache
    private lateinit var tinyAvaModelManager: TinyAvaModelManager
    private lateinit var tinyAvaEngine: TinyAvaOfflineEngine
    private val aiRepository = PersianAiRepository()
    private val punctuationCheckTokenizer = PersianG2pTokenizer(configFile = null)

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
        val callbackStarted = AtomicBoolean(false)

        val text = request.charSequenceText?.toString()?.trim().orEmpty()
        if (text.isEmpty() || !punctuationCheckTokenizer.hasSpeakableContent(text)) {
            emitSilenceAndFinish(callback, callbackStarted)
            return
        }

        try {
            runBlocking(Dispatchers.IO) {
                val job = launch {
                    synthesizeAndStream(request, text, callback, callbackStarted)
                }
                activeSynthJob = job
                job.join()
            }
        } catch (_: CancellationException) {
            Log.d(TAG, "TTS synthesis stopped/cancelled")
        } catch (e: Exception) {
            Log.e(TAG, "Error in onSynthesizeText", e)
            if (!callbackStarted.get() && !callback.hasStarted()) {
                callback.error()
            }
        } finally {
            activeSynthJob = null
        }
    }

    private fun emitSilenceAndFinish(
        callback: SynthesisCallback,
        callbackStarted: AtomicBoolean
    ) {
        if (startCallbackOnce(callback, 24_000, AudioFormat.ENCODING_PCM_16BIT, 1, callbackStarted)) {
            val silence = ByteArray(1920) // 40ms of 24kHz 16-bit mono silence
            callback.audioAvailable(silence, 0, silence.size)
            callback.done()
        }
    }

    private suspend fun synthesizeAndStream(
        request: SynthesisRequest,
        text: String,
        callback: SynthesisCallback,
        callbackStarted: AtomicBoolean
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
            streamWavToCallback(cached.wavBytes, callback, callbackStarted)
            return
        }

        // 2. Use Tiny-Ava offline ONNX streaming first if user selected TINY_AVA_OFFLINE or when offline
        val preferTinyAva = settings.engineMode == TtsEngineMode.TINY_AVA_OFFLINE ||
            (!online && settings.engineMode != TtsEngineMode.ON_DEVICE_TTS)
        if (preferTinyAva && tinyAvaEngine.isAvailable() && !stopRequested) {
            if (streamWithTinyAva(text, settings.tinyAvaVoiceId, request.speechRate, callback, callbackStarted)) {
                return
            }
        }

        // 3. If online and in AUTO_HYBRID / GEMINI_STUDIO, use Gemini TTS and cache to disk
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

                val durationMs = WavPcmUtils.parseHeader(result.wavBytes).durationMs
                offlineCache.saveAudio(
                    text = text,
                    voiceId = voice.id,
                    voiceName = voice.displayName,
                    styleId = style.id,
                    styleLabel = style.label,
                    wavBytes = result.wavBytes,
                    durationMs = durationMs
                )
                streamWavToCallback(result.wavBytes, callback, callbackStarted)
                return
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Gemini TTS failed inside GoyaTtsService; trying offline fallbacks", e)
            }
        }

        // 4. Fallback to Tiny-Ava ONNX streaming if available (even when Gemini timed out online)
        if (tinyAvaEngine.isAvailable() && !stopRequested && !callbackStarted.get()) {
            if (streamWithTinyAva(text, settings.tinyAvaVoiceId, request.speechRate, callback, callbackStarted)) {
                return
            }
        }

        // 5. Fallback: try a secondary on-device TTS engine (excluding ourselves!)
        if (!stopRequested && !callbackStarted.get()) {
            val fallbackWav = synthesizeWithSecondarySystemEngine(
                text = text,
                requestedLang = request.language,
                speechRate = request.speechRate,
                pitch = request.pitch
            )
            if (fallbackWav != null) {
                streamWavToCallback(fallbackWav, callback, callbackStarted)
                return
            }
        }

        if (!stopRequested && !callbackStarted.get() && !callback.hasStarted()) {
            callback.error(TextToSpeech.ERROR_NETWORK)
        }
    }

    private suspend fun streamWithTinyAva(
        text: String,
        tinyAvaVoiceId: String,
        speechRate: Int,
        callback: SynthesisCallback,
        callbackStarted: AtomicBoolean
    ): Boolean {
        return try {
            val speed = (speechRate / 100f).coerceIn(0.6f, 1.6f)
            val wavBytes = tinyAvaEngine.synthesizeStreaming(
                text = text,
                voiceId = tinyAvaVoiceId,
                speed = speed
            ) { pcm16Bytes, sampleRate, _ ->
                if (stopRequested || pcm16Bytes.isEmpty()) return@synthesizeStreaming
                if (!startCallbackOnce(callback, sampleRate, AudioFormat.ENCODING_PCM_16BIT, 1, callbackStarted)) {
                    return@synthesizeStreaming
                }
                writePcmBytesToCallback(pcm16Bytes, 0, pcm16Bytes.size, callback)
            }
            if (callbackStarted.get()) {
                if (!stopRequested) {
                    callback.done()
                }
                if (text.length <= 180) {
                    val durationMs = WavPcmUtils.parseHeader(wavBytes).durationMs
                    offlineCache.saveAudio(
                        text = text,
                        voiceId = "tiny-ava-$tinyAvaVoiceId",
                        voiceName = "Tiny-Ava",
                        styleId = "talkback",
                        styleLabel = "TalkBack",
                        wavBytes = wavBytes,
                        durationMs = durationMs
                    )
                }
                true
            } else {
                false
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Tiny-Ava ONNX streaming failed inside GoyaTtsService", e)
            if (callbackStarted.get() && !stopRequested) {
                try {
                    callback.done()
                } catch (_: Exception) {
                }
                true
            } else {
                false
            }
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

    private fun startCallbackOnce(
        callback: SynthesisCallback,
        sampleRate: Int,
        audioFormat: Int,
        channelCount: Int,
        callbackStarted: AtomicBoolean
    ): Boolean {
        if (callbackStarted.get()) return true
        val startStatus = callback.start(sampleRate, audioFormat, channelCount)
        if (startStatus != TextToSpeech.SUCCESS) {
            Log.w(TAG, "SynthesisCallback.start failed with $startStatus")
            return false
        }
        callbackStarted.set(true)
        return true
    }

    private fun writePcmBytesToCallback(
        bytes: ByteArray,
        startOffset: Int,
        length: Int,
        callback: SynthesisCallback
    ) {
        val maxChunk = min(callback.maxBufferSize.coerceIn(1024, 16384), 4096)
        var offset = startOffset
        val end = min(bytes.size, startOffset + length)
        while (offset < end && !stopRequested) {
            val chunkLen = min(maxChunk, end - offset)
            val status = callback.audioAvailable(bytes, offset, chunkLen)
            if (status != TextToSpeech.SUCCESS) break
            offset += chunkLen
        }
    }

    private fun streamWavToCallback(
        wavBytes: ByteArray,
        callback: SynthesisCallback,
        callbackStarted: AtomicBoolean
    ) {
        if (stopRequested) return
        val info = parseWavPcmInfo(wavBytes)
        if (info.dataLength <= 0) {
            if (!callbackStarted.get() && !callback.hasStarted()) {
                callback.error()
            }
            return
        }

        if (!startCallbackOnce(callback, info.sampleRate, info.audioFormat, info.channelCount, callbackStarted)) {
            return
        }

        writePcmBytesToCallback(wavBytes, info.dataOffset, info.dataLength, callback)
        if (!stopRequested) {
            callback.done()
        }
    }

    private fun queryNonSelfTtsEngines(): List<String> {
        return try {
            val intent = Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE)
            @Suppress("DEPRECATION")
            val resolved = packageManager.queryIntentServices(intent, PackageManager.GET_META_DATA)
            resolved.mapNotNull { it.serviceInfo?.packageName }
                .distinct()
                .filter { it != packageName }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to query secondary TTS engines", e)
            emptyList()
        }
    }

    private fun synthesizeWithSecondarySystemEngine(
        text: String,
        requestedLang: String?,
        speechRate: Int,
        pitch: Int
    ): ByteArray? {
        val candidatePackages = queryNonSelfTtsEngines()
        if (candidatePackages.isEmpty()) return null

        val preferEnglish = requestedLang.orEmpty().lowercase().startsWith("en")
        val targetLocale = if (preferEnglish) Locale.US else Locale.forLanguageTag("fa-IR")
        val normalizedRate = (speechRate / 100f).coerceIn(0.5f, 2.0f)
        val normalizedPitch = (pitch / 100f).coerceIn(0.5f, 2.0f)

        // Pass 1: native target language on a secondary engine
        for (pkg in candidatePackages) {
            if (stopRequested) return null
            val bytes = synthesizeViaPackage(
                pkg = pkg,
                text = text,
                locale = targetLocale,
                rate = normalizedRate,
                pitch = normalizedPitch
            )
            if (bytes != null) return bytes
        }

        // Pass 2: emergency offline phonetic fallback on an English-capable engine so TalkBack stays audible
        if (!preferEnglish && !stopRequested) {
            val phonetic = PersianOfflinePhonetics.toSpeakablePhonetic(text)
            if (phonetic.isNotBlank()) {
                for (pkg in candidatePackages) {
                    if (stopRequested) return null
                    val bytes = synthesizeViaPackage(
                        pkg = pkg,
                        text = phonetic,
                        locale = Locale.US,
                        rate = (normalizedRate * 0.92f).coerceIn(0.5f, 1.8f),
                        pitch = normalizedPitch
                    )
                    if (bytes != null) return bytes
                }
            }
        }
        return null
    }

    private fun synthesizeViaPackage(
        pkg: String,
        text: String,
        locale: Locale,
        rate: Float,
        pitch: Float
    ): ByteArray? {
        var secondaryTts: TextToSpeech? = null
        val tempFile = File(cacheDir, "goya_fallback_${UUID.randomUUID()}.wav")
        return try {
            val engineLatch = CountDownLatch(1)
            var ready = false
            secondaryTts = TextToSpeech(applicationContext, { status ->
                ready = status == TextToSpeech.SUCCESS
                engineLatch.countDown()
            }, pkg)
            engineLatch.await(3, TimeUnit.SECONDS)

            if (!ready || stopRequested) return null

            val avail = secondaryTts.isLanguageAvailable(locale)
            if (avail < TextToSpeech.LANG_AVAILABLE) {
                return null
            }

            secondaryTts.language = locale
            secondaryTts.setSpeechRate(rate)
            secondaryTts.setPitch(pitch)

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
                tempFile.readBytes()
            } else {
                null
            }
        } catch (e: Exception) {
            Log.w(TAG, "Secondary system TTS ($pkg) fallback failed", e)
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
