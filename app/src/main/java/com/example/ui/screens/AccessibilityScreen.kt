package com.example.ui.screens

import android.content.Context
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.ContentPasteGo
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.DataSaverOn
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DownloadForOffline
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.data.CacheStats
import com.example.model.AccessibilitySettings
import com.example.model.AiProviderRoute
import com.example.model.GoyaCatalog
import com.example.model.ThemePreference
import com.example.model.TtsEngineMode
import com.example.offline.TinyAvaModelState
import com.example.ui.components.TinyAvaModelCard
import kotlin.math.roundToInt

@Composable
fun AccessibilityScreen(
    settings: AccessibilitySettings,
    isOnline: Boolean,
    isPerplexityConfigured: Boolean,
    isGoyaPreferredEngine: Boolean,
    onDevicePersianAvailable: Boolean,
    activeDeviceEngineName: String?,
    tinyAvaModelState: TinyAvaModelState,
    cacheStats: CacheStats,
    onFontScaleChanged: (Float) -> Unit,
    onHighContrastChanged: (Boolean) -> Unit,
    onThemeChanged: (ThemePreference) -> Unit,
    onPlaybackSpeedChanged: (Float) -> Unit,
    onAutoReadingAidChanged: (Boolean) -> Unit,
    onAutoSpeakClipboardChanged: (Boolean) -> Unit,
    onHapticFeedbackChanged: (Boolean) -> Unit,
    onEngineModeChanged: (TtsEngineMode) -> Unit,
    onTinyAvaVoiceSelected: (String) -> Unit,
    onAiProviderRouteChanged: (AiProviderRoute) -> Unit,
    onPerplexityModelChanged: (String) -> Unit,
    onTokenSaverChanged: (Boolean) -> Unit,
    onDownloadTinyAva: () -> Unit,
    onCancelTinyAvaDownload: () -> Unit,
    onDeleteTinyAva: () -> Unit,
    onOpenPreferredEngineSettings: (Context) -> Unit,
    onOpenTalkBackSettings: (Context) -> Unit,
    onInstallOfflineVoice: (Context) -> Unit,
    onRecheckDeviceTts: () -> Unit,
    onClearOfflineCache: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val view = LocalView.current

    fun performHaptic() {
        if (settings.hapticFeedback) {
            view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isWide = maxWidth >= 640.dp
        val edgePad = if (isWide) 18.dp else 12.dp
        val spacing = if (isWide) 14.dp else 10.dp

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = edgePad, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(spacing)
        ) {
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AccessibilityNew,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(26.dp)
                    )
                    Column {
                        Text(
                            text = "دسترسی‌پذیری و موتور آفلاین • Accessibility",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "تنظیم موتور آفلاین Tiny-Ava، خواندن خودکار کلیپ‌بورد و TalkBack.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (isWide) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(spacing)
                        ) {
                            TinyAvaModelCard(
                                modelState = tinyAvaModelState,
                                isOnline = isOnline,
                                highContrast = settings.highContrast,
                                compact = false,
                                onDownload = {
                                    performHaptic()
                                    onDownloadTinyAva()
                                },
                                onCancel = {
                                    performHaptic()
                                    onCancelTinyAvaDownload()
                                },
                                onDelete = {
                                    performHaptic()
                                    onDeleteTinyAva()
                                }
                            )
                            TalkBackCard(
                                settings = settings,
                                isGoyaPreferredEngine = isGoyaPreferredEngine,
                                onOpenPreferredEngine = {
                                    performHaptic()
                                    onOpenPreferredEngineSettings(context)
                                },
                                onOpenTalkBack = {
                                    performHaptic()
                                    onOpenTalkBackSettings(context)
                                }
                            )
                            FontScaleCard(
                                settings = settings,
                                onFontScaleChanged = onFontScaleChanged
                            )
                            OfflineCacheCard(
                                settings = settings,
                                cacheStats = cacheStats,
                                onClearOfflineCache = {
                                    performHaptic()
                                    onClearOfflineCache()
                                }
                            )
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(spacing)
                        ) {
                            SpeechEngineCard(
                                settings = settings,
                                onDevicePersianAvailable = onDevicePersianAvailable,
                                activeDeviceEngineName = activeDeviceEngineName,
                                tinyAvaModelState = tinyAvaModelState,
                                onRecheckDeviceTts = {
                                    performHaptic()
                                    onRecheckDeviceTts()
                                },
                                onEngineModeChanged = {
                                    performHaptic()
                                    onEngineModeChanged(it)
                                },
                                onTinyAvaVoiceSelected = {
                                    performHaptic()
                                    onTinyAvaVoiceSelected(it)
                                },
                                onInstallOfflineVoice = {
                                    performHaptic()
                                    onInstallOfflineVoice(context)
                                }
                            )
                            SpeechBehaviorCard(
                                settings = settings,
                                onPlaybackSpeedChanged = onPlaybackSpeedChanged,
                                onAutoSpeakClipboardChanged = {
                                    performHaptic()
                                    onAutoSpeakClipboardChanged(it)
                                },
                                onAutoReadingAidChanged = {
                                    performHaptic()
                                    onAutoReadingAidChanged(it)
                                },
                                onHapticFeedbackChanged = onHapticFeedbackChanged
                            )
                            AiRoutingAndTokenCard(
                                settings = settings,
                                isPerplexityConfigured = isPerplexityConfigured,
                                onRouteChanged = {
                                    performHaptic()
                                    onAiProviderRouteChanged(it)
                                },
                                onPerplexityModelChanged = {
                                    performHaptic()
                                    onPerplexityModelChanged(it)
                                },
                                onTokenSaverChanged = {
                                    performHaptic()
                                    onTokenSaverChanged(it)
                                }
                            )
                            ContrastAndThemeCard(
                                settings = settings,
                                onHighContrastChanged = {
                                    performHaptic()
                                    onHighContrastChanged(it)
                                },
                                onThemeChanged = {
                                    performHaptic()
                                    onThemeChanged(it)
                                }
                            )
                        }
                    }
                }
            } else {
                item {
                    TinyAvaModelCard(
                        modelState = tinyAvaModelState,
                        isOnline = isOnline,
                        highContrast = settings.highContrast,
                        compact = false,
                        onDownload = {
                            performHaptic()
                            onDownloadTinyAva()
                        },
                        onCancel = {
                            performHaptic()
                            onCancelTinyAvaDownload()
                        },
                        onDelete = {
                            performHaptic()
                            onDeleteTinyAva()
                        }
                    )
                }

                item {
                    SpeechBehaviorCard(
                        settings = settings,
                        onPlaybackSpeedChanged = onPlaybackSpeedChanged,
                        onAutoSpeakClipboardChanged = {
                            performHaptic()
                            onAutoSpeakClipboardChanged(it)
                        },
                        onAutoReadingAidChanged = {
                            performHaptic()
                            onAutoReadingAidChanged(it)
                        },
                        onHapticFeedbackChanged = onHapticFeedbackChanged
                    )
                }

                item {
                    SpeechEngineCard(
                        settings = settings,
                        onDevicePersianAvailable = onDevicePersianAvailable,
                        activeDeviceEngineName = activeDeviceEngineName,
                        tinyAvaModelState = tinyAvaModelState,
                        onRecheckDeviceTts = {
                            performHaptic()
                            onRecheckDeviceTts()
                        },
                        onEngineModeChanged = {
                            performHaptic()
                            onEngineModeChanged(it)
                        },
                        onTinyAvaVoiceSelected = {
                            performHaptic()
                            onTinyAvaVoiceSelected(it)
                        },
                        onInstallOfflineVoice = {
                            performHaptic()
                            onInstallOfflineVoice(context)
                        }
                    )
                }

                item {
                    AiRoutingAndTokenCard(
                        settings = settings,
                        isPerplexityConfigured = isPerplexityConfigured,
                        onRouteChanged = {
                            performHaptic()
                            onAiProviderRouteChanged(it)
                        },
                        onPerplexityModelChanged = {
                            performHaptic()
                            onPerplexityModelChanged(it)
                        },
                        onTokenSaverChanged = {
                            performHaptic()
                            onTokenSaverChanged(it)
                        }
                    )
                }

                item {
                    TalkBackCard(
                        settings = settings,
                        isGoyaPreferredEngine = isGoyaPreferredEngine,
                        onOpenPreferredEngine = {
                            performHaptic()
                            onOpenPreferredEngineSettings(context)
                        },
                        onOpenTalkBack = {
                            performHaptic()
                            onOpenTalkBackSettings(context)
                        }
                    )
                }

                item {
                    FontScaleCard(
                        settings = settings,
                        onFontScaleChanged = onFontScaleChanged
                    )
                }

                item {
                    ContrastAndThemeCard(
                        settings = settings,
                        onHighContrastChanged = {
                            performHaptic()
                            onHighContrastChanged(it)
                        },
                        onThemeChanged = {
                            performHaptic()
                            onThemeChanged(it)
                        }
                    )
                }

                item {
                    OfflineCacheCard(
                        settings = settings,
                        cacheStats = cacheStats,
                        onClearOfflineCache = {
                            performHaptic()
                            onClearOfflineCache()
                        }
                    )
                }
            }

            item { Spacer(Modifier.height(10.dp)) }
        }
    }
}

