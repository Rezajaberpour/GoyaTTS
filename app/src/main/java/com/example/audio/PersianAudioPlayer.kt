package com.example.audio

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

private const val TAG = "PersianAudioPlayer"

data class PlaybackUiState(
    val isPlaying: Boolean = false,
    val isPaused: Boolean = false,
    val progress: Float = 0f,
    val currentPositionMs: Int = 0,
    val durationMs: Int = 0,
    val waveformBars: List<Float> = defaultWaveformBars(),
    val activeEngineLabel: String = ""
)

fun defaultWaveformBars(count: Int = 36): List<Float> =
    List(count) { idx ->
        val wave = kotlin.math.sin(idx * 0.45f) * 0.12f + 0.22f
        wave.coerceIn(0.10f, 0.45f)
    }

class PersianAudioPlayer(
    private val context: Context,
    private val scope: CoroutineScope
) {
    private var mediaPlayer: MediaPlayer? = null
    private var progressJob: Job? = null
    private var tempAudioFile: File? = null
    private var currentSpeed: Float = 1.0f

    private var onDeviceTts: TextToSpeech? = null
    private var onDeviceTtsReady = false
    private val _onDevicePersianAvailable = MutableStateFlow(false)
    val onDevicePersianAvailable: StateFlow<Boolean> = _onDevicePersianAvailable.asStateFlow()

    private val _canUsePhoneticFallback = MutableStateFlow(false)
    val canUsePhoneticFallback: StateFlow<Boolean> = _canUsePhoneticFallback.asStateFlow()

    private val _activeDeviceEngineName = MutableStateFlow<String?>(null)
    val activeDeviceEngineName: StateFlow<String?> = _activeDeviceEngineName.asStateFlow()

    private val _playbackState = MutableStateFlow(PlaybackUiState())
    val playbackState: StateFlow<PlaybackUiState> = _playbackState.asStateFlow()

    init {
        initOnDeviceTts()
    }

    fun recheckOnDeviceTts() {
        try {
            onDeviceTts?.shutdown()
        } catch (_: Exception) {
        }
        onDeviceTts = null
        onDeviceTtsReady = false
        initOnDeviceTts()
    }

    private fun initOnDeviceTts(enginePackage: String? = null, candidateEngines: List<TextToSpeech.EngineInfo>? = null) {
        try {
            lateinit var createdTts: TextToSpeech
            val listener = TextToSpeech.OnInitListener { status ->
                if (status == TextToSpeech.SUCCESS) {
                    val ownPackage = context.packageName
                    val currentPkg = enginePackage ?: createdTts.defaultEngine
                    val otherEngines = candidateEngines
                        ?: createdTts.engines.filter { it.name != ownPackage && it.name != currentPkg }

                    // Never bind to ourselves when Goya Voice is the system Preferred engine
                    if (currentPkg == ownPackage) {
                        if (otherEngines.isNotEmpty()) {
                            val next = otherEngines.first()
                            val tail = otherEngines.drop(1)
                            try {
                                createdTts.shutdown()
                            } catch (_: Exception) {
                            }
                            initOnDeviceTts(enginePackage = next.name, candidateEngines = tail)
                        } else {
                            onDeviceTtsReady = false
                            _onDevicePersianAvailable.value = false
                            _activeDeviceEngineName.value = null
                        }
                        return@OnInitListener
                    }

                    val persianLocale = Locale.forLanguageTag("fa-IR")
                    val faLang = Locale("fa")
                    val availIr = createdTts.isLanguageAvailable(persianLocale)
                    val availFa = createdTts.isLanguageAvailable(faLang)
                    val bestLocale = when {
                        availIr >= TextToSpeech.LANG_AVAILABLE -> persianLocale
                        availFa >= TextToSpeech.LANG_AVAILABLE -> faLang
                        else -> null
                    }

                    if (bestLocale != null) {
                        createdTts.language = bestLocale
                        onDeviceTtsReady = true
                        _onDevicePersianAvailable.value = true
                        val label = createdTts.engines.firstOrNull { it.name == currentPkg }?.label ?: "System TTS"
                        _activeDeviceEngineName.value = label
                        Log.d(TAG, "On-device Persian TTS ready ($bestLocale) via $label")
                    } else if (otherEngines.isNotEmpty()) {
                        val next = otherEngines.first()
                        val tail = otherEngines.drop(1)
                        try {
                            createdTts.shutdown()
                        } catch (_: Exception) {
                        }
                        initOnDeviceTts(enginePackage = next.name, candidateEngines = tail)
                    } else {
                        onDeviceTtsReady = true
                        _onDevicePersianAvailable.value = false
                        val enAvail = createdTts.isLanguageAvailable(Locale.US)
                        if (enAvail >= TextToSpeech.LANG_AVAILABLE) {
                            createdTts.language = Locale.US
                            _canUsePhoneticFallback.value = true
                        } else {
                            _canUsePhoneticFallback.value = false
                        }
                        val label = createdTts.engines.firstOrNull { it.name == currentPkg }?.label ?: "System TTS"
                        _activeDeviceEngineName.value = label
                        Log.w(TAG, "No third-party TTS engine supports fa-IR; phonetic fallback ready=${_canUsePhoneticFallback.value}")
                    }
                } else {
                    onDeviceTtsReady = false
                    _onDevicePersianAvailable.value = false
                    _canUsePhoneticFallback.value = false
                    _activeDeviceEngineName.value = null
                    Log.w(TAG, "On-device TTS init failed: status=$status")
                }
            }

            createdTts = if (enginePackage != null) {
                TextToSpeech(context.applicationContext, listener, enginePackage)
            } else {
                TextToSpeech(context.applicationContext, listener)
            }

            createdTts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    val engineLabel = _activeDeviceEngineName.value ?: "Device TTS"
                    _playbackState.value = _playbackState.value.copy(
                        isPlaying = true,
                        isPaused = false,
                        activeEngineLabel = "Offline • $engineLabel (fa-IR)"
                    )
                }

                override fun onDone(utteranceId: String?) {
                    _playbackState.value = _playbackState.value.copy(
                        isPlaying = false,
                        isPaused = false,
                        progress = 1f
                    )
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    _playbackState.value = _playbackState.value.copy(
                        isPlaying = false,
                        isPaused = false
                    )
                }
            })
            onDeviceTts = createdTts
        } catch (e: Exception) {
            Log.e(TAG, "Error setting up on-device TTS", e)
            _onDevicePersianAvailable.value = false
        }
    }

    fun openInstallPersianVoice(uiContext: Context): Boolean {
        val installIntent = Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            uiContext.startActivity(installIntent)
            true
        } catch (_: Exception) {
            openSystemTtsSettings(uiContext)
        }
    }

    fun openSystemTtsSettings(uiContext: Context): Boolean {
        val settingsIntent = Intent("com.android.settings.TTS_SETTINGS").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            uiContext.startActivity(settingsIntent)
            true
        } catch (_: Exception) {
            openTalkBackSettings(uiContext)
        }
    }

    fun openTalkBackSettings(uiContext: Context): Boolean {
        val accessibilityIntent = Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            uiContext.startActivity(accessibilityIntent)
            true
        } catch (e: Exception) {
            Log.e(TAG, "Unable to open accessibility settings", e)
            false
        }
    }

    fun extractWaveformFromWav(wavBytes: ByteArray, barCount: Int = 36): List<Float> {
        val headerOffset = 44
        if (wavBytes.size <= headerOffset + 4) return defaultWaveformBars(barCount)

        val sampleCount = (wavBytes.size - headerOffset) / 2
        if (sampleCount <= 0) return defaultWaveformBars(barCount)

        val step = max(1, sampleCount / barCount)
        val bars = ArrayList<Float>(barCount)

        for (b in 0 until barCount) {
            val startSample = b * step
            val endSample = min(sampleCount, startSample + step)
            var peak = 0
            val innerStride = max(1, (endSample - startSample) / 32)
            var i = startSample
            while (i < endSample) {
                val byteIdx = headerOffset + i * 2
                if (byteIdx + 1 < wavBytes.size) {
                    val lo = wavBytes[byteIdx].toInt() and 0xFF
                    val hi = wavBytes[byteIdx + 1].toInt()
                    val sample = (hi shl 8) or lo
                    val magnitude = abs(sample)
                    if (magnitude > peak) peak = magnitude
                }
                i += innerStride
            }
            val normalized = (peak / 28000f).coerceIn(0.10f, 1.0f)
            bars.add(normalized)
        }
        return bars
    }

    fun estimateWavDurationMs(wavBytes: ByteArray): Int {
        val pcmBytes = max(0, wavBytes.size - 44)
        return ((pcmBytes / 48_000f) * 1000f).toInt()
    }

    fun playWavBytes(
        wavBytes: ByteArray,
        speed: Float,
        engineLabel: String
    ) {
        stop()
        currentSpeed = speed.coerceIn(0.6f, 1.6f)
        val bars = extractWaveformFromWav(wavBytes)

        try {
            val file = File(context.cacheDir, "goya_tts_${System.currentTimeMillis()}.wav")
            file.writeBytes(wavBytes)
            tempAudioFile = file

            val player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                setDataSource(file.absolutePath)
                prepare()
                try {
                    playbackParams = PlaybackParams().setSpeed(currentSpeed)
                } catch (e: Exception) {
                    Log.w(TAG, "Unable to set playback speed $currentSpeed", e)
                }
                setOnCompletionListener {
                    progressJob?.cancel()
                    _playbackState.value = _playbackState.value.copy(
                        isPlaying = false,
                        isPaused = false,
                        progress = 1f,
                        currentPositionMs = duration
                    )
                }
                start()
            }
            mediaPlayer = player

            _playbackState.value = PlaybackUiState(
                isPlaying = true,
                isPaused = false,
                progress = 0f,
                currentPositionMs = 0,
                durationMs = max(1, player.duration),
                waveformBars = bars,
                activeEngineLabel = engineLabel
            )
            startProgressTicker()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to play WAV audio", e)
            stop()
            throw e
        }
    }

    fun speakWithOnDeviceTts(text: String, speed: Float): Boolean {
        if (!onDeviceTtsReady || !_onDevicePersianAvailable.value) return false
        stop()
        onDeviceTts?.setSpeechRate(speed.coerceIn(0.6f, 1.6f))
        val utteranceId = UUID.randomUUID().toString()
        val result = onDeviceTts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        return result == TextToSpeech.SUCCESS
    }

    fun speakPhoneticFallback(phoneticText: String, speed: Float): Boolean {
        if (!onDeviceTtsReady || !_canUsePhoneticFallback.value || phoneticText.isBlank()) return false
        stop()
        onDeviceTts?.setSpeechRate((speed * 0.92f).coerceIn(0.6f, 1.5f))
        val utteranceId = UUID.randomUUID().toString()
        val result = onDeviceTts?.speak(phoneticText, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        return result == TextToSpeech.SUCCESS
    }

    fun pause() {
        val player = mediaPlayer ?: return
        if (player.isPlaying) {
            player.pause()
            progressJob?.cancel()
            _playbackState.value = _playbackState.value.copy(
                isPlaying = false,
                isPaused = true
            )
        }
    }

    fun resume() {
        val player = mediaPlayer ?: return
        if (!player.isPlaying) {
            try {
                player.playbackParams = PlaybackParams().setSpeed(currentSpeed)
            } catch (_: Exception) {
            }
            player.start()
            _playbackState.value = _playbackState.value.copy(
                isPlaying = true,
                isPaused = false
            )
            startProgressTicker()
        }
    }

    fun updateSpeed(speed: Float) {
        currentSpeed = speed.coerceIn(0.6f, 1.6f)
        val player = mediaPlayer
        if (player != null && player.isPlaying) {
            try {
                player.playbackParams = PlaybackParams().setSpeed(currentSpeed)
            } catch (e: Exception) {
                Log.w(TAG, "Unable to update live speed", e)
            }
        }
    }

    fun stop() {
        progressJob?.cancel()
        progressJob = null
        try {
            mediaPlayer?.stop()
        } catch (_: Exception) {
        }
        try {
            mediaPlayer?.release()
        } catch (_: Exception) {
        }
        mediaPlayer = null
        tempAudioFile?.delete()
        tempAudioFile = null

        onDeviceTts?.stop()

        _playbackState.value = _playbackState.value.copy(
            isPlaying = false,
            isPaused = false,
            progress = 0f,
            currentPositionMs = 0
        )
    }

    fun release() {
        stop()
        try {
            onDeviceTts?.shutdown()
        } catch (_: Exception) {
        }
        onDeviceTts = null
    }

    private fun startProgressTicker() {
        progressJob?.cancel()
        progressJob = scope.launch(Dispatchers.Main) {
            while (isActive) {
                val player = mediaPlayer ?: break
                if (player.isPlaying) {
                    val dur = max(1, player.duration)
                    val pos = player.currentPosition.coerceIn(0, dur)
                    _playbackState.value = _playbackState.value.copy(
                        isPlaying = true,
                        isPaused = false,
                        currentPositionMs = pos,
                        durationMs = dur,
                        progress = (pos.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
                    )
                }
                delay(60L)
            }
        }
    }
}
