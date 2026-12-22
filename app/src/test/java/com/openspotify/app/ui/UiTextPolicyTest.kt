package com.openspotify.app.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class UiTextPolicyTest {
    @Test
    fun pluralizesCountsCorrectly() {
        assertEquals("1 play", UiTextPolicy.plays(1))
        assertEquals("2 plays", UiTextPolicy.plays(2))
        assertEquals("0 plays", UiTextPolicy.plays(0))
        assertEquals("1 song", UiTextPolicy.songs(1))
        assertEquals("3 songs", UiTextPolicy.songs(3))
        assertEquals("1 album", UiTextPolicy.albums(1))
        assertEquals("2 albums", UiTextPolicy.albums(2))
        assertEquals("1 playlist", UiTextPolicy.playlists(1))
        assertEquals("4 playlists", UiTextPolicy.playlists(4))
    }

    @Test
    fun avoidsDuplicateKindSubtitle() {
        assertEquals("Album", UiTextPolicy.collectionSubtitle("Album", "Album"))
        assertEquals("Album", UiTextPolicy.collectionSubtitle("Album", "album"))
        assertEquals("Album", UiTextPolicy.collectionSubtitle("Album", "  "))
        assertEquals("Album · Back in Black", UiTextPolicy.collectionSubtitle("Album", "Back in Black"))
        assertEquals("Artist · AC/DC", UiTextPolicy.collectionSubtitle("Artist", "AC/DC"))
        assertEquals("Playlist · Mix", UiTextPolicy.collectionSubtitle("Playlist", "Mix"))
    }

    @Test
    fun keepsSubtitleThatAlreadyContainsKindPrefix() {
        assertEquals("Album · Back in Black", UiTextPolicy.collectionSubtitle("Album", "Album · Back in Black"))
        assertEquals("Album · Back in Black", UiTextPolicy.collectionSubtitle("Album", "Album • Back in Black"))
    }
}
