package com.openfy.app.data.db

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import com.openfy.app.data.model.Track

data class SavedCredit(val id: String, val title: String, val artist: String, val album: String?) {
    fun toTrack() = Track(id, title, artist, album = album)
}

@Dao
interface LibraryMetadataDao {
    @Query(
        "SELECT id, title, artist, album FROM downloaded_tracks " +
            "UNION SELECT id, title, artist, album FROM favorite_tracks " +
            "UNION SELECT trackId, title, artist, album FROM playlist_tracks"
    )
    suspend fun savedCredits(): List<SavedCredit>

    @Query("UPDATE favorite_tracks SET album = :album WHERE id = :id AND (album IS NULL OR album IN ('', 'Uncategorized'))")
    suspend fun fillFavoriteAlbum(id: String, album: String)

    @Query("UPDATE playlist_tracks SET album = :album WHERE trackId = :id AND (album IS NULL OR album IN ('', 'Uncategorized'))")
    suspend fun fillPlaylistAlbum(id: String, album: String)

    @Query("UPDATE downloaded_tracks SET title = COALESCE(:title, title), artist = COALESCE(:artist, artist), " +
        "album = CASE WHEN :changeAlbum THEN COALESCE(:album, 'Uncategorized') ELSE album END WHERE id = :id")
    suspend fun updateDownload(id: String, title: String?, artist: String?, album: String?, changeAlbum: Boolean)

    @Query("UPDATE favorite_tracks SET title = COALESCE(:title, title), artist = COALESCE(:artist, artist), " +
        "album = CASE WHEN :changeAlbum THEN :album ELSE album END WHERE id = :id")
    suspend fun updateFavorite(id: String, title: String?, artist: String?, album: String?, changeAlbum: Boolean)

    @Query("UPDATE playlist_tracks SET title = COALESCE(:title, title), artist = COALESCE(:artist, artist), " +
        "album = CASE WHEN :changeAlbum THEN :album ELSE album END WHERE trackId = :id")
    suspend fun updatePlaylists(id: String, title: String?, artist: String?, album: String?, changeAlbum: Boolean)

    @Transaction
    suspend fun updateCredit(track: Track, changeCredit: Boolean = true, changeAlbum: Boolean = true) {
        val title = track.title.takeIf { changeCredit }
        val artist = track.artist.takeIf { changeCredit }
        updateDownload(track.id, title, artist, track.album, changeAlbum)
        updateFavorite(track.id, title, artist, track.album, changeAlbum)
        updatePlaylists(track.id, title, artist, track.album, changeAlbum)
    }
}
