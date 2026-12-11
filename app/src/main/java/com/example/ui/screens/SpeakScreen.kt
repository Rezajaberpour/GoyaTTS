package com.example.ui.screens

import android.content.ClipboardManager
import android.content.Context
import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.OfflinePin
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.audio.PlaybackUiState
import com.example.model.AccessibilitySettings
import com.example.model.GoyaCatalog
import com.example.model.SpokenHistoryItem
import com.example.model.TtsEngineMode
import com.example.offline.TinyAvaModelState
import com.example.ui.ReadingAidUiState
import com.example.ui.SynthesisUiState
import com.example.ui.components.AudioWaveformVisualizer
import com.example.ui.components.PlaybackTransportBar
import com.example.ui.components.RtlPersianBadge
import com.example.ui.components.TinyAvaModelCard
import com.example.ui.components.TransparentErrorCard

@Composable
fun SpeakScreen(
    inputText: String,
    settings: AccessibilitySettings,
    isOnline: Boolean,
    onDevicePersianAvailable: Boolean,
    tinyAvaModelState: TinyAvaModelState,
    cachedTexts: Set<String>,
    synthesisState: SynthesisUiState,
    readingAidState: ReadingAidUiState,
    playbackState: PlaybackUiState,
    isTransformingText: Boolean,
    history: List<SpokenHistoryItem>,
    onTextChanged: (String) -> Unit,
    onPasteText: (String) -> Unit,
    onClearText: () -> Unit,
    onSpeakClick: () -> Unit,
    onTogglePauseResume: () -> Unit,
    onStopPlayback: () -> Unit,
    onSpeedSelected: (Float) -> Unit,
    onVoiceSelected: (String) -> Unit,
    onTinyAvaVoiceSelected: (String) -> Unit,
    onStyleSelected: (String) -> Unit,
    onAutoSpeakClipboardChanged: (Boolean) -> Unit,
    onFetchReadingAid: () -> Unit,
    onTransformToPersian: (Boolean) -> Unit,
    onReplayHistory: (SpokenHistoryItem) -> Unit,
    onDownloadTinyAva: () -> Unit,
    onCancelTinyAvaDownload: () -> Unit,
    onDeleteTinyAva: () -> Unit,
    onInstallOfflineVoice: (Context) -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val view = LocalView.current
    val isSynthesizing = synthesisState is SynthesisUiState.Loading
    val currentTextCached = cachedTexts.contains(inputText.trim())

    fun performHaptic() {
        if (settings.hapticFeedback) {
            view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        }
    }

    val useTinyAvaVoices = settings.engineMode == TtsEngineMode.TINY_AVA_OFFLINE ||
        (!isOnline && tinyAvaModelState.isInstalled)

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isWideScreen = maxWidth >= 640.dp
        val isCompactHeight = maxHeight < 700.dp
        val outerPadding = if (isCompactHeight) 12.dp else 14.dp
        val sectionGap = if (isCompactHeight) 10.dp else 12.dp

        if (isWideScreen) {
            // Adaptive 2-column layout for tablets/foldables/landscape
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = outerPadding, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                LazyColumn(
                    modifier = Modifier.weight(1.15f),
                    verticalArrangement = Arrangement.spacedBy(sectionGap)
                ) {
                    item {
                        HeroSoundscapeCard(
                            engineMode = settings.engineMode,
                            isOnline = isOnline,
                            tinyAvaInstalled = tinyAvaModelState.isInstalled,
                            onDevicePersianAvailable = onDevicePersianAvailable,
                            selectedVoiceId = if (useTinyAvaVoices) settings.tinyAvaVoiceId else settings.selectedVoiceId,
                            selectedStyleId = settings.selectedStyleId,
                            useTinyAvaVoices = useTinyAvaVoices,
                            bannerHeight = 86.dp
                        )
                    }

                    if (synthesisState is SynthesisUiState.Error) {
                        item {
                            SpeakErrorBanner(
                                error = synthesisState,
                                context = context,
                                onHaptic = ::performHaptic,
                                onSpeakClick = onSpeakClick,
                                onDownloadTinyAva = onDownloadTinyAva,
                                onInstallOfflineVoice = onInstallOfflineVoice,
                                onDismissError = onDismissError
                            )
                        }
                    }

                    item {
                        PersianEditorAndCommandCard(
                            inputText = inputText,
                            settings = settings,
                            isOnline = isOnline,
                            isSynthesizing = isSynthesizing,
                            isTransformingText = isTransformingText,
                            isReadingAidLoading = readingAidState is ReadingAidUiState.Loading,
                            currentTextCached = currentTextCached,
                            minLines = 3,
                            maxLines = 6,
                            onHaptic = ::performHaptic,
                            onTextChanged = onTextChanged,
                            onPasteText = { clip -> onPasteText(clip) },
                            onClearText = onClearText,
                            onAutoSpeakClipboardChanged = onAutoSpeakClipboardChanged,
                            onSpeakClick = onSpeakClick,
                            onTransformToPersian = onTransformToPersian,
                            onFetchReadingAid = onFetchReadingAid,
                            context = context
                        )
                    }

                    item {
                        VoiceAndStyleStrips(
                            useTinyAvaVoices = useTinyAvaVoices,
                            selectedVoiceId = settings.selectedVoiceId,
                            tinyAvaVoiceId = settings.tinyAvaVoiceId,
                            selectedStyleId = settings.selectedStyleId,
                            onHaptic = ::performHaptic,
                            onVoiceSelected = onVoiceSelected,
                            onTinyAvaVoiceSelected = onTinyAvaVoiceSelected,
                            onStyleSelected = onStyleSelected
                        )
                    }
                }

                LazyColumn(
                    modifier = Modifier.weight(0.85f),
                    verticalArrangement = Arrangement.spacedBy(sectionGap)
                ) {
                    if (!tinyAvaModelState.isInstalled || tinyAvaModelState.isDownloading) {
                        item {
                            TinyAvaModelCard(
                                modelState = tinyAvaModelState,
                                isOnline = isOnline,
                                highContrast = settings.highContrast,
                                compact = true,
                                onDownload = {
                                    performHaptic()
                                    onDownloadTinyAva()
                                },
                                onCancel = onCancelTinyAvaDownload,
                                onDelete = onDeleteTinyAva
                            )
                        }
                    }

                    item {
                        PlaybackVisualizerCard(
                            playbackState = playbackState,
                            isSynthesizing = isSynthesizing,
                            highContrast = settings.highContrast,
                            playbackSpeed = settings.playbackSpeed,
                            waveformHeight = 36.dp,
                            onTogglePauseResume = {
                                performHaptic()
                                onTogglePauseResume()
                            },
                            onStopPlayback = {
                                performHaptic()
                                onStopPlayback()
                            },
                            onSpeedSelected = { speed ->
                                performHaptic()
                                onSpeedSelected(speed)
                            }
                        )
                    }

                    item {
                        AnimatedVisibility(
                            visible = readingAidState !is ReadingAidUiState.Idle,
                            enter = fadeIn(),
                            exit = fadeOut()
                        ) {
                            ReadingAidCard(
                                state = readingAidState,
                                highContrast = settings.highContrast,
                                onRetry = onFetchReadingAid,
                                onDismiss = onDismissError
                            )
                        }
                    }

                    if (history.isNotEmpty()) {
                        item {
                            RecentReplaysSection(
                                history = history,
                                onHaptic = ::performHaptic,
                                onReplayHistory = onReplayHistory
                            )
                        }
                    }
                }
            }
        } else {
            // Adaptive compact vertical phone layout — fits editor, commands & transport above the fold
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = outerPadding, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(sectionGap)
            ) {
                item {
                    HeroSoundscapeCard(
                        engineMode = settings.engineMode,
                        isOnline = isOnline,
                        tinyAvaInstalled = tinyAvaModelState.isInstalled,
                        onDevicePersianAvailable = onDevicePersianAvailable,
                        selectedVoiceId = if (useTinyAvaVoices) settings.tinyAvaVoiceId else settings.selectedVoiceId,
                        selectedStyleId = settings.selectedStyleId,
                        useTinyAvaVoices = useTinyAvaVoices,
                        bannerHeight = if (isCompactHeight) 80.dp else 90.dp
                    )
                }

                if (!tinyAvaModelState.isInstalled || tinyAvaModelState.isDownloading) {
                    item {
                        TinyAvaModelCard(
                            modelState = tinyAvaModelState,
                            isOnline = isOnline,
                            highContrast = settings.highContrast,
                            compact = true,
                            onDownload = {
                                performHaptic()
                                onDownloadTinyAva()
                            },
                            onCancel = onCancelTinyAvaDownload,
                            onDelete = onDeleteTinyAva
                        )
                    }
                }

                if (synthesisState is SynthesisUiState.Error) {
                    item {
                        SpeakErrorBanner(
                            error = synthesisState,
                            context = context,
                            onHaptic = ::performHaptic,
                            onSpeakClick = onSpeakClick,
                            onDownloadTinyAva = onDownloadTinyAva,
                            onInstallOfflineVoice = onInstallOfflineVoice,
                            onDismissError = onDismissError
                        )
                    }
                }

                item {
                    PersianEditorAndCommandCard(
                        inputText = inputText,
                        settings = settings,
                        isOnline = isOnline,
                        isSynthesizing = isSynthesizing,
                        isTransformingText = isTransformingText,
                        isReadingAidLoading = readingAidState is ReadingAidUiState.Loading,
                        currentTextCached = currentTextCached,
                        minLines = if (isCompactHeight) 2 else 3,
                        maxLines = 4,
                        onHaptic = ::performHaptic,
                        onTextChanged = onTextChanged,
                        onPasteText = { clip -> onPasteText(clip) },
                        onClearText = onClearText,
                        onAutoSpeakClipboardChanged = onAutoSpeakClipboardChanged,
                        onSpeakClick = onSpeakClick,
                        onTransformToPersian = onTransformToPersian,
                        onFetchReadingAid = onFetchReadingAid,
                        context = context
                    )
                }

                item {
                    PlaybackVisualizerCard(
                        playbackState = playbackState,
                        isSynthesizing = isSynthesizing,
                        highContrast = settings.highContrast,
                        playbackSpeed = settings.playbackSpeed,
                        waveformHeight = if (isCompactHeight) 30.dp else 36.dp,
                        onTogglePauseResume = {
                            performHaptic()
                            onTogglePauseResume()
                        },
                        onStopPlayback = {
                            performHaptic()
                            onStopPlayback()
                        },
                        onSpeedSelected = { speed ->
                            performHaptic()
                            onSpeedSelected(speed)
                        }
                    )
                }

                item {
                    VoiceAndStyleStrips(
                        useTinyAvaVoices = useTinyAvaVoices,
                        selectedVoiceId = settings.selectedVoiceId,
                        tinyAvaVoiceId = settings.tinyAvaVoiceId,
                        selectedStyleId = settings.selectedStyleId,
                        onHaptic = ::performHaptic,
                        onVoiceSelected = onVoiceSelected,
                        onTinyAvaVoiceSelected = onTinyAvaVoiceSelected,
                        onStyleSelected = onStyleSelected
                    )
                }

                item {
                    AnimatedVisibility(
                        visible = readingAidState !is ReadingAidUiState.Idle,
                        enter = fadeIn(),
                        exit = fadeOut()
                    ) {
                        ReadingAidCard(
                            state = readingAidState,
                            highContrast = settings.highContrast,
                            onRetry = onFetchReadingAid,
                            onDismiss = onDismissError
                        )
                    }
                }

                if (history.isNotEmpty()) {
                    item {
                        RecentReplaysSection(
                            history = history,
                            onHaptic = ::performHaptic,
                            onReplayHistory = onReplayHistory
                        )
                    }
                }

                item { Spacer(Modifier.height(8.dp)) }
            }
        }
    }
}

