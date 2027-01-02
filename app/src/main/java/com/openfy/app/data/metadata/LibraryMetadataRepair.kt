package com.openfy.app.data.metadata

import androidx.room.withTransaction
import com.openfy.app.data.db.AppDatabase
import com.openfy.app.data.db.LibraryMetadataCheckEntity
import com.openfy.app.data.db.SavedCredit
import com.openfy.app.data.importer.DeferredTrackResolutionPolicy
import com.openfy.app.data.model.Track
import com.openfy.app.data.search.SourceCredits
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal data class MetadataRepairResult(
    val total: Int,
    val checked: Int = 0,
    val updated: Int = 0,
    val skipped: Int = 0,
    val lookupFailed: Boolean = false,
    val lookedUp: Boolean = false
)

internal class LibraryMetadataRepair(
    private val db: AppDatabase,
    private val catalog: RecordingCatalog = MusicBrainzRecordingCatalog,
    private val sourceCredits: suspend (List<String>) -> List<Track> = SourceCredits::fetch,
    private val now: () -> Long = System::currentTimeMillis
) {
    private val dao = db.libraryMetadataDao()

    suspend fun repair(
        canCheck: () -> Boolean,
        onProgress: (MetadataRepairResult) -> Unit,
        onChange: (VerifiedCreditChange) -> Unit
    ): MetadataRepairResult {
        val groups = withContext(Dispatchers.IO) {
            dao.savedCredits().groupBy { it.id }.values.groupBy { sourceIdFor(it.first().id) }
        }
        val unsupported = groups[null].orEmpty().size
        var result = MetadataRepairResult(total = groups.values.sumOf { it.size }, checked = unsupported, skipped = unsupported)
        val checkedAt = now()
        val cutoff = checkedAt - CACHE_MILLIS
        val cached = dao.recentChecks(cutoff, checkedAt).associateBy { it.sourceId }
        val unchecked = mutableListOf<String>()
        suspend fun apply(sourceId: String, check: LibraryMetadataCheckEntity) {
            for (copies in groups.getValue(sourceId)) {
                if (!canCheck()) return
                val correction = LibraryMetadataPolicy.correction(copies.map(SavedCredit::toTrack), check)
                val needsChange = correction != null && (correction.changeCredits || correction.changeAlbum)
                val applied = if (needsChange && correction != null) {
                    applyIfCurrent(copies, correction, canCheck)
                } else false
                if (applied && correction != null) onChange(correction)
                result = result.copy(
                    checked = result.checked + 1,
                    updated = result.updated + if (applied) 1 else 0,
                    skipped = result.skipped + if (correction == null || (needsChange && !applied)) 1 else 0
                )
            }
        }
        for (sourceId in groups.keys.filterNotNull()) {
            currentCoroutineContext().ensureActive()
            if (!canCheck()) return result
            val check = cached[sourceId]
            if (check == null) unchecked += sourceId else apply(sourceId, check)
        }
        if (unchecked.isEmpty()) return result
        // Cache rows are disposable. Discard old results before saving this pass.
        dao.pruneChecks(cutoff, checkedAt)
        result = result.copy(lookedUp = true)
        onProgress(result)
        try {
            for (ids in unchecked.chunked(SourceCredits.BATCH_SIZE)) {
                if (!canCheck()) break
                val links = catalog.linkedRecordings(ids)
                if (!canCheck()) break
                val credits = try {
                    val creditIds = ids.filter(SourceCredits::supports)
                    if (creditIds.isEmpty()) emptyMap() else sourceCredits(creditIds).groupBy { it.id }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Exact links can still be checked when the original source is unavailable.
                    result = result.copy(lookupFailed = true)
                    null
                }
                for (id in ids) {
                    currentCoroutineContext().ensureActive()
                    if (!canCheck()) return result
                    val linked = links[id].orEmpty()
                    // A failed source lookup is retryable. An empty successful lookup is cacheable.
                    if (linked.isEmpty() && credits == null && SourceCredits.supports(id)) continue
                    val source = credits?.get(id)?.distinct()?.singleOrNull()
                    val durations = groups.getValue(id).flatten().map { it.durationSeconds }.filter { it > 0 }.toSet()
                    val recording = when {
                        linked.size == 1 -> catalog.recording(linked.single())
                        linked.isNotEmpty() -> null
                        source != null && durations.isNotEmpty() ->
                            LibraryMetadataPolicy.corroborate(source, durations, catalog.search(source))
                        else -> null
                    }
                    if (!canCheck()) return result
                    val check = LibraryMetadataCheckEntity(
                        sourceId = id,
                        checkedAt = now(),
                        recordingId = recording?.id,
                        title = recording?.title,
                        artist = recording?.artist,
                        sourceArtist = recording?.artistNames?.joinToString(", "),
                        durationMillis = recording?.durationMillis,
                        album = recording?.let { LibraryMetadataPolicy.verifiedAlbum(source?.album, it) }
                    )
                    dao.saveCheck(check)
                    apply(id, check)
                    onProgress(result)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            result = result.copy(lookupFailed = true)
        }
        return result
    }

    private suspend fun applyIfCurrent(
        copies: List<SavedCredit>,
        change: VerifiedCreditChange,
        canCheck: () -> Boolean
    ): Boolean = db.withTransaction {
        val id = change.track.id
        if (!canCheck() || dao.isManuallyEdited(id) || dao.savedCreditsFor(id).toSet() != copies.toSet()) {
            return@withTransaction false
        }
        dao.updateCredit(change.track, change.changeCredits, change.changeAlbum)
        true
    }

    private companion object {
        const val CACHE_MILLIS = 7L * 24 * 60 * 60 * 1000
        val importedId = Regex("[A-Za-z0-9]{22}")

        fun sourceIdFor(id: String): String? =
            SourceCredits.sourceIdFor(id) ?: id.takeIf {
                it.startsWith(DeferredTrackResolutionPolicy.PREFIX_EXTERNAL_TRACK) &&
                    importedId.matches(it.removePrefix(DeferredTrackResolutionPolicy.PREFIX_EXTERNAL_TRACK))
            }
    }
}
