package com.example.ui

import android.app.Application
import android.content.Context
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.PersianAiRepository
import com.example.audio.NetworkMonitor
import com.example.audio.PersianAudioPlayer
import com.example.audio.PersianOfflinePhonetics
import com.example.audio.PlaybackUiState
import com.example.data.CacheStats
import com.example.data.OfflineAudioCache
import com.example.data.PreferencesRepository
import com.example.model.AccessibilitySettings
import com.example.model.AiProviderRoute
import com.example.model.AppTab
import com.example.model.GoyaCatalog
import com.example.model.OfflinePackProgress
import com.example.model.PersianPhrase
import com.example.model.ReadingAidInfo
import com.example.model.SpokenHistoryItem
import com.example.model.ThemePreference
import com.example.model.TtsEngineMode
import com.example.offline.TinyAvaModelManager
import com.example.offline.TinyAvaModelState
import com.example.offline.TinyAvaOfflineEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val TAG = "GoyaViewModel"

sealed interface SynthesisUiState {
    data object Idle : SynthesisUiState
    data object Loading : SynthesisUiState
    data class Ready(val modelUsed: String) : SynthesisUiState
    data class Error(
        val message: String,
        val showInstallOfflineVoice: Boolean = false,
        val showDownloadTinyAva: Boolean = false
    ) : SynthesisUiState
}

sealed interface ReadingAidUiState {
    data object Idle : ReadingAidUiState
    data object Loading : ReadingAidUiState
    data class Success(val info: ReadingAidInfo) : ReadingAidUiState
    data class Error(val message: String) : ReadingAidUiState
}

class GoyaViewModel(application: Application) : AndroidViewModel(application) {

    private val preferencesRepository = PreferencesRepository(application.applicationContext)
    private val aiRepository = PersianAiRepository()
    private val audioPlayer = PersianAudioPlayer(application.applicationContext, viewModelScope)
    private val offlineCache = OfflineAudioCache(application.applicationContext)
    private val networkMonitor = NetworkMonitor(application.applicationContext)
    private val tinyAvaModelManager = TinyAvaModelManager(application.applicationContext)
    private val tinyAvaEngine = TinyAvaOfflineEngine(tinyAvaModelManager)