@Composable
private fun SpeakErrorBanner(
    error: SynthesisUiState.Error,
    context: Context,
    onHaptic: () -> Unit,
    onSpeakClick: () -> Unit,
    onDownloadTinyAva: () -> Unit,
    onInstallOfflineVoice: (Context) -> Unit,
    onDismissError: () -> Unit
) {
    TransparentErrorCard(
        message = error.message,
        onRetry = {
            onHaptic()
            onSpeakClick()
        },
        extraActionLabel = if (error.showDownloadTinyAva) {
            "دانلود Tiny-Ava"
        } else if (error.showInstallOfflineVoice) {
            "نصب صدای سیستم"
        } else null,
        onExtraAction = if (error.showDownloadTinyAva) {
            {
                onHaptic()
                onDownloadTinyAva()
            }
        } else if (error.showInstallOfflineVoice) {
            {
                onHaptic()
                onInstallOfflineVoice(context)
            }
        } else null,
        secondaryActionLabel = if (error.showDownloadTinyAva && error.showInstallOfflineVoice) {
            "صدای سیستم"
        } else null,
        onSecondaryAction = if (error.showDownloadTinyAva && error.showInstallOfflineVoice) {
            {
                onHaptic()
                onInstallOfflineVoice(context)
            }
        } else null,
        onDismiss = onDismissError
    )
}

