package com.openfy.app.data.lyrics

import android.content.SharedPreferences
import com.openfy.app.data.model.LyricLine
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.Locale

data class LyricsCacheSnapshot(
    val updatedAtMillis: Long,
    val data: LyricsData,
    val missing: Boolean
)

interface LyricsStore {
    fun load(key: String): LyricsCacheSnapshot?
    fun save(key: String, snapshot: LyricsCacheSnapshot)
    fun shouldRefresh(snapshot: LyricsCacheSnapshot?, nowMillis: Long, force: Boolean = false): Boolean
}

internal object LyricsCacheCodec {
    fun encode(snapshot: LyricsCacheSnapshot): String {
        val lines = JSONArray()
        snapshot.data.lines.forEach { line ->
            lines.put(
                JSONObject()
                    .put("t", line.timeMs)
                    .put("x", line.text)
            )
        }
        return JSONObject()
            .put("updatedAtMillis", snapshot.updatedAtMillis)
            .put("timed", snapshot.data.timed)
            .put("missing", snapshot.missing)
            .put("lines", lines)
            .toString()
    }

    fun decode(encoded: String): LyricsCacheSnapshot? {
        val root = runCatching { JSONObject(encoded) }.getOrNull() ?: return null
        val updatedAt = root.optLong("updatedAtMillis", 0L)
        val missing = root.optBoolean("missing", false)
        val timed = root.optBoolean("timed", false)
        val linesArray = root.optJSONArray("lines") ?: JSONArray()
        val lines = buildList {
            for (index in 0 until linesArray.length()) {
                val item = linesArray.optJSONObject(index) ?: continue
                val text = item.optString("x", "").trim()
                if (text.isBlank()) continue
                val timeMs = item.optLong("t", 0L).coerceAtLeast(0L)
                add(LyricLine(timeMs = timeMs, text = text))
            }
        }
        if (!missing && lines.isEmpty()) return null
        return LyricsCacheSnapshot(
            updatedAtMillis = updatedAt,
            data = LyricsData(lines = lines, timed = timed && lines.isNotEmpty()),
            missing = missing || lines.isEmpty()
        )
    }
}

class LyricsCacheStore(private val preferences: SharedPreferences) : LyricsStore {
    override fun load(key: String): LyricsCacheSnapshot? {
        if (key.isBlank()) return null
        val encoded = preferences.getString(preferenceKey(key), null) ?: return null
        return LyricsCacheCodec.decode(encoded)
    }

    @Synchronized
    override fun save(key: String, snapshot: LyricsCacheSnapshot) {
        require(key.isNotBlank()) { "Lyrics cache key must not be blank" }
        val prefKey = preferenceKey(key)
        val index = loadIndex()
        index[prefKey] = snapshot.updatedAtMillis

        val referenceNow = maxOf(snapshot.updatedAtMillis, index.values.maxOrNull() ?: snapshot.updatedAtMillis)
        val keysToRemove = mutableListOf<String>()
        val iterator = index.entries.iterator()
        while (iterator.hasNext()) {
            val (entryKey, updatedAt) = iterator.next()
            if (entryKey != prefKey && referenceNow - updatedAt >= MAX_AGE_MILLIS) {
                keysToRemove += entryKey
                iterator.remove()
            }
        }
        if (index.size > MAX_ENTRIES) {
            index.entries
                .filter { it.key != prefKey }
                .sortedBy { it.value }
                .take(index.size - MAX_ENTRIES)
                .forEach { (entryKey, _) ->
                    keysToRemove += entryKey
                    index.remove(entryKey)
                }
        }

        val indexJson = JSONObject()
        index.forEach { (entryKey, updatedAt) -> indexJson.put(entryKey, updatedAt) }

        val editor = preferences.edit()
        editor.putString(prefKey, LyricsCacheCodec.encode(snapshot))
        // The old shared entry has no track identity and cannot be recovered.
        editor.remove("")
        keysToRemove.forEach { editor.remove(it) }
        editor.putString(INDEX_KEY, indexJson.toString())
        editor.apply()
    }

    override fun shouldRefresh(
        snapshot: LyricsCacheSnapshot?,
        nowMillis: Long,
        force: Boolean
    ): Boolean {
        if (force || snapshot == null) return true
        val age = nowMillis - snapshot.updatedAtMillis
        if (age >= MAX_AGE_MILLIS) return true
        return snapshot.missing && age >= MISSING_REFRESH_INTERVAL_MILLIS
    }

    private fun loadIndex(): MutableMap<String, Long> {
        val result = LinkedHashMap<String, Long>()
        val rawIndex = preferences.getString(INDEX_KEY, null)
        if (!rawIndex.isNullOrBlank()) {
            runCatching { JSONObject(rawIndex) }.getOrNull()?.let { obj ->
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val entryKey = keys.next()
                    if (entryKey.startsWith(KEY_PREFIX)) {
                        result[entryKey] = obj.optLong(entryKey, 0L)
                    }
                }
            }
        }
        val allEntries = runCatching { preferences.all }.getOrDefault(emptyMap())
        for ((entryKey, value) in allEntries) {
            if (!entryKey.startsWith(KEY_PREFIX) || entryKey in result) continue
            val updatedAt = (value as? String)
                ?.let { runCatching { JSONObject(it).optLong("updatedAtMillis", 0L) }.getOrNull() }
                ?: 0L
            result[entryKey] = updatedAt
        }
        return result
    }

    private fun preferenceKey(key: String): String {
        val normalized = key.trim().lowercase(Locale.ROOT).toByteArray(Charsets.UTF_8)
        val digest = MessageDigest.getInstance("SHA-256").digest(normalized)
            .joinToString("") { byte -> "%02x".format(Locale.ROOT, byte) }
        return "$KEY_PREFIX$digest"
    }

    internal companion object {
        const val MISSING_REFRESH_INTERVAL_MILLIS = 7L * 24 * 60 * 60 * 1000
        const val MAX_AGE_MILLIS = 365L * 24 * 60 * 60 * 1000
        const val MAX_ENTRIES = 500
        private const val KEY_PREFIX = "lyrics_cache_v1_"
        private const val INDEX_KEY = "lyrics_cache_index_v1"
    }
}
