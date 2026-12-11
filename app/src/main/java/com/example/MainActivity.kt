package com.example

import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.LibraryBooks
import androidx.compose.material.icons.automirrored.rounded.LibraryBooks
import androidx.compose.material.icons.outlined.AccessibilityNew
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.audio.PlaybackUiState
import com.example.data.CacheStats
import com.example.firebase.configureAppCheck
import com.example.model.AccessibilitySettings
import com.example.model.AppTab
import com.example.model.OfflinePackProgress
import com.example.model.SpokenHistoryItem
import com.example.model.ThemePreference
import com.example.offline.TinyAvaModelState
import com.example.ui.GoyaViewModel
import com.example.ui.ReadingAidUiState
import com.example.ui.SynthesisUiState
import com.example.ui.screens.AccessibilityScreen
import com.example.ui.screens.PhraseLibraryScreen
import com.example.ui.screens.SpeakScreen
import com.example.ui.theme.GoyaVoiceTheme

class MainActivity : ComponentActivity() {
    private var windowFocusTick by mutableIntStateOf(0)

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            windowFocusTick++
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check before UI, ViewModels, or Firebase AI calls
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            val viewModel: GoyaViewModel = viewModel()
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            val context = LocalContext.current

            val lifecycleOwner = LocalLifecycleOwner.current
            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) {
                        viewModel.recheckDeviceTts()
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            // Foreground clipboard listener for in-app or foreground copy events
            DisposableEffect(context, settings.autoSpeakClipboard) {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                val listener = ClipboardManager.OnPrimaryClipChangedListener {
                    if (settings.autoSpeakClipboard) {
                        val clip = clipboard?.primaryClip
                        val text = clip?.takeIf { it.itemCount > 0 }
                            ?.getItemAt(0)
                            ?.coerceToText(context)
                            ?.toString()
                        viewModel.handleExternalClipboardUpdate(text)
                    }
                }
                if (settings.autoSpeakClipboard) {
                    clipboard?.addPrimaryClipChangedListener(listener)
                }
                onDispose {
                    clipboard?.removePrimaryClipChangedListener(listener)
                }
            }

            // On Android 10+, clipboard is accessible once the app regains window focus
            LaunchedEffect(windowFocusTick, settings.autoSpeakClipboard) {
                if (settings.autoSpeakClipboard && windowFocusTick > 0) {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    val clip = clipboard?.primaryClip
                    val text = clip?.takeIf { it.itemCount > 0 }
                        ?.getItemAt(0)
                        ?.coerceToText(context)
                        ?.toString()
                    viewModel.handleExternalClipboardUpdate(text)
                }
            }

            val isDark = when (settings.themePreference) {
                ThemePreference.SYSTEM -> isSystemInDarkTheme()
                ThemePreference.LIGHT -> false
                ThemePreference.DARK -> true
            }

            GoyaVoiceTheme(
                darkTheme = isDark,
                highContrast = settings.highContrast,
                fontScale = settings.fontScale
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    GoyaVoiceApp(viewModel = viewModel)
                }
            }
        }
    }
}

