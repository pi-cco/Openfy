package com.openfy.app.data.metadata

import androidx.room.withTransaction
import com.openfy.app.data.db.AppDatabase
import com.openfy.app.data.db.SavedCredit
import com.openfy.app.data.search.SourceCredits
import com.openfy.app.data.model.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal data class CreditChange(val before: Set<SavedCredit>, val after: Track) {
    val creditChanged get() = before.any { it.title != after.title || it.artist != after.artist }
    val albumChanged get() = after.album != null && before.any { it.album != after.album }
    val fillsMissingAlbum get() = albumChanged && before.all {
        it.album.isNullOrBlank() || it.album.equals("Uncategorized", true) || it.album.equals("Unknown album", true)
    }
}

internal data class SelectedCreditChange(val change: CreditChange, val credits: Boolean, val album: Boolean)

internal data class CreditReview(
    val changes: List<CreditChange>,
    val checked: Int,
    val total: Int,
    val failures: Int
)

internal class LibraryMetadataRepair(private val db: AppDatabase) {
    private val dao = db.libraryMetadataDao()

    suspend fun scan(progress: (Int, Int) -> Unit): CreditReview {
        val groups = withContext(Dispatchers.IO) {
            dao.savedCredits().groupBy { SourceCredits.sourceIdFor(it.id) }.filterKeys { it != null }
        }
        val changes = mutableListOf<CreditChange>()
        var failures = 0
        var consecutiveFailures = 0
        var checked = 0
        val total = groups.values.sumOf { copies -> copies.distinctBy { it.id }.size }
        progress(0, total)
        for (ids in groups.keys.filterNotNull().chunked(SourceCredits.BATCH_SIZE)) {
            currentCoroutineContext().ensureActive()
            val batchSize = ids.sumOf { id -> groups.getValue(id).distinctBy { it.id }.size }
            val results = try {
                SourceCredits.fetch(ids).also { consecutiveFailures = 0 }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failures += batchSize
                consecutiveFailures++
                emptyList()
            }
            for (id in ids) {
                for (copies in groups.getValue(id).groupBy { it.id }.values) {
                    val tracks = copies.map { it.toTrack() }
                    val suggestion = LibraryMetadataPolicy.suggest(tracks.first(), results, tracks)
                    if (suggestion != null) changes += CreditChange(copies.toSet(), suggestion)
                }
            }
            checked += batchSize
            progress(checked, total)
            if (consecutiveFailures >= 3) break
            if (checked < total) delay(250)
        }
        return CreditReview(changes, checked, total, failures)
    }

    suspend fun apply(changes: List<SelectedCreditChange>): List<SelectedCreditChange> = db.withTransaction {
        // A download, edit or deletion may have happened while the review was open.
        val current = dao.savedCredits().groupBy { it.id }
        changes.mapNotNull { selection ->
            val change = selection.change
            val track = change.after
            if (current[track.id]?.toSet() != change.before) return@mapNotNull null
            val credits = selection.credits && change.creditChanged
            val album = selection.album && change.albumChanged
            if (!credits && !album) return@mapNotNull null
            dao.updateCredit(track, changeCredit = credits, changeAlbum = album)
            selection.copy(credits = credits, album = album)
        }
    }
}
