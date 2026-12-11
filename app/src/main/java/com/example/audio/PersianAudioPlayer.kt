package com.example.audio

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.PlaybackParams
import android.os.Build
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
    private var audioTrack: AudioTrack? = null
    private var streamJob: Job? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    @Volatile
    private var isStreamPaused = false

    @Volatile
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

    private fun queryNonSelfTtsEngines(): List<String> {
        return try {
            val intent = Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE)
            @Suppress("DEPRECATION")
            val resolved = context.packageManager.queryIntentServices(intent, PackageManager.GET_META_DATA)
            resolved.mapNotNull { it.serviceInfo?.packageName }
                .distinct()
                .filter { it != context.packageName }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to query secondary TTS engines", e)
            emptyList()
        }
    }

    private fun initOnDeviceTts(enginePackage: String? = null, candidateEngines: List<String>? = null) {
        try {
            val allOtherEngines = candidateEngines ?: queryNonSelfTtsEngines()
            // Avoid binding to Goya itself if Goya is the default system engine
            val targetPkg = enginePackage ?: allOtherEngines.firstOrNull()

            lateinit var createdTts: TextToSpeech
            val listener = TextToSpeech.OnInitListener { status ->
                if (status == TextToSpeech.SUCCESS) {
                    val ownPackage = context.packageName
                    val currentPkg = enginePackage ?: createdTts.defaultEngine
                    val remaining = allOtherEngines.filter { it != currentPkg && it != ownPackage }

                    if (currentPkg == ownPackage) {
                        try {
                            createdTts.shutdown()
                        } catch (_: Exception) {
                        }
                        if (remaining.isNotEmpty()) {
                            initOnDeviceTts(enginePackage = remaining.first(), candidateEngines = remaining.drop(1))
                        } else {
                            onDeviceTtsReady = false
                            _onDevicePersianAvailable.value = false
                            _activeDeviceEngineName.value = null
                        }
                        return@OnInitListener
                    }

                    val persianLocale = Locale.forLanguageTag("fa-IR")
                    val faLang = Locale.forLanguageTag("fa")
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
                    } else if (remaining.isNotEmpty()) {
                        try {
                            createdTts.shutdown()
                        } catch (_: Exception) {
                        }
                        initOnDeviceTts(enginePackage = remaining.first(), candidateEngines = remaining.drop(1))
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

            createdTts = if (targetPkg != null && targetPkg != context.packageName) {
                TextToSpeech(context.applicationContext, listener, targetPkg)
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
        val meta = WavPcmUtils.parseHeader(wavBytes)
        if (meta.dataLength <= 4) return defaultWaveformBars(barCount)
        return extractWaveformFromPcm16(wavBytes, meta.dataOffset, meta.dataLength, barCount)
    }

    private fun extractWaveformFromPcm16(
        bytes: ByteArray,
        offset: Int,
        length: Int,
        barCount: Int = 36
    ): List<Float> {
        val sampleCount = length / 2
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
                val byteIdx = offset + i * 2
                if (byteIdx + 1 < bytes.size) {
                    val lo = bytes[byteIdx].toInt() and 0xFF
                    val hi = bytes[byteIdx + 1].toInt()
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
        return WavPcmUtils.parseHeader(wavBytes).durationMs
    }

    /**
     * Streams WAV audio via Android AudioTrack (MODE_STREAM) following gradium-ai/xn-ptts Phonon
     * low-latency playback architecture—eliminating MediaPlayer temp files, prepare stalls, and
     * PlaybackParams state crashes.
     */
    fun playWavBytes(
        wavBytes: ByteArray,
        speed: Float,
        engineLabel: String
    ) {
        stop()
        currentSpeed = speed.coerceIn(0.6f, 1.6f)
        val meta = WavPcmUtils.parseHeader(wavBytes)
        if (meta.dataLength <= 0) {
            Log.w(TAG, "Empty PCM payload in playWavBytes")
            return
        }

        val bars = if (meta.bitsPerSample == 16) {
            extractWaveformFromPcm16(wavBytes, meta.dataOffset, meta.dataLength)
        } else {
            defaultWaveformBars()
        }
        val durationMs = max(1, meta.durationMs)

        streamJob = scope.launch(Dispatchers.IO) {
            var track: AudioTrack? = null
            try {
                requestAudioFocus()
                track = createStreamingAudioTrack(
                    sampleRate = meta.sampleRate,
                    channelCount = meta.channelCount,
                    audioFormat = meta.audioFormat,
                    speed = currentSpeed
                )
                audioTrack = track
                track.play()

                _playbackState.value = PlaybackUiState(
                    isPlaying = true,
                    isPaused = false,
                    progress = 0f,
                    currentPositionMs = 0,
                    durationMs = durationMs,
                    waveformBars = bars,
                    activeEngineLabel = engineLabel
                )

                val chunkSize = WavPcmUtils.frameAlignedChunkSize(
                    sampleRate = meta.sampleRate,
                    channelCount = meta.channelCount,
                    bitsPerSample = meta.bitsPerSample
                )
                val endOffset = meta.dataOffset + meta.dataLength
                var offset = meta.dataOffset

                while (offset < endOffset && isActive) {
                    while (isStreamPaused && isActive) {
                        delay(40L)
                    }
                    if (!isActive) break

                    val toWrite = min(chunkSize, endOffset - offset)
                    val written = track.write(wavBytes, offset, toWrite, AudioTrack.WRITE_BLOCKING)
                    if (written < 0) {
                        Log.w(TAG, "AudioTrack write error: $written")
                        break
                    }
                    offset += written
                    val bytesPlayed = offset - meta.dataOffset
                    val ratio = (bytesPlayed.toFloat() / meta.dataLength.toFloat()).coerceIn(0f, 1f)
                    _playbackState.value = _playbackState.value.copy(
                        isPlaying = !isStreamPaused,
                        isPaused = isStreamPaused,
                        progress = ratio,
                        currentPositionMs = (durationMs * ratio).toInt()
                    )
                }

                // Wait briefly so AudioTrack drains the final buffered frames before marking complete
                if (isActive && !isStreamPaused) {
                    delay(120L)
                    _playbackState.value = _playbackState.value.copy(
                        isPlaying = false,
                        isPaused = false,
                        progress = 1f,
                        currentPositionMs = durationMs
                    )
                }
            } catch (_: CancellationException) {
                // Normal stop/interruption
            } catch (e: Exception) {
                Log.e(TAG, "Failed streaming WAV via AudioTrack", e)
            } finally {
                releaseTrackAndFocus(track)
            }
        }
    }

    /**
     * Progressive real-time PCM streaming session (Phonon / xn-ptts pattern) so the first
     * synthesized clause starts speaking immediately while later clauses synthesize.
     */
    inner class PcmStreamSession(
        private val sampleRate: Int,
        private val engineLabel: String,
        speed: Float
    ) {
        private var track: AudioTrack? = null
        private var bytesWrittenTotal = 0

        init {
            stop()
            currentSpeed = speed.coerceIn(0.6f, 1.6f)
            requestAudioFocus()
            track = createStreamingAudioTrack(
                sampleRate = sampleRate,
                channelCount = 1,
                audioFormat = AudioFormat.ENCODING_PCM_16BIT,
                speed = currentSpeed
            ).also {
                audioTrack = it
                it.play()
            }
            _playbackState.value = PlaybackUiState(
                isPlaying = true,
                isPaused = false,
                progress = 0.08f,
                currentPositionMs = 0,
                durationMs = 0,
                waveformBars = defaultWaveformBars(),
                activeEngineLabel = engineLabel
            )
        }

        suspend fun writePcm16Clause(pcm16Bytes: ByteArray) = withContext(Dispatchers.IO) {
            val activeTrack = track ?: return@withContext
            if (pcm16Bytes.isEmpty()) return@withContext

            val clauseBars = extractWaveformFromPcm16(pcm16Bytes, 0, pcm16Bytes.size)
            val chunkSize = WavPcmUtils.frameAlignedChunkSize(sampleRate, 1, 16)
            var offset = 0
            while (offset < pcm16Bytes.size && coroutineContextIsActive()) {
                while (isStreamPaused && coroutineContextIsActive()) {
                    delay(40L)
                }
                if (!coroutineContextIsActive()) break

                val toWrite = min(chunkSize, pcm16Bytes.size - offset)
                val written = activeTrack.write(pcm16Bytes, offset, toWrite, AudioTrack.WRITE_BLOCKING)
                if (written < 0) break
                offset += written
                bytesWrittenTotal += written

                val playedMs = ((bytesWrittenTotal / (sampleRate * 2f)) * 1000f).toInt()
                _playbackState.value = _playbackState.value.copy(
                    isPlaying = !isStreamPaused,
                    isPaused = isStreamPaused,
                    currentPositionMs = playedMs,
                    durationMs = max(playedMs, _playbackState.value.durationMs),
                    progress = 0.5f,
                    waveformBars = clauseBars
                )
            }
        }

        suspend fun complete() {
            val totalMs = ((bytesWrittenTotal / (sampleRate * 2f)) * 1000f).toInt().coerceAtLeast(1)
            delay(120L)
            _playbackState.value = _playbackState.value.copy(
                isPlaying = false,
                isPaused = false,
                progress = 1f,
                currentPositionMs = totalMs,
                durationMs = totalMs
            )
            close()
        }

        fun close() {
            releaseTrackAndFocus(track)
            track = null
        }

        private suspend fun coroutineContextIsActive(): Boolean {
            return kotlinx.coroutines.currentCoroutineContext()[Job]?.isActive != false && audioTrack === track
        }
    }

    fun startPcmStream(sampleRate: Int, engineLabel: String, speed: Float): PcmStreamSession {
        return PcmStreamSession(sampleRate = sampleRate, engineLabel = engineLabel, speed = speed)
    }

    private fun createStreamingAudioTrack(
        sampleRate: Int,
        channelCount: Int,
        audioFormat: Int,
        speed: Float
    ): AudioTrack {
        val channelMask = if (channelCount >= 2) {
            AudioFormat.CHANNEL_OUT_STEREO
        } else {
            AudioFormat.CHANNEL_OUT_MONO
        }
        val minBuf = AudioTrack.getMinBufferSize(sampleRate, channelMask, audioFormat)
        val bufferSize = max(minBuf * 2, 16_384)

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(audioFormat)
                    .setSampleRate(sampleRate)
                    .setChannelMask(channelMask)
                    .build()
            )
            .setBufferSizeInBytes(bufferSize)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        applyPlaybackSpeed(track, speed)
        return track
    }

    private fun applyPlaybackSpeed(track: AudioTrack, speed: Float) {
        val clamped = speed.coerceIn(0.6f, 1.6f)
        if (abs(clamped - 1.0f) < 0.02f) return
        try {
            track.playbackParams = PlaybackParams().setSpeed(clamped)
        } catch (e: Exception) {
            Log.w(TAG, "Unable to apply AudioTrack playback speed $clamped; continuing at 1.0x", e)
        }
    }

    private fun requestAudioFocus() {
        val am = audioManager ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .build()
                audioFocusRequest = req
                am.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                am.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Audio focus request skipped", e)
        }
    }

    private fun releaseTrackAndFocus(track: AudioTrack?) {
        if (track != null) {
            try {
                if (track.playState == AudioTrack.PLAYSTATE_PLAYING || track.playState == AudioTrack.PLAYSTATE_PAUSED) {
                    track.pause()
                    track.flush()
                }
            } catch (_: Exception) {
            }
            try {
                track.release()
            } catch (_: Exception) {
            }
            if (audioTrack === track) {
                audioTrack = null
            }
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                audioFocusRequest?.let { audioManager?.abandonAudioFocusRequest(it) }
                audioFocusRequest = null
            }
        } catch (_: Exception) {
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
        val track = audioTrack ?: return
        try {
            if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                isStreamPaused = true
                track.pause()
                _playbackState.value = _playbackState.value.copy(
                    isPlaying = false,
                    isPaused = true
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to pause AudioTrack", e)
        }
    }

    fun resume() {
        val track = audioTrack ?: return
        try {
            if (isStreamPaused || track.playState == AudioTrack.PLAYSTATE_PAUSED) {
                isStreamPaused = false
                applyPlaybackSpeed(track, currentSpeed)
                track.play()
                _playbackState.value = _playbackState.value.copy(
                    isPlaying = true,
                    isPaused = false
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to resume AudioTrack", e)
        }
    }

    fun updateSpeed(speed: Float) {
        currentSpeed = speed.coerceIn(0.6f, 1.6f)
        audioTrack?.let { applyPlaybackSpeed(it, currentSpeed) }
    }

    fun stop() {
        isStreamPaused = false
        streamJob?.cancel()
        streamJob = null
        val track = audioTrack
        audioTrack = null
        releaseTrackAndFocus(track)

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
}