@Composable
fun GoyaVoiceApp(viewModel: GoyaViewModel) {
    val currentTab by viewModel.currentTab.collectAsStateWithLifecycle()
    val inputText by viewModel.inputText.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val cachedTexts by viewModel.cachedTexts.collectAsStateWithLifecycle()
    val cacheStats by viewModel.cacheStats.collectAsStateWithLifecycle()
    val offlinePackProgress by viewModel.offlinePackProgress.collectAsStateWithLifecycle()
    val synthesisState by viewModel.synthesisState.collectAsStateWithLifecycle()
    val readingAidState by viewModel.readingAidState.collectAsStateWithLifecycle()
    val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
    val isTransformingText by viewModel.isTransformingText.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val onDevicePersianAvailable by viewModel.onDevicePersianAvailable.collectAsStateWithLifecycle()
    val activeDeviceEngineName by viewModel.activeDeviceEngineName.collectAsStateWithLifecycle()
    val isGoyaPreferredEngine by viewModel.isGoyaPreferredEngine.collectAsStateWithLifecycle()
    val tinyAvaModelState by viewModel.tinyAvaModelState.collectAsStateWithLifecycle()

    if (currentTab != AppTab.SPEAK) {
        BackHandler {
            viewModel.selectTab(AppTab.SPEAK)
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        if (useRail) {
            Scaffold(
                contentWindowInsets = WindowInsets.safeDrawing
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    NavigationRail(
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        AppTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(tab) },
                                icon = { TabIcon(tab = tab, selected = selected) },
                                label = { Text(tabLabel(tab)) },
                                modifier = Modifier.testTag("nav_${tab.name.lowercase()}")
                            )
                        }
                    }

                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        GoyaTabContent(
                            currentTab = currentTab,
                            inputText = inputText,
                            settings = settings,
                            isOnline = isOnline,
                            tinyAvaModelState = tinyAvaModelState,
                            cachedTexts = cachedTexts,
                            cacheStats = cacheStats,
                            offlinePackProgress = offlinePackProgress,
                            synthesisState = synthesisState,
                            readingAidState = readingAidState,
                            playbackState = playbackState,
                            isTransformingText = isTransformingText,
                            history = history,
                            onDevicePersianAvailable = onDevicePersianAvailable,
                            activeDeviceEngineName = activeDeviceEngineName,
                            isGoyaPreferredEngine = isGoyaPreferredEngine,
                            viewModel = viewModel,
                            modifier = Modifier.widthIn(max = 1040.dp)
                        )
                    }
                }
            }
        } else {
            Scaffold(
                contentWindowInsets = WindowInsets.safeDrawing,
                bottomBar = {
                    NavigationBar {
                        AppTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(tab) },
                                icon = { TabIcon(tab = tab, selected = selected) },
                                label = { Text(tabLabel(tab)) },
                                modifier = Modifier.testTag("nav_${tab.name.lowercase()}")
                            )
                        }
                    }
                }
            ) { innerPadding ->
                GoyaTabContent(
                    currentTab = currentTab,
                    inputText = inputText,
                    settings = settings,
                    isOnline = isOnline,
                    tinyAvaModelState = tinyAvaModelState,
                    cachedTexts = cachedTexts,
                    cacheStats = cacheStats,
                    offlinePackProgress = offlinePackProgress,
                    synthesisState = synthesisState,
                    readingAidState = readingAidState,
                    playbackState = playbackState,
                    isTransformingText = isTransformingText,
                    history = history,
                    onDevicePersianAvailable = onDevicePersianAvailable,
                    activeDeviceEngineName = activeDeviceEngineName,
                    isGoyaPreferredEngine = isGoyaPreferredEngine,
                    viewModel = viewModel,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                )
            }
        }
    }
}

