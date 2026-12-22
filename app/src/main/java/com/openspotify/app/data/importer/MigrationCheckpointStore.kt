package com.openspotify.app.data.importer

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

interface MigrationFlagStore {
    fun getBoolean(key: String, defaultValue: Boolean): Boolean
    fun putBoolean(key: String, value: Boolean)
}

internal class SharedPreferencesMigrationFlagStore(
    private val preferences: SharedPreferences
) : MigrationFlagStore {
    override fun getBoolean(key: String, defaultValue: Boolean): Boolean =
        preferences.getBoolean(key, defaultValue)

    override fun putBoolean(key: String, value: Boolean) {
        preferences.edit().putBoolean(key, value).apply()
    }
}

data class MigrationCheckpoint(
    val plan: SpotifyMigrationPlan,
    val completedLikedCount: Int = 0,
    val completedPlaylistKeys: Set<String> = emptySet(),
    val likedSongsAdded: Int = 0,
    val likedSongsSkipped: Int = 0,
    val playlistsCreated: Int = 0,
    val playlistsUpdated: Int = 0,
    val playlistTracksAdded: Int = 0,
    val playlistTracksSkipped: Int = 0,
    val localLibraryMatches: Int = 0,
    val updatedAtMillis: Long = System.currentTimeMillis()
)

/**
 * Persists Spotify migration onboarding flags (`migration_declined`, `migration_completed`,
 * `first_launch_checked`) and an atomic JSON checkpoint (`filesDir/spotify_migration_checkpoint.json`)
 * containing the full migration plan and progress so interrupted imports can resume cleanly even
 * across process death or expired temporary SAF grants.
 */
