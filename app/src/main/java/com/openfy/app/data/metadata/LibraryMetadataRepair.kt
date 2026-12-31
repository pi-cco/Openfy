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

internal data class CreditChange(val before: Set<SavedCredit>, val after: Track)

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
            dao.savedCredits().filter { SourceCredits.supports(it.id) }.groupBy { it.id }
        }
        val changes = mutableListOf<CreditChange>()
        var failures = 0
        var consecutiveFailures = 0
        var checked = 0
        progress(0, groups.size)
        for (ids in groups.keys.chunked(SourceCredits.BATCH_SIZE)) {
            currentCoroutineContext().ensureActive()
            val results = try {
                SourceCredits.fetch(ids).also { consecutiveFailures = 0 }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failures += ids.size
                consecutiveFailures++
                emptyList()
            }
            for (id in ids) {
                val copies = groups.getValue(id)
                val tracks = copies.map { it.toTrack() }
                val suggestion = LibraryMetadataPolicy.suggest(tracks.first(), results, tracks)
                if (suggestion != null) changes += CreditChange(copies.toSet(), suggestion)
            }
            checked += ids.size
            progress(checked, groups.size)
            if (consecutiveFailures >= 3) break
            if (checked < groups.size) delay(250)
        }
        return CreditReview(changes, checked, groups.size, failures)
    }

    suspend fun apply(changes: List<CreditChange>): List<Track> = db.withTransaction {
        // A download, edit or deletion may have happened while the review was open.
        val current = dao.savedCredits().groupBy { it.id }
        changes.mapNotNull { change ->
            val track = change.after
            if (current[track.id]?.toSet() != change.before) return@mapNotNull null
            dao.updateCredit(track)
            track
        }
    }
}
