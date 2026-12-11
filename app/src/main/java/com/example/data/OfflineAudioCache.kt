package com.example.data

import android.content.Context
import android.util.Log
import com.example.model.ReadingAidInfo
import com.example.model.SpokenHistoryItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

private const val TAG = "OfflineAudioCache"

data class CachedAudioEntry(
    val id: String,
    val text: String,
    val voiceId: String,
    val voiceName: String,
    val styleId: String,
    val styleLabel: String,
    val fileName: String,
    val timestampMillis: Long,
    val durationMs: Int,
    val wavBytes: ByteArray
)

data class CacheStats(
    val audioCount: Int = 0,
    val totalBytes: Long = 0L
)

class OfflineAudioCache(context: Context) {

    private val cacheDir = File(context.applicationContext.filesDir, "goya_offline_cache").apply {
        if (!exists()) mkdirs()
    }
    private val audioIndexFile = File(cacheDir, "audio_index.json")
    private val readingAidFile = File(cacheDir, "reading_aids.json")
    private val textTransformFile = File(cacheDir, "text_transforms.json")
    private val mutex = Mutex()

    suspend fun saveAudio(
        text: String,
        voiceId: String,
        voiceName: String,
        styleId: String,
        styleLabel: String,
        wavBytes: ByteArray,
        durationMs: Int
    ): SpokenHistoryItem = withContext(Dispatchers.IO) {
        mutex.withLock {
            val normalized = text.trim()
            val key = hashKey("$normalized|$voiceId|$styleId")
            val fileName = "$key.wav"
            val audioFile = File(cacheDir, fileName)
            audioFile.writeBytes(wavBytes)

            val entries = readAudioIndexLocked().filterNot {
                it.optString("id") == key
            }.toMutableList()

            val now = System.currentTimeMillis()
            val record = JSONObject().apply {
                put("id", key)
                put("text", normalized)
                put("voiceId", voiceId)
                put("voiceName", voiceName)
                put("styleId", styleId)
                put("styleLabel", styleLabel)
                put("fileName", fileName)
                put("timestampMillis", now)
                put("durationMs", durationMs)
            }
            entries.add(0, record)
            // Keep up to 60 cached phrases/custom utterances on disk
            writeAudioIndexLocked(entries.take(60))

            SpokenHistoryItem(
                id = key,
                text = normalized,
                voiceName = voiceName,
                styleLabel = styleLabel,
                timestampMillis = now,
                wavBytes = wavBytes,
                durationMs = durationMs,
                isCachedOffline = true
            )
        }
    }

    suspend fun findAudio(
        text: String,
        preferredVoiceId: String,
        preferredStyleId: String,
        allowAnyVoiceFallback: Boolean
    ): CachedAudioEntry? = withContext(Dispatchers.IO) {
        mutex.withLock {
            val normalized = text.trim()
            val entries = readAudioIndexLocked()

            val exact = entries.firstOrNull {
                it.optString("text") == normalized &&
                    it.optString("voiceId") == preferredVoiceId &&
                    it.optString("styleId") == preferredStyleId
            }

            val chosen = exact ?: if (allowAnyVoiceFallback) {
                entries.firstOrNull { it.optString("text") == normalized }
            } else null

            chosen ?: return@withLock null
            val file = File(cacheDir, chosen.optString("fileName"))
            if (!file.exists()) return@withLock null

            CachedAudioEntry(
                id = chosen.optString("id"),
                text = chosen.optString("text"),
                voiceId = chosen.optString("voiceId"),
                voiceName = chosen.optString("voiceName"),
                styleId = chosen.optString("styleId"),
                styleLabel = chosen.optString("styleLabel"),
                fileName = chosen.optString("fileName"),
                timestampMillis = chosen.optLong("timestampMillis"),
                durationMs = chosen.optInt("durationMs"),
                wavBytes = file.readBytes()
            )
        }
    }