@Composable
private fun PersianEditorAndCommandCard(
    inputText: String,
    settings: AccessibilitySettings,
    isOnline: Boolean,
    isSynthesizing: Boolean,
    isTransformingText: Boolean,
    isReadingAidLoading: Boolean,
    currentTextCached: Boolean,
    minLines: Int,
    maxLines: Int,
    onHaptic: () -> Unit,
    onTextChanged: (String) -> Unit,
    onPasteText: (String) -> Unit,
    onClearText: () -> Unit,
    onAutoSpeakClipboardChanged: (Boolean) -> Unit,
    onSpeakClick: () -> Unit,
    onTransformToPersian: (Boolean) -> Unit,
    onFetchReadingAid: () -> Unit,
    context: Context
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        border = if (settings.highContrast) {
            BorderStroke(2.dp, MaterialTheme.colorScheme.outline)
        } else {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        },
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Compact Top Toolbar: Persian Badge + Auto-Read Clipboard Switch + Paste / Clear
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    RtlPersianBadge(text = "متن فارسی")
                    if (currentTextCached) {
                        Icon(
                            imageVector = Icons.Rounded.OfflinePin,
                            contentDescription = "Saved offline",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    // Toggle switch for Auto-Read on Copy
                    Surface(
                        onClick = {
                            onHaptic()
                            onAutoSpeakClipboardChanged(!settings.autoSpeakClipboard)
                        },
                        shape = RoundedCornerShape(999.dp),
                        color = if (settings.autoSpeakClipboard) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainer
                        },
                        border = BorderStroke(
                            1.dp,
                            if (settings.autoSpeakClipboard) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.outlineVariant
                            }
                        ),
                        modifier = Modifier
                            .height(36.dp)
                            .testTag("auto_speak_clipboard_toggle")
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 10.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "خوانش خودکار کپی",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (settings.autoSpeakClipboard) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                            Switch(
                                checked = settings.autoSpeakClipboard,
                                onCheckedChange = {
                                    onHaptic()
                                    onAutoSpeakClipboardChanged(it)
                                },
                                modifier = Modifier
                                    .scale(0.72f)
                                    .testTag("auto_speak_clipboard_switch")
                            )
                        }
                    }

                    IconButton(
                        onClick = {
                            onHaptic()
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            val clipText = clipboard?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
                            if (!clipText.isNullOrBlank()) {
                                onPasteText(clipText)
                            }
                        },
                        modifier = Modifier
                            .size(40.dp)
                            .minimumInteractiveComponentSize()
                            .testTag("paste_text_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentPaste,
                            contentDescription = stringResource(R.string.cd_paste_text),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    IconButton(
                        onClick = {
                            onHaptic()
                            onClearText()
                        },
                        enabled = inputText.isNotEmpty(),
                        modifier = Modifier
                            .size(40.dp)
                            .minimumInteractiveComponentSize()
                            .testTag("clear_text_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Clear,
                            contentDescription = stringResource(R.string.cd_clear_text),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                OutlinedTextField(
                    value = inputText,
                    onValueChange = onTextChanged,
                    placeholder = {
                        Text(
                            text = "متن فارسی یا انگلیسی بنویسید یا بچسبانید...",
                            style = MaterialTheme.typography.bodyMedium.copy(
                                textDirection = TextDirection.Rtl
                            )
                        )
                    },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        textDirection = TextDirection.ContentOrRtl
                    ),
                    minLines = minLines,
                    maxLines = maxLines,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("persian_text_input")
                )
            }

            // Optimized Command Action Row: Primary Speak + Clear Persian + Reading Guide
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = {
                        onHaptic()
                        onSpeakClick()
                    },
                    enabled = !isSynthesizing && inputText.isNotBlank(),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1.35f)
                        .height(48.dp)
                        .testTag("speak_persian_button")
                ) {
                    if (isSynthesizing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("در حال تولید...", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                    } else {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                            contentDescription = stringResource(R.string.cd_speak_button),
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        val label = when {
                            currentTextCached && !isOnline -> "پخش آفلاین"
                            !isOnline -> "بخوان آفلاین"
                            else -> "بخوان"
                        }
                        Text(
                            text = label,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }

                FilledTonalButton(
                    onClick = {
                        onHaptic()
                        onTransformToPersian(true)
                    },
                    enabled = !isTransformingText && inputText.isNotBlank() && isOnline,
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(0.95f)
                        .height(48.dp)
                        .testTag("convert_clear_persian_chip")
                ) {
                    if (isTransformingText) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Translate,
                            contentDescription = "Clear Persian",
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (isTransformingText) "تبدیل..." else "روان فارسی",
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                FilledTonalButton(
                    onClick = {
                        onHaptic()
                        onFetchReadingAid()
                    },
                    enabled = !isReadingAidLoading && inputText.isNotBlank(),
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(0.9f)
                        .height(48.dp)
                        .testTag("reading_aid_chip")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MenuBook,
                        contentDescription = stringResource(R.string.cd_reading_aid),
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (isOnline) "راهنما" else "تلفظ",
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun PlaybackVisualizerCard(
    playbackState: PlaybackUiState,
    isSynthesizing: Boolean,
    highContrast: Boolean,
    playbackSpeed: Float,
    waveformHeight: Dp,
    onTogglePauseResume: () -> Unit,
    onStopPlayback: () -> Unit,
    onSpeedSelected: (Float) -> Unit
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        ),
        border = if (highContrast) {
            BorderStroke(2.dp, MaterialTheme.colorScheme.outline)
        } else null,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AudioWaveformVisualizer(
                playbackState = playbackState,
                isSynthesizing = isSynthesizing,
                height = waveformHeight
            )
            PlaybackTransportBar(
                playbackState = playbackState,
                playbackSpeed = playbackSpeed,
                onTogglePauseResume = onTogglePauseResume,
                onStop = onStopPlayback,
                onSpeedSelected = onSpeedSelected
            )
        }
    }
}

@Composable
private fun VoiceAndStyleStrips(
    useTinyAvaVoices: Boolean,
    selectedVoiceId: String,
    tinyAvaVoiceId: String,
    selectedStyleId: String,
    onHaptic: () -> Unit,
    onVoiceSelected: (String) -> Unit,
    onTinyAvaVoiceSelected: (String) -> Unit,
    onStyleSelected: (String) -> Unit
) {
    val activeVoices = if (useTinyAvaVoices) GoyaCatalog.tinyAvaVoices else GoyaCatalog.voices
    val activeVoiceId = if (useTinyAvaVoices) tinyAvaVoiceId else selectedVoiceId

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = if (useTinyAvaVoices) {
                "Tiny-Ava Offline Voices  •  صداهای آفلاین"
            } else {
                "Voice Persona  •  انتخاب صدا"
            },
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(activeVoices, key = { it.id }) { voice ->
                val selected = voice.id == activeVoiceId
                FilterChip(
                    selected = selected,
                    onClick = {
                        onHaptic()
                        if (useTinyAvaVoices) {
                            onTinyAvaVoiceSelected(voice.id)
                        } else {
                            onVoiceSelected(voice.id)
                        }
                    },
                    label = {
                        Text(
                            text = "${voice.persianLabel} (${voice.displayName})",
                            style = MaterialTheme.typography.labelMedium
                        )
                    },
                    leadingIcon = if (selected) {
                        {
                            Icon(
                                imageVector = Icons.Rounded.GraphicEq,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    } else null,
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                    ),
                    modifier = Modifier.testTag("voice_chip_${voice.id}")
                )
            }
        }

        if (!useTinyAvaVoices) {
            Text(
                text = "Delivery Tone  •  لحن خوانش",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(GoyaCatalog.styles, key = { it.id }) { style ->
                    val selected = style.id == selectedStyleId
                    FilterChip(
                        selected = selected,
                        onClick = {
                            onHaptic()
                            onStyleSelected(style.id)
                        },
                        label = {
                            Text(
                                text = "${style.persianLabel} • ${style.label}",
                                style = MaterialTheme.typography.labelMedium
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
                        ),
                        modifier = Modifier.testTag("style_chip_${style.id}")
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroSoundscapeCard(
    engineMode: TtsEngineMode,
    isOnline: Boolean,
    tinyAvaInstalled: Boolean,
    onDevicePersianAvailable: Boolean,
    selectedVoiceId: String,
    selectedStyleId: String,
    useTinyAvaVoices: Boolean,
    bannerHeight: Dp
) {
    val voice = if (useTinyAvaVoices) {
        GoyaCatalog.tinyAvaVoices.firstOrNull { it.id == selectedVoiceId } ?: GoyaCatalog.tinyAvaVoices.first()
    } else {
        GoyaCatalog.voices.firstOrNull { it.id == selectedVoiceId } ?: GoyaCatalog.voices.first()
    }
    val style = GoyaCatalog.styles.firstOrNull { it.id == selectedStyleId } ?: GoyaCatalog.styles.first()

    val statusText = when {
        engineMode == TtsEngineMode.TINY_AVA_OFFLINE && tinyAvaInstalled -> "Tiny-Ava Offline"
        engineMode == TtsEngineMode.TINY_AVA_OFFLINE -> "Tiny-Ava Need Download"
        engineMode == TtsEngineMode.ON_DEVICE_TTS && onDevicePersianAvailable -> "Device fa-IR"
        isOnline -> "Online • Hybrid"
        tinyAvaInstalled -> "Offline • Tiny-Ava"
        onDevicePersianAvailable -> "Offline • Device"
        else -> "Offline • Phonetic"
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(bannerHeight)
            .clip(RoundedCornerShape(22.dp))
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_persian_soundscape),
            contentDescription = stringResource(R.string.cd_hero_banner),
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = 0.76f),
                            Color.Black.copy(alpha = 0.40f)
                        )
                    )
                )
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "گویا  •  Goya Voice",
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = Color.White.copy(alpha = 0.22f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = if (isOnline) Icons.Rounded.CloudDone else Icons.Rounded.CloudOff,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White
                        )
                    }
                }
            }

            Text(
                text = if (useTinyAvaVoices) {
                    "موتور آفلاین Tiny-Ava  •  صدا: ${voice.persianLabel} (${voice.displayName})"
                } else {
                    "صدا: ${voice.persianLabel} (${voice.displayName})  •  لحن: ${style.persianLabel}"
                },
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.88f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun RecentReplaysSection(
    history: List<SpokenHistoryItem>,
    onHaptic: () -> Unit,
    onReplayHistory: (SpokenHistoryItem) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.History,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = "پخش‌های ذخیره شده آفلاین",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        history.forEach { item ->
            Surface(
                onClick = {
                    onHaptic()
                    onReplayHistory(item)
                },
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(
                    1.dp,
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("history_item_${item.id}")
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                        contentDescription = "Replay spoken phrase offline",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                            Text(
                                text = item.text,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "${item.voiceName} • ${item.styleLabel}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (item.isCachedOffline) {
                                Icon(
                                    imageVector = Icons.Rounded.OfflinePin,
                                    contentDescription = "Available offline",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReadingAidCard(
    state: ReadingAidUiState,
    highContrast: Boolean,
    onRetry: () -> Unit,
    onDismiss: () -> Unit
) {
    when (state) {
        ReadingAidUiState.Idle -> Unit
        ReadingAidUiState.Loading -> {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text(
                        text = "در حال آماده‌سازی راهنمای تلفظ...",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        is ReadingAidUiState.Error -> {
            TransparentErrorCard(
                message = state.message,
                onRetry = onRetry,
                onDismiss = onDismiss
            )
        }

        is ReadingAidUiState.Success -> {
            val info = state.info
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ),
                border = BorderStroke(
                    width = if (highContrast) 2.dp else 1.dp,
                    color = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("reading_aid_card")
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Reading & Pronunciation Guide",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                        }
                        if (info.providerUsed.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = MaterialTheme.colorScheme.tertiaryContainer
                            ) {
                                Text(
                                    text = info.providerUsed,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }

                    if (info.persianWithEzafeHints.isNotBlank()) {
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                            Text(
                                text = info.persianWithEzafeHints,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    if (info.transliteration.isNotBlank()) {
                        Text(
                            text = "Phonetic: ${info.transliteration}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    if (info.englishTranslation.isNotBlank()) {
                        Text(
                            text = "Meaning: ${info.englishTranslation}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    if (info.pronunciationNote.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
                        ) {
                            Text(
                                text = info.pronunciationNote,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(8.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
