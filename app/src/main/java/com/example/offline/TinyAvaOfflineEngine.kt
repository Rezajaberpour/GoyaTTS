package com.example.offline

import ai.onnxruntime.NodeInfo
import ai.onnxruntime.OnnxJavaType
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import android.util.Log
import com.example.audio.WavPcmUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.nio.FloatBuffer
import java.nio.IntBuffer
import java.nio.LongBuffer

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
    ): ByteArray {
        return synthesizeStreaming(
            text = text,
            voiceId = voiceId,
            speed = speed,
            onClausePcmReady = { _, _, _ -> }
        )
    }

    /**
     * Synthesizes clause-by-clause and invokes [onClausePcmReady] as each 16-bit mono PCM chunk is
     * ready—following gradium-ai/xn-ptts streaming architecture for immediate first-word playback.
     */
    suspend fun synthesizeStreaming(
        text: String,
        voiceId: String,
        speed: Float = 1.0f,
        onClausePcmReady: suspend (pcm16Bytes: ByteArray, sampleRate: Int, isLast: Boolean) -> Unit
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
            val combinedPcm = ByteArrayOutputStream()
            val pauseBytes = ByteArray(((sampleRate * 0.09f).toInt()) * 2) // 90ms natural clause breath

            clauses.forEachIndexed { idx, clause ->
                currentCoroutineContext().ensureActive()
                val utterance = g2p.tokenize(clause)
                val isLast = idx == clauses.lastIndex
                if (utterance.tokens.size > 2) {
                    val audio = runOnnxInference(
                        env = env,
                        session = session,
                        tokens = utterance.tokens,
                        stress = utterance.stress,
                        speakerId = speakerId,
                        speed = speed
                    )
                    val clausePcm = WavPcmUtils.floatSamplesToPcm16Bytes(
                        samples = audio,
                        sampleRate = sampleRate,
                        trimSilenceEdges = true,
                        fadeEdgeMs = 5
                    )
                    if (clausePcm.isNotEmpty()) {
                        val payload = if (!isLast) {
                            clausePcm + pauseBytes
                        } else {
                            clausePcm
                        }
                        combinedPcm.write(payload)
                        onClausePcmReady(payload, sampleRate, isLast)
                    }
                }
            }

            val finalPcm = combinedPcm.toByteArray()
            if (finalPcm.isEmpty()) {
                throw IllegalStateException("Tiny-Ava generated empty audio for input.")
            }

            WavPcmUtils.wrapPcm16AsWav(
                pcmBytes = finalPcm,
                sampleRate = sampleRate,
                channelCount = 1
            )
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
            "length_scale" in lower -> {
                val scale = (1f / speed.coerceIn(0.6f, 2.0f)).coerceIn(0.5f, 1.7f)
                val tensorShape = if (isScalar) longArrayOf() else longArrayOf(1L)
                OnnxTensor.createTensor(env, FloatBuffer.wrap(floatArrayOf(scale)), tensorShape)
            }
            "length" in lower -> {
                val len = tokens.size.toLong()
                val tensorShape = if (isScalar) longArrayOf() else longArrayOf(1L)
                if (info.type == OnnxJavaType.INT32) {
                    OnnxTensor.createTensor(env, IntBuffer.wrap(intArrayOf(len.toInt())), tensorShape)
                } else {
                    OnnxTensor.createTensor(env, LongBuffer.wrap(longArrayOf(len)), tensorShape)
                }
            }
            "mask" in lower -> {
                val onesLong = LongArray(tokens.size) { 1L }
                if (info.type == OnnxJavaType.FLOAT) {
                    val onesFloat = FloatArray(tokens.size) { 1f }
                    OnnxTensor.createTensor(env, FloatBuffer.wrap(onesFloat), longArrayOf(1L, tokens.size.toLong()))
                } else if (info.type == OnnxJavaType.INT32) {
                    val onesInt = IntArray(tokens.size) { 1 }
                    OnnxTensor.createTensor(env, IntBuffer.wrap(onesInt), longArrayOf(1L, tokens.size.toLong()))
                } else {
                    OnnxTensor.createTensor(env, LongBuffer.wrap(onesLong), longArrayOf(1L, tokens.size.toLong()))
                }
            }
            "token" in lower || "input_id" in lower || "phoneme" in lower || lower == "x" || lower == "ids" -> {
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
            "pitch_shift" in lower -> {
                val tensorShape = if (isScalar) longArrayOf() else longArrayOf(1L)
                OnnxTensor.createTensor(env, FloatBuffer.wrap(floatArrayOf(0f)), tensorShape)
            }
            "pitch_range" in lower -> {
                val tensorShape = if (isScalar) longArrayOf() else longArrayOf(1L)
                OnnxTensor.createTensor(env, FloatBuffer.wrap(floatArrayOf(1f)), tensorShape)
            }
            "scales" in lower -> {
                val lenScale = (1f / speed.coerceIn(0.6f, 2.0f)).coerceIn(0.5f, 1.7f)
                OnnxTensor.createTensor(env, FloatBuffer.wrap(floatArrayOf(0.667f, lenScale, 0.8f)), longArrayOf(3L))
            }
            "scale" in lower || "noise" in lower -> {
                val tensorShape = if (isScalar) longArrayOf() else longArrayOf(1L)
                OnnxTensor.createTensor(env, FloatBuffer.wrap(floatArrayOf(0.667f)), tensorShape)
            }
            else -> null
        }
    }

    private fun extractFloatSamples(value: Any?): FloatArray {
        return when (value) {
            is FloatArray -> value
            is ShortArray -> FloatArray(value.size) { value[it] / 32768f }
            is DoubleArray -> FloatArray(value.size) { value[it].toFloat() }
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
                is ShortArray -> item.forEach { out.add(it / 32768f) }
                is DoubleArray -> item.forEach { out.add(it.toFloat()) }
                is Array<*> -> flattenFloatArrays(item, out)
                is Float -> out.add(item)
                is Double -> out.add(item.toFloat())
            }
        }
    }

    internal fun splitIntoClauses(text: String): List<String> {
        val rawParts = text.split(Regex("(?<=[.!?؟؛\\n])\\s*"))
            .map { it.trim() }
            .filter { it.isNotBlank() }
        if (rawParts.isEmpty()) return listOf(text.trim())

        val result = ArrayList<String>()
        for (part in rawParts) {
            if (part.length <= 95) {
                result.add(part)
            } else {
                // Also split long clauses at commas so first-chunk latency stays low
                val subParts = part.split(Regex("(?<=[،,])\\s*"))
                    .map { it.trim() }
                    .filter { it.isNotBlank() }
                for (sub in subParts) {
                    if (sub.length <= 120) {
                        result.add(sub)
                    } else {
                        val words = sub.split(Regex("\\s+"))
                        val buf = StringBuilder()
                        for (w in words) {
                            if (buf.length + w.length + 1 > 120 && buf.isNotEmpty()) {
                                result.add(buf.toString().trim())
                                buf.clear()
                            }
                            if (buf.isNotEmpty()) buf.append(' ')
                            buf.append(w)
                        }
                        if (buf.isNotEmpty()) result.add(buf.toString().trim())
                    }
                }
            }
        }
        return result
    }
}
