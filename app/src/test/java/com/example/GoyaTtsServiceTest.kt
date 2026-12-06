package com.example

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.speech.tts.TextToSpeech
import androidx.test.core.app.ApplicationProvider
import com.example.tts.GoyaCheckVoiceDataActivity
import com.example.tts.GoyaTtsService
import com.example.tts.parseWavPcmInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GoyaTtsServiceTest {

    @Test
    fun `manifest exposes TTS_SERVICE and CHECK_TTS_DATA for system Preferred engine`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pm = context.packageManager

        val ttsServices = pm.queryIntentServices(
            Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE),
            PackageManager.GET_META_DATA
        )
        assertTrue(
            "GoyaTtsService should be discoverable via android.intent.action.TTS_SERVICE",
            ttsServices.any { it.serviceInfo.name == GoyaTtsService::class.java.name }
        )

        val checkActivities = pm.queryIntentActivities(
            Intent(TextToSpeech.Engine.ACTION_CHECK_TTS_DATA),
            0
        )
        assertTrue(
            "GoyaCheckVoiceDataActivity should be discoverable via CHECK_TTS_DATA",
            checkActivities.any { it.activityInfo.name == GoyaCheckVoiceDataActivity::class.java.name }
        )
    }

    @Test
    fun `parseWavPcmInfo reads 24kHz mono 16-bit RIFF WAV header`() {
        val pcmPayloadSize = 480
        val wav = ByteArray(44 + pcmPayloadSize)
        // RIFF header
        wav[0] = 'R'.code.toByte(); wav[1] = 'I'.code.toByte()
        wav[2] = 'F'.code.toByte(); wav[3] = 'F'.code.toByte()
        // fmt chunk
        wav[12] = 'f'.code.toByte(); wav[13] = 'm'.code.toByte()
        wav[14] = 't'.code.toByte(); wav[15] = ' '.code.toByte()
        wav[16] = 16 // fmt size
        wav[20] = 1  // PCM
        wav[22] = 1  // mono
        // 24000 Hz = 0x00005DC0 little endian
        wav[24] = 0xC0.toByte(); wav[25] = 0x5D; wav[26] = 0; wav[27] = 0
        // 16 bits per sample
        wav[34] = 16
        // data chunk
        wav[36] = 'd'.code.toByte(); wav[37] = 'a'.code.toByte()
        wav[38] = 't'.code.toByte(); wav[39] = 'a'.code.toByte()
        wav[40] = (pcmPayloadSize and 0xFF).toByte()
        wav[41] = ((pcmPayloadSize shr 8) and 0xFF).toByte()

        val info = parseWavPcmInfo(wav)
        assertEquals(24_000, info.sampleRate)
        assertEquals(1, info.channelCount)
        assertEquals(AudioFormat.ENCODING_PCM_16BIT, info.audioFormat)
        assertEquals(44, info.dataOffset)
        assertEquals(pcmPayloadSize, info.dataLength)
    }
}
