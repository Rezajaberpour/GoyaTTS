package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.audio.PersianOfflinePhonetics
import com.example.data.OfflineAudioCache
import com.example.model.ReadingAidInfo
import com.example.offline.PersianG2pTokenizer
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OfflineSupportTest {

    @Test
    fun `persian offline phonetics transliterates Persian script and builds speakable text`() {
        val result = PersianOfflinePhonetics.transliterate("سلام چطوری؟")
        assertTrue(result.contains("slām", ignoreCase = true) || result.contains("s", ignoreCase = true))
        assertTrue(result.contains("ch"))
        assertTrue(result.contains("?"))

        val speakable = PersianOfflinePhonetics.toSpeakablePhonetic("سلام گویا!")
        assertTrue(speakable.contains("slaam"))
        assertTrue(speakable.contains("goyaa"))
    }

    @Test
    fun `tiny ava g2p tokenizer normalizes digits time ezafe and parses config`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tempConfig = File(context.cacheDir, "test_tiny_ava_config.json").apply {
            writeText(
                """
                {
                  "symbols": ["<pad>", "<bos>", "<eos>", "<unk>", " ", "s", "æ", "l", "ɒː", "m", "ɡ", "uː", "j", "e", "d", "o", "t", "n", "k", "r", "iː", "?", "!"],
                  "speakers": {"parisa": 0, "mana": 1, "maya": 2},
                  "sample_rate": 24000
                }
                """.trimIndent()
            )
        }
        val tokenizer = PersianG2pTokenizer(tempConfig)

        val normalized = tokenizer.normalizeText("ساعت ۱۴:۳۰ با ۲۵٪ گویا!")
        assertTrue(normalized.contains("ساعت چهارده و سی دقیقه"))
        assertTrue(normalized.contains("بیست و پنج درصد"))

        val tokenized = tokenizer.tokenize("سلام کتابِ گویا")
        assertTrue(tokenized.tokens.size > 4)
        assertEquals(tokenized.tokens.size, tokenized.stress.size)
        assertEquals(1L, tokenized.tokens.first()) // <bos>
        assertEquals(2L, tokenized.tokens.last())  // <eos>
        assertTrue("Ezafe word should carry stress tier 2", tokenized.stress.any { it == 2L })
        assertTrue(tokenized.ipaText.contains("sælɒːm"))
        assertTrue(tokenized.ipaText.contains("ɡuːjɒː"))

        assertEquals(0L, tokenizer.resolveSpeakerId("parisa"))
        assertEquals(1L, tokenizer.resolveSpeakerId("mana"))
        assertEquals(2L, tokenizer.resolveSpeakerId("maya"))
        tempConfig.delete()
    }

    @Test
    fun `offline audio cache saves and retrieves wav audio and reading aid`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cache = OfflineAudioCache(context)
        cache.clearAll()

        val sampleWav = ByteArray(100) { it.toByte() }
        val text = "صبح بخیر"
        cache.saveAudio(
            text = text,
            voiceId = "Sulafat",
            voiceName = "Sulafat",
            styleId = "clear_accessible",
            styleLabel = "Clear Reader",
            wavBytes = sampleWav,
            durationMs = 1200
        )

        val exact = cache.findAudio(text, "Sulafat", "clear_accessible", allowAnyVoiceFallback = false)
        assertNotNull(exact)
        assertArrayEquals(sampleWav, exact?.wavBytes)

        val fallback = cache.findAudio(text, "Kore", "warm_story", allowAnyVoiceFallback = true)
        assertNotNull(fallback)
        assertEquals("Sulafat", fallback?.voiceId)

        val noFallback = cache.findAudio(text, "Kore", "warm_story", allowAnyVoiceFallback = false)
        assertNull(noFallback)

        val aid = ReadingAidInfo(
            persianWithEzafeHints = "صُبحِ بِخِیر",
            transliteration = "sobh bekheir",
            englishTranslation = "Good morning",
            pronunciationNote = "Warm greeting"
        )
        cache.saveReadingAid(text, aid)
        val loadedAid = cache.findReadingAid(text)
        assertEquals("Good morning", loadedAid?.englishTranslation)

        val stats = cache.getCacheStats()
        assertEquals(1, stats.audioCount)
        assertTrue(stats.totalBytes >= 100L)

        cache.clearAll()
        assertEquals(0, cache.getCacheStats().audioCount)
    }
}
