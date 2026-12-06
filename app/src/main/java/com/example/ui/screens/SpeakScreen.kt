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
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.audio.PlaybackUiState
import com.example.model.AccessibilitySettings
import com.example.model.GoyaCatalog
import com.example.model.SpokenHistoryItem
import com.example.model.TtsEngineMode
import com.example.ui.ReadingAidUiState
import com.example.ui.SynthesisUiState
import com.example.ui.components.AudioWaveformVisualizer
import com.example.ui.components.PlaybackTransportBar
import com.example.ui.components.RtlPersianBadge
import com.example.ui.components.TransparentErrorCard

@Composable
fun SpeakScreen(
    inputText: String,
    settings: AccessibilitySettings,
    isOnline: Boolean,
    onDevicePersianAvailable: Boolean,
    cachedTexts: Set<String>,
    synthesisState: SynthesisUiState,
    readingAidState: ReadingAidUiState,
    playbackState: PlaybackUiState,
    isTransformingText: Boolean,
    history: List<SpokenHistoryItem>,
    onTextChanged: (String) -> Unit,
    onClearText: () -> Unit,
    onSpeakClick: () -> Unit,
    onTogglePauseResume: () -> Unit,
    onStopPlayback: () -> Unit,
    onSpeedSelected: (Float) -> Unit,
    onVoiceSelected: (String) -> Unit,
    onStyleSelected: (String) -> Unit,
    onFetchReadingAid: () -> Unit,
    onTransformToPersian: (Boolean) -> Unit,
    onReplayHistory: (SpokenHistoryItem) -> Unit,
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

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Hero Soundscape Header with live online/offline indicator
        item {
            HeroSoundscapeCard(
                engineMode = settings.engineMode,
                isOnline = isOnline,
                onDevicePersianAvailable = onDevicePersianAvailable,
                selectedVoiceId = settings.selectedVoiceId,
                selectedStyleId = settings.selectedStyleId
            )
        }

        // 2. Transparent Error Banner if any
        if (synthesisState is SynthesisUiState.Error) {
            item {
                TransparentErrorCard(
                    message = synthesisState.message,
                    onRetry = {
                        performHaptic()
                        onSpeakClick()
                    },
                    extraActionLabel = if (synthesisState.showInstallOfflineVoice) {
                        "Install Offline Voice"
                    } else null,
                    onExtraAction = if (synthesisState.showInstallOfflineVoice) {
                        {
                            performHaptic()
                            onInstallOfflineVoice(context)
                        }
                    } else null,
                    onDismiss = onDismissError
                )
            }
        }

        // 3. Persian Text Stage (RTL)
        item {
            Card(
                shape = MaterialTheme.shapes.large,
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
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Persian Text",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            RtlPersianBadge(text = "متن فارسی")
                            if (currentTextCached) {
                                Icon(
                                    imageVector = Icons.Rounded.OfflinePin,
                                    contentDescription = "Saved offline",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            IconButton(
                                onClick = {
                                    performHaptic()
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    val clipText = clipboard?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
                                    if (!clipText.isNullOrBlank()) {
                                        onTextChanged(clipText)
                                    }
                                },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("paste_text_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ContentPaste,
                                    contentDescription = stringResource(R.string.cd_paste_text),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            IconButton(
                                onClick = {
                                    performHaptic()
                                    onClearText()
                                },
                                enabled = inputText.isNotEmpty(),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("clear_text_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Clear,
                                    contentDescription = stringResource(R.string.cd_clear_text),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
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
                                    text = "متن فارسی یا انگلیسی بنویسید...",
                                    style = MaterialTheme.typography.bodyLarge.copy(
                                        textDirection = TextDirection.Rtl
                                    )
                                )
                            },
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                textDirection = TextDirection.ContentOrRtl
                            ),
                            minLines = 3,
                            maxLines = 6,
                            shape = RoundedCornerShape(16.dp),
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

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AssistChip(
                            onClick = {
                                performHaptic()
                                onTransformToPersian(true)
                            },
                            enabled = !isTransformingText && inputText.isNotBlank() && isOnline,
                            label = {
                                Text(
                                    text = when {
                                        isTransformingText -> "Adapting..."
                                        !isOnline -> "Clear Persian (Online)"
                                        else -> "Clear Persian"
                                    },
                                    maxLines = 1
                                )
                            },
                            leadingIcon = {
                                if (isTransformingText) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.Translate,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            },
                            colors = AssistChipDefaults.assistChipColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainer
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("convert_clear_persian_chip")
                        )

                        AssistChip(
                            onClick = {
                                performHaptic()
                                onFetchReadingAid()
                            },
                            enabled = readingAidState !is ReadingAidUiState.Loading && inputText.isNotBlank(),
                            label = {
                                Text(
                                    text = if (isOnline) "Reading Aid" else "Offline Guide",
                                    maxLines = 1
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.MenuBook,
                                    contentDescription = stringResource(R.string.cd_reading_aid),
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            colors = AssistChipDefaults.assistChipColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainer
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("reading_aid_chip")
                        )
                    }
                }
            }
        }

        // 4. Primary Speak Action + Live Waveform + Transport Controls
        item {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer
                ),
                border = if (settings.highContrast) {
                    BorderStroke(2.dp, MaterialTheme.colorScheme.outline)
                } else null,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    AudioWaveformVisualizer(
                        playbackState = playbackState,
                        isSynthesizing = isSynthesizing
                    )

                    Button(
                        onClick = {
                            performHaptic()
                            onSpeakClick()
                        },
                        enabled = !isSynthesizing && inputText.isNotBlank(),
                        shape = RoundedCornerShape(18.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .testTag("speak_persian_button")
                    ) {
                        if (isSynthesizing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.5.dp
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = "Synthesizing Persian Voice...",
                                style = MaterialTheme.typography.labelLarge
                            )
                        } else {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                                contentDescription = stringResource(R.string.cd_speak_button),
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            val buttonText = when {
                                currentTextCached && !isOnline -> "پخش آفلاین  •  Speak Offline"
                                !isOnline -> "بخوان (آفلاین)  •  Speak Offline"
                                else -> "بخوان  •  Speak Persian"
                            }
                            Text(
                                text = buttonText,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    PlaybackTransportBar(
                        playbackState = playbackState,
                        playbackSpeed = settings.playbackSpeed,
                        onTogglePauseResume = {
                            performHaptic()
                            onTogglePauseResume()
                        },
                        onStop = {
                            performHaptic()
                            onStopPlayback()
                        },
                        onSpeedSelected = { speed ->
                            performHaptic()
                            onSpeedSelected(speed)
                        }
                    )
                }
            }
        }

        // 5. Voice & Style Selector Strips
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Voice Persona  •  انتخاب صدا",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(GoyaCatalog.voices, key = { it.id }) { voice ->
                        val selected = voice.id == settings.selectedVoiceId
                        FilterChip(
                            selected = selected,
                            onClick = {
                                performHaptic()
                                onVoiceSelected(voice.id)
                            },
                            label = {
                                Column(modifier = Modifier.padding(vertical = 4.dp)) {
                                    Text(
                                        text = "${voice.displayName} (${voice.persianLabel})",
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                    Text(
                                        text = "${voice.genderLabel} • ${voice.timbre}",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            },
                            leadingIcon = if (selected) {
                                {
                                    Icon(
                                        imageVector = Icons.Rounded.GraphicEq,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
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
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Delivery Tone  •  لحن خوانش",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(GoyaCatalog.styles, key = { it.id }) { style ->
                        val selected = style.id == settings.selectedStyleId
                        FilterChip(
                            selected = selected,
                            onClick = {
                                performHaptic()
                                onStyleSelected(style.id)
                            },
                            label = {
                                Text(
                                    text = "${style.label} • ${style.persianLabel}",
                                    style = MaterialTheme.typography.labelLarge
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

        // 6. Interactive Reading Aid & Engagement Card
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

        // 7. Persisted Offline-Ready Recent Replays
        if (history.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                            text = "Saved & Recent Offline Replays",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    history.forEach { item ->
                        Surface(
                            onClick = {
                                performHaptic()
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
                                .padding(vertical = 3.dp)
                                .testTag("history_item_${item.id}")
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                                    contentDescription = "Replay spoken phrase offline",
                                    tint = MaterialTheme.colorScheme.primary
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
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun HeroSoundscapeCard(
    engineMode: TtsEngineMode,
    isOnline: Boolean,
    onDevicePersianAvailable: Boolean,
    selectedVoiceId: String,
    selectedStyleId: String
) {
    val voice = GoyaCatalog.voices.firstOrNull { it.id == selectedVoiceId } ?: GoyaCatalog.voices.first()
    val style = GoyaCatalog.styles.firstOrNull { it.id == selectedStyleId } ?: GoyaCatalog.styles.first()

    val statusText = when {
        engineMode == TtsEngineMode.ON_DEVICE_TTS && onDevicePersianAvailable -> "Offline • Device fa-IR"
        engineMode == TtsEngineMode.ON_DEVICE_TTS -> "Offline • Cache Only"
        isOnline -> "Online • Hybrid Cache"
        onDevicePersianAvailable -> "Offline • Device + Cache"
        else -> "Offline • Cached Mode"
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(136.dp)
            .clip(MaterialTheme.shapes.extraLarge)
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
                            Color.Black.copy(alpha = 0.74f),
                            Color.Black.copy(alpha = 0.38f)
                        )
                    )
                )
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "گویا  •  Goya Voice",
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color.White
                )
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = Color.White.copy(alpha = 0.20f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = if (isOnline) Icons.Rounded.CloudDone else Icons.Rounded.CloudOff,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White
                        )
                    }
                }
            }

            Column {
                Text(
                    text = "Persian Accessibility & Expressive Speech",
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White.copy(alpha = 0.92f)
                )
                Text(
                    text = "Voice: ${voice.displayName}  •  Tone: ${style.label}",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.78f)
                )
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
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    Text(
                        text = "Preparing phonetic guide & translation...",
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
                shape = MaterialTheme.shapes.large,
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
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Reading & Pronunciation Guide",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.tertiary
                        )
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
                            style = MaterialTheme.typography.bodyMedium,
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
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
