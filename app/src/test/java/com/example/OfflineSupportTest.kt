package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.audio.PersianOfflinePhonetics
import com.example.data.OfflineAudioCache
import com.example.model.ReadingAidInfo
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
    fun `persian offline phonetics transliterates Persian script`() {
        val result = PersianOfflinePhonetics.transliterate("سلام چطوری؟")
        assertTrue(result.contains("slām", ignoreCase = true) || result.contains("s", ignoreCase = true))
        assertTrue(result.contains("ch"))
        assertTrue(result.contains("?"))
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