    val settings: StateFlow<AccessibilitySettings> = preferencesRepository.settingsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = AccessibilitySettings()
        )

    val playbackState: StateFlow<PlaybackUiState> = audioPlayer.playbackState
    val onDevicePersianAvailable: StateFlow<Boolean> = audioPlayer.onDevicePersianAvailable
    val canUsePhoneticFallback: StateFlow<Boolean> = audioPlayer.canUsePhoneticFallback
    val activeDeviceEngineName: StateFlow<String?> = audioPlayer.activeDeviceEngineName
    val isOnline: StateFlow<Boolean> = networkMonitor.isOnline
    val tinyAvaModelState: StateFlow<TinyAvaModelState> = tinyAvaModelManager.state
    val isPerplexityConfigured: Boolean = aiRepository.isPerplexityConfigured

    private val _currentTab = MutableStateFlow(AppTab.SPEAK)
    val currentTab: StateFlow<AppTab> = _currentTab.asStateFlow()

    private val _inputText = MutableStateFlow(
        "سلام! به دستیار صوتی گویا خوش آمدید. متن فارسی خود را بنویسید تا با صدای طبیعی برایتان بخوانم."
    )
    val inputText: StateFlow<String> = _inputText.asStateFlow()

    private val _synthesisState = MutableStateFlow<SynthesisUiState>(SynthesisUiState.Idle)
    val synthesisState: StateFlow<SynthesisUiState> = _synthesisState.asStateFlow()

    private val _readingAidState = MutableStateFlow<ReadingAidUiState>(ReadingAidUiState.Idle)
    val readingAidState: StateFlow<ReadingAidUiState> = _readingAidState.asStateFlow()

    private val _isTransformingText = MutableStateFlow(false)
    val isTransformingText: StateFlow<Boolean> = _isTransformingText.asStateFlow()

    private val _history = MutableStateFlow<List<SpokenHistoryItem>>(emptyList())
    val history: StateFlow<List<SpokenHistoryItem>> = _history.asStateFlow()

    private val _cachedTexts = MutableStateFlow<Set<String>>(emptySet())
    val cachedTexts: StateFlow<Set<String>> = _cachedTexts.asStateFlow()

    private val _cacheStats = MutableStateFlow(CacheStats())
    val cacheStats: StateFlow<CacheStats> = _cacheStats.asStateFlow()

    private val _offlinePackProgress = MutableStateFlow(OfflinePackProgress())
    val offlinePackProgress: StateFlow<OfflinePackProgress> = _offlinePackProgress.asStateFlow()

    private val _isGoyaPreferredEngine = MutableStateFlow(checkIsPreferredEngine())
    val isGoyaPreferredEngine: StateFlow<Boolean> = _isGoyaPreferredEngine.asStateFlow()

    private var lastAutoSpokenClipboardText: String? = null

    init {
        refreshOfflineCacheState()
        tinyAvaModelManager.refreshState()
    }

    private fun checkIsPreferredEngine(): Boolean {
        return try {
            val app = getApplication<Application>()
            val defaultSynth = android.provider.Settings.Secure.getString(
                app.contentResolver,
                "tts_default_synth"
            )
            defaultSynth == app.packageName
        } catch (_: Exception) {
            false
        }
    }

    private fun refreshOfflineCacheState() {
        viewModelScope.launch {
            _history.value = offlineCache.getRecentHistory(limit = 10)
            _cachedTexts.value = offlineCache.getCachedTexts()
            _cacheStats.value = offlineCache.getCacheStats()
        }
    }

    fun selectTab(tab: AppTab) {
        _currentTab.value = tab
    }

    fun updateInputText(newText: String) {
        _inputText.value = newText
        if (_synthesisState.value is SynthesisUiState.Error) {
            _synthesisState.value = SynthesisUiState.Idle
        }
    }

    fun handlePastedText(pastedText: String) {
        val cleaned = pastedText.trim()
        if (cleaned.isEmpty()) return
        _inputText.value = pastedText
        lastAutoSpokenClipboardText = cleaned
        if (_synthesisState.value is SynthesisUiState.Error) {
            _synthesisState.value = SynthesisUiState.Idle
        }
        if (settings.value.autoSpeakClipboard) {
            speakText(cleaned, forceAutoAid = settings.value.autoReadingAid)
        }
    }

    fun handleExternalClipboardUpdate(clipText: String?) {
        if (!settings.value.autoSpeakClipboard) return
        val cleaned = clipText?.trim().orEmpty()
        if (cleaned.isEmpty()) return
        if (cleaned == lastAutoSpokenClipboardText) return

        lastAutoSpokenClipboardText = cleaned
        _inputText.value = cleaned
        speakText(cleaned, forceAutoAid = settings.value.autoReadingAid)
    }

    fun clearInputText() {
        _inputText.value = ""
        _readingAidState.value = ReadingAidUiState.Idle
        _synthesisState.value = SynthesisUiState.Idle
    }

    fun dismissError() {
        if (_synthesisState.value is SynthesisUiState.Error) {
            _synthesisState.value = SynthesisUiState.Idle
        }
        if (_readingAidState.value is ReadingAidUiState.Error) {
            _readingAidState.value = ReadingAidUiState.Idle
        }
    }

    fun recheckDeviceTts() {
        _isGoyaPreferredEngine.value = checkIsPreferredEngine()
        audioPlayer.recheckOnDeviceTts()
        tinyAvaModelManager.refreshState()
    }

    fun downloadTinyAvaModel() {
        if (!isOnline.value) {
            _synthesisState.value = SynthesisUiState.Error(
                message = "برای دریافت فایل مدل آفلاین Tiny-Ava (~۳۴ مگابایت) از Hugging Face به اینترنت نیاز است.",
                showDownloadTinyAva = false
            )
            return
        }
        viewModelScope.launch {
            tinyAvaModelManager.downloadTinyAvaModel {
                tinyAvaEngine.invalidate()
            }
            if (tinyAvaModelManager.isModelReady()) {
                _synthesisState.value = SynthesisUiState.Ready("Tiny-Ava v2 Offline آماده است")
            }
        }
    }

    fun cancelTinyAvaDownload() {
        tinyAvaModelManager.cancelDownload()
    }

    fun deleteTinyAvaModel() {
        viewModelScope.launch {
            tinyAvaEngine.invalidate()
            tinyAvaModelManager.deleteModel()
        }
    }

    fun openPreferredEngineSettings(uiContext: Context) {
        if (!audioPlayer.openSystemTtsSettings(uiContext)) {
            _synthesisState.value = SynthesisUiState.Error(
                message = "Open Android Settings > Accessibility > Text-to-speech output > Preferred engine and select Goya Voice."
            )
        }
    }

    fun openTalkBackSettings(uiContext: Context) {
        if (!audioPlayer.openTalkBackSettings(uiContext)) {
            _synthesisState.value = SynthesisUiState.Error(
                message = "Open Android Settings > Accessibility > TalkBack."
            )
        }
    }

    fun installOfflinePersianVoice(uiContext: Context) {
        val launched = audioPlayer.openInstallPersianVoice(uiContext)
        if (!launched) {
            _synthesisState.value = SynthesisUiState.Error(
                message = "Open Android Settings > Accessibility > Text-to-speech output to install Persian (fa-IR)."
            )
        }
    }

    fun speakCurrentText() {
        val text = _inputText.value.trim()
        if (text.isEmpty()) {
            _synthesisState.value = SynthesisUiState.Error("لطفاً متن فارسی را وارد کنید • Please enter Persian text to speak.")
            return
        }
        speakText(text, forceAutoAid = settings.value.autoReadingAid)
    }

    fun speakText(text: String, forceAutoAid: Boolean = false) {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return

        val currentSettings = settings.value
        val voice = GoyaCatalog.voices.firstOrNull { it.id == currentSettings.selectedVoiceId }
            ?: GoyaCatalog.voices.first()
        val tinyVoice = GoyaCatalog.tinyAvaVoices.firstOrNull { it.id == currentSettings.tinyAvaVoiceId }
            ?: GoyaCatalog.tinyAvaVoices.first()
        val style = GoyaCatalog.styles.firstOrNull { it.id == currentSettings.selectedStyleId }
            ?: GoyaCatalog.styles.first()
        val online = isOnline.value

        viewModelScope.launch {
            // 1. Explicit Tiny-Ava ONNX offline mode
            if (currentSettings.engineMode == TtsEngineMode.TINY_AVA_OFFLINE) {
                if (synthesizeAndPlayTinyAva(cleaned, tinyVoice.id, tinyVoice.displayName, currentSettings.playbackSpeed, forceAutoAid)) {
                    return@launch
                }
                if (tryPlayCachedAudio(cleaned, voice.id, style.id, allowAnyVoice = true, forceAutoAid = forceAutoAid)) {
                    return@launch
                }
                if (trySecondaryOfflineFallback(cleaned, currentSettings, forceAutoAid)) {
                    return@launch
                }
                _synthesisState.value = SynthesisUiState.Error(
                    message = "مدل آفلاین Tiny-Ava هنوز دانلود نشده است. دکمه دانلود را بزنید تا فایل از Hugging Face روی گوشی ذخیره شود.",
                    showInstallOfflineVoice = !onDevicePersianAvailable.value,
                    showDownloadTinyAva = !tinyAvaEngine.isAvailable()
                )
                return@launch
            }

            // 2. Explicit System Device TTS mode
            if (currentSettings.engineMode == TtsEngineMode.ON_DEVICE_TTS) {
                if (onDevicePersianAvailable.value &&
                    audioPlayer.speakWithOnDeviceTts(cleaned, currentSettings.playbackSpeed)
                ) {
                    _synthesisState.value = SynthesisUiState.Ready("Offline • Device TTS (fa-IR)")
                    if (forceAutoAid) fetchReadingAid(cleaned)
                    return@launch
                }
                if (synthesizeAndPlayTinyAva(cleaned, tinyVoice.id, tinyVoice.displayName, currentSettings.playbackSpeed, forceAutoAid)) {
                    return@launch
                }
                if (tryPlayCachedAudio(cleaned, voice.id, style.id, allowAnyVoice = true, forceAutoAid = forceAutoAid)) {
                    return@launch
                }
                if (canUsePhoneticFallback.value &&
                    audioPlayer.speakPhoneticFallback(PersianOfflinePhonetics.toSpeakablePhonetic(cleaned), currentSettings.playbackSpeed)
                ) {
                    _synthesisState.value = SynthesisUiState.Ready("Offline Phonetic • Tiny-Ava توصیه می‌شود")
                    if (forceAutoAid) fetchReadingAid(cleaned)
                    return@launch
                }

                _synthesisState.value = SynthesisUiState.Error(
                    message = "موتور آفلاین روی دستگاه یافت نشد. می‌توانید موتور Tiny-Ava را از Hugging Face دانلود کنید.",
                    showInstallOfflineVoice = true,
                    showDownloadTinyAva = !tinyAvaEngine.isAvailable()
                )
                return@launch
            }

            // 3. Check persistent offline cache first (exact match online, or any cached voice offline)
            if (tryPlayCachedAudio(cleaned, voice.id, style.id, allowAnyVoice = !online, forceAutoAid = forceAutoAid)) {
                return@launch
            }

            // 4. If currently offline: Tiny-Ava ONNX -> System fa-IR TTS -> Phonetic Fallback!
            if (!online) {
                if (currentSettings.engineMode == TtsEngineMode.AUTO_HYBRID &&
                    synthesizeAndPlayTinyAva(cleaned, tinyVoice.id, tinyVoice.displayName, currentSettings.playbackSpeed, forceAutoAid)
                ) {
                    return@launch
                }
                if (currentSettings.engineMode == TtsEngineMode.AUTO_HYBRID &&
                    trySecondaryOfflineFallback(cleaned, currentSettings, forceAutoAid)
                ) {
                    return@launch
                }
                _synthesisState.value = SynthesisUiState.Error(
                    message = "در حالت آفلاین هستید. برای خوانش طبیعی هر متن کپی‌شده بدون اینترنت، موتور آفلاین Tiny-Ava را یک‌بار دانلود کنید.",
                    showInstallOfflineVoice = !onDevicePersianAvailable.value,
                    showDownloadTinyAva = !tinyAvaEngine.isAvailable()
                )
                if (forceAutoAid) fetchReadingAid(cleaned)
                return@launch
            }

            // 5. Online synthesis via Gemini 3.8 Flash TTS + save to persistent disk cache
            _synthesisState.value = SynthesisUiState.Loading
            if (forceAutoAid) {
                fetchReadingAid(cleaned)
            }
            try {
                val result = aiRepository.synthesizePersianSpeech(
                    text = cleaned,
                    voiceName = voice.id,
                    stylePrompt = style.stylePrompt
                )
                val durationMs = audioPlayer.estimateWavDurationMs(result.wavBytes)
                offlineCache.saveAudio(
                    text = cleaned,
                    voiceId = voice.id,
                    voiceName = voice.displayName,
                    styleId = style.id,
                    styleLabel = style.label,
                    wavBytes = result.wavBytes,
                    durationMs = durationMs
                )
                refreshOfflineCacheState()

                audioPlayer.playWavBytes(
                    wavBytes = result.wavBytes,
                    speed = settings.value.playbackSpeed,
                    engineLabel = "${voice.displayName} • ${style.label}"
                )
                _synthesisState.value = SynthesisUiState.Ready(result.modelUsed)
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Persian speech synthesis timed out", e)
                if (synthesizeAndPlayTinyAva(cleaned, tinyVoice.id, tinyVoice.displayName, settings.value.playbackSpeed, false)) return@launch
                if (trySecondaryOfflineFallback(cleaned, settings.value, false)) return@launch
                _synthesisState.value = SynthesisUiState.Error(
                    "Speech synthesis timed out. Please retry or download Tiny-Ava Offline.",
                    showInstallOfflineVoice = !onDevicePersianAvailable.value,
                    showDownloadTinyAva = !tinyAvaEngine.isAvailable()
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Persian speech synthesis failed", e)
                if (synthesizeAndPlayTinyAva(cleaned, tinyVoice.id, tinyVoice.displayName, settings.value.playbackSpeed, false)) return@launch
                if (trySecondaryOfflineFallback(cleaned, settings.value, false)) return@launch
                _synthesisState.value = SynthesisUiState.Error(
                    e.localizedMessage ?: "Could not synthesize Persian speech.",
                    showInstallOfflineVoice = !onDevicePersianAvailable.value,
                    showDownloadTinyAva = !tinyAvaEngine.isAvailable()
                )
            }
        }
    }

    private suspend fun synthesizeAndPlayTinyAva(
        text: String,
        voiceId: String,
        voiceName: String,
        speed: Float,
        forceAutoAid: Boolean
    ): Boolean {
        if (!tinyAvaEngine.isAvailable()) return false
        var streamSession: PersianAudioPlayer.PcmStreamSession? = null
        return try {
            _synthesisState.value = SynthesisUiState.Loading
            if (forceAutoAid) fetchReadingAid(text)
            val wavBytes = tinyAvaEngine.synthesizeStreaming(
                text = text,
                voiceId = voiceId,
                speed = speed
            ) { clausePcm, sampleRate, _ ->
                if (streamSession == null) {
                    streamSession = audioPlayer.startPcmStream(
                        sampleRate = sampleRate,
                        engineLabel = "Tiny-Ava Stream • $voiceName",
                        speed = 1.0f // Speed already applied by Tiny-Ava neural duration predictor
                    )
                    _synthesisState.value = SynthesisUiState.Ready("Tiny-Ava v2 Offline (Streaming)")
                }
                streamSession?.writePcm16Clause(clausePcm)
            }
            streamSession?.complete()
            val durationMs = audioPlayer.estimateWavDurationMs(wavBytes)
            offlineCache.saveAudio(
                text = text,
                voiceId = "tiny_ava_$voiceId",
                voiceName = "Tiny-Ava • $voiceName",
                styleId = "offline_onnx",
                styleLabel = "Offline Neural",
                wavBytes = wavBytes,
                durationMs = durationMs
            )
            refreshOfflineCacheState()
            _synthesisState.value = SynthesisUiState.Ready("Tiny-Ava v2 Offline (ONNX)")
            true
        } catch (e: CancellationException) {
            streamSession?.close()
            throw e
        } catch (e: Exception) {
            streamSession?.close()
            Log.e(TAG, "Tiny-Ava ONNX synthesis failed", e)
            false
        }
    }

    private suspend fun tryPlayCachedAudio(
        cleaned: String,
        voiceId: String,
        styleId: String,
        allowAnyVoice: Boolean,
        forceAutoAid: Boolean
    ): Boolean {
        val cached = offlineCache.findAudio(
            text = cleaned,
            preferredVoiceId = voiceId,
            preferredStyleId = styleId,
            allowAnyVoiceFallback = allowAnyVoice
        ) ?: return false

        audioPlayer.playWavBytes(
            wavBytes = cached.wavBytes,
            speed = settings.value.playbackSpeed,
            engineLabel = "Offline Ready • ${cached.voiceName}"
        )
        _synthesisState.value = SynthesisUiState.Ready("Offline Cached Audio")
        if (forceAutoAid) fetchReadingAid(cleaned)
        return true
    }

    private fun trySecondaryOfflineFallback(
        text: String,
        currentSettings: AccessibilitySettings,
        forceAutoAid: Boolean
    ): Boolean {
        if (onDevicePersianAvailable.value &&
            audioPlayer.speakWithOnDeviceTts(text, currentSettings.playbackSpeed)
        ) {
            _synthesisState.value = SynthesisUiState.Ready("Offline • Device TTS (fa-IR)")
            if (forceAutoAid) fetchReadingAid(text)
            return true
        }
        if (canUsePhoneticFallback.value &&
            audioPlayer.speakPhoneticFallback(
                PersianOfflinePhonetics.toSpeakablePhonetic(text),
                currentSettings.playbackSpeed
            )
        ) {
            _synthesisState.value = SynthesisUiState.Ready(
                if (tinyAvaEngine.isAvailable()) "Offline Phonetic" else "Offline Phonetic • Tiny-Ava را دانلود کنید"
            )
            if (forceAutoAid) fetchReadingAid(text)
            return true
        }
        return false
    }

    fun speakPhrase(phrase: PersianPhrase) {
        _inputText.value = phrase.persianText
        if (settings.value.autoReadingAid) {
            _readingAidState.value = ReadingAidUiState.Success(
                ReadingAidInfo(
                    persianWithEzafeHints = phrase.persianText,
                    transliteration = phrase.transliteration,
                    englishTranslation = phrase.englishMeaning,
                    pronunciationNote = if (phrase.dialogueLines.size >= 2) {
                        "Two-speaker dialogue: Kore (Sara) & Algieba (Amir)."
                    } else {
                        "Curated phrase with natural Persian cadence."
                    }
                )
            )
        }

        if (phrase.dialogueLines.size >= 2 &&
            settings.value.engineMode != TtsEngineMode.ON_DEVICE_TTS &&
            settings.value.engineMode != TtsEngineMode.TINY_AVA_OFFLINE
        ) {
            viewModelScope.launch {
                if (tryPlayCachedAudio(
                        cleaned = phrase.persianText,
                        voiceId = "dialogue_2voice",
                        styleId = "dialogue",
                        allowAnyVoice = true,
                        forceAutoAid = false
                    )
                ) {
                    return@launch
                }

                if (!isOnline.value) {
                    val tinyVoice = GoyaCatalog.tinyAvaVoices.firstOrNull { it.id == settings.value.tinyAvaVoiceId }
                        ?: GoyaCatalog.tinyAvaVoices.first()
                    if (!synthesizeAndPlayTinyAva(phrase.persianText, tinyVoice.id, tinyVoice.displayName, settings.value.playbackSpeed, false) &&
                        !trySecondaryOfflineFallback(phrase.persianText, settings.value, false)
                    ) {
                        _synthesisState.value = SynthesisUiState.Error(
                            message = "این گفت‌وگو هنوز برای پخش آفلاین ذخیره نشده است.",
                            showDownloadTinyAva = !tinyAvaEngine.isAvailable()
                        )
                    }
                    return@launch
                }

                _synthesisState.value = SynthesisUiState.Loading
                try {
                    val result = aiRepository.synthesizePersianDialogue(phrase.dialogueLines)
                    val durationMs = audioPlayer.estimateWavDurationMs(result.wavBytes)
                    offlineCache.saveAudio(
                        text = phrase.persianText,
                        voiceId = "dialogue_2voice",
                        voiceName = "Sara & Amir",
                        styleId = "dialogue",
                        styleLabel = "Dialogue",
                        wavBytes = result.wavBytes,
                        durationMs = durationMs
                    )
                    refreshOfflineCacheState()

                    audioPlayer.playWavBytes(
                        wavBytes = result.wavBytes,
                        speed = settings.value.playbackSpeed,
                        engineLabel = "2-Voice Dialogue • ${result.modelUsed}"
                    )
                    _synthesisState.value = SynthesisUiState.Ready(result.modelUsed)
                } catch (e: TimeoutCancellationException) {
                    Log.e(TAG, "Dialogue synthesis timed out", e)
                    if (!trySecondaryOfflineFallback(phrase.persianText, settings.value, false)) {
                        _synthesisState.value = SynthesisUiState.Error("Dialogue synthesis timed out.")
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "Dialogue synthesis failed", e)
                    if (!trySecondaryOfflineFallback(phrase.persianText, settings.value, false)) {
                        _synthesisState.value = SynthesisUiState.Error(
                            e.localizedMessage ?: "Could not synthesize dialogue."
                        )
                    }
                }
            }
        } else {
            speakText(phrase.persianText, forceAutoAid = false)
        }
    }

    fun downloadOfflinePhrasePack() {
        if (_offlinePackProgress.value.isDownloading) return
        if (!isOnline.value) {
            _synthesisState.value = SynthesisUiState.Error(
                "برای دانلود بسته آفلاین جملات به اینترنت نیاز است • Connect to internet once to cache all phrases for offline use."
            )
            return
        }

        viewModelScope.launch {
            val phrases = GoyaCatalog.phrases
            val voice = GoyaCatalog.voices.firstOrNull { it.id == settings.value.selectedVoiceId }
                ?: GoyaCatalog.voices.first()
            _offlinePackProgress.value = OfflinePackProgress(
                isDownloading = true,
                completed = 0,
                total = phrases.size
            )

            try {
                phrases.forEachIndexed { index, phrase ->
                    val alreadyCached = if (phrase.dialogueLines.size >= 2) {
                        offlineCache.findAudio(phrase.persianText, "dialogue_2voice", "dialogue", true) != null
                    } else {
                        offlineCache.findAudio(phrase.persianText, voice.id, phrase.defaultStyleId, true) != null
                    }

                    if (!alreadyCached) {
                        val result = if (phrase.dialogueLines.size >= 2) {
                            aiRepository.synthesizePersianDialogue(phrase.dialogueLines)
                        } else {
                            val style = GoyaCatalog.styles.firstOrNull { it.id == phrase.defaultStyleId }
                                ?: GoyaCatalog.styles.first()
                            aiRepository.synthesizePersianSpeech(
                                text = phrase.persianText,
                                voiceName = voice.id,
                                stylePrompt = style.stylePrompt
                            )
                        }

                        val durationMs = audioPlayer.estimateWavDurationMs(result.wavBytes)
                        if (phrase.dialogueLines.size >= 2) {
                            offlineCache.saveAudio(
                                text = phrase.persianText,
                                voiceId = "dialogue_2voice",
                                voiceName = "Sara & Amir",
                                styleId = "dialogue",
                                styleLabel = "Dialogue",
                                wavBytes = result.wavBytes,
                                durationMs = durationMs
                            )
                        } else {
                            val style = GoyaCatalog.styles.firstOrNull { it.id == phrase.defaultStyleId }
                                ?: GoyaCatalog.styles.first()
                            offlineCache.saveAudio(
                                text = phrase.persianText,
                                voiceId = voice.id,
                                voiceName = voice.displayName,
                                styleId = style.id,
                                styleLabel = style.label,
                                wavBytes = result.wavBytes,
                                durationMs = durationMs
                            )
                        }
                    }

                    offlineCache.saveReadingAid(
                        phrase.persianText,
                        ReadingAidInfo(
                            persianWithEzafeHints = phrase.persianText,
                            transliteration = phrase.transliteration,
                            englishTranslation = phrase.englishMeaning,
                            pronunciationNote = "Offline phrase pack ready."
                        )
                    )

                    _offlinePackProgress.value = OfflinePackProgress(
                        isDownloading = true,
                        completed = index + 1,
                        total = phrases.size
                    )
                    refreshOfflineCacheState()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Offline phrase pack caching failed", e)
                _synthesisState.value = SynthesisUiState.Error(
                    e.localizedMessage ?: "Failed while caching offline phrase pack."
                )
            } finally {
                _offlinePackProgress.value = OfflinePackProgress(
                    isDownloading = false,
                    completed = 0,
                    total = 0
                )
                refreshOfflineCacheState()
            }
        }
    }

    fun clearOfflineCache() {
        viewModelScope.launch {
            offlineCache.clearAll()
            refreshOfflineCacheState()
        }
    }

    fun loadPhraseIntoEditor(phrase: PersianPhrase) {
        _inputText.value = phrase.persianText
        _readingAidState.value = ReadingAidUiState.Success(
            ReadingAidInfo(
                persianWithEzafeHints = phrase.persianText,
                transliteration = phrase.transliteration,
                englishTranslation = phrase.englishMeaning,
                pronunciationNote = "Tap Speak Persian to listen with your chosen voice."
            )
        )
        _currentTab.value = AppTab.SPEAK
    }

    fun replayHistoryItem(item: SpokenHistoryItem) {
        _inputText.value = item.text
        if (item.wavBytes != null) {
            audioPlayer.playWavBytes(
                wavBytes = item.wavBytes,
                speed = settings.value.playbackSpeed,
                engineLabel = "Offline Cache • ${item.voiceName}"
            )
            _synthesisState.value = SynthesisUiState.Ready("Instant Offline Replay")
        } else {
            speakText(item.text, forceAutoAid = false)
        }
    }

    fun fetchReadingAid(targetText: String = _inputText.value) {
        val cleaned = targetText.trim()
        if (cleaned.isEmpty()) {
            _readingAidState.value = ReadingAidUiState.Error("Enter Persian text first to generate a reading guide.")
            return
        }
        viewModelScope.launch {
            val bundled = GoyaCatalog.phrases.firstOrNull { it.persianText.trim() == cleaned }
            if (bundled != null) {
                _readingAidState.value = ReadingAidUiState.Success(
                    ReadingAidInfo(
                        persianWithEzafeHints = bundled.persianText,
                        transliteration = bundled.transliteration,
                        englishTranslation = bundled.englishMeaning,
                        pronunciationNote = "Curated Persian phrase."
                    )
                )
                return@launch
            }

            val cachedAid = offlineCache.findReadingAid(cleaned)
            if (cachedAid != null) {
                _readingAidState.value = ReadingAidUiState.Success(cachedAid)
                return@launch
            }

            if (!isOnline.value || settings.value.aiProviderRoute == AiProviderRoute.OFFLINE_ONLY) {
                _readingAidState.value = ReadingAidUiState.Success(
                    PersianOfflinePhonetics.buildOfflineReadingAid(cleaned)
                        .copy(providerUsed = "آفلاین (۰ توکن)")
                )
                return@launch
            }

            _readingAidState.value = ReadingAidUiState.Loading
            try {
                val info = aiRepository.generateReadingAid(
                    persianText = cleaned,
                    route = settings.value.aiProviderRoute,
                    perplexityModelId = settings.value.perplexityModelId,
                    tokenSaverMode = settings.value.tokenSaverMode
                )
                offlineCache.saveReadingAid(cleaned, info)
                _readingAidState.value = ReadingAidUiState.Success(info)
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Reading aid timed out", e)
                _readingAidState.value = ReadingAidUiState.Success(
                    PersianOfflinePhonetics.buildOfflineReadingAid(cleaned)
                        .copy(providerUsed = "تلفظ محلی (آفلاین)")
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Reading aid failed", e)
                _readingAidState.value = ReadingAidUiState.Success(
                    PersianOfflinePhonetics.buildOfflineReadingAid(cleaned)
                        .copy(providerUsed = "تلفظ محلی (جایگزین خطا)")
                )
            }
        }
    }

    fun transformInputToPersian(simplify: Boolean) {
        val current = _inputText.value.trim()
        if (current.isEmpty()) {
            _synthesisState.value = SynthesisUiState.Error("Enter text in English or Persian first.")
            return
        }
        viewModelScope.launch {
            val cachedTransform = offlineCache.findTextTransform(current, simplify)
            if (cachedTransform != null) {
                _inputText.value = cachedTransform
                _synthesisState.value = SynthesisUiState.Ready("کش هوشمند (۰ توکن)")
                if (settings.value.autoReadingAid) {
                    fetchReadingAid(cachedTransform)
                }
                return@launch
            }

            if (!isOnline.value) {
                _synthesisState.value = SynthesisUiState.Error(
                    "تبدیل هوشمند متن نیاز به اینترنت دارد، اما می‌توانید متن فارسی را مستقیماً به صورت آفلاین بشنوید."
                )
                return@launch
            }

            if (settings.value.aiProviderRoute == AiProviderRoute.OFFLINE_ONLY) {
                _synthesisState.value = SynthesisUiState.Error(
                    "مسیر هوش مصنوعی روی «فقط آفلاین (۰ توکن)» است. برای تبدیل متن، مسیر هوشمند یا Perplexity/Gemini را در تنظیمات باز کنید."
                )
                return@launch
            }

            _isTransformingText.value = true
            try {
                val result = aiRepository.transformInputToAccessiblePersian(
                    inputText = current,
                    simplifyForAccessibility = simplify,
                    route = settings.value.aiProviderRoute,
                    perplexityModelId = settings.value.perplexityModelId,
                    tokenSaverMode = settings.value.tokenSaverMode
                )
                offlineCache.saveTextTransform(current, simplify, result.persianText)
                _inputText.value = result.persianText
                _synthesisState.value = SynthesisUiState.Ready("تبدیل با ${result.providerUsed}")
                if (settings.value.autoReadingAid) {
                    fetchReadingAid(result.persianText)
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Persian rewrite timed out", e)
                _synthesisState.value = SynthesisUiState.Error("زمان پاسخ‌گویی به پایان رسید. دوباره تلاش کنید یا مسیر Perplexity را انتخاب کنید.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Persian rewrite failed", e)
                _synthesisState.value = SynthesisUiState.Error(
                    e.localizedMessage ?: "محدودیت توکن یا خطا در تبدیل متن. در صورت نیاز کلید Perplexity را در Secrets تنظیم کنید."
                )
            } finally {
                _isTransformingText.value = false
            }
        }
    }

    fun togglePauseResume() {
        val state = playbackState.value
        if (state.isPlaying) {
            audioPlayer.pause()
        } else if (state.isPaused) {
            audioPlayer.resume()
        } else {
            speakCurrentText()
        }
    }

    fun stopPlayback() {
        audioPlayer.stop()
    }

    fun setVoice(voiceId: String) {
        viewModelScope.launch { preferencesRepository.setSelectedVoice(voiceId) }
    }

    fun setTinyAvaVoice(voiceId: String) {
        viewModelScope.launch { preferencesRepository.setTinyAvaVoice(voiceId) }
    }

    fun setStyle(styleId: String) {
        viewModelScope.launch { preferencesRepository.setSelectedStyle(styleId) }
    }

    fun setPlaybackSpeed(speed: Float) {
        audioPlayer.updateSpeed(speed)
        viewModelScope.launch { preferencesRepository.setPlaybackSpeed(speed) }
    }

    fun setFontScale(scale: Float) {
        viewModelScope.launch { preferencesRepository.setFontScale(scale) }
    }

    fun setHighContrast(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setHighContrast(enabled) }
    }

    fun setThemePreference(preference: ThemePreference) {
        viewModelScope.launch { preferencesRepository.setThemePreference(preference) }
    }

    fun setAutoReadingAid(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setAutoReadingAid(enabled) }
    }

    fun setAutoSpeakClipboard(enabled: Boolean) {
        if (enabled) {
            lastAutoSpokenClipboardText = _inputText.value.trim()
        }
        viewModelScope.launch { preferencesRepository.setAutoSpeakClipboard(enabled) }
    }

    fun setHapticFeedback(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setHapticFeedback(enabled) }
    }

    fun setEngineMode(mode: TtsEngineMode) {
        viewModelScope.launch { preferencesRepository.setEngineMode(mode) }
    }

    fun setAiProviderRoute(route: AiProviderRoute) {
        viewModelScope.launch { preferencesRepository.setAiProviderRoute(route) }
    }

    fun setPerplexityModelId(modelId: String) {
        viewModelScope.launch { preferencesRepository.setPerplexityModelId(modelId) }
    }

    fun setTokenSaverMode(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setTokenSaverMode(enabled) }
    }

    override fun onCleared() {
        super.onCleared()
        audioPlayer.release()
        networkMonitor.release()
        tinyAvaEngine.invalidate()
    }
}