class MigrationCheckpointStore(
    private val flagStore: MigrationFlagStore,
    private val checkpointFile: File
) {
    constructor(context: Context) : this(
        SharedPreferencesMigrationFlagStore(
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        ),
        File(context.filesDir, CHECKPOINT_FILE_NAME)
    )

    constructor(preferences: SharedPreferences, filesDir: File) : this(
        SharedPreferencesMigrationFlagStore(preferences),
        File(filesDir, CHECKPOINT_FILE_NAME)
    )

    private val lock = Any()

    var migrationDeclined: Boolean
        get() = flagStore.getBoolean(KEY_MIGRATION_DECLINED, false)
        set(value) = flagStore.putBoolean(KEY_MIGRATION_DECLINED, value)

    var migrationCompleted: Boolean
        get() = flagStore.getBoolean(KEY_MIGRATION_COMPLETED, false)
        set(value) = flagStore.putBoolean(KEY_MIGRATION_COMPLETED, value)

    var firstLaunchChecked: Boolean
        get() = flagStore.getBoolean(KEY_FIRST_LAUNCH_CHECKED, false)
        set(value) = flagStore.putBoolean(KEY_FIRST_LAUNCH_CHECKED, value)

    fun saveCheckpoint(checkpoint: MigrationCheckpoint) {
        synchronized(lock) {
            val encoded = encodeCheckpoint(checkpoint)
            val parent = checkpointFile.parentFile
            if (parent != null && !parent.exists()) {
                parent.mkdirs()
            }
            val tmpFile = File(parent ?: checkpointFile.absoluteFile.parentFile, "${checkpointFile.name}.tmp")
            FileOutputStream(tmpFile).use { fos ->
                fos.write(encoded.toByteArray(Charsets.UTF_8))
                fos.flush()
                runCatching { fos.fd.sync() }
            }
            if (!tmpFile.renameTo(checkpointFile)) {
                try {
                    Files.move(
                        tmpFile.toPath(),
                        checkpointFile.toPath(),
                        StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE
                    )
                } catch (_: Exception) {
                    Files.move(
                        tmpFile.toPath(),
                        checkpointFile.toPath(),
                        StandardCopyOption.REPLACE_EXISTING
                    )
                }
            }
        }
    }

    fun loadCheckpoint(): MigrationCheckpoint? = synchronized(lock) {
        if (!checkpointFile.exists() || !checkpointFile.isFile) return@synchronized null
        val text = runCatching { checkpointFile.readText(Charsets.UTF_8) }.getOrNull()
            ?: return@synchronized null
        decodeCheckpoint(text)
    }

    fun hasPendingCheckpoint(): Boolean = loadCheckpoint() != null

    fun clearCheckpoint() {
        synchronized(lock) {
            runCatching { checkpointFile.delete() }
            val tmpFile = File(
                checkpointFile.parentFile ?: checkpointFile.absoluteFile.parentFile,
                "${checkpointFile.name}.tmp"
            )
            runCatching { tmpFile.delete() }
        }
    }

    internal fun encodeCheckpoint(checkpoint: MigrationCheckpoint): String {
        val root = JSONObject()
            .put("version", SCHEMA_VERSION)
            .put("completedLikedCount", checkpoint.completedLikedCount)
            .put("likedSongsAdded", checkpoint.likedSongsAdded)
            .put("likedSongsSkipped", checkpoint.likedSongsSkipped)
            .put("playlistsCreated", checkpoint.playlistsCreated)
            .put("playlistsUpdated", checkpoint.playlistsUpdated)
            .put("playlistTracksAdded", checkpoint.playlistTracksAdded)
            .put("playlistTracksSkipped", checkpoint.playlistTracksSkipped)
            .put("localLibraryMatches", checkpoint.localLibraryMatches)
            .put("updatedAtMillis", checkpoint.updatedAtMillis)
            .put("completedPlaylistKeys", JSONArray(checkpoint.completedPlaylistKeys.toList()))
            .put("plan", encodePlan(checkpoint.plan))
        return root.toString()
    }

    internal fun decodeCheckpoint(encoded: String): MigrationCheckpoint? {
        val root = runCatching { JSONObject(encoded) }.getOrNull() ?: return null
        val planObj = root.optJSONObject("plan") ?: return null
        val plan = decodePlan(planObj) ?: return null

        val completedKeys = LinkedHashSet<String>()
        val keysArr = root.optJSONArray("completedPlaylistKeys")
        if (keysArr != null) {
            for (i in 0 until keysArr.length()) {
                val k = keysArr.optString(i)
                if (k.isNotBlank()) completedKeys += k
            }
        }

        return MigrationCheckpoint(
            plan = plan,
            completedLikedCount = root.optInt("completedLikedCount", 0).coerceAtLeast(0),
            completedPlaylistKeys = completedKeys,
            likedSongsAdded = root.optInt("likedSongsAdded", 0).coerceAtLeast(0),
            likedSongsSkipped = root.optInt("likedSongsSkipped", 0).coerceAtLeast(0),
            playlistsCreated = root.optInt("playlistsCreated", 0).coerceAtLeast(0),
            playlistsUpdated = root.optInt("playlistsUpdated", 0).coerceAtLeast(0),
            playlistTracksAdded = root.optInt("playlistTracksAdded", 0).coerceAtLeast(0),
            playlistTracksSkipped = root.optInt("playlistTracksSkipped", 0).coerceAtLeast(0),
            localLibraryMatches = root.optInt("localLibraryMatches", 0).coerceAtLeast(0),
            updatedAtMillis = root.optLong("updatedAtMillis", 0L)
        )
    }

    private fun encodePlan(plan: SpotifyMigrationPlan): JSONObject {
        val playlistsArr = JSONArray()
        for (playlist in plan.playlists) {
            val tracksArr = JSONArray()
            playlist.tracks.forEach { tracksArr.put(encodeTrack(it)) }
            playlistsArr.put(
                JSONObject()
                    .put("externalId", playlist.externalId)
                    .put("source", playlist.source.name)
                    .put("name", playlist.name)
                    .put("description", playlist.description)
                    .put("ownerName", playlist.ownerName)
                    .put("artworkUrl", playlist.artworkUrl)
                    .put("sourceUrl", playlist.sourceUrl)
                    .put("tracks", tracksArr)
            )
        }
        val likedArr = JSONArray()
        plan.likedSongs.forEach { likedArr.put(encodeTrack(it)) }

        return JSONObject()
            .put("planId", plan.planId)
            .put("sourceSummary", plan.sourceSummary)
            .put("warnings", JSONArray(plan.warnings))
            .put("playlists", playlistsArr)
            .put("likedSongs", likedArr)
    }

    private fun decodePlan(obj: JSONObject): SpotifyMigrationPlan? {
        val planId = obj.optString("planId").takeIf { it.isNotBlank() && it != "null" } ?: return null
        val playlistsArr = obj.optJSONArray("playlists") ?: JSONArray()
        val playlists = mutableListOf<ImportedPlaylist>()
        for (i in 0 until playlistsArr.length()) {
            val pObj = playlistsArr.optJSONObject(i) ?: continue
            val externalId = pObj.optString("externalId").takeIf { it.isNotBlank() } ?: continue
            val name = pObj.optString("name").takeIf { it.isNotBlank() } ?: continue
            val source = runCatching { ImportSource.valueOf(pObj.optString("source")) }
                .getOrDefault(ImportSource.SPOTIFY_EXPORT)
            val tracksArr = pObj.optJSONArray("tracks") ?: JSONArray()
            val tracks = decodeTracks(tracksArr)
            if (tracks.isNotEmpty()) {
                playlists += ImportedPlaylist(
                    externalId = externalId,
                    source = source,
                    name = name,
                    description = pObj.optString("description").takeUnless { it.isBlank() || it == "null" },
                    ownerName = pObj.optString("ownerName").takeUnless { it.isBlank() || it == "null" },
                    artworkUrl = pObj.optString("artworkUrl").takeUnless { it.isBlank() || it == "null" },
                    sourceUrl = pObj.optString("sourceUrl").takeUnless { it.isBlank() || it == "null" },
                    tracks = tracks
                )
            }
        }

        val likedSongs = decodeTracks(obj.optJSONArray("likedSongs") ?: JSONArray())
        if (playlists.isEmpty() && likedSongs.isEmpty()) return null

        val warnings = mutableListOf<String>()
        val warnArr = obj.optJSONArray("warnings")
        if (warnArr != null) {
            for (i in 0 until warnArr.length()) {
                val w = warnArr.optString(i)
                if (w.isNotBlank() && w != "null") warnings += w
            }
        }

        return SpotifyMigrationPlan(
            planId = planId,
            playlists = playlists,
            likedSongs = likedSongs,
            sourceSummary = obj.optString("sourceSummary").takeUnless { it == "null" }.orEmpty(),
            warnings = warnings
        )
    }

    private fun encodeTrack(track: ImportedTrack): JSONObject = JSONObject()
        .put("title", track.title)
        .put("artist", track.artist)
        .put("album", track.album)
        .put("durationSeconds", track.durationSeconds)
        .put("thumbnailUrl", track.thumbnailUrl)
        .put("externalId", track.externalId)
        .put("sourceUrl", track.sourceUrl)
        .put("isLocal", track.isLocal)
        .put("addedAtMillis", track.addedAtMillis)
        .put("source", track.source.name)

    private fun decodeTracks(array: JSONArray): List<ImportedTrack> {
        val result = ArrayList<ImportedTrack>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val title = obj.optString("title").takeIf { it.isNotBlank() && it != "null" } ?: continue
            val artist = obj.optString("artist").takeUnless { it == "null" }.orEmpty()
            val source = runCatching { ImportSource.valueOf(obj.optString("source")) }
                .getOrDefault(ImportSource.SPOTIFY_EXPORT)
            val addedAt = if (obj.has("addedAtMillis") && !obj.isNull("addedAtMillis")) {
                obj.optLong("addedAtMillis")
            } else {
                null
            }
            result += ImportedTrack(
                title = title,
                artist = artist,
                album = obj.optString("album").takeUnless { it.isBlank() || it == "null" },
                durationSeconds = obj.optLong("durationSeconds", 0L).coerceAtLeast(0L),
                thumbnailUrl = obj.optString("thumbnailUrl").takeUnless { it.isBlank() || it == "null" },
                externalId = obj.optString("externalId").takeUnless { it.isBlank() || it == "null" },
                sourceUrl = obj.optString("sourceUrl").takeUnless { it.isBlank() || it == "null" },
                isLocal = obj.optBoolean("isLocal", false),
                addedAtMillis = addedAt,
                source = source
            )
        }
        return result
    }

    companion object {
        const val PREFS_NAME = "spotify_migration_prefs"
        const val CHECKPOINT_FILE_NAME = "spotify_migration_checkpoint.json"
        const val KEY_MIGRATION_DECLINED = "migration_declined"
        const val KEY_MIGRATION_COMPLETED = "migration_completed"
        const val KEY_FIRST_LAUNCH_CHECKED = "first_launch_checked"
        private const val SCHEMA_VERSION = 1
    }
}