@Composable
private fun TalkBackCard(
    settings: AccessibilitySettings,
    isGoyaPreferredEngine: Boolean,
    onOpenPreferredEngine: () -> Unit,
    onOpenTalkBack: () -> Unit
) {
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = if (isGoyaPreferredEngine) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
            } else {
                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
            }
        ),
        border = if (settings.highContrast) {
            BorderStroke(2.dp, MaterialTheme.colorScheme.outline)
        } else null,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("talkback_preferred_engine_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "TalkBack & Preferred Engine",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (isGoyaPreferredEngine) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.surface
                    }
                ) {
                    Text(
                        text = if (isGoyaPreferredEngine) "Active • فعال" else "Ready to Select",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isGoyaPreferredEngine) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            Text(
                text = if (isGoyaPreferredEngine) {
                    "گویا موتور پیش‌فرض گفتار سیستم است و TalkBack نیز هنگام آفلاین از Tiny-Ava یا کش گویا استفاده می‌کند."
                } else {
                    "در تنظیمات گفتار سیستم، «Goya Voice (Persian)» را به عنوان Preferred engine انتخاب کنید تا در TalkBack هم فعال شود."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onOpenPreferredEngine,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("set_preferred_engine_button")
                ) {
                    Text(
                        text = "Preferred Engine",
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedButton(
                    onClick = onOpenTalkBack,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("open_talkback_settings_button")
                ) {
                    Text(
                        text = "TalkBack",
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun FontScaleCard(
    settings: AccessibilitySettings,
    onFontScaleChanged: (Float) -> Unit
) {
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        border = if (settings.highContrast) {
            BorderStroke(2.dp, MaterialTheme.colorScheme.outline)
        } else null,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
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
                    Icon(
                        imageVector = Icons.Rounded.FormatSize,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "اندازه متن • Text Scale",
                        style = MaterialTheme.typography.titleSmall
                    )
                }
                Text(
                    text = "${(settings.fontScale * 100).roundToInt()}%",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            Slider(
                value = settings.fontScale,
                onValueChange = onFontScaleChanged,
                valueRange = 0.9f..1.5f,
                steps = 5,
                modifier = Modifier.testTag("font_scale_slider")
            )

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Text(
                        text = "نمونهٔ خوانایی متن فارسی با اندازهٔ انتخابی شما",
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ContrastAndThemeCard(
    settings: AccessibilitySettings,
    onHighContrastChanged: (Boolean) -> Unit,
    onThemeChanged: (ThemePreference) -> Unit
) {
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        border = if (settings.highContrast) {
            BorderStroke(2.dp, MaterialTheme.colorScheme.outline)
        } else null,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ToggleSettingRow(
                icon = Icons.Rounded.Contrast,
                title = "High Contrast Mode (AAA)",
                subtitle = "Maximum ink-to-surface contrast and crisp outlines",
                checked = settings.highContrast,
                testTag = "high_contrast_switch",
                onCheckedChange = onHighContrastChanged
            )

            Text(
                text = "Appearance",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ThemePreference.entries.forEach { pref ->
                    val selected = settings.themePreference == pref
                    FilterChip(
                        selected = selected,
                        onClick = { onThemeChanged(pref) },
                        label = { Text(pref.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("theme_chip_${pref.name}")
                    )
                }
            }
        }
    }
}

@Composable
private fun SpeechBehaviorCard(
    settings: AccessibilitySettings,
    onPlaybackSpeedChanged: (Float) -> Unit,
    onAutoSpeakClipboardChanged: (Boolean) -> Unit,
    onAutoReadingAidChanged: (Boolean) -> Unit,
    onHapticFeedbackChanged: (Boolean) -> Unit
) {
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        border = if (settings.highContrast) {
            BorderStroke(2.dp, MaterialTheme.colorScheme.outline)
        } else null,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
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
                    Icon(
                        imageVector = Icons.Rounded.Speed,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "سرعت پیش‌فرض • Default Pace",
                        style = MaterialTheme.typography.titleSmall
                    )
                }
                Text(
                    text = "${String.format("%.2f", settings.playbackSpeed)}x",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            Slider(
                value = settings.playbackSpeed,
                onValueChange = onPlaybackSpeedChanged,
                valueRange = 0.75f..1.5f,
                steps = 2,
                modifier = Modifier.testTag("default_speed_slider")
            )

            ToggleSettingRow(
                icon = Icons.Rounded.ContentPasteGo,
                title = "خواندن خودکار متن کپی‌شده • Auto-read Copied Text",
                subtitle = "وقتی متنی را کپی یا پیست می‌کنید، فوراً و حتی به صورت آفلاین خوانده شود",
                checked = settings.autoSpeakClipboard,
                testTag = "accessibility_auto_speak_clipboard_switch",
                onCheckedChange = onAutoSpeakClipboardChanged
            )

            ToggleSettingRow(
                icon = Icons.Rounded.MenuBook,
                title = "Auto Reading Aid",
                subtitle = "Show phonetic transliteration & translation automatically (works offline too)",
                checked = settings.autoReadingAid,
                testTag = "auto_reading_aid_switch",
                onCheckedChange = onAutoReadingAidChanged
            )

            ToggleSettingRow(
                icon = Icons.Rounded.Vibration,
                title = "Tactile Haptic Feedback",
                subtitle = "Subtle vibration confirmation on speak and playback controls",
                checked = settings.hapticFeedback,
                testTag = "haptic_feedback_switch",
                onCheckedChange = onHapticFeedbackChanged
            )
        }
    }
}

@Composable
private fun SpeechEngineCard(
    settings: AccessibilitySettings,
    onDevicePersianAvailable: Boolean,
    activeDeviceEngineName: String?,
    tinyAvaModelState: TinyAvaModelState,
    onRecheckDeviceTts: () -> Unit,
    onEngineModeChanged: (TtsEngineMode) -> Unit,
    onTinyAvaVoiceSelected: (String) -> Unit,
    onInstallOfflineVoice: () -> Unit
) {
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        border = if (settings.highContrast) {
            BorderStroke(2.dp, MaterialTheme.colorScheme.outline)
        } else null,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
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
                    Icon(
                        imageVector = Icons.Rounded.RecordVoiceOver,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "موتور گفتار • Persian Speech Engine",
                        style = MaterialTheme.typography.titleSmall
                    )
                }

                IconButton(
                    onClick = onRecheckDeviceTts,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("refresh_device_tts_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Refresh device TTS detection"
                    )
                }
            }

            TtsEngineMode.entries.forEach { mode ->
                val selected = settings.engineMode == mode
                val deviceStatus = when (mode) {
                    TtsEngineMode.TINY_AVA_OFFLINE -> {
                        if (tinyAvaModelState.isInstalled) {
                            "آماده و ذخیره‌شده در گوشی (Hugging Face • Tiny-Ava v2)"
                        } else {
                            "نیاز به یک‌بار دانلود فایل مدل (~۳۴ مگابایت)"
                        }
                    }

                    TtsEngineMode.ON_DEVICE_TTS -> {
                        if (onDevicePersianAvailable) {
                            "Ready via ${activeDeviceEngineName ?: "System TTS"} (fa-IR)"
                        } else {
                            "System fa-IR voice not detected; Tiny-Ava or cached audio works offline"
                        }
                    }

                    else -> mode.subtitle
                }

                Surface(
                    onClick = { onEngineModeChanged(mode) },
                    shape = RoundedCornerShape(12.dp),
                    color = if (selected) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surface
                    },
                    border = BorderStroke(
                        width = if (selected) 2.dp else 1.dp,
                        color = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("engine_option_${mode.name}")
                ) {
                    Box(modifier = Modifier.padding(12.dp)) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = mode.label,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                }
                            )
                            Text(
                                text = deviceStatus,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                    }
                }
            }

            if (tinyAvaModelState.isInstalled || settings.engineMode == TtsEngineMode.TINY_AVA_OFFLINE) {
                Text(
                    text = "گوینده آفلاین Tiny-Ava:",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 4.dp)
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(GoyaCatalog.tinyAvaVoices, key = { it.id }) { voice ->
                        val selected = settings.tinyAvaVoiceId == voice.id
                        FilterChip(
                            selected = selected,
                            onClick = { onTinyAvaVoiceSelected(voice.id) },
                            label = { Text("${voice.persianLabel} • ${voice.displayName}") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer
                            ),
                            modifier = Modifier.testTag("access_tiny_ava_voice_${voice.id}")
                        )
                    }
                }
            }

            OutlinedButton(
                onClick = onInstallOfflineVoice,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("install_device_tts_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.DownloadForOffline,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (onDevicePersianAvailable) {
                        "Manage System Persian Voice (fa-IR)"
                    } else {
                        "Install System Offline Persian Voice"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun OfflineCacheCard(
    settings: AccessibilitySettings,
    cacheStats: CacheStats,
    onClearOfflineCache: () -> Unit
) {
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        border = if (settings.highContrast) {
            BorderStroke(2.dp, MaterialTheme.colorScheme.outline)
        } else null,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Storage,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Column {
                    Text(
                        text = "Offline Audio Cache",
                        style = MaterialTheme.typography.titleSmall
                    )
                    val sizeMb = cacheStats.totalBytes / (1024f * 1024f)
                    Text(
                        text = "${cacheStats.audioCount} saved clips (${String.format("%.2f", sizeMb)} MB)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            OutlinedButton(
                onClick = onClearOfflineCache,
                enabled = cacheStats.audioCount > 0,
                modifier = Modifier
                    .height(48.dp)
                    .testTag("clear_offline_cache_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Clear offline cache",
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text("Clear")
            }
        }
    }
}

@Composable
private fun ToggleSettingRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun AiRoutingAndTokenCard(
    settings: AccessibilitySettings,
    isPerplexityConfigured: Boolean,
    onRouteChanged: (AiProviderRoute) -> Unit,
    onPerplexityModelChanged: (String) -> Unit,
    onTokenSaverChanged: (Boolean) -> Unit
) {
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        border = if (settings.highContrast) {
            BorderStroke(2.dp, MaterialTheme.colorScheme.outline)
        } else null,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("ai_routing_token_card")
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
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Hub,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "مسیر هوش مصنوعی • Perplexity & Gemini",
                        style = MaterialTheme.typography.titleSmall
                    )
                }

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (isPerplexityConfigured) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.secondaryContainer
                    }
                ) {
                    Text(
                        text = if (isPerplexityConfigured) "Perplexity آماده" else "Secrets لازم",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isPerplexityConfigured) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        },
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            if (!isPerplexityConfigured) {
                Text(
                    text = "برای فعال‌سازی Perplexity AI، کلید PERPLEXITY_API_KEY را در پنل Secrets وارد کنید. مسیر Gemini، Tiny-Ava و حالت آفلاین هم‌اکنون فعال است.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            ToggleSettingRow(
                icon = Icons.Rounded.DataSaverOn,
                title = "صرفه‌جویی در توکن • Token-Saver Mode",
                subtitle = "پاسخ‌های فشرده، کش هوشمند محلی (۰ توکن در تکرار) و جابه‌جایی خودکار هنگام پر شدن سهمیه",
                checked = settings.tokenSaverMode,
                testTag = "token_saver_switch",
                onCheckedChange = onTokenSaverChanged
            )

            AiProviderRoute.entries.forEach { route ->
                val selected = settings.aiProviderRoute == route
                Surface(
                    onClick = { onRouteChanged(route) },
                    shape = RoundedCornerShape(12.dp),
                    color = if (selected) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surface
                    },
                    border = BorderStroke(
                        width = if (selected) 2.dp else 1.dp,
                        color = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ai_route_${route.name}")
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = route.label,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = if (selected) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            }
                        )
                        Text(
                            text = route.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (selected) {
                                MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }
            }

            Text(
                text = "مدل Perplexity:",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(GoyaCatalog.perplexityModels, key = { it.first }) { (id, label) ->
                    val selected = settings.perplexityModelId == id
                    FilterChip(
                        selected = selected,
                        onClick = { onPerplexityModelChanged(id) },
                        label = { Text(label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer
                        ),
                        modifier = Modifier.testTag("perplexity_model_$id")
                    )
                }
            }
        }
    }
}
