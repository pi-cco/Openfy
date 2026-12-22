package com.openfy.app.data.importer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ImportSourceCompatibilityTest {

    @Test
    fun readsCurrentAndLegacyPersistedNames() {
        assertEquals(ImportSource.EXTERNAL_PLAYLIST, ImportSource.fromStoredName("EXTERNAL_PLAYLIST"))
        assertEquals(ImportSource.EXTERNAL_PLAYLIST, ImportSource.fromStoredName("SPOTIFY"))
        assertEquals(ImportSource.VIDEO_MUSIC_PLAYLIST, ImportSource.fromStoredName("VIDEO_MUSIC_PLAYLIST"))
        assertEquals(ImportSource.VIDEO_MUSIC_PLAYLIST, ImportSource.fromStoredName("YOUTUBE_MUSIC"))
        assertEquals(ImportSource.VIDEO_PLAYLIST, ImportSource.fromStoredName("VIDEO_PLAYLIST"))
        assertEquals(ImportSource.VIDEO_PLAYLIST, ImportSource.fromStoredName("YOUTUBE"))
        assertEquals(ImportSource.EXTERNAL_EXPORT, ImportSource.fromStoredName("EXTERNAL_EXPORT"))
        assertEquals(ImportSource.EXTERNAL_EXPORT, ImportSource.fromStoredName("SPOTIFY_EXPORT"))
    }

    @Test
    fun rejectsEmptyOrUnknownNames() {
        assertNull(ImportSource.fromStoredName(null))
        assertNull(ImportSource.fromStoredName(""))
        assertNull(ImportSource.fromStoredName("UNKNOWN"))
    }
}
