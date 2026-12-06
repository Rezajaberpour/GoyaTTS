package com.example.offline

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

private const val TAG = "TinyAvaModelManager"

data class TinyAvaModelState(
    val isInstalled: Boolean = false,
    val isDownloading: Boolean = false,
    val progress: Float = 0f,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val modelSizeBytes: Long = 0L,
    val modelLabel: String = "Tiny-Ava v2 (Persian + English)",
    val statusNote: String = "",
    val errorMessage: String? = null
)

class TinyAvaModelManager(context: Context) {

    private val modelDir = File(context.applicationContext.filesDir, "tiny_ava_models").apply {
        if (!exists()) mkdirs()
    }

    val onnxFile = File(modelDir, "tiny-ava-v2.onnx")
    val configFile = File(modelDir, "tiny-ava-v2.json")

    private val client = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val _state = MutableStateFlow(readInstalledState())
    val state: StateFlow<TinyAvaModelState> = _state.asStateFlow()

    private var downloadJob: Job? = null

    companion object {
        const val HF_MODEL_URL =
            "https://huggingface.co/mehdi-hf/tiny-ava/resolve/main/onnx/tiny-ava-v2.onnx?download=true"
        const val HF_CONFIG_URL =
            "https://huggingface.co/mehdi-hf/tiny-ava/resolve/main/onnx/tiny-ava-v2.json?download=true"
        const val HF_FALLBACK_MODEL_URL =
            "https://huggingface.co/mehdi-hf/tiny-ava/resolve/main/onnx/tiny-ava-parisa.onnx?download=true"
        const val HF_FALLBACK_CONFIG_URL =
            "https://huggingface.co/mehdi-hf/tiny-ava/resolve/main/onnx/tiny-ava-parisa.json?download=true"
        private const val EXPECTED_V2_APPROX_BYTES = 34_400_000L
    }

    fun isModelReady(): Boolean {
        return onnxFile.exists() && onnxFile.length() > 1_000_000L &&
            configFile.exists() && configFile.length() > 64L
    }

    fun refreshState() {
        if (!_state.value.isDownloading) {
            _state.value = readInstalledState()
        }
    }

    private fun readInstalledState(): TinyAvaModelState {
        val ready = isModelReady()
        val size = if (ready) onnxFile.length() + configFile.length() else 0L
        return TinyAvaModelState(
            isInstalled = ready,
            isDownloading = false,
            progress = if (ready) 1f else 0f,
            downloadedBytes = size,
            totalBytes = size,
            modelSizeBytes = size,
            statusNote = if (ready) {
                "آماده برای خوانش کاملاً آفلاین (${formatMb(size)} MB)"
            } else {
                "فایل موتور آفلاین هنوز دانلود نشده است (~34 MB)"
            }
        )
    }

