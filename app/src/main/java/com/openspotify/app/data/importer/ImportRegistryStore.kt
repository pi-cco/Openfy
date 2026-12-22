package com.openspotify.app.data.importer

import android.content.SharedPreferences
import org.json.JSONObject

data class ImportRegistryEntry(
    val source: ImportSource,
    val externalId: String,
    val localPlaylistId: String,
    val playlistName: String,
    val lastImportedAtMillis: Long
)

/**
 * Persists mappings from imported external playlists (`source:externalId`) to Openfy local
 * Room playlist IDs so re-importing the same link or Spotify export updates the existing playlist
 * idempotently instead of creating duplicates.
 */
class ImportRegistryStore(
    private val preferences: SharedPreferences
) {
    private val lock = Any()

    fun findLocalPlaylistId(source: ImportSource, externalId: String): String? {
        if (externalId.isBlank()) return null
        return synchronized(lock) {
            val map = readMapLocked()
            val entry = map.optJSONObject(entryKey(source, externalId)) ?: return@synchronized null
            entry.optString("localPlaylistId").takeIf { it.isNotBlank() && it != "null" }
        }
    }

    fun register(
        source: ImportSource,
        externalId: String,
        localPlaylistId: String,
        playlistName: String,
        importedAtMillis: Long = System.currentTimeMillis()
    ) {
        if (externalId.isBlank() || localPlaylistId.isBlank()) return
        synchronized(lock) {
            val map = readMapLocked()
            map.put(
                entryKey(source, externalId),
                JSONObject()
                    .put("source", source.name)
                    .put("externalId", externalId)
                    .put("localPlaylistId", localPlaylistId)
                    .put("playlistName", playlistName)
                    .put("lastImportedAtMillis", importedAtMillis)
            )
            writeMapLocked(map)
        }
    }

    fun remove(source: ImportSource, externalId: String) {
        if (externalId.isBlank()) return
        synchronized(lock) {
            val map = readMapLocked()
            map.remove(entryKey(source, externalId))
            writeMapLocked(map)
        }
    }

    fun removeByLocalPlaylistId(localPlaylistId: String) {
        if (localPlaylistId.isBlank()) return
        synchronized(lock) {
            val map = readMapLocked()
            val toRemove = mutableListOf<String>()
            val keys = map.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val obj = map.optJSONObject(key)
                if (obj?.optString("localPlaylistId") == localPlaylistId) {
                    toRemove += key
                }
            }
            if (toRemove.isNotEmpty()) {
                toRemove.forEach { map.remove(it) }
                writeMapLocked(map)
            }
        }
    }

    fun allEntries(): List<ImportRegistryEntry> = synchronized(lock) {
        val map = readMapLocked()
        val result = mutableListOf<ImportRegistryEntry>()
        val keys = map.keys()
        while (keys.hasNext()) {
            val obj = map.optJSONObject(keys.next()) ?: continue
            val source = runCatching { ImportSource.valueOf(obj.optString("source")) }.getOrNull() ?: continue
            val externalId = obj.optString("externalId").takeIf { it.isNotBlank() } ?: continue
            val localId = obj.optString("localPlaylistId").takeIf { it.isNotBlank() } ?: continue
            val name = obj.optString("playlistName")
            val ts = obj.optLong("lastImportedAtMillis", 0L)
            result += ImportRegistryEntry(source, externalId, localId, name, ts)
        }
        result
    }

    private fun readMapLocked(): JSONObject {
        val raw = preferences.getString(KEY_REGISTRY, null) ?: return JSONObject()
        return runCatching { JSONObject(raw) }.getOrElse { JSONObject() }
    }

    private fun writeMapLocked(map: JSONObject) {
        preferences.edit().putString(KEY_REGISTRY, map.toString()).apply()
    }

    private fun entryKey(source: ImportSource, externalId: String): String =
        "${source.name}:${externalId.trim()}"

    companion object {
        const val PREFS_NAME = "playlist_import_registry"
        private const val KEY_REGISTRY = "registry_entries_v1"
    }
}
