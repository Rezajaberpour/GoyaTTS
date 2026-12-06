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
import com.example.model.AppTab
import com.example.model.GoyaCatalog
import com.example.model.OfflinePackProgress
import com.example.model.PersianPhrase
import com.example.model.ReadingAidInfo
import com.example.model.SpokenHistoryItem
import com.example.model.ThemePreference
import com.example.model.TtsEngineMode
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
        val showInstallOfflineVoice: Boolean = false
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

    val settings: StateFlow<AccessibilitySettings> = preferencesRepository.settingsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = AccessibilitySettings()
        )

    val playbackState: StateFlow<PlaybackUiState> = audioPlayer.playbackState
    val onDevicePersianAvailable: StateFlow<Boolean> = audioPlayer.onDevicePersianAvailable
    val activeDeviceEngineName: StateFlow<String?> = audioPlayer.activeDeviceEngineName
    val isOnline: StateFlow<Boolean> = networkMonitor.isOnline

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

    init {
        refreshOfflineCacheState()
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
        val style = GoyaCatalog.styles.firstOrNull { it.id == currentSettings.selectedStyleId }
            ?: GoyaCatalog.styles.first()
        val online = isOnline.value

        viewModelScope.launch {
            // 1. If user chose explicit Offline Device TTS mode
            if (currentSettings.engineMode == TtsEngineMode.ON_DEVICE_TTS) {
                if (onDevicePersianAvailable.value &&
                    audioPlayer.speakWithOnDeviceTts(cleaned, currentSettings.playbackSpeed)
                ) {
                    _synthesisState.value = SynthesisUiState.Ready("Offline • Device TTS (fa-IR)")
                    if (forceAutoAid) fetchReadingAid(cleaned)
                    return@launch
                }

                // Fallback to cached Studio audio if available offline
                val cachedOffline = offlineCache.findAudio(
                    text = cleaned,
                    preferredVoiceId = voice.id,
                    preferredStyleId = style.id,
                    allowAnyVoiceFallback = true
                )
                if (cachedOffline != null) {
                    audioPlayer.playWavBytes(
                        wavBytes = cachedOffline.wavBytes,
                        speed = currentSettings.playbackSpeed,
                        engineLabel = "Offline Cache • ${cachedOffline.voiceName}"
                    )
                    _synthesisState.value = SynthesisUiState.Ready("Offline • Cached Audio")
                    if (forceAutoAid) fetchReadingAid(cleaned)
                    return@launch
                }

                _synthesisState.value = SynthesisUiState.Error(
                    message = "بسته صوتی آفلاین فارسی روی دستگاه نصب نیست. می‌توانید صدای فارسی سیستم را نصب کنید یا با اتصال اینترنت آن را ذخیره کنید.",
                    showInstallOfflineVoice = true
                )
                return@launch
            }

            // 2. Check persistent offline cache first (exact match online, or any cached voice offline)
            val cached = offlineCache.findAudio(
                text = cleaned,
                preferredVoiceId = voice.id,
                preferredStyleId = style.id,
                allowAnyVoiceFallback = !online
            )
            if (cached != null) {
                audioPlayer.playWavBytes(
                    wavBytes = cached.wavBytes,
                    speed = currentSettings.playbackSpeed,
                    engineLabel = "Offline Ready • ${cached.voiceName}"
                )
                _synthesisState.value = SynthesisUiState.Ready("Offline Cached Audio")
                if (forceAutoAid) fetchReadingAid(cleaned)
                return@launch
            }

            // 3. If currently offline, try on-device Android TTS (fa-IR) seamlessly in AUTO_HYBRID
            if (!online) {
                if (currentSettings.engineMode == TtsEngineMode.AUTO_HYBRID &&
                    onDevicePersianAvailable.value &&
                    audioPlayer.speakWithOnDeviceTts(cleaned, currentSettings.playbackSpeed)
                ) {
                    _synthesisState.value = SynthesisUiState.Ready("Offline • Device TTS (fa-IR)")
                    if (forceAutoAid) fetchReadingAid(cleaned)
                } else {
                    _synthesisState.value = SynthesisUiState.Error(
                        message = "در حالت آفلاین هستید و این متن هنوز ذخیره نشده است. برای خواندن متن‌های جدید در حالت آفلاین، بسته صوتی فارسی سیستم را نصب کنید یا جملات را پیش‌تر ذخیره نمایید.",
                        showInstallOfflineVoice = !onDevicePersianAvailable.value
                    )
                    if (forceAutoAid) fetchReadingAid(cleaned)
                }
                return@launch
            }

            // 4. Online synthesis via Gemini 3.8 Flash TTS + save to persistent disk cache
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
                if (tryOfflineDeviceFallback(cleaned)) return@launch
                _synthesisState.value = SynthesisUiState.Error(
                    "Speech synthesis timed out. Please retry or use Offline Device TTS.",
                    showInstallOfflineVoice = !onDevicePersianAvailable.value
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Persian speech synthesis failed", e)
                if (tryOfflineDeviceFallback(cleaned)) return@launch
                _synthesisState.value = SynthesisUiState.Error(
                    e.localizedMessage ?: "Could not synthesize Persian speech.",
                    showInstallOfflineVoice = !onDevicePersianAvailable.value
                )
            }
        }
    }

    private fun tryOfflineDeviceFallback(text: String): Boolean {
        if (settings.value.engineMode == TtsEngineMode.AUTO_HYBRID &&
            onDevicePersianAvailable.value &&
            audioPlayer.speakWithOnDeviceTts(text, settings.value.playbackSpeed)
        ) {
            _synthesisState.value = SynthesisUiState.Ready("Fallback • Device TTS (fa-IR)")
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

        if (phrase.dialogueLines.size >= 2 && settings.value.engineMode != TtsEngineMode.ON_DEVICE_TTS) {
            viewModelScope.launch {
                val cached = offlineCache.findAudio(
                    text = phrase.persianText,
                    preferredVoiceId = "dialogue_2voice",
                    preferredStyleId = "dialogue",
                    allowAnyVoiceFallback = true
                )
                if (cached != null) {
                    audioPlayer.playWavBytes(
                        wavBytes = cached.wavBytes,
                        speed = settings.value.playbackSpeed,
                        engineLabel = "Offline Ready • 2-Voice Dialogue"
                    )
                    _synthesisState.value = SynthesisUiState.Ready("Offline Cached Audio")
                    return@launch
                }

                if (!isOnline.value) {
                    if (!tryOfflineDeviceFallback(phrase.persianText)) {
                        _synthesisState.value = SynthesisUiState.Error(
                            message = "این گفت‌وگو هنوز برای پخش آفلاین ذخیره نشده است. در زمان اتصال اینترنت «ذخیره آفلاین جملات» را بزنید.",
                            showInstallOfflineVoice = !onDevicePersianAvailable.value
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
                    if (!tryOfflineDeviceFallback(phrase.persianText)) {
                        _synthesisState.value = SynthesisUiState.Error("Dialogue synthesis timed out.")
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "Dialogue synthesis failed", e)
                    if (!tryOfflineDeviceFallback(phrase.persianText)) {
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
            // Check bundled phrasebook or disk cache first (works 100% offline)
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

            // Offline fallback: deterministic Persian script transliterator
            if (!isOnline.value) {
                _readingAidState.value = ReadingAidUiState.Success(
                    PersianOfflinePhonetics.buildOfflineReadingAid(cleaned)
                )
                return@launch
            }

            _readingAidState.value = ReadingAidUiState.Loading
            try {
                val info = aiRepository.generateReadingAid(cleaned)
                offlineCache.saveReadingAid(cleaned, info)
                _readingAidState.value = ReadingAidUiState.Success(info)
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Reading aid timed out", e)
                _readingAidState.value = ReadingAidUiState.Success(
                    PersianOfflinePhonetics.buildOfflineReadingAid(cleaned)
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Reading aid failed", e)
                _readingAidState.value = ReadingAidUiState.Error(
                    e.localizedMessage ?: "Failed to generate reading aid."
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
        if (!isOnline.value) {
            _synthesisState.value = SynthesisUiState.Error(
                "AI text adaptation requires internet. You can still type or paste Persian text and speak it offline."
            )
            return
        }
        viewModelScope.launch {
            _isTransformingText.value = true
            try {
                val transformed = aiRepository.transformInputToAccessiblePersian(
                    inputText = current,
                    simplifyForAccessibility = simplify
                )
                _inputText.value = transformed
                if (settings.value.autoReadingAid) {
                    fetchReadingAid(transformed)
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Persian rewrite timed out", e)
                _synthesisState.value = SynthesisUiState.Error("Text adaptation timed out. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Persian rewrite failed", e)
                _synthesisState.value = SynthesisUiState.Error(
                    e.localizedMessage ?: "Could not adapt text to Persian."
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

    fun setHapticFeedback(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setHapticFeedback(enabled) }
    }

    fun setEngineMode(mode: TtsEngineMode) {
        viewModelScope.launch { preferencesRepository.setEngineMode(mode) }
    }

    override fun onCleared() {
        super.onCleared()
        audioPlayer.release()
        networkMonitor.release()
    }
}