    suspend fun getRecentHistory(limit: Int = 12): List<SpokenHistoryItem> = withContext(Dispatchers.IO) {
        mutex.withLock {
            readAudioIndexLocked()
                .mapNotNull { obj ->
                    val file = File(cacheDir, obj.optString("fileName"))
                    if (!file.exists()) return@mapNotNull null
                    SpokenHistoryItem(
                        id = obj.optString("id"),
                        text = obj.optString("text"),
                        voiceName = obj.optString("voiceName"),
                        styleLabel = obj.optString("styleLabel"),
                        timestampMillis = obj.optLong("timestampMillis"),
                        wavBytes = file.readBytes(),
                        durationMs = obj.optInt("durationMs"),
                        isCachedOffline = true
                    )
                }
                .distinctBy { "${it.text}|${it.voiceName}|${it.styleLabel}" }
                .take(limit)
        }
    }

    suspend fun getCachedTexts(): Set<String> = withContext(Dispatchers.IO) {
        mutex.withLock {
            readAudioIndexLocked()
                .filter { File(cacheDir, it.optString("fileName")).exists() }
                .map { it.optString("text") }
                .toSet()
        }
    }

    suspend fun getCacheStats(): CacheStats = withContext(Dispatchers.IO) {
        mutex.withLock {
            val wavFiles = cacheDir.listFiles { file -> file.extension == "wav" }.orEmpty()
            val totalBytes = wavFiles.sumOf { it.length() }
            CacheStats(audioCount = wavFiles.size, totalBytes = totalBytes)
        }
    }

    suspend fun clearAll() = withContext(Dispatchers.IO) {
        mutex.withLock {
            cacheDir.listFiles()?.forEach { it.delete() }
        }
    }

    suspend fun saveReadingAid(text: String, info: ReadingAidInfo) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val key = hashKey(text.trim())
            val root = readJsonMapLocked(readingAidFile)
            val entry = JSONObject().apply {
                put("persianWithEzafeHints", info.persianWithEzafeHints)
                put("transliteration", info.transliteration)
                put("englishTranslation", info.englishTranslation)
                put("pronunciationNote", info.pronunciationNote)
                put("providerUsed", info.providerUsed)
            }
            root.put(key, entry)
            readingAidFile.writeText(root.toString())
        }
    }

    suspend fun findReadingAid(text: String): ReadingAidInfo? = withContext(Dispatchers.IO) {
        mutex.withLock {
            val key = hashKey(text.trim())
            val root = readJsonMapLocked(readingAidFile)
            val obj = root.optJSONObject(key) ?: return@withLock null
            ReadingAidInfo(
                persianWithEzafeHints = obj.optString("persianWithEzafeHints"),
                transliteration = obj.optString("transliteration"),
                englishTranslation = obj.optString("englishTranslation"),
                pronunciationNote = obj.optString("pronunciationNote"),
                providerUsed = obj.optString("providerUsed", "")
            )
        }
    }

    suspend fun saveTextTransform(
        inputText: String,
        simplify: Boolean,
        outputText: String
    ) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val key = hashKey("${inputText.trim()}|$simplify")
            val root = readJsonMapLocked(textTransformFile)
            root.put(key, outputText)
            textTransformFile.writeText(root.toString())
        }
    }

    suspend fun findTextTransform(inputText: String, simplify: Boolean): String? = withContext(Dispatchers.IO) {
        mutex.withLock {
            val key = hashKey("${inputText.trim()}|$simplify")
            val root = readJsonMapLocked(textTransformFile)
            root.optString(key).takeIf { it.isNotBlank() }
        }
    }

    private fun readAudioIndexLocked(): List<JSONObject> {
        if (!audioIndexFile.exists()) return emptyList()
        return try {
            val arr = JSONArray(audioIndexFile.readText())
            (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
        } catch (e: Exception) {
            Log.w(TAG, "Corrupted audio index, resetting", e)
            emptyList()
        }
    }

    private fun writeAudioIndexLocked(entries: List<JSONObject>) {
        val arr = JSONArray()
        entries.forEach { arr.put(it) }
        audioIndexFile.writeText(arr.toString())
    }

    private fun readJsonMapLocked(file: File): JSONObject {
        if (!file.exists()) return JSONObject()
        return try {
            JSONObject(file.readText())
        } catch (e: Exception) {
            Log.w(TAG, "Corrupted JSON cache at ${file.name}, resetting", e)
            JSONObject()
        }
    }

    private fun hashKey(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.take(16).joinToString("") { "%02x".format(it) }
    }
}