    suspend fun downloadTinyAvaModel(onCompleted: (() -> Unit)? = null) {
        if (_state.value.isDownloading) return

        coroutineScope {
            val job = launch(Dispatchers.IO) {
                _state.value = _state.value.copy(
                    isDownloading = true,
                    progress = 0f,
                    downloadedBytes = 0L,
                    totalBytes = EXPECTED_V2_APPROX_BYTES,
                    statusNote = "در حال اتصال به Hugging Face (mehdi-hf/tiny-ava)...",
                    errorMessage = null
                )

                val tmpConfig = File(modelDir, "tiny-ava-v2.json.tmp")
                val tmpOnnx = File(modelDir, "tiny-ava-v2.onnx.tmp")
                try {
                    // 1. Download config JSON (v2, fallback to v1 Parisa if unavailable)
                    var usedFallbackV1 = false
                    try {
                        downloadFile(HF_CONFIG_URL, tmpConfig) { _, _ -> }
                        // Validate JSON
                        JSONObject(tmpConfig.readText())
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        Log.w(TAG, "Primary v2 config failed, trying v1 parisa config", e)
                        usedFallbackV1 = true
                        downloadFile(HF_FALLBACK_CONFIG_URL, tmpConfig) { _, _ -> }
                        JSONObject(tmpConfig.readText())
                    }

                    // 2. Download ONNX weights
                    val modelUrl = if (usedFallbackV1) HF_FALLBACK_MODEL_URL else HF_MODEL_URL
                    _state.value = _state.value.copy(
                        statusNote = "در حال دانلود مدل عصبی Tiny-Ava..."
                    )
                    downloadFile(modelUrl, tmpOnnx) { bytesRead, contentLength ->
                        val total = if (contentLength > 0L) contentLength else EXPECTED_V2_APPROX_BYTES
                        val pct = (bytesRead.toFloat() / total.toFloat()).coerceIn(0f, 0.99f)
                        _state.value = _state.value.copy(
                            isDownloading = true,
                            progress = pct,
                            downloadedBytes = bytesRead,
                            totalBytes = total,
                            statusNote = "دریافت ${formatMb(bytesRead)} / ${formatMb(total)} MB"
                        )
                    }

                    if (tmpOnnx.length() < 1_000_000L) {
                        throw IllegalStateException("Downloaded ONNX file is incomplete (${tmpOnnx.length()} bytes).")
                    }

                    if (configFile.exists()) configFile.delete()
                    if (onnxFile.exists()) onnxFile.delete()
                    if (!tmpConfig.renameTo(configFile)) {
                        tmpConfig.copyTo(configFile, overwrite = true)
                        tmpConfig.delete()
                    }
                    if (!tmpOnnx.renameTo(onnxFile)) {
                        tmpOnnx.copyTo(onnxFile, overwrite = true)
                        tmpOnnx.delete()
                    }

                    _state.value = readInstalledState()
                    onCompleted?.invoke()
                } catch (e: CancellationException) {
                    tmpConfig.delete()
                    tmpOnnx.delete()
                    _state.value = readInstalledState().copy(
                        statusNote = "دانلود متوقف شد."
                    )
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "Failed downloading Tiny-Ava model", e)
                    tmpConfig.delete()
                    tmpOnnx.delete()
                    _state.value = readInstalledState().copy(
                        errorMessage = e.localizedMessage ?: "خطا در دانلود مدل از Hugging Face. لطفاً اتصال اینترنت را بررسی کنید."
                    )
                }
            }
            downloadJob = job
            job.join()
            downloadJob = null
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
    }

    suspend fun deleteModel() = withContext(Dispatchers.IO) {
        cancelDownload()
        onnxFile.delete()
        configFile.delete()
        File(modelDir, "tiny-ava-v2.onnx.tmp").delete()
        File(modelDir, "tiny-ava-v2.json.tmp").delete()
        _state.value = readInstalledState()
    }

    private suspend fun downloadFile(
        url: String,
        target: File,
        onProgress: (Long, Long) -> Unit
    ) {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "GoyaVoiceAndroid/1.0")
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("HTTP ${response.code} while downloading model file.")
            }
            val body = response.body ?: throw IllegalStateException("Empty response body.")
            val totalLength = body.contentLength()
            body.byteStream().use { input ->
                FileOutputStream(target).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    var totalRead = 0L
                    var lastReport = 0L
                    while (true) {
                        if (!coroutineScopeActiveCheck()) throw CancellationException("Cancelled")
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        totalRead += read
                        if (totalRead - lastReport >= 65_536L || read < buffer.size) {
                            lastReport = totalRead
                            onProgress(totalRead, totalLength)
                        }
                    }
                    output.flush()
                }
            }
        }
    }

    private suspend fun coroutineScopeActiveCheck(): Boolean {
        return kotlinx.coroutines.currentCoroutineContext().isActive
    }

    private fun formatMb(bytes: Long): String {
        return String.format("%.1f", bytes / (1024f * 1024f))
    }
}
