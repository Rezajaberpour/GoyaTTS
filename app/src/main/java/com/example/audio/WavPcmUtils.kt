package com.example.audio

import android.media.AudioFormat
import java.io.ByteArrayOutputStream
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

data class WavPcmMetadata(
    val sampleRate: Int,
    val channelCount: Int,
    val bitsPerSample: Int,
    val audioFormat: Int,
    val dataOffset: Int,
    val dataLength: Int
) {
    val bytesPerSecond: Int
        get() = (sampleRate * channelCount * (bitsPerSample / 8)).coerceAtLeast(1)

    val durationMs: Int
        get() = ((dataLength.toFloat() / bytesPerSecond.toFloat()) * 1000f).roundToInt()
}

object WavPcmUtils {

    fun parseHeader(wavBytes: ByteArray): WavPcmMetadata {
        var sampleRate = 24_000
        var channels = 1
        var bitsPerSample = 16
        var dataOffset = min(44, wavBytes.size)
        var dataLength = (wavBytes.size - dataOffset).coerceAtLeast(0)

        if (wavBytes.size >= 44 &&
            wavBytes[0] == 'R'.code.toByte() &&
            wavBytes[1] == 'I'.code.toByte() &&
            wavBytes[2] == 'F'.code.toByte() &&
            wavBytes[3] == 'F'.code.toByte()
        ) {
            var pos = 12
            while (pos + 8 <= wavBytes.size) {
                val chunkId = String(wavBytes, pos, 4, Charsets.US_ASCII)
                val chunkSize = readLeInt(wavBytes, pos + 4)
                val payloadStart = pos + 8
                if (chunkId == "fmt " && payloadStart + 16 <= wavBytes.size) {
                    channels = readLeShort(wavBytes, payloadStart + 2).coerceIn(1, 2)
                    sampleRate = readLeInt(wavBytes, payloadStart + 4).coerceIn(8_000, 48_000)
                    bitsPerSample = readLeShort(wavBytes, payloadStart + 14).let {
                        if (it == 8 || it == 16) it else 16
                    }
                } else if (chunkId == "data") {
                    dataOffset = payloadStart
                    dataLength = min(
                        chunkSize.coerceAtLeast(0),
                        (wavBytes.size - payloadStart).coerceAtLeast(0)
                    )
                    break
                }
                if (chunkSize < 0) break
                val next = payloadStart + chunkSize + (chunkSize and 1)
                if (next <= pos) break
                pos = next
            }
        }

        val encoding = if (bitsPerSample == 8) {
            AudioFormat.ENCODING_PCM_8BIT
        } else {
            AudioFormat.ENCODING_PCM_16BIT
        }

        val safeOffset = dataOffset.coerceIn(0, wavBytes.size)
        val safeLength = dataLength.coerceIn(0, (wavBytes.size - safeOffset).coerceAtLeast(0))

        return WavPcmMetadata(
            sampleRate = sampleRate,
            channelCount = channels,
            bitsPerSample = bitsPerSample,
            audioFormat = encoding,
            dataOffset = safeOffset,
            dataLength = safeLength
        )
    }