@Composable
private fun GoyaTabContent(
    currentTab: AppTab,
    inputText: String,
    settings: AccessibilitySettings,
    isOnline: Boolean,
    tinyAvaModelState: TinyAvaModelState,
    cachedTexts: Set<String>,
    cacheStats: CacheStats,
    offlinePackProgress: OfflinePackProgress,
    synthesisState: SynthesisUiState,
    readingAidState: ReadingAidUiState,
    playbackState: PlaybackUiState,
    isTransformingText: Boolean,
    history: List<SpokenHistoryItem>,
    onDevicePersianAvailable: Boolean,
    activeDeviceEngineName: String?,
    isGoyaPreferredEngine: Boolean,
    viewModel: GoyaViewModel,
    modifier: Modifier = Modifier
) {
    Crossfade(
        targetState = currentTab,
        label = "goya_tab_crossfade",
        modifier = modifier
    ) { tab ->
        when (tab) {
            AppTab.SPEAK -> SpeakScreen(
                inputText = inputText,
                settings = settings,
                isOnline = isOnline,
                onDevicePersianAvailable = onDevicePersianAvailable,
                tinyAvaModelState = tinyAvaModelState,
                cachedTexts = cachedTexts,
                synthesisState = synthesisState,
                readingAidState = readingAidState,
                playbackState = playbackState,
                isTransformingText = isTransformingText,
                history = history,
                onTextChanged = viewModel::updateInputText,
                onPasteText = viewModel::handlePastedText,
                onClearText = viewModel::clearInputText,
                onSpeakClick = viewModel::speakCurrentText,
                onTogglePauseResume = viewModel::togglePauseResume,
                onStopPlayback = viewModel::stopPlayback,
                onSpeedSelected = viewModel::setPlaybackSpeed,
                onVoiceSelected = viewModel::setVoice,
                onTinyAvaVoiceSelected = viewModel::setTinyAvaVoice,
                onStyleSelected = viewModel::setStyle,
                onAutoSpeakClipboardChanged = viewModel::setAutoSpeakClipboard,
                onFetchReadingAid = { viewModel.fetchReadingAid() },
                onTransformToPersian = viewModel::transformInputToPersian,
                onReplayHistory = viewModel::replayHistoryItem,
                onDownloadTinyAva = viewModel::downloadTinyAvaModel,
                onCancelTinyAvaDownload = viewModel::cancelTinyAvaDownload,
                onDeleteTinyAva = viewModel::deleteTinyAvaModel,
                onInstallOfflineVoice = viewModel::installOfflinePersianVoice,
                onDismissError = viewModel::dismissError
            )

            AppTab.LIBRARY -> PhraseLibraryScreen(
                highContrast = settings.highContrast,
                hapticFeedback = settings.hapticFeedback,
                isOnline = isOnline,
                tinyAvaInstalled = tinyAvaModelState.isInstalled,
                onDevicePersianAvailable = onDevicePersianAvailable,
                cachedTexts = cachedTexts,
                offlinePackProgress = offlinePackProgress,
                isSynthesizing = synthesisState is SynthesisUiState.Loading,
                onDownloadOfflinePack = viewModel::downloadOfflinePhrasePack,
                onSpeakPhrase = viewModel::speakPhrase,
                onLoadIntoEditor = viewModel::loadPhraseIntoEditor
            )

            AppTab.ACCESSIBILITY -> AccessibilityScreen(
                settings = settings,
                isOnline = isOnline,
                isPerplexityConfigured = viewModel.isPerplexityConfigured,
                isGoyaPreferredEngine = isGoyaPreferredEngine,
                onDevicePersianAvailable = onDevicePersianAvailable,
                activeDeviceEngineName = activeDeviceEngineName,
                tinyAvaModelState = tinyAvaModelState,
                cacheStats = cacheStats,
                onFontScaleChanged = viewModel::setFontScale,
                onHighContrastChanged = viewModel::setHighContrast,
                onThemeChanged = viewModel::setThemePreference,
                onPlaybackSpeedChanged = viewModel::setPlaybackSpeed,
                onAutoReadingAidChanged = viewModel::setAutoReadingAid,
                onAutoSpeakClipboardChanged = viewModel::setAutoSpeakClipboard,
                onHapticFeedbackChanged = viewModel::setHapticFeedback,
                onEngineModeChanged = viewModel::setEngineMode,
                onTinyAvaVoiceSelected = viewModel::setTinyAvaVoice,
                onAiProviderRouteChanged = viewModel::setAiProviderRoute,
                onPerplexityModelChanged = viewModel::setPerplexityModelId,
                onTokenSaverChanged = viewModel::setTokenSaverMode,
                onDownloadTinyAva = viewModel::downloadTinyAvaModel,
                onCancelTinyAvaDownload = viewModel::cancelTinyAvaDownload,
                onDeleteTinyAva = viewModel::deleteTinyAvaModel,
                onOpenPreferredEngineSettings = viewModel::openPreferredEngineSettings,
                onOpenTalkBackSettings = viewModel::openTalkBackSettings,
                onInstallOfflineVoice = viewModel::installOfflinePersianVoice,
                onRecheckDeviceTts = viewModel::recheckDeviceTts,
                onClearOfflineCache = viewModel::clearOfflineCache
            )
        }
    }
}

@Composable
private fun TabIcon(tab: AppTab, selected: Boolean) {
    val imageVector = when (tab) {
        AppTab.SPEAK -> if (selected) Icons.Rounded.GraphicEq else Icons.Outlined.GraphicEq
        AppTab.LIBRARY -> if (selected) Icons.AutoMirrored.Rounded.LibraryBooks else Icons.AutoMirrored.Outlined.LibraryBooks
        AppTab.ACCESSIBILITY -> if (selected) Icons.Rounded.AccessibilityNew else Icons.Outlined.AccessibilityNew
    }
    Icon(
        imageVector = imageVector,
        contentDescription = tabLabel(tab)
    )
}

@Composable
private fun tabLabel(tab: AppTab): String = when (tab) {
    AppTab.SPEAK -> stringResource(R.string.nav_speak)
    AppTab.LIBRARY -> stringResource(R.string.nav_library)
    AppTab.ACCESSIBILITY -> stringResource(R.string.nav_accessibility)
}
