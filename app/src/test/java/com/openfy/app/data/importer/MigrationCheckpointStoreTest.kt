package com.openfy.app.data.importer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class MigrationCheckpointStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class InMemoryFlagStore : MigrationFlagStore {
        private val map = HashMap<String, Boolean>()
        override fun getBoolean(key: String, defaultValue: Boolean): Boolean = map[key] ?: defaultValue
        override fun putBoolean(key: String, value: Boolean) {
            map[key] = value
        }
    }

    @Test
    fun persistsOnboardingFlagsAccurately() {
        val flags = InMemoryFlagStore()
        val file = File(tempFolder.root, MigrationCheckpointStore.CHECKPOINT_FILE_NAME)
        val store = MigrationCheckpointStore(flags, file)

        assertFalse(store.migrationDeclined)
        assertFalse(store.migrationCompleted)
        assertFalse(store.firstLaunchChecked)

        store.firstLaunchChecked = true
        store.migrationDeclined = true
        assertTrue(store.firstLaunchChecked)
        assertTrue(store.migrationDeclined)
        assertFalse(store.migrationCompleted)

        store.migrationDeclined = false
        store.migrationCompleted = true
        assertFalse(store.migrationDeclined)
        assertTrue(store.migrationCompleted)
    }

    @Test
    fun roundTripsFullMigrationCheckpointAtomicallyAndSupportsResumeUpdates() {
        val flags = InMemoryFlagStore()
        val checkpointFile = File(tempFolder.root, MigrationCheckpointStore.CHECKPOINT_FILE_NAME)
        val store = MigrationCheckpointStore(flags, checkpointFile)

        val plan = LibraryMigrationPlan(
            planId = "sp-mig-1234567890abcdef",
            playlists = listOf(
                ImportedPlaylist(
                    externalId = "export:roadtrip",
                    source = ImportSource.EXTERNAL_EXPORT,
                    name = "Road Trip",
                    description = "Long drive",
                    tracks = listOf(
                        ImportedTrack(
                            title = "Blinding Lights",
                            artist = "The Weeknd",
                            album = "After Hours",
                            durationSeconds = 200L,
                            externalId = "0VjIjW4GlUZAMYd2vXMi3b",
                            sourceUrl = "https://open.spotify.com/track/0VjIjW4GlUZAMYd2vXMi3b",
                            source = ImportSource.EXTERNAL_EXPORT
                        )
                    )
                )
            ),
            likedSongs = listOf(
                ImportedTrack(
                    title = "One More Time",
                    artist = "Daft Punk",
                    album = "Discovery",
                    durationSeconds = 320L,
                    externalId = "0DiWol3AO6WpXZgp0goxAV",
                    sourceUrl = "https://open.spotify.com/track/0DiWol3AO6WpXZgp0goxAV",
                    addedAtMillis = 1710000000000L,
                    source = ImportSource.EXTERNAL_EXPORT
                )
            ),
            sourceSummary = "my_spotify_data.zip",
            warnings = listOf("1 unsupported file skipped")
        )

        val initial = MigrationCheckpoint(
            plan = plan,
            completedLikedCount = 0,
            completedPlaylistKeys = emptySet(),
            updatedAtMillis = 1000L
        )
        store.saveCheckpoint(initial)

        assertTrue(store.hasPendingCheckpoint())
        assertTrue(checkpointFile.exists())
        assertFalse(File(tempFolder.root, "${checkpointFile.name}.tmp").exists())

        // Update progress atomically (simulating interruption mid-migration)
        val midProgress = initial.copy(
            completedLikedCount = 1,
            likedSongsAdded = 1,
            completedPlaylistKeys = setOf("EXTERNAL_EXPORT:export:roadtrip"),
            playlistsCreated = 1,
            playlistTracksAdded = 1,
            localLibraryMatches = 1,
            updatedAtMillis = 2000L
        )
        store.saveCheckpoint(midProgress)

        val loaded = store.loadCheckpoint()
        assertNotNull(loaded)
        assertEquals(plan.planId, loaded!!.plan.planId)
        assertEquals(1, loaded.plan.playlists.size)
        assertEquals("Road Trip", loaded.plan.playlists[0].name)
        assertEquals("Blinding Lights", loaded.plan.playlists[0].tracks[0].title)
        assertEquals(1, loaded.plan.likedSongs.size)
        assertEquals(1710000000000L, loaded.plan.likedSongs[0].addedAtMillis)
        assertEquals(1, loaded.completedLikedCount)
        assertEquals(setOf("EXTERNAL_EXPORT:export:roadtrip"), loaded.completedPlaylistKeys)
        assertEquals(1, loaded.playlistsCreated)
        assertEquals(1, loaded.localLibraryMatches)
        assertEquals(listOf("1 unsupported file skipped"), loaded.plan.warnings)

        // Clear removes file cleanly
        store.clearCheckpoint()
        assertFalse(store.hasPendingCheckpoint())
        assertNull(store.loadCheckpoint())
        assertFalse(checkpointFile.exists())
    }

    @Test
    fun recoversGracefullyFromCorruptCheckpointFile() {
        val flags = InMemoryFlagStore()
        val checkpointFile = File(tempFolder.root, MigrationCheckpointStore.CHECKPOINT_FILE_NAME)
        checkpointFile.writeText("{truncated-corrupt-json", Charsets.UTF_8)

        val store = MigrationCheckpointStore(flags, checkpointFile)
        assertFalse(store.hasPendingCheckpoint())
        assertNull(store.loadCheckpoint())
    }
}
