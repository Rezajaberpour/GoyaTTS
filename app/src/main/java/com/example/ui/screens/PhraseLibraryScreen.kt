package com.example.ui.screens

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
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.OfflinePin
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.model.GoyaCatalog
import com.example.model.OfflinePackProgress
import com.example.model.PersianPhrase
import com.example.model.PhraseCategory
import com.example.ui.components.RtlPersianBadge

@Composable
fun PhraseLibraryScreen(
    highContrast: Boolean,
    hapticFeedback: Boolean,
    isOnline: Boolean,
    tinyAvaInstalled: Boolean,
    onDevicePersianAvailable: Boolean,
    cachedTexts: Set<String>,
    offlinePackProgress: OfflinePackProgress,
    isSynthesizing: Boolean,
    onDownloadOfflinePack: () -> Unit,
    onSpeakPhrase: (PersianPhrase) -> Unit,
    onLoadIntoEditor: (PersianPhrase) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedCategory by remember { mutableStateOf<PhraseCategory?>(null) }
    val view = LocalView.current

    val filteredPhrases = remember(selectedCategory) {
        if (selectedCategory == null) {
            GoyaCatalog.phrases
        } else {
            GoyaCatalog.phrases.filter { it.category == selectedCategory }
        }
    }

    val cachedCount = remember(cachedTexts) {
        GoyaCatalog.phrases.count { cachedTexts.contains(it.persianText.trim()) }
    }
    val totalCount = GoyaCatalog.phrases.size

    fun performHaptic() {
        if (hapticFeedback) {
            view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isWide = maxWidth >= 640.dp
        val edgePad = if (isWide) 18.dp else 12.dp
        val spacing = if (isWide) 12.dp else 10.dp

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = edgePad, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(spacing)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "عبارات و اشعار فارسی • Phrasebook",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "با لمس هر کارت متن را بشنوید یا در ویرایشگر باز کنید.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Offline Pack Card
            item {
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                    ),
                    border = if (highContrast) {
                        BorderStroke(2.dp, MaterialTheme.colorScheme.outline)
                    } else null,
                    modifier = Modifier.fillMaxWidth()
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
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.OfflinePin,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Column {
                                    Text(
                                        text = if (tinyAvaInstalled) {
                                            "Tiny-Ava فعال است • همه جملات آفلاین آماده هستند"
                                        } else {
                                            "بسته آفلاین عبارات • Offline Phrase Pack"
                                        },
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    Text(
                                        text = "$cachedCount / $totalCount کلیپ صوتی کش شده در حافظه",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                                    )
                                }
                            }
                        }

                        if (offlinePackProgress.isDownloading && offlinePackProgress.total > 0) {
                            LinearProgressIndicator(
                                progress = {
                                    offlinePackProgress.completed.toFloat() / offlinePackProgress.total.toFloat()
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(
                                text = "در حال ذخیره ${offlinePackProgress.completed} از ${offlinePackProgress.total}...",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        } else if (cachedCount < totalCount) {
                            Button(
                                onClick = {
                                    performHaptic()
                                    onDownloadOfflinePack()
                                },
                                enabled = isOnline && !isSynthesizing,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("download_offline_pack_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CloudDownload,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (isOnline) {
                                        "ذخیره کش صوتی همه جملات • Save Studio Audio"
                                    } else {
                                        "برای ذخیره صدای استودیویی به اینترنت وصل شوید"
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        } else {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                            ) {
                                Text(
                                    text = "تمامی عبارات منتخب برای پخش آفلاین آماده هستند!",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }

            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = selectedCategory == null,
                            onClick = {
                                performHaptic()
                                selectedCategory = null
                            },
                            label = { Text("همه • All") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer
                            ),
                            modifier = Modifier.testTag("category_chip_all")
                        )
                    }
                    items(PhraseCategory.entries) { category ->
                        val selected = selectedCategory == category
                        FilterChip(
                            selected = selected,
                            onClick = {
                                performHaptic()
                                selectedCategory = category
                            },
                            label = { Text("${category.persianLabel} • ${category.label}") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer
                            ),
                            modifier = Modifier.testTag("category_chip_${category.name}")
                        )
                    }
                }
            }

            if (isWide) {
                val rows = filteredPhrases.chunked(2)
                items(rows, key = { row -> row.joinToString("_") { it.id } }) { rowPhrases ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        rowPhrases.forEach { phrase ->
                            val isOfflineReady = tinyAvaInstalled ||
                                cachedTexts.contains(phrase.persianText.trim()) ||
                                (onDevicePersianAvailable && phrase.dialogueLines.isEmpty())
                            Box(modifier = Modifier.weight(1f)) {
                                PhraseCard(
                                    phrase = phrase,
                                    isOfflineReady = isOfflineReady,
                                    highContrast = highContrast,
                                    isSynthesizing = isSynthesizing,
                                    onSpeak = {
                                        performHaptic()
                                        onSpeakPhrase(phrase)
                                    },
                                    onEdit = {
                                        performHaptic()
                                        onLoadIntoEditor(phrase)
                                    }
                                )
                            }
                        }
                        if (rowPhrases.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            } else {
                items(filteredPhrases, key = { it.id }) { phrase ->
                    val isOfflineReady = tinyAvaInstalled ||
                        cachedTexts.contains(phrase.persianText.trim()) ||
                        (onDevicePersianAvailable && phrase.dialogueLines.isEmpty())
                    PhraseCard(
                        phrase = phrase,
                        isOfflineReady = isOfflineReady,
                        highContrast = highContrast,
                        isSynthesizing = isSynthesizing,
                        onSpeak = {
                            performHaptic()
                            onSpeakPhrase(phrase)
                        },
                        onEdit = {
                            performHaptic()
                            onLoadIntoEditor(phrase)
                        }
                    )
                }
            }

            item { Spacer(Modifier.height(10.dp)) }
        }
    }
}

@Composable
private fun PhraseCard(
    phrase: PersianPhrase,
    isOfflineReady: Boolean,
    highContrast: Boolean,
    isSynthesizing: Boolean,
    onSpeak: () -> Unit,
    onEdit: () -> Unit
) {
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        border = if (highContrast) {
            BorderStroke(2.dp, MaterialTheme.colorScheme.outline)
        } else {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
        },
        modifier = Modifier
            .fillMaxWidth()
            .testTag("phrase_card_${phrase.id}")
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
                RtlPersianBadge(text = "${phrase.category.persianLabel} • ${phrase.category.label}")
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (isOfflineReady) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.OfflinePin,
                                contentDescription = "Offline ready",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "آفلاین",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    if (phrase.dialogueLines.size >= 2) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Forum,
                                contentDescription = "Two-voice dialogue",
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "2 Voices",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                    }
                }
            }

            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                Text(
                    text = phrase.persianText,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Text(
                text = phrase.transliteration,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )

            Text(
                text = phrase.englishMeaning,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onSpeak,
                    enabled = !isSynthesizing,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("phrase_speak_${phrase.id}")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                        contentDescription = "Speak phrase",
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("بخوان • Speak", style = MaterialTheme.typography.labelLarge)
                }

                OutlinedButton(
                    onClick = onEdit,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("phrase_edit_${phrase.id}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.EditNote,
                        contentDescription = "Load phrase into editor",
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("ویرایش", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}