    fun floatSamplesToPcm16Bytes(
        samples: FloatArray,
        sampleRate: Int = 24_000,
        trimSilenceEdges: Boolean = true,
        fadeEdgeMs: Int = 5
    ): ByteArray {
        if (samples.isEmpty()) return ByteArray(0)

        var startIdx = 0
        var endIdx = samples.size

        if (trimSilenceEdges && samples.size > sampleRate / 10) {
            val silenceThreshold = 0.0025f
            while (startIdx < endIdx - 1 && abs(samples[startIdx]) < silenceThreshold) {
                startIdx++
            }
            while (endIdx > startIdx + 1 && abs(samples[endIdx - 1]) < silenceThreshold) {
                endIdx--
            }
            // Preserve a tiny 10ms cushion around speech
            val cushion = (sampleRate * 0.01f).toInt()
            startIdx = (startIdx - cushion).coerceAtLeast(0)
            endIdx = (endIdx + cushion).coerceAtMost(samples.size)
        }

        val length = (endIdx - startIdx).coerceAtLeast(0)
        if (length == 0) return ByteArray(0)

        // Remove DC offset and compute peak for safe headroom
        var sum = 0.0
        for (i in startIdx until endIdx) {
            sum += samples[i]
        }
        val dcOffset = (sum / length).toFloat()

        var peak = 0f
        for (i in startIdx until endIdx) {
            val centered = abs(samples[i] - dcOffset)
            if (centered > peak) peak = centered
        }
        val scale = if (peak > 0.96f) 0.96f / peak else 1.0f
        val fadeSamples = ((sampleRate * fadeEdgeMs) / 1000).coerceAtMost(length / 4)

        val pcm = ByteArray(length * 2)
        for (i in 0 until length) {
            var value = (samples[startIdx + i] - dcOffset) * scale
            if (fadeSamples > 0) {
                if (i < fadeSamples) {
                    value *= i.toFloat() / fadeSamples.toFloat()
                } else if (i >= length - fadeSamples) {
                    value *= (length - 1 - i).toFloat() / fadeSamples.toFloat()
                }
            }
            val sampleInt = (value.coerceIn(-1f, 1f) * 32767f).roundToInt().coerceIn(-32768, 32767)
            pcm[i * 2] = (sampleInt and 0xFF).toByte()
            pcm[i * 2 + 1] = ((sampleInt shr 8) and 0xFF).toByte()
        }
        return pcm
    }

    fun wrapPcm16AsWav(
        pcmBytes: ByteArray,
        sampleRate: Int = 24_000,
        channelCount: Int = 1
    ): ByteArray {
        val dataSize = pcmBytes.size
        val byteRate = sampleRate * channelCount * 2
        val blockAlign = channelCount * 2
        val out = ByteArrayOutputStream(44 + dataSize)

        fun writeAscii(s: String) = out.write(s.toByteArray(Charsets.US_ASCII))
        fun writeIntLe(v: Int) {
            out.write(v and 0xFF)
            out.write((v shr 8) and 0xFF)
            out.write((v shr 16) and 0xFF)
            out.write((v shr 24) and 0xFF)
        }
        fun writeShortLe(v: Int) {
            out.write(v and 0xFF)
            out.write((v shr 8) and 0xFF)
        }

        writeAscii("RIFF")
        writeIntLe(36 + dataSize)
        writeAscii("WAVE")
        writeAscii("fmt ")
        writeIntLe(16)
        writeShortLe(1) // PCM
        writeShortLe(channelCount)
        writeIntLe(sampleRate)
        writeIntLe(byteRate)
        writeShortLe(blockAlign)
        writeShortLe(16)
        writeAscii("data")
        writeIntLe(dataSize)
        out.write(pcmBytes)
        return out.toByteArray()
    }

    /**
     * Computes ~80ms chunk size aligned to frame boundaries, matching gradium-ai/xn-ptts streaming cadence.
     */
    fun frameAlignedChunkSize(sampleRate: Int, channelCount: Int, bitsPerSample: Int): Int {
        val bytesPerFrame = (channelCount * (bitsPerSample / 8)).coerceAtLeast(1)
        val rawChunk = (sampleRate / 12) * bytesPerFrame // ~83ms
        return ((rawChunk / bytesPerFrame) * bytesPerFrame).coerceIn(1024, 8192)
    }

    private fun readLeShort(bytes: ByteArray, offset: Int): Int {
        return (bytes[offset].toInt() and 0xFF) or ((bytes[offset + 1].toInt() and 0xFF) shl 8)
    }

    private fun readLeInt(bytes: ByteArray, offset: Int): Int {
        return (bytes[offset].toInt() and 0xFF) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 3].toInt() and 0xFF) shl 24)
    }
}
