package com.example.ui.screens

import android.content.Context
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DownloadForOffline
import androidx.compose.material.icons.rounded.FormatSize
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
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.data.CacheStats
import com.example.model.AccessibilitySettings
import com.example.model.ThemePreference
import com.example.model.TtsEngineMode
import kotlin.math.roundToInt

@Composable
fun AccessibilityScreen(
    settings: AccessibilitySettings,
    isGoyaPreferredEngine: Boolean,
    onDevicePersianAvailable: Boolean,
    activeDeviceEngineName: String?,
    cacheStats: CacheStats,
    onFontScaleChanged: (Float) -> Unit,
    onHighContrastChanged: (Boolean) -> Unit,
    onThemeChanged: (ThemePreference) -> Unit,
    onPlaybackSpeedChanged: (Float) -> Unit,
    onAutoReadingAidChanged: (Boolean) -> Unit,
    onHapticFeedbackChanged: (Boolean) -> Unit,
    onEngineModeChanged: (TtsEngineMode) -> Unit,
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

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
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
                    modifier = Modifier.size(28.dp)
                )
                Column {
                    Text(
                        text = "Accessibility & TalkBack",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Set Goya Voice as Android's Preferred Engine for TalkBack and adjust comfort.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // System Preferred Engine & TalkBack Card
        item {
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
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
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
                            "گویا اکنون موتور پیش‌فرض گفتار سیستم است و TalkBack از آن استفاده می‌کند."
                        } else {
                            "برای استفاده در TalkBack، وارد تنظیمات گفتار سیستم شوید و «Goya Voice (Persian)» را به عنوان Preferred engine انتخاب کنید."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                performHaptic()
                                onOpenPreferredEngineSettings(context)
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("set_preferred_engine_button")
                        ) {
                            Text(
                                text = "Preferred Engine",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                performHaptic()
                                onOpenTalkBackSettings(context)
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("open_talkback_settings_button")
                        ) {
                            Text(
                                text = "TalkBack",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }
            }
        }

        // Live Preview + Font Scale
        item {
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
                    modifier = Modifier.padding(16.dp),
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
                            Icon(
                                imageVector = Icons.Rounded.FormatSize,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "Text Size Scale",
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
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                            Text(
                                text = "نمونهٔ خوانایی متن فارسی با اندازهٔ انتخابی شما",
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp)
                            )
                        }
                    }
                }
            }
        }

        // High Contrast & Theme
        item {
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
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    ToggleSettingRow(
                        icon = Icons.Rounded.Contrast,
                        title = "High Contrast Mode (AAA)",
                        subtitle = "Maximum ink-to-surface contrast and crisp outlines",
                        checked = settings.highContrast,
                        testTag = "high_contrast_switch",
                        onCheckedChange = {
                            performHaptic()
                            onHighContrastChanged(it)
                        }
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
                                onClick = {
                                    performHaptic()
                                    onThemeChanged(pref)
                                },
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

        // Speech Pacing, Reading Aid & Haptics
        item {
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
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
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
                                text = "Default Speech Pace",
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
                        icon = Icons.Rounded.MenuBook,
                        title = "Auto Reading Aid",
                        subtitle = "Show phonetic transliteration & translation automatically (works offline too)",
                        checked = settings.autoReadingAid,
                        testTag = "auto_reading_aid_switch",
                        onCheckedChange = {
                            performHaptic()
                            onAutoReadingAidChanged(it)
                        }
                    )

                    ToggleSettingRow(
                        icon = Icons.Rounded.Vibration,
                        title = "Tactile Haptic Feedback",
                        subtitle = "Subtle vibration confirmation on speak and playback controls",
                        checked = settings.hapticFeedback,
                        testTag = "haptic_feedback_switch",
                        onCheckedChange = {
                            onHapticFeedbackChanged(it)
                        }
                    )
                }
            }
        }

        // Speech Engine & Offline Voice Management
        item {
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
                    modifier = Modifier.padding(16.dp),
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
                            Icon(
                                imageVector = Icons.Rounded.RecordVoiceOver,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "Persian Speech Engine",
                                style = MaterialTheme.typography.titleSmall
                            )
                        }

                        IconButton(
                            onClick = {
                                performHaptic()
                                onRecheckDeviceTts()
                            },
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
                        val deviceStatus = if (mode == TtsEngineMode.ON_DEVICE_TTS) {
                            if (onDevicePersianAvailable) {
                                "Ready via ${activeDeviceEngineName ?: "System TTS"} (fa-IR)"
                            } else {
                                "System fa-IR voice not detected yet; cached audio still plays offline"
                            }
                        } else {
                            mode.subtitle
                        }

                        Surface(
                            onClick = {
                                performHaptic()
                                onEngineModeChanged(mode)
                            },
                            shape = RoundedCornerShape(14.dp),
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
                            Box(modifier = Modifier.padding(14.dp)) {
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

                    Button(
                        onClick = {
                            performHaptic()
                            onInstallOfflineVoice(context)
                        },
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
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }

        // Offline Audio Cache Card
        item {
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
                        .padding(16.dp),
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
                        onClick = {
                            performHaptic()
                            onClearOfflineCache()
                        },
                        enabled = cacheStats.audioCount > 0,
                        modifier = Modifier
                            .height(44.dp)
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

        item { Spacer(Modifier.height(16.dp)) }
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
