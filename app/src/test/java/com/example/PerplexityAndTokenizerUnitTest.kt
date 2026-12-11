package com.example

import com.example.ai.PerplexityClient
import com.example.audio.PersianOfflinePhonetics
import com.example.audio.WavPcmUtils
import com.example.model.AiProviderRoute
import com.example.offline.PersianG2pTokenizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class PerplexityAndTokenizerUnitTest {

    @Test
    fun `perplexity client checks api key, trims token budget, and cleans citations`() {
        val unconfigured = PerplexityClient { "YOUR_PERPLEXITY_API_KEY" }
        assertFalse(unconfigured.isConfigured())

        val blank = PerplexityClient { "   " }
        assertFalse(blank.isConfigured())

        val configured = PerplexityClient { "pplx-demo-key" }
        assertTrue(configured.isConfigured())

        val trimmedSaver = configured.trimForTokenBudget(
            text = "x".repeat(1200),
            tokenSaverMode = true,
            maxCharsSaver = 400,
            maxCharsFull = 1000
        )
        assertEquals(400, trimmedSaver.length)

        val trimmedFull = configured.trimForTokenBudget(
            text = "x".repeat(1200),
            tokenSaverMode = false,
            maxCharsSaver = 400,
            maxCharsFull = 1000
        )
        assertEquals(1000, trimmedFull.length)

        assertEquals("سلام گویا", configured.cleanPersianOutput("«سلام گویا[1][2]»"))
    }

    @Test
    fun `tiny ava g2p tokenizer handles normalization, decimals, negatives, plurals, and punctuation`() {
        val tokenizer = PersianG2pTokenizer(configFile = null)
        val normalized = tokenizer.normalizeText("ساعت ۱۴:۳۰ با ۲۵٪ و ۳٫۵ گویا!")
        assertTrue(normalized.contains("ساعت چهارده و سی دقیقه"))
        assertTrue(normalized.contains("بیست و پنج درصد"))
        assertTrue(normalized.contains("سه ممیز پنج"))

        assertFalse(tokenizer.hasSpeakableContent("... ؟ ! —"))
        assertTrue(tokenizer.hasSpeakableContent("گویا"))

        val negativeAndPlural = tokenizer.tokenize("نمی‌خوانم کتاب‌ها را")
        assertTrue(negativeAndPlural.ipaText.contains("nemiː"))
        assertTrue(negativeAndPlural.ipaText.contains("ketɒːbhɒː"))

        val tokenized = tokenizer.tokenize("سلام کتابِ گویا")
        assertTrue(tokenized.tokens.size > 4)
        assertEquals(tokenized.tokens.size, tokenized.stress.size)
        assertTrue(tokenized.stress.any { it == 2L })
        assertTrue(tokenized.ipaText.contains("sælɒːm"))
    }

    @Test
    fun `wav pcm utils parses extended RIFF headers and safely wraps float samples`() {
        // Float -> PCM16 -> WAV roundtrip
        val floatWave = FloatArray(2400) { i -> kotlin.math.sin(i * 0.1f) * 1.2f }
        val pcm16 = WavPcmUtils.floatSamplesToPcm16Bytes(
            samples = floatWave,
            sampleRate = 24_000,
            trimSilenceEdges = false,
            fadeEdgeMs = 5
        )
        assertEquals(4800, pcm16.size)
        // Edge fade checks: first sample must be faded to 0
        assertEquals(0, pcm16[0].toInt())
        assertEquals(0, pcm16[1].toInt())

        val wav = WavPcmUtils.wrapPcm16AsWav(pcm16, sampleRate = 24_000, channelCount = 1)
        val parsed = WavPcmUtils.parseHeader(wav)
        assertEquals(24_000, parsed.sampleRate)
        assertEquals(1, parsed.channelCount)
        assertEquals(16, parsed.bitsPerSample)
        assertEquals(44, parsed.dataOffset)
        assertEquals(4800, parsed.dataLength)
        assertEquals(100, parsed.durationMs)

        // WAV with an intermediate LIST metadata chunk before data (e.g. non-standard headers)
        val listPayload = byteArrayOf(1, 2, 3, 4, 5, 6)
        val customOut = ByteArrayOutputStream()
        customOut.write(wav, 0, 36) // RIFF + fmt
        customOut.write("LIST".toByteArray(Charsets.US_ASCII))
        customOut.write(byteArrayOf(6, 0, 0, 0))
        customOut.write(listPayload)
        customOut.write(wav, 36, wav.size - 36) // data header + payload

        val parsedExtended = WavPcmUtils.parseHeader(customOut.toByteArray())
        assertEquals(58, parsedExtended.dataOffset)
        assertEquals(4800, parsedExtended.dataLength)

        val chunk = WavPcmUtils.frameAlignedChunkSize(24_000, 1, 16)
        assertEquals(0, chunk % 2)
        assertTrue(chunk in 1024..8192)
    }

    @Test
    fun `offline phonetics and ai route enum cover zero-token fallback`() {
        val speakable = PersianOfflinePhonetics.toSpeakablePhonetic("سلام گویا!")
        assertTrue(speakable.contains("slaam"))
        assertTrue(speakable.contains("goyaa"))
        assertTrue(AiProviderRoute.entries.contains(AiProviderRoute.PERPLEXITY_PRIMARY))
        assertTrue(AiProviderRoute.entries.contains(AiProviderRoute.AUTO_SMART))
        assertTrue(AiProviderRoute.entries.contains(AiProviderRoute.OFFLINE_ONLY))
    }
}
