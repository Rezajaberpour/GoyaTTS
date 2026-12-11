package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.ai.PerplexityClient
import com.example.audio.PersianOfflinePhonetics
import com.example.data.OfflineAudioCache
import com.example.model.ReadingAidInfo
import com.example.offline.PersianG2pTokenizer
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    fun `perplexity client handles token budget, key check, citations, and fenced json`() {
        val unconfigured = PerplexityClient { "YOUR_PERPLEXITY_API_KEY" }
        assertFalse(unconfigured.isConfigured())

        val configured = PerplexityClient { "pplx-test-token-123" }
        assertTrue(configured.isConfigured())

        val trimmed = configured.trimForTokenBudget("a".repeat(1200), tokenSaverMode = true, maxCharsSaver = 400, maxCharsFull = 1000)
        assertEquals(400, trimmed.length)

        val cleaned = configured.cleanPersianOutput("«سلام بر شما[1][2]»")
        assertEquals("سلام بر شما", cleaned)

        val fenced = """
            ```json
            {
              "persianWithEzafeHints": "سَلامِ گَرْم",
              "transliteration": "salām-e garm",
              "englishTranslation": "Warm greeting[1]",
              "pronunciationNote": "Stress on garm"
            }
            ```
        """.trimIndent()
        val aid = configured.parseReadingAidJson(fenced, "سلام گرم", "Perplexity (sonar)")
        assertEquals("سَلامِ گَرْم", aid.persianWithEzafeHints)
        assertEquals("Warm greeting", aid.englishTranslation)
        assertEquals("Perplexity (sonar)", aid.providerUsed)
    }

    @Test
    fun `offline audio cache saves and retrieves wav audio, reading aid, and text transforms`() = runTest {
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
            pronunciationNote = "Warm greeting",
            providerUsed = "Perplexity (sonar)"
        )
        cache.saveReadingAid(text, aid)
        val loadedAid = cache.findReadingAid(text)
        assertEquals("Good morning", loadedAid?.englishTranslation)
        assertEquals("Perplexity (sonar)", loadedAid?.providerUsed)

        cache.saveTextTransform("Good morning", simplify = true, outputText = "صبح بخیر")
        assertEquals("صبح بخیر", cache.findTextTransform("Good morning", simplify = true))
        assertNull(cache.findTextTransform("Good morning", simplify = false))

        val stats = cache.getCacheStats()
        assertEquals(1, stats.audioCount)
        assertTrue(stats.totalBytes >= 100L)

        cache.clearAll()
        assertEquals(0, cache.getCacheStats().audioCount)
    }
}
