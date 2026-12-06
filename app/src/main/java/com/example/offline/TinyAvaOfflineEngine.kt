package com.example.offline

import ai.onnxruntime.NodeInfo
import ai.onnxruntime.OnnxJavaType
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.nio.FloatBuffer
import java.nio.IntBuffer
import java.nio.LongBuffer
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

private const val TAG = "TinyAvaOfflineEngine"

class TinyAvaOfflineEngine(
    private val modelManager: TinyAvaModelManager
) {
    private var ortEnv: OrtEnvironment? = null
    private var ortSession: OrtSession? = null
    private var tokenizer: PersianG2pTokenizer? = null
    private val mutex = Mutex()

    fun isAvailable(): Boolean = modelManager.isModelReady()

    fun invalidate() {
        try {
            ortSession?.close()
        } catch (_: Exception) {
        }
        ortSession = null
        tokenizer = null
    }

    suspend fun synthesizeToWav(
        text: String,
        voiceId: String,
        speed: Float = 1.0f
    ): ByteArray = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (!modelManager.isModelReady()) {
                throw IllegalStateException("Tiny-Ava offline model is not downloaded yet.")
            }

            val env = ortEnv ?: OrtEnvironment.getEnvironment().also { ortEnv = it }
            val session = ortSession ?: createSession(env).also { ortSession = it }
            val g2p = tokenizer ?: PersianG2pTokenizer(modelManager.configFile).also { tokenizer = it }

            val sampleRate = g2p.config.sampleRate
            val speakerId = g2p.resolveSpeakerId(voiceId)
            val clauses = splitIntoClauses(text)
            val pcmSamplesAll = ArrayList<Float>()

            clauses.forEachIndexed { idx, clause ->
                val utterance = g2p.tokenize(clause)
                if (utterance.tokens.size > 2) {
                    val audio = runOnnxInference(
                        env = env,
                        session = session,
                        tokens = utterance.tokens,
                        stress = utterance.stress,
                        speakerId = speakerId,
                        speed = speed
                    )
                    for (sample in audio) {
                        pcmSamplesAll.add(sample)
                    }
                    if (idx < clauses.lastIndex) {
                        // Brief 110ms natural clause pause
                        val pauseSamples = (sampleRate * 0.11f).toInt()
                        repeat(pauseSamples) { pcmSamplesAll.add(0f) }
                    }
                }
            }

            if (pcmSamplesAll.isEmpty()) {
                throw IllegalStateException("Tiny-Ava generated empty audio for input.")
            }

            encodeFloatPcmToWav(pcmSamplesAll.toFloatArray(), sampleRate)
        }
    }

    private fun createSession(env: OrtEnvironment): OrtSession {
        val opts = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(2)
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
        }
        Log.d(TAG, "Loading Tiny-Ava ONNX session from ${modelManager.onnxFile.absolutePath}")
        return env.createSession(modelManager.onnxFile.absolutePath, opts)
    }

    private fun runOnnxInference(
        env: OrtEnvironment,
        session: OrtSession,
        tokens: LongArray,
        stress: LongArray,
        speakerId: Long,
        speed: Float
    ): FloatArray {
        val inputs = LinkedHashMap<String, OnnxTensor>()
        try {
            val inputInfoMap = session.inputInfo
            for ((name, nodeInfo) in inputInfoMap) {
                val tensor = buildTensorForInput(
                    env = env,
                    name = name,
                    nodeInfo = nodeInfo,
                    tokens = tokens,
                    stress = stress,
                    speakerId = speakerId,
                    speed = speed
                )
                if (tensor != null) {
                    inputs[name] = tensor
                }
            }

            session.run(inputs).use { result ->
                val audioValue = if (result.get("audio").isPresent) {
                    result.get("audio").get()
                } else {
                    result[0]
                }
                return extractFloatSamples(audioValue.value)
            }
        } finally {
            inputs.values.forEach { tensor ->
                try {
                    tensor.close()
                } catch (_: Exception) {
                }
            }
        }
    }

    private fun buildTensorForInput(
        env: OrtEnvironment,
        name: String,
        nodeInfo: NodeInfo,
        tokens: LongArray,
        stress: LongArray,
        speakerId: Long,
        speed: Float
    ): OnnxTensor? {
        val info = nodeInfo.info as? TensorInfo ?: return null
        val lower = name.lowercase()
        val shape = info.shape
        val isScalar = shape.isEmpty()

        return when {
            "token" in lower || "input_id" in lower || lower == "x" || lower == "ids" -> {
                if (info.type == OnnxJavaType.INT32) {
                    val arr = IntArray(tokens.size) { tokens[it].toInt() }
                    OnnxTensor.createTensor(env, IntBuffer.wrap(arr), longArrayOf(1L, arr.size.toLong()))
                } else {
                    OnnxTensor.createTensor(env, LongBuffer.wrap(tokens), longArrayOf(1L, tokens.size.toLong()))
                }
            }
            "stress" in lower -> {
                if (info.type == OnnxJavaType.INT32) {
                    val arr = IntArray(stress.size) { stress[it].toInt() }
                    OnnxTensor.createTensor(env, IntBuffer.wrap(arr), longArrayOf(1L, arr.size.toLong()))
                } else {
                    OnnxTensor.createTensor(env, LongBuffer.wrap(stress), longArrayOf(1L, stress.size.toLong()))
                }
            }
            "voice" in lower || "sid" in lower || "speaker" in lower -> {
                val tensorShape = if (isScalar) longArrayOf() else longArrayOf(1L)
                if (info.type == OnnxJavaType.INT32) {
                    OnnxTensor.createTensor(env, IntBuffer.wrap(intArrayOf(speakerId.toInt())), tensorShape)
                } else {
                    OnnxTensor.createTensor(env, LongBuffer.wrap(longArrayOf(speakerId)), tensorShape)
                }
            }
            "speed" in lower -> {
                val tensorShape = if (isScalar) longArrayOf() else longArrayOf(1L)
                OnnxTensor.createTensor(env, FloatBuffer.wrap(floatArrayOf(speed.coerceIn(0.6f, 2.0f))), tensorShape)
            }
            "length_scale" in lower -> {
                val scale = (1f / speed.coerceIn(0.6f, 2.0f)).coerceIn(0.5f, 1.7f)
                val tensorShape = if (isScalar) longArrayOf() else longArrayOf(1L)
                OnnxTensor.createTensor(env, FloatBuffer.wrap(floatArrayOf(scale)), tensorShape)
            }
            "pitch_shift" in lower -> {
                val tensorShape = if (isScalar) longArrayOf() else longArrayOf(1L)
                OnnxTensor.createTensor(env, FloatBuffer.wrap(floatArrayOf(0f)), tensorShape)
            }
            "pitch_range" in lower -> {
                val tensorShape = if (isScalar) longArrayOf() else longArrayOf(1L)
                OnnxTensor.createTensor(env, FloatBuffer.wrap(floatArrayOf(1f)), tensorShape)
            }
            "scale" in lower -> {
                val tensorShape = if (isScalar) longArrayOf() else longArrayOf(1L)
                OnnxTensor.createTensor(env, FloatBuffer.wrap(floatArrayOf(0.667f)), tensorShape)
            }
            else -> null
        }
    }

    private fun extractFloatSamples(value: Any?): FloatArray {
        return when (value) {
            is FloatArray -> value
            is Array<*> -> {
                val out = ArrayList<Float>()
                flattenFloatArrays(value, out)
                out.toFloatArray()
            }
            else -> FloatArray(0)
        }
    }

    private fun flattenFloatArrays(arr: Array<*>, out: MutableList<Float>) {
        for (item in arr) {
            when (item) {
                is FloatArray -> item.forEach { out.add(it) }
                is Array<*> -> flattenFloatArrays(item, out)
                is Float -> out.add(item)
            }
        }
    }

    private fun splitIntoClauses(text: String): List<String> {
        val rawParts = text.split(Regex("(?<=[.!?؟؛\\n])\\s*"))
            .map { it.trim() }
            .filter { it.isNotBlank() }
        if (rawParts.isEmpty()) return listOf(text.trim())

        val result = ArrayList<String>()
        for (part in rawParts) {
            if (part.length <= 160) {
                result.add(part)
            } else {
                val words = part.split(Regex("\\s+"))
                val buf = StringBuilder()
                for (w in words) {
                    if (buf.length + w.length + 1 > 160 && buf.isNotEmpty()) {
                        result.add(buf.toString().trim())
                        buf.clear()
                    }
                    if (buf.isNotEmpty()) buf.append(' ')
                    buf.append(w)
                }
                if (buf.isNotEmpty()) result.add(buf.toString().trim())
            }
        }
        return result
    }

    private fun encodeFloatPcmToWav(samples: FloatArray, sampleRate: Int): ByteArray {
        var peak = 0f
        for (s in samples) {
            val a = abs(s)
            if (a > peak) peak = a
        }
        val normScale = if (peak > 0.98f) 0.98f / peak else 1f

        val dataSize = samples.size * 2
        val byteStream = ByteArrayOutputStream(44 + dataSize)

        fun writeAscii(s: String) = byteStream.write(s.toByteArray(Charsets.US_ASCII))
        fun writeIntLe(v: Int) {
            byteStream.write(v and 0xFF)
            byteStream.write((v shr 8) and 0xFF)
            byteStream.write((v shr 16) and 0xFF)
            byteStream.write((v shr 24) and 0xFF)
        }
        fun writeShortLe(v: Int) {
            byteStream.write(v and 0xFF)
            byteStream.write((v shr 8) and 0xFF)
        }

        // Standard 16-bit mono PCM RIFF WAV header
        writeAscii("RIFF")
        writeIntLe(36 + dataSize)
        writeAscii("WAVE")
        writeAscii("fmt ")
        writeIntLe(16)
        writeShortLe(1) // PCM
        writeShortLe(1) // Mono
        writeIntLe(sampleRate)
        writeIntLe(sampleRate * 2)
        writeShortLe(2)
        writeShortLe(16)
        writeAscii("data")
        writeIntLe(dataSize)

        for (sample in samples) {
            val clamped = (sample * normScale).coerceIn(-1f, 1f)
            val pcm = (clamped * 32767f).roundToInt().coerceIn(-32768, 32767)
            byteStream.write(pcm and 0xFF)
            byteStream.write((pcm shr 8) and 0xFF)
        }

        return byteStream.toByteArray()
    }
}
