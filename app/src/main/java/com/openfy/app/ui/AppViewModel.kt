package com.openfy.app.ui

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.openfy.app.OpenfyApp
import com.openfy.app.data.artist.AlbumTrackMergePolicy
import com.openfy.app.data.artist.ArtistAlbumCatalogPolicy
import com.openfy.app.data.artist.ArtistAlbumCatalogSnapshot
import com.openfy.app.data.artist.ArtistAlbumCatalogStore
import com.openfy.app.data.artist.ArtistArtworkRepository
import com.openfy.app.data.artist.DeezerArtistAlbumSource
import com.openfy.app.data.db.DownloadedTrackEntity
import com.openfy.app.data.db.FavoriteTrackEntity
import com.openfy.app.data.db.LibraryMetadataOverrideEntity
import com.openfy.app.data.db.PlaylistEntity
import com.openfy.app.data.db.PlaylistSummary
import com.openfy.app.data.db.PlaylistTrackEntity
import com.openfy.app.data.db.SearchHistoryEntity
import com.openfy.app.data.download.DownloadFailurePolicy
import com.openfy.app.data.download.DownloadManager
import com.openfy.app.data.download.DownloadQueueManager
import com.openfy.app.data.download.DownloadStorageKind
import com.openfy.app.data.download.DownloadStoragePolicy
import com.openfy.app.data.download.StorageOption
import com.openfy.app.data.importer.DeferredTrackResolutionPolicy
import com.openfy.app.data.importer.ImportPlaylistUiState
import com.openfy.app.data.library.LocalTrackMatchPolicy
import com.openfy.app.data.importer.MigrationProgress
import com.openfy.app.data.importer.MigrationPromptState
import com.openfy.app.data.importer.PlaylistImportRepository
import com.openfy.app.data.importer.LibraryMigrationDialogState
import com.openfy.app.data.importer.LibraryMigrationPlan
import com.openfy.app.data.importer.UrlImportOutcome
import com.openfy.app.data.legal.LegalNoticePolicy
import com.openfy.app.data.support.StarPromptPolicy
import com.openfy.app.data.library.LibraryGroupingPolicy
import com.openfy.app.data.library.LibrarySortOrder
import com.openfy.app.data.lyrics.LyricsCacheStore
import com.openfy.app.data.lyrics.LyricsRepository
import com.openfy.app.data.metadata.MetadataEnricher
import com.openfy.app.data.metadata.LibraryMetadataRepair
import com.openfy.app.data.metadata.LibraryMetadataPolicy
import com.openfy.app.data.metadata.MetadataRepairResult
import com.openfy.app.data.model.inCollection
import androidx.room.withTransaction
import com.openfy.app.data.model.CollectionKind
import com.openfy.app.data.model.DataSaverMode
import com.openfy.app.data.model.DownloadNetworkMode
import com.openfy.app.data.model.DownloadQuality
import com.openfy.app.data.model.DownloadQueueItem
import com.openfy.app.data.model.DuplicateChoice
import com.openfy.app.data.model.DuplicateDownloadPolicy
import com.openfy.app.data.model.LyricLine
import com.openfy.app.data.model.RecommendationScope
import com.openfy.app.data.model.SearchCollection
import com.openfy.app.data.model.SearchItem
import com.openfy.app.data.model.StreamingQuality
import com.openfy.app.data.model.Track
import com.openfy.app.data.network.ConnectivityPolicy
import com.openfy.app.data.network.DownloadConnectivityResult
import com.openfy.app.data.search.CollectionTrackMetadataStore
import com.openfy.app.data.search.CollectionTrackSnapshot
import com.openfy.app.data.search.DeezerGenreCache
import com.openfy.app.data.search.DiscoveryCard
import com.openfy.app.data.search.DiscoveryPolicy
import com.openfy.app.data.search.InnertubeSearchProvider
import com.openfy.app.data.search.SearchProvider
import com.openfy.app.data.update.AppRelease
import com.openfy.app.data.update.AppUpdateManager
import com.openfy.app.data.update.UpdateUiState
import com.openfy.app.player.OnlineCollectionPlaybackPolicy
import com.openfy.app.player.PlaybackCache
import com.openfy.app.player.PlaybackModePolicy
import com.openfy.app.player.PlaybackRequestGate
import com.openfy.app.player.PlayerController
import com.openfy.app.player.PlayerRecoveryPolicy
import com.openfy.app.player.QueueReorderPolicy
import com.openfy.app.player.SongRadioCandidate
import com.openfy.app.player.SongRadioPolicy
import com.openfy.app.player.StreamPreloadPolicy
import androidx.media3.common.PlaybackException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.Locale
import java.util.UUID

internal enum class MetadataRepairPause { DISABLED, OFFLINE, LOW_DATA, NO_CONNECTION }

class AppViewModel(app: Application) : AndroidViewModel(app) {
    data class LibraryGroup(
        val name: String,
        val artwork: String?,
        val tracks: List<DownloadedTrackEntity>,
        val key: String = name,
        val albumArtist: String = ""
    )

    data class DuplicatePrompt(
        val label: String,
        val tracks: List<Track>,
        val titles: List<String>
    )

    data class LyricsUiState(
        val lines: List<LyricLine> = emptyList(),
        val loading: Boolean = false,
        val timed: Boolean = false,
        val message: String = ""
    )

    private val prefs: SharedPreferences = app.getSharedPreferences("player_prefs", Context.MODE_PRIVATE)
    private val libraryPrefs: SharedPreferences = app.getSharedPreferences("library_prefs", Context.MODE_PRIVATE)
    private val legalPrefs: SharedPreferences = app.getSharedPreferences(LegalNoticePolicy.PREFS_NAME, Context.MODE_PRIVATE)
    private val supportPrefs: SharedPreferences = app.getSharedPreferences(StarPromptPolicy.PREFS_NAME, Context.MODE_PRIVATE)
    private val db = (app as OpenfyApp).database
    private val dao = db.downloadedTrackDao()
    private val historyDao = db.searchHistoryDao()
    private val favoriteDao = db.favoriteTrackDao()
    private val playlistDao = db.playlistDao()
    private val searchProvider: SearchProvider = InnertubeSearchProvider()
    private val metadataRepair = LibraryMetadataRepair(db)
    private val artistArtworkRepository = ArtistArtworkRepository(app.filesDir, searchProvider)
    private val artistAlbumCatalogStore = ArtistAlbumCatalogStore(
        app.getSharedPreferences("artist_album_catalog", Context.MODE_PRIVATE)
    )
    private val deezerGenreCache = DeezerGenreCache(
        app.getSharedPreferences("discovery_prefs", Context.MODE_PRIVATE)
    )
    private val deezerSource = DeezerArtistAlbumSource()
    private val collectionTrackMetadataStore = CollectionTrackMetadataStore(
        app.getSharedPreferences("collection_track_metadata", Context.MODE_PRIVATE)
    )
    private val downloads = DownloadManager(app.applicationContext)
    private val metadata = MetadataEnricher()
    private val lyricsCacheStore = LyricsCacheStore(
        app.getSharedPreferences("lyrics_cache", Context.MODE_PRIVATE)
    )
    private val lyricsRepo = LyricsRepository(cacheStore = lyricsCacheStore, nowMillis = System::currentTimeMillis)
    private val importRepository = PlaylistImportRepository(
        context = app.applicationContext,
        playlistDao = playlistDao,
        favoriteDao = favoriteDao,
        downloadedDao = dao
    )
    private val updateManager = AppUpdateManager(app.applicationContext, viewModelScope)
    private val playbackRequestGate = PlaybackRequestGate()
    private var playRequestJob: Job? = null
    private var recoveryRequestId = -1L
    private var recoveryAttempts = 0
    private val streamPreloadQueue = Channel<Track>(capacity = 12)
    private val scheduledStreamPreloads = mutableSetOf<String>()
    private var activeOnlineCollectionTracks: List<Track> = emptyList()
    private val artistArtworkRequests = mutableSetOf<String>()
    private val failedArtistArtworks = mutableSetOf<String>()
    private val artistAlbumCatalogRequests = mutableSetOf<String>()
    private val playlistMutationMutex = Mutex()
    private val globalShuffleMutex = Mutex()
    private var artworkJob: Job? = null
    private var loadedArtworkTrackId: String? = null
    private var lyricsJob: Job? = null
    private var loadedLyricsTrackId: String? = null
    private var importJob: Job? = null
    private var migrationJob: Job? = null
    private var firstLaunchMigrationChecked = false
    private var startupUpdateChecked = false

    private val _showLegalNotice = MutableStateFlow(!LegalNoticePolicy.isAccepted(legalPrefs))
    val showLegalNotice: StateFlow<Boolean> = _showLegalNotice
    private val _showImportSheet = MutableStateFlow(false)
    val showImportSheet: StateFlow<Boolean> = _showImportSheet
    private val _importUiState = MutableStateFlow(ImportPlaylistUiState())
    val importUiState: StateFlow<ImportPlaylistUiState> = _importUiState
    private val _showImportTip = MutableStateFlow(false)
    val showImportTip: StateFlow<Boolean> = _showImportTip
    private val _showStarPrompt = MutableStateFlow(false)
    val showStarPrompt: StateFlow<Boolean> = _showStarPrompt
    private val _migrationDialogState = MutableStateFlow<LibraryMigrationDialogState>(LibraryMigrationDialogState.Hidden)
    val migrationDialogState: StateFlow<LibraryMigrationDialogState> = _migrationDialogState
    private val _trackFileSizes = MutableStateFlow<Map<String, Long>>(emptyMap())
    val trackFileSizes: StateFlow<Map<String, Long>> = _trackFileSizes

    val updateState: StateFlow<UpdateUiState> = updateManager.state
    val autoCheckUpdates: StateFlow<Boolean> = updateManager.autoCheckEnabled
    val lastUpdateCheckAtMs: StateFlow<Long> = updateManager.lastCheckedAtMs
    val installedVersionName: String get() = updateManager.installedVersionName

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query
    private val _items = MutableStateFlow<List<SearchItem>>(emptyList())
    val items: StateFlow<List<SearchItem>> = _items
    private val _selected = MutableStateFlow<Set<String>>(emptySet())
    val selected: StateFlow<Set<String>> = _selected
    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading
    private val _message = MutableStateFlow("")
    val message: StateFlow<String> = _message
    private val _messageIsError = MutableStateFlow(false)
    val messageIsError: StateFlow<Boolean> = _messageIsError
    private val _showSettings = MutableStateFlow(false)
    val showSettings: StateFlow<Boolean> = _showSettings
    private val _openCollection = MutableStateFlow<SearchCollection?>(null)
    val openCollection: StateFlow<SearchCollection?> = _openCollection
    private val _collectionTracks = MutableStateFlow<List<Track>>(emptyList())
    val collectionTracks: StateFlow<List<Track>> = _collectionTracks
    private val _collectionLoading = MutableStateFlow(false)
    val collectionLoading: StateFlow<Boolean> = _collectionLoading
    private val _duplicatePrompt = MutableStateFlow<DuplicatePrompt?>(null)
    val duplicatePrompt: StateFlow<DuplicatePrompt?> = _duplicatePrompt
    private val _lyrics = MutableStateFlow(LyricsUiState())
    val lyrics: StateFlow<LyricsUiState> = _lyrics
    private val _playerArtwork = MutableStateFlow<String?>(null)
    val playerArtwork: StateFlow<String?> = _playerArtwork
    private val _artistArtworks = MutableStateFlow<Map<String, String>>(emptyMap())
    val artistArtworks: StateFlow<Map<String, String>> = _artistArtworks
    private val _artistAlbumCatalogs = MutableStateFlow<Map<String, ArtistAlbumCatalogSnapshot>>(emptyMap())
    val artistAlbumCatalogs: StateFlow<Map<String, ArtistAlbumCatalogSnapshot>> = _artistAlbumCatalogs
    private val _artistAlbumCatalogLoading = MutableStateFlow<Set<String>>(emptySet())
    val artistAlbumCatalogLoading: StateFlow<Set<String>> = _artistAlbumCatalogLoading
    private val _albumCatalogTracks = MutableStateFlow<Map<String, List<Track>>>(emptyMap())
    val albumCatalogTracks: StateFlow<Map<String, List<Track>>> = _albumCatalogTracks
    private val inFlightAlbumCatalogKeys = mutableSetOf<String>()
    private val _selectedLibrary = MutableStateFlow<Set<String>>(emptySet())
    val selectedLibrary: StateFlow<Set<String>> = _selectedLibrary
    private val _storageOptions = MutableStateFlow<List<StorageOption>>(emptyList())
    val storageOptions: StateFlow<List<StorageOption>> = _storageOptions
    private val _selectedStorageKind = MutableStateFlow(DownloadStoragePolicy.preferredKind(prefs))
    val selectedStorageKind: StateFlow<DownloadStorageKind> = _selectedStorageKind
    private val _selectedStorageId = MutableStateFlow(DownloadStoragePolicy.preferredId(prefs))
    val selectedStorageId: StateFlow<String?> = _selectedStorageId
    private val _storageMoveProgress = MutableStateFlow<String?>(null)
    val storageMoveProgress: StateFlow<String?> = _storageMoveProgress
    private val _pendingSdMoveCount = MutableStateFlow(0)
    val pendingSdMoveCount: StateFlow<Int> = _pendingSdMoveCount
    private var sdMovePromptDismissed = false
    private val _browseGenres = MutableStateFlow(
        DiscoveryPolicy.resolveGenres(deezerGenreCache.load()?.second.orEmpty())
    )
    val browseGenres: StateFlow<List<String>> = _browseGenres
    private val _discoveryCards = MutableStateFlow<List<DiscoveryCard>>(emptyList())
    val discoveryCards: StateFlow<List<DiscoveryCard>> = _discoveryCards

    private val _downloadQuality = MutableStateFlow(
        runCatching { DownloadQuality.valueOf(prefs.getString(KEY_DOWNLOAD_QUALITY, DownloadQuality.HIGH.name) ?: DownloadQuality.HIGH.name) }
            .getOrDefault(DownloadQuality.HIGH)
    )
    val downloadQuality: StateFlow<DownloadQuality> = _downloadQuality
    private val _streamingQuality = MutableStateFlow(
        runCatching { StreamingQuality.valueOf(prefs.getString(KEY_STREAMING_QUALITY, StreamingQuality.HIGH.name) ?: StreamingQuality.HIGH.name) }
            .getOrDefault(StreamingQuality.HIGH)
    )
    val streamingQuality: StateFlow<StreamingQuality> = _streamingQuality
    private val _dataSaverMode = MutableStateFlow(
        runCatching { DataSaverMode.valueOf(prefs.getString(KEY_DATA_SAVER_MODE, DataSaverMode.MOBILE_DATA.name) ?: DataSaverMode.MOBILE_DATA.name) }
            .getOrDefault(DataSaverMode.MOBILE_DATA)
    )
    val dataSaverMode: StateFlow<DataSaverMode> = _dataSaverMode
    private val _downloadNetworkMode = MutableStateFlow(
        runCatching { DownloadNetworkMode.valueOf(prefs.getString(KEY_DOWNLOAD_NETWORK_MODE, DownloadNetworkMode.WIFI_OR_MOBILE.name) ?: DownloadNetworkMode.WIFI_OR_MOBILE.name) }
            .getOrDefault(DownloadNetworkMode.WIFI_OR_MOBILE)
    )
    val downloadNetworkMode: StateFlow<DownloadNetworkMode> = _downloadNetworkMode
    private val _duplicateChoice = MutableStateFlow(
        runCatching { DuplicateChoice.valueOf(prefs.getString(KEY_DUPLICATE_CHOICE, DuplicateChoice.ASK.name) ?: DuplicateChoice.ASK.name) }
            .getOrDefault(DuplicateChoice.ASK)
    )
    val duplicateChoice: StateFlow<DuplicateChoice> = _duplicateChoice
    private val _offlineOnly = MutableStateFlow(prefs.getBoolean(KEY_OFFLINE_ONLY, false))
    val offlineOnly: StateFlow<Boolean> = _offlineOnly
    private val _automaticMetadataRepair = MutableStateFlow(prefs.getBoolean(KEY_AUTOMATIC_METADATA_REPAIR, false))
    val automaticMetadataRepair: StateFlow<Boolean> = _automaticMetadataRepair
    private val _metadataRepairResult = MutableStateFlow<MetadataRepairResult?>(null)
    internal val metadataRepairResult: StateFlow<MetadataRepairResult?> = _metadataRepairResult
    private val _metadataRepairPause = MutableStateFlow<MetadataRepairPause?>(null)
    internal val metadataRepairPause: StateFlow<MetadataRepairPause?> = _metadataRepairPause
    private val _librarySortOrder = MutableStateFlow(
        runCatching {
            LibrarySortOrder.valueOf(
                libraryPrefs.getString(KEY_LIBRARY_SORT_ORDER, LibrarySortOrder.RECENTLY_ADDED.name)
                    ?: LibrarySortOrder.RECENTLY_ADDED.name
            )
        }.getOrDefault(LibrarySortOrder.RECENTLY_ADDED)
    )
    val librarySortOrder: StateFlow<LibrarySortOrder> = _librarySortOrder
    private val _playbackCacheBytes = MutableStateFlow(0L)
    val playbackCacheBytes: StateFlow<Long> = _playbackCacheBytes

    val library: Flow<List<DownloadedTrackEntity>> = dao.all()
    val recentlyPlayed: Flow<List<DownloadedTrackEntity>> = dao.recentlyPlayed()
    val favoriteTracks: Flow<List<FavoriteTrackEntity>> = favoriteDao.all()
    val favoriteIds: Flow<Set<String>> = favoriteDao.ids().map { it.toSet() }
    val playlists: Flow<List<PlaylistSummary>> = playlistDao.playlists()
    val recentSearches: Flow<List<SearchHistoryEntity>> = historyDao.recent(8)
    val downloadQueue: StateFlow<List<DownloadQueueItem>> = DownloadQueueManager.queue

    val artists: Flow<List<LibraryGroup>> = library.map { list ->
        list.groupBy { LibraryGroupingPolicy.artistKey(it.artist) }
            .values
            .map { tracks ->
                val name = LibraryGroupingPolicy.artistName(tracks.first().artist)
                LibraryGroup(name, tracks.firstOrNull { !it.thumbnailUrl.isNullOrBlank() }?.thumbnailUrl, tracks.sortedByDescending { it.addedAt })
            }
            .sortedBy { it.name.lowercase(Locale.ROOT) }
    }
    val albums: Flow<List<LibraryGroup>> = library.map { list ->
        list.groupBy(LibraryGroupingPolicy::albumKey)
            .map { (key, tracks) ->
                LibraryGroup(
                    name = LibraryGroupingPolicy.albumName(tracks.first().album),
                    artwork = tracks.firstOrNull { !it.thumbnailUrl.isNullOrBlank() }?.thumbnailUrl,
                    tracks = tracks.sortedByDescending { it.addedAt },
                    key = "album:$key",
                    albumArtist = LibraryGroupingPolicy.albumArtist(tracks.first())
                )
            }
            .sortedWith(compareBy({ it.name.lowercase(Locale.ROOT) }, { it.albumArtist.lowercase(Locale.ROOT) }))
    }
    val genres: Flow<List<LibraryGroup>> = library.map { list ->
        list.groupBy { it.genre.trim().ifBlank { "Uncategorized" }.lowercase(Locale.ROOT) }
            .values
            .map { tracks ->
                val name = tracks.firstOrNull { it.genre.isNotBlank() }?.genre?.trim() ?: "Uncategorized"
                LibraryGroup(name, tracks.firstOrNull { !it.thumbnailUrl.isNullOrBlank() }?.thumbnailUrl, tracks.sortedByDescending { it.addedAt })
            }
            .sortedBy { it.name.lowercase(Locale.ROOT) }
    }

    private var searchJob: Job? = null
    private var autoSearchJob: Job? = null
    private var collectionLoadJob: Job? = null
    private var globalShufflePrepJob: Job? = null
    private val queueActionMutex = Mutex()
    private val collectionLoadsMutex = Mutex()
    private val inFlightCollectionLoads = mutableMapOf<String, Deferred<List<Track>>>()
    private var lastAutoSearchedQuery = ""
    private val searchCache = LinkedHashMap<String, Pair<Long, List<SearchItem>>>()

    // Global shuffle run: one stable pool, played once before any song repeats.
    private val globalShufflePlayed = mutableSetOf<String>()
    private val globalPreparedNextIds = mutableSetOf<String>()
    private var globalShufflePool: List<Track> = emptyList()

    private class RadioSession(
        val label: String,
        val tracks: List<Track>,
        val albums: List<String>,
        startAlbum: String?
    ) {
        val played = mutableSetOf<String>()
        var position: Int = -1
        var albumIndex: Int = startAlbum?.let { albums.indexOf(it) }?.coerceAtLeast(0) ?: 0
        val currentAlbum: String? get() = albums.getOrNull(albumIndex)
    }

    private data class RadioOrder(
        val tracks: List<Track>,
        val albums: List<String>,
        val startAlbum: String?
    )

    private var radioSession: RadioSession? = null
    private var songRadioActive = false

    private fun trackAlbum(track: Track): String =
        LibraryGroupingPolicy.albumKey(track.artist, track.album)

    private fun resetGlobalShuffle() {
        globalShufflePrepJob?.cancel()
        globalShufflePrepJob = null
        globalShufflePlayed.clear()
        globalPreparedNextIds.clear()
        globalShufflePool = emptyList()
    }

    private val trackPlayedHandler: (Track) -> Unit = { track ->
        viewModelScope.launch(Dispatchers.IO) { dao.markPlayed(track.id) }
        val session = radioSession
        if (session != null) {
            val position = session.tracks.indexOfFirst { it.id == track.id }
            if (position >= 0) {
                session.played += track.id
                session.position = position
            } else {
                radioSession = null
            }
        }
        if (PlayerController.globalShuffle.value) {
            globalShufflePrepJob?.cancel()
            globalShufflePrepJob = viewModelScope.launch { ensureGlobalShuffleNext(track) }
        }
    }

    private val nextRequestedHandler: (Track) -> Unit = { track ->
        val request = playbackRequestGate.begin()
        playRequestJob?.cancel()
        playRequestJob = viewModelScope.launch { playSmartNext(request, track) }
    }

    private val resumeRequestedHandler: (Track) -> Unit = { track ->
        val request = playbackRequestGate.begin()
        playRequestJob?.cancel()
        PlayerController.clearError()
        PlayerController.setResolving(true)
        playRequestJob = viewModelScope.launch {
            try {
                val playable = resolveDeferredTrack(track) ?: track
                val resolved = resolveTrackStream(playable, forceRefresh = true)
                playbackRequestGate.runIfLatest(request) {
                    if (resolved == null) {
                        val err = "Could not resume this song. Check your connection or download it."
                        _messageIsError.value = true
                        _message.value = err
                        PlayerController.reportError(err)
                    } else {
                        recoveryRequestId = request
                        recoveryAttempts = 0
                        val mimes = resolved.second?.let { mapOf(playable.id to it) }.orEmpty()
                        PlayerController.playTracks(listOf(playable), mapOf(playable.id to resolved.first), mimeTypesById = mimes)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                playbackRequestGate.runIfLatest(request) {
                    val err = e.message ?: "Could not resume this song."
                    _messageIsError.value = true
                    _message.value = err
                    PlayerController.reportError(err)
                }
            } finally {
                playbackRequestGate.runIfLatest(request) {
                    PlayerController.setResolving(false)
                }
            }
        }
    }

    private val playbackErrorHandler: (Track, PlaybackException) -> Unit = { track, error ->
        val currentReq = playbackRequestGate.current()
        if (recoveryRequestId != currentReq) {
            recoveryRequestId = currentReq
            recoveryAttempts = 0
        }
        val isLocal = !track.localPath.isNullOrBlank() && track.sourceUrl.isNullOrBlank()
        if (PlayerRecoveryPolicy.shouldAttemptOnlineRecovery(
                isLocalTrack = isLocal,
                offlineOnly = _offlineOnly.value,
                attemptsForRequest = recoveryAttempts,
                errorCode = error.errorCode
            )
        ) {
            recoveryAttempts++
            val recoveryReq = playbackRequestGate.begin()
            recoveryRequestId = recoveryReq
            playRequestJob?.cancel()
            PlayerController.clearError()
            PlayerController.setResolving(true)
            playRequestJob = viewModelScope.launch {
                try {
                    downloads.invalidateStreamCache(track.id)
                    val playable = resolveDeferredTrack(track) ?: track
                    val recovered = withContext(Dispatchers.IO) {
                        downloads.resolveStream(playable, forceRefresh = true, preferFallback = true)
                    }
                    playbackRequestGate.runIfLatest(recoveryReq) {
                        val mimes = recovered.mimeType?.let { mapOf(playable.id to it) }.orEmpty()
                        PlayerController.playTracks(
                            listOf(playable),
                            mapOf(playable.id to recovered.url),
                            mimeTypesById = mimes
                        )
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    playbackRequestGate.runIfLatest(recoveryReq) {
                        val err = e.message ?: "Could not play this track."
                        _messageIsError.value = true
                        _message.value = err
                        PlayerController.reportError(err)
                    }
                } finally {
                    playbackRequestGate.runIfLatest(recoveryReq) {
                        PlayerController.setResolving(false)
                    }
                }
            }
        } else {
            val err = PlayerController.playbackError.value ?: error.message ?: "Could not play this track."
            _messageIsError.value = true
            _message.value = err
        }
    }

    init {
        StarPromptPolicy.recordLaunch(supportPrefs, System.currentTimeMillis())
        refreshStorageStats()
        updateManager.cleanupOldUpdates()
        updateManager.resumePendingInstallIfAllowed()
        downloads.onStorageWarning = { warning ->
            viewModelScope.launch {
                _messageIsError.value = true
                _message.value = warning
            }
        }
        refreshStorageOptions()
        viewModelScope.launch {
            combine(library, favoriteIds) { tracks, favs ->
                DiscoveryPolicy.buildPersonalizedCards(tracks, favs)
            }.collect { cards ->
                _discoveryCards.value = cards
            }
        }
        viewModelScope.launch {
            library.collect { tracks ->
                val sizes = withContext(Dispatchers.IO) {
                    tracks.associate { entity ->
                        val size = runCatching {
                            val file = File(entity.localPath)
                            if (file.exists()) file.length().coerceAtLeast(0L) else 0L
                        }.getOrDefault(0L)
                        entity.id to size
                    }
                }
                _trackFileSizes.value = sizes
                tracks.asSequence()
                    .map { it.artist.trim() }
                    .filter { it.isNotBlank() }
                    .distinctBy { it.lowercase(Locale.ROOT) }
                    .forEach(::preloadArtistArtwork)
            }
        }
        repeat(2) {
            viewModelScope.launch {
                for (track in streamPreloadQueue) {
                    try {
                        if (!DeferredTrackResolutionPolicy.requiresResolution(track) &&
                            StreamPreloadPolicy.shouldPreload(
                                dataSaverActive = isDataSaverActive(),
                                offlineOnly = _offlineOnly.value,
                                downloaded = false
                            )
                        ) {
                            downloads.prefetchStream(track)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        android.util.Log.w("OpenfyPreload", "Could not prefetch stream for ${track.id}", e)
                    } finally {
                        scheduledStreamPreloads.remove(track.id)
                    }
                }
            }
        }
        PlayerController.onTrackPlayed = trackPlayedHandler
        PlayerController.onNextRequested = nextRequestedHandler
        PlayerController.onResumeRequested = resumeRequestedHandler
        PlayerController.onPlaybackError = playbackErrorHandler
    }

    override fun onCleared() {
        if (PlayerController.onTrackPlayed === trackPlayedHandler) PlayerController.onTrackPlayed = null
        if (PlayerController.onNextRequested === nextRequestedHandler) PlayerController.onNextRequested = null
        if (PlayerController.onResumeRequested === resumeRequestedHandler) PlayerController.onResumeRequested = null
        if (PlayerController.onPlaybackError === playbackErrorHandler) PlayerController.onPlaybackError = null
        streamPreloadQueue.close()
        super.onCleared()
    }

    // ---------------- Settings / search state ----------------

    private fun clearSearchResults() {
        searchJob?.cancel()
        searchJob = null
        autoSearchJob?.cancel()
        autoSearchJob = null
        lastAutoSearchedQuery = ""
        _loading.value = false
        _items.value = emptyList()
        _selected.value = emptySet()
        _messageIsError.value = false
        _message.value = ""
    }

    fun setQuery(value: String) {
        _query.value = value
        if (value.isBlank()) clearSearchResults()
    }
    fun setShowSettings(show: Boolean) { _showSettings.value = show }

    fun setAutomaticMetadataRepair(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTOMATIC_METADATA_REPAIR, enabled).apply()
        _automaticMetadataRepair.value = enabled
        if (!enabled) _metadataRepairResult.value = null
    }

    internal suspend fun runAutomaticMetadataRepair() {
        val manager = getApplication<Application>().getSystemService(ConnectivityManager::class.java) ?: return
        val networkChanges = callbackFlow {
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                    trySend(Unit)
                }

                override fun onLost(network: Network) {
                    trySend(Unit)
                }
            }
            manager.registerDefaultNetworkCallback(callback)
            trySend(Unit)
            awaitClose { manager.unregisterNetworkCallback(callback) }
        }
        combine(_automaticMetadataRepair, _showLegalNotice, _offlineOnly, _dataSaverMode, networkChanges) {
                enabled, notice, offline, _, _ ->
            when {
                !enabled || notice -> MetadataRepairPause.DISABLED
                offline -> MetadataRepairPause.OFFLINE
                isDataSaverActive() -> MetadataRepairPause.LOW_DATA
                !hasInternetConnection() -> MetadataRepairPause.NO_CONNECTION
                else -> null
            }
        }.distinctUntilChanged().collectLatest { pause ->
            _metadataRepairPause.value = pause
            if (pause != null) return@collectLatest
            while (true) {
                val result = metadataRepair.repair(
                    canCheck = {
                        _automaticMetadataRepair.value && !_showLegalNotice.value && !_offlineOnly.value &&
                            !isDataSaverActive() && hasInternetConnection()
                    },
                    onProgress = { _metadataRepairResult.value = it },
                    onChange = { change ->
                        PlayerController.refreshCredits(
                            listOf(change.track),
                            setOf(change.track.id).takeIf { change.changeCredits }.orEmpty(),
                            setOf(change.track.id).takeIf { change.changeAlbum }.orEmpty()
                        )
                    }
                )
                val previous = _metadataRepairResult.value
                if (previous == null || result.lookedUp || result.updated > 0 || result.total != previous.total) {
                    _metadataRepairResult.value = result
                }
                delay(60_000)
            }
        }
    }

    fun acceptLegalNotice() {
        LegalNoticePolicy.accept(legalPrefs)
        _showLegalNotice.value = false
    }

    fun openLegalNotice() {
        _showSettings.value = false
        _showLegalNotice.value = true
    }

    fun refreshDiscoveryGenresIfNeeded() {
        if (_offlineOnly.value || isDataSaverActive()) return
        val cached = deezerGenreCache.load()
        val now = System.currentTimeMillis()
        if (!DiscoveryPolicy.shouldRefresh(cached?.first, now)) {
            if (cached != null) _browseGenres.value = DiscoveryPolicy.resolveGenres(cached.second)
            return
        }
        viewModelScope.launch {
            try {
                val genres = withContext(Dispatchers.IO) { deezerSource.genres(limit = 16) }
                if (genres.isNotEmpty()) {
                    deezerGenreCache.save(genres, System.currentTimeMillis())
                    _browseGenres.value = DiscoveryPolicy.resolveGenres(genres)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Keep cached or default genres silently when offline/unreachable.
            }
        }
    }
    fun setOfflineOnly(enabled: Boolean) {
        _offlineOnly.value = enabled
        prefs.edit().putBoolean(KEY_OFFLINE_ONLY, enabled).apply()
        if (!enabled) {
            failedArtistArtworks.clear()
            if (_lyrics.value.lines.isEmpty()) loadedLyricsTrackId = null
            if (_playerArtwork.value == null) loadedArtworkTrackId = null
            viewModelScope.launch {
                val artists = withContext(Dispatchers.IO) { dao.allOnce().map { it.artist }.distinct() }
                artists.forEach(::preloadArtistArtwork)
            }
        }
        if (enabled) {
            searchJob?.cancel()
            autoSearchJob?.cancel()
            _items.value = emptyList()
            _messageIsError.value = false
            _message.value = "Offline only is on. Search online is unavailable."
        } else {
            _messageIsError.value = false
            _message.value = "Online streaming enabled"
        }
    }

    fun setLibrarySortOrder(order: LibrarySortOrder) {
        _librarySortOrder.value = order
        libraryPrefs.edit().putString(KEY_LIBRARY_SORT_ORDER, order.name).apply()
    }

    fun refreshStorageStats() {
        viewModelScope.launch {
            _playbackCacheBytes.value = withContext(Dispatchers.IO) {
                PlaybackCache.cacheSizeBytes(getApplication())
            }
        }
        refreshStorageOptions()
    }

    fun refreshStorageOptions() {
        viewModelScope.launch {
            val options = withContext(Dispatchers.IO) {
                DownloadStoragePolicy.availableOptions(getApplication())
            }
            _storageOptions.value = options
            val preferredKind = _selectedStorageKind.value
            val sdOption = options.firstOrNull {
                it.kind == DownloadStorageKind.SD_CARD &&
                    (_selectedStorageId.value.isNullOrBlank() || it.id == _selectedStorageId.value)
            } ?: options.firstOrNull { it.kind == DownloadStorageKind.SD_CARD }

            if (preferredKind == DownloadStorageKind.SD_CARD && sdOption != null && !sdMovePromptDismissed) {
                val tracks = withContext(Dispatchers.IO) { dao.allOnce() }
                val outsideCount = DownloadStoragePolicy.countTracksOutsideTarget(
                    preferredKind = preferredKind,
                    sdOption = sdOption,
                    localPaths = tracks.map { it.localPath }
                )
                _pendingSdMoveCount.value = outsideCount
            } else if (sdOption == null) {
                _pendingSdMoveCount.value = 0
                sdMovePromptDismissed = false
            }
        }
    }

    fun selectDownloadStorage(option: StorageOption) {
        if (_storageMoveProgress.value != null) return
        _selectedStorageKind.value = option.kind
        _selectedStorageId.value = option.id
        sdMovePromptDismissed = false
        _pendingSdMoveCount.value = 0
        prefs.edit()
            .putString(DownloadStoragePolicy.PREF_STORAGE_KIND, option.kind.name)
            .putString(DownloadStoragePolicy.PREF_STORAGE_ID, option.id)
            .apply()
        moveAllDownloadsTo(option)
    }

    fun confirmPendingSdMove() {
        val sdOption = _storageOptions.value.firstOrNull {
            it.kind == DownloadStorageKind.SD_CARD &&
                (_selectedStorageId.value.isNullOrBlank() || it.id == _selectedStorageId.value)
        } ?: _storageOptions.value.firstOrNull { it.kind == DownloadStorageKind.SD_CARD }
        _pendingSdMoveCount.value = 0
        if (sdOption != null) moveAllDownloadsTo(sdOption)
    }

    fun dismissPendingSdMove() {
        sdMovePromptDismissed = true
        _pendingSdMoveCount.value = 0
    }

    private fun moveAllDownloadsTo(option: StorageOption) {
        viewModelScope.launch {
            _storageMoveProgress.value = "Moving songs to ${option.label}..."
            try {
                val result = downloads.moveAllDownloadsTo(option.directory) { done, total ->
                    _storageMoveProgress.value = "Moving $done / $total to ${option.label}..."
                }
                _messageIsError.value = result.failedCount > 0
                _message.value = when {
                    result.failedCount > 0 ->
                        "Moved ${result.movedCount} songs to ${option.label}; ${result.failedCount} could not be moved."
                    result.movedCount > 0 ->
                        "Moved ${result.movedCount} song${if (result.movedCount == 1) "" else "s"} to ${option.label}."
                    else -> "Downloads will be saved to ${option.label}."
                }
                refreshStorageStats()
            } finally {
                _storageMoveProgress.value = null
            }
        }
    }

    fun clearPlaybackCache() {
        viewModelScope.launch {
            PlaybackCache.clearCache(getApplication())
            _playbackCacheBytes.value = withContext(Dispatchers.IO) {
                PlaybackCache.cacheSizeBytes(getApplication())
            }
            _messageIsError.value = false
            _message.value = "Playback cache cleared."
        }
    }

    fun setDownloadQuality(quality: DownloadQuality) {
        _downloadQuality.value = quality
        prefs.edit().putString(KEY_DOWNLOAD_QUALITY, quality.name).apply()
    }

    fun setStreamingQuality(quality: StreamingQuality) {
        _streamingQuality.value = quality
        prefs.edit().putString(KEY_STREAMING_QUALITY, quality.name).apply()
    }

    fun setDataSaverMode(mode: DataSaverMode) {
        _dataSaverMode.value = mode
        prefs.edit().putString(KEY_DATA_SAVER_MODE, mode.name).apply()
    }

    fun setDownloadNetworkMode(mode: DownloadNetworkMode) {
        _downloadNetworkMode.value = mode
        prefs.edit().putString(KEY_DOWNLOAD_NETWORK_MODE, mode.name).apply()
    }

    fun isDataSaverActive(): Boolean {
        val mode = _dataSaverMode.value
        if (mode == DataSaverMode.OFF) return false
        val cm = getApplication<Application>().getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        val onWifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        val onMobile = caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
        return when (mode) {
            DataSaverMode.BOTH -> true
            DataSaverMode.MOBILE_DATA -> onMobile
            DataSaverMode.WIFI_ONLY -> onWifi
            DataSaverMode.OFF -> false
        }
    }

    fun preloadTrack(track: Track) {
        if (!StreamPreloadPolicy.shouldPreload(
                dataSaverActive = isDataSaverActive(),
                offlineOnly = _offlineOnly.value,
                downloaded = !track.localPath.isNullOrBlank()
            )
        ) return
        if (!scheduledStreamPreloads.add(track.id)) return
        if (streamPreloadQueue.trySend(track).isFailure) {
            scheduledStreamPreloads.remove(track.id)
        }
    }

    private fun hasInternetConnection(): Boolean {
        val cm = getApplication<Application>().getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val network = cm.activeNetwork
        val caps = if (network != null) cm.getNetworkCapabilities(network) else null
        return ConnectivityPolicy.hasInternetAccess(
            hasActiveNetwork = network != null,
            hasInternetCapability = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true,
            hasValidatedCapability = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
        )
    }

    private fun downloadDecisionOnCurrentNetwork(): DownloadConnectivityResult {
        val cm = getApplication<Application>().getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val network = cm?.activeNetwork
        val caps = if (cm != null && network != null) cm.getNetworkCapabilities(network) else null
        return ConnectivityPolicy.downloadDecision(
            hasActiveNetwork = network != null,
            hasInternetCapability = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true,
            hasValidatedCapability = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true,
            hasWifiTransport = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true,
            hasEthernetTransport = caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true,
            mode = _downloadNetworkMode.value
        )
    }

    /**
     * Returns true when downloads are allowed now. Otherwise shows a clear
     * offline vs Wi-Fi-only message and returns false.
     */
    private fun ensureDownloadNetworkAllowed(): Boolean {
        val decision = downloadDecisionOnCurrentNetwork()
        if (decision == DownloadConnectivityResult.ALLOWED) return true
        _messageIsError.value = true
        _message.value = when (decision) {
            DownloadConnectivityResult.OFFLINE -> ConnectivityPolicy.DOWNLOAD_OFFLINE_MESSAGE
            DownloadConnectivityResult.WIFI_ONLY -> ConnectivityPolicy.DOWNLOAD_WIFI_ONLY_MESSAGE
            DownloadConnectivityResult.ALLOWED -> ""
        }
        return false
    }

    fun canDownloadOnCurrentNetwork(): Boolean =
        downloadDecisionOnCurrentNetwork() == DownloadConnectivityResult.ALLOWED

    fun refreshProviders() { }

    fun onQueryChanged(value: String) {
        _query.value = value
        val q = value.trim()
        autoSearchJob?.cancel()
        if (q.isBlank()) {
            clearSearchResults()
            return
        }
        if (q.length < 2 || isDataSaverActive() || _offlineOnly.value) return
        if (q.equals(lastAutoSearchedQuery, ignoreCase = true)) return
        autoSearchJob = viewModelScope.launch {
            delay(300)
            val current = _query.value.trim()
            if (current.length < 2 || isDataSaverActive() || _offlineOnly.value) return@launch
            if (current.equals(lastAutoSearchedQuery, ignoreCase = true)) return@launch
            lastAutoSearchedQuery = current
            search(current)
        }
    }

    fun search(queryOverride: String = _query.value) {
        val q = queryOverride.trim()
        if (q.isBlank()) return
        if (_offlineOnly.value) {
            searchJob?.cancel()
            searchJob = null
            _loading.value = false
            _items.value = emptyList()
            _messageIsError.value = true
            _message.value = "Offline only is on. Search online is unavailable."
            return
        }
        if (!hasInternetConnection()) {
            searchJob?.cancel()
            searchJob = null
            _loading.value = false
            _items.value = emptyList()
            _messageIsError.value = true
            _message.value = ConnectivityPolicy.OFFLINE_MESSAGE
            return
        }
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _loading.value = true
            _messageIsError.value = false
            _message.value = ""
            try {
                val now = System.currentTimeMillis()
                val cached = searchCache[q]
                    ?.takeIf { now - it.first < 120_000L && it.second.isNotEmpty() }
                    ?.second
                val results = cached ?: withContext(Dispatchers.IO) {
                    searchProvider.searchItems(q, 40)
                }.also { fetched ->
                    if (fetched.isNotEmpty()) {
                        searchCache[q] = now to fetched
                        if (searchCache.size > 40) searchCache.remove(searchCache.keys.first())
                    }
                }
                if (_query.value.trim() != q) return@launch
                _items.value = results
                withContext(Dispatchers.IO) {
                    historyDao.upsert(SearchHistoryEntity(q))
                }
                enrichItems(results)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _messageIsError.value = true
                _message.value = if (!hasInternetConnection()) {
                    ConnectivityPolicy.OFFLINE_MESSAGE
                } else {
                    e.message?.takeIf { it.isNotBlank() } ?: "Search failed"
                }
            } finally {
                _loading.value = false
            }
        }
    }

    fun searchFromHistory(value: String) {
        if (_offlineOnly.value) {
            _loading.value = false
            _messageIsError.value = true
            _message.value = "Offline only is on. Search online is unavailable."
            return
        }
        _query.value = value
        if (!hasInternetConnection()) {
            searchJob?.cancel()
            searchJob = null
            _loading.value = false
            _items.value = emptyList()
            _messageIsError.value = true
            _message.value = ConnectivityPolicy.OFFLINE_MESSAGE
            return
        }
        search(value)
    }

    fun toggleSelected(key: String) {
        _selected.value = if (key in _selected.value) _selected.value - key else _selected.value + key
    }

    fun clearSelection() { _selected.value = emptySet() }
    fun clearHistory() { viewModelScope.launch { withContext(Dispatchers.IO) { historyDao.clear() } } }

    private fun enrichItems(items: List<SearchItem>) {
        if (isDataSaverActive() || _offlineOnly.value || items.isEmpty()) return
        viewModelScope.launch {
            try {
                val q = _query.value.trim()
                if (q.isBlank()) return@launch
                val top = items.take(5).mapNotNull { it.track }
                if (top.isEmpty()) return@launch
                val enriched = withContext(Dispatchers.IO) {
                    top.mapNotNull { track ->
                        try {
                            metadata.enrich(track)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            null
                        }
                    }
                }
                if (_query.value.trim() != q) return@launch
                val byId = enriched.associateBy { it.id }
                _items.value = _items.value.map { item ->
                    val track = item.track ?: return@map item
                    val replacement = byId[track.id] ?: return@map item
                    item.copy(
                        title = replacement.displayTitle,
                        subtitle = listOf(replacement.displayArtist, replacement.album).filter { !it.isNullOrBlank() && it != "Uncategorized" }.joinToString(" • "),
                        thumbnailUrl = replacement.thumbnailUrl ?: item.thumbnailUrl,
                        durationSeconds = if (track.durationSeconds > 0) track.durationSeconds else replacement.durationSeconds,
                        track = replacement
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                android.util.Log.w("OpenfySearch", "Could not enrich search results")
            }
        }
    }

    // ---------------- Playback ----------------

    private suspend fun resolveDeferredTrack(track: Track): Track? {
        if (!DeferredTrackResolutionPolicy.requiresResolution(track)) return track
        val resolved = withContext(Dispatchers.IO) { searchProvider.resolve(track) } ?: return null
        if (DeferredTrackResolutionPolicy.isImportedTrack(track) && resolved.id != track.id) {
            withContext(Dispatchers.IO) {
                playlistDao.replaceResolvedTrack(
                    oldTrackId = track.id,
                    newTrackId = resolved.id,
                    sourceUrl = resolved.sourceUrl,
                    thumbnailUrl = resolved.thumbnailUrl ?: track.thumbnailUrl,
                    durationSeconds = resolved.durationSeconds.takeIf { it > 0L } ?: track.durationSeconds,
                    localPath = resolved.localPath
                )
                favoriteDao.replaceResolvedTrack(
                    oldTrackId = track.id,
                    newTrackId = resolved.id,
                    sourceUrl = resolved.sourceUrl,
                    thumbnailUrl = resolved.thumbnailUrl ?: track.thumbnailUrl,
                    durationSeconds = resolved.durationSeconds.takeIf { it > 0L } ?: track.durationSeconds
                )
            }
        }
        return resolved
    }

    private suspend fun resolveCollectionPlayableTracks(tracks: List<Track>): List<Track> {
        if (tracks.none(DeferredTrackResolutionPolicy::requiresResolution)) return tracks
        val semaphore = Semaphore(5)
        return coroutineScope {
            tracks.map { track ->
                async(Dispatchers.IO) {
                    if (!DeferredTrackResolutionPolicy.requiresResolution(track)) {
                        track
                    } else {
                        semaphore.withPermit {
                            try {
                                searchProvider.resolve(track)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                null
                            }
                        }
                    }
                }
            }.awaitAll().filterNotNull()
        }
    }

    fun play(track: Track, collectionTracks: List<Track> = emptyList()) {
        val request = playbackRequestGate.begin()
        playRequestJob?.cancel()
        // A single song must not inherit a stale artist/genre radio session.
        radioSession = null
        songRadioActive = false
        resetGlobalShuffle()
        PlayerController.clearError()
        PlayerController.setResolving(true)
        playRequestJob = viewModelScope.launch {
            try {
                val local = withContext(Dispatchers.IO) { findLocalTrack(track) }
                val path = local?.localPath
                if (local != null && path != null) {
                    playbackRequestGate.runIfLatest(request) {
                        recoveryRequestId = request
                        recoveryAttempts = 0
                        activeOnlineCollectionTracks = collectionTracks.map {
                            if (it.id == track.id) local else it
                        }
                        PlayerController.setOnlineCollectionPlayback(collectionTracks.isNotEmpty())
                        PlayerController.playTracks(listOf(local), mapOf(local.id to path))
                    }
                    return@launch
                }
                if (_offlineOnly.value) {
                    playbackRequestGate.runIfLatest(request) {
                        val err = "Offline only is on. Play downloaded songs only."
                        _messageIsError.value = true
                        _message.value = err
                        PlayerController.reportError(err)
                    }
                    return@launch
                }
                val playableTrack = resolveDeferredTrack(track)
                if (playableTrack == null) {
                    playbackRequestGate.runIfLatest(request) {
                        val err = "Could not find an exact playable match for \"${track.displayTitle}\"."
                        _messageIsError.value = true
                        _message.value = err
                        PlayerController.reportError(err)
                    }
                    return@launch
                }
                val resolved = withContext(Dispatchers.IO) { downloads.resolveStream(playableTrack) }
                val updatedCollection = if (collectionTracks.isNotEmpty() && playableTrack.id != track.id) {
                    collectionTracks.map { item -> if (item.id == track.id) playableTrack else item }
                } else {
                    collectionTracks
                }
                playbackRequestGate.runIfLatest(request) {
                    recoveryRequestId = request
                    recoveryAttempts = 0
                    activeOnlineCollectionTracks = updatedCollection
                    PlayerController.setOnlineCollectionPlayback(updatedCollection.isNotEmpty())
                    val mimes = resolved.mimeType?.let { mapOf(playableTrack.id to it) }.orEmpty()
                    PlayerController.playTracks(
                        listOf(playableTrack),
                        mapOf(playableTrack.id to resolved.url),
                        mimeTypesById = mimes
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                playbackRequestGate.runIfLatest(request) {
                    val err = e.message ?: "Could not play track"
                    _messageIsError.value = true
                    _message.value = err
                    PlayerController.reportError(err)
                }
            } finally {
                playbackRequestGate.runIfLatest(request) {
                    PlayerController.setResolving(false)
                }
            }
        }
    }

    private suspend fun findLocalTrack(track: Track): Track? {
        val direct = dao.find(track.id)?.takeIf { it.localPath.isNotBlank() && File(it.localPath).isFile }
        if (direct != null) return direct.toTrack()
        if (track.localPath?.let { File(it).isFile } == true) return track
        return LocalTrackMatchPolicy(dao.allOnce().filter { it.localPath.isNotBlank() && File(it.localPath).isFile })
            .match(track)?.toTrack()
    }

    fun playLibrary(tracks: List<DownloadedTrackEntity>, startIndex: Int = 0) {
        if (tracks.isEmpty()) return
        playbackRequestGate.begin()
        playRequestJob?.cancel()
        playRequestJob = null
        radioSession = null
        songRadioActive = false
        activeOnlineCollectionTracks = emptyList()
        PlayerController.clearError()
        PlayerController.setResolving(false)
        PlayerController.setOnlineCollectionPlayback(false)
        resetGlobalShuffle()
        val list = tracks.map { it.toTrack() }
        val startId = list.getOrNull(startIndex)?.id
        val shuffle = PlayerController.shuffle.value
        val source = if (shuffle) shuffledWithoutRepeats(list) else list
        val start = if (startId == null) 0 else source.indexOfFirst { it.id == startId }.coerceAtLeast(0)
        PlayerController.setShuffle(shuffle)
        PlayerController.playLocal(source, start)
    }

    fun startSongRadio(seed: Track) {
        val request = playbackRequestGate.begin()
        playRequestJob?.cancel()
        PlayerController.clearError()
        PlayerController.setResolving(true)
        playRequestJob = viewModelScope.launch {
            try {
                val avoid = recentlyAvoided()
                val (source, candidates) = withContext(Dispatchers.IO) {
                    val library = dao.allOnce().map { entry ->
                        entry.toTrack().let { track ->
                            if (File(entry.localPath).isFile) track else track.copy(localPath = null)
                        }
                    }.associateBy { it.id }
                    val source = library[seed.id] ?: seed
                    val neighbors = playlistDao.tracksSharingPlaylist(source.id).groupBy { it.trackId }
                    val candidates = buildList {
                        library.values.filter { it.localPath != null }.forEach { track ->
                            add(SongRadioCandidate(track, neighbors[track.id]?.size ?: 0))
                        }
                        if (!_offlineOnly.value && !isDataSaverActive()) {
                            neighbors.values.filter { library[it.first().trackId]?.localPath == null }.forEach { rows ->
                                add(SongRadioCandidate(rows.first().toTrack(), rows.size))
                            }
                        }
                    }
                    source to candidates
                }
                val ranked = SongRadioPolicy.rank(source, candidates, avoid)
                val catalog = if (ranked.size < 12 && !_offlineOnly.value && !isDataSaverActive() &&
                    hasInternetConnection() && source.artist.isNotBlank() && source.displayArtist != "Unknown artist"
                ) {
                    try {
                        withTimeoutOrNull(5_000) {
                            searchProvider.search(source.artist, limit = 14)
                        }.orEmpty()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        emptyList()
                    }
                } else emptyList()
                val related = if (catalog.isEmpty()) ranked else {
                    SongRadioPolicy.rank(source, candidates + catalog.map { SongRadioCandidate(it) }, avoid)
                }
                startMixedPlayback(request, listOf(source) + related, shuffle = false, songRadio = true)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                playbackRequestGate.runIfLatest(request) {
                    val error = "Could not start song radio."
                    _message.value = error
                    _messageIsError.value = true
                    PlayerController.reportError(error)
                }
            } finally {
                playbackRequestGate.runIfLatest(request) { PlayerController.setResolving(false) }
            }
        }
    }

    fun playMixed(
        tracks: List<Track>,
        shuffle: Boolean,
        startIndex: Int = 0,
        preserveRadio: Boolean = false
    ) {
        if (tracks.isEmpty()) return
        val request = playbackRequestGate.begin()
        playRequestJob?.cancel()
        playRequestJob = viewModelScope.launch {
            startMixedPlayback(request, tracks, shuffle, startIndex, preserveRadio)
        }
    }

    private suspend fun startMixedPlayback(
        request: Long,
        tracks: List<Track>,
        shuffle: Boolean,
        startIndex: Int = 0,
        preserveRadio: Boolean = false,
        preserveShuffleState: Boolean = shuffle,
        songRadio: Boolean = false
    ) {
        if (tracks.isEmpty()) return
        val source = if (shuffle) shuffledWithoutRepeats(tracks) else tracks
        val start = startIndex.coerceIn(0, source.lastIndex)
        PlayerController.clearError()
        PlayerController.setResolving(true)
        try {
            val localIndex = withContext(Dispatchers.IO) {
                LocalTrackMatchPolicy(dao.allOnce().filter { it.localPath.isNotBlank() && File(it.localPath).isFile })
            }

            // Fast-path: every track already has a local downloaded file (0 network calls).
            val allLocalMapped = source.mapIndexedNotNull { index, track ->
                localIndex.match(track)?.let { index to it.toTrack() }
            }
            if (allLocalMapped.size == source.size) {
                val resolvedTracks = allLocalMapped.map { it.second }
                val paths = resolvedTracks.associate { it.id to requireNotNull(it.localPath) }
                playbackRequestGate.runIfLatest(request) {
                    if (!preserveRadio) radioSession = null
                    songRadioActive = songRadio
                    if (songRadio) PlayerController.setGlobalShuffle(false)
                    resetGlobalShuffle()
                    activeOnlineCollectionTracks = emptyList()
                    PlayerController.setOnlineCollectionPlayback(false)
                    PlayerController.setShuffle(preserveShuffleState)
                    recoveryRequestId = request
                    recoveryAttempts = 0
                    PlayerController.playTracks(resolvedTracks, paths, start)
                }
                return
            }

            if (_offlineOnly.value) {
                if (allLocalMapped.isEmpty() || (songRadio && allLocalMapped.none { it.first == start })) {
                    playbackRequestGate.runIfLatest(request) {
                        val err = if (songRadio) "Download the starting song to play its radio offline."
                        else "These songs are not downloaded."
                        _messageIsError.value = true
                        _message.value = err
                        PlayerController.reportError(err)
                    }
                    return
                }
                val resolvedTracks = allLocalMapped.map { it.second }
                val paths = resolvedTracks.associate { it.id to requireNotNull(it.localPath) }
                val localStart = allLocalMapped.indexOfFirst { it.first == start }.coerceAtLeast(0)
                playbackRequestGate.runIfLatest(request) {
                    if (!preserveRadio) radioSession = null
                    songRadioActive = songRadio
                    if (songRadio) PlayerController.setGlobalShuffle(false)
                    resetGlobalShuffle()
                    activeOnlineCollectionTracks = emptyList()
                    PlayerController.setOnlineCollectionPlayback(false)
                    PlayerController.setShuffle(preserveShuffleState)
                    recoveryRequestId = request
                    recoveryAttempts = 0
                    PlayerController.playTracks(resolvedTracks, paths, localStart)
                }
                return
            }

            // Online / mixed playlists: resolve starting track + bounded initial window so large
            // playlists start fast and a single unavailable video never aborts the whole playlist.
            val windowLimit = 8
            val windowedOrder = if (source.size <= windowLimit) {
                source.indices.toList()
            } else {
                buildList {
                    add(start)
                    for (offset in 1 until windowLimit) {
                        val nextIdx = start + offset
                        if (nextIdx < source.size) add(nextIdx)
                    }
                }
            }
            val semaphore = Semaphore(4)
            val resolvedEntries = coroutineScope {
                windowedOrder.map { idx ->
                    val raw = source[idx]
                    async(Dispatchers.IO) {
                        semaphore.withPermit {
                            val matchedLocal = localIndex.match(raw)
                            if (matchedLocal != null) {
                                return@withPermit Triple(idx, matchedLocal.toTrack(), matchedLocal.localPath to (null as String?))
                            }
                            try {
                                val playable = resolveDeferredTrack(raw) ?: return@withPermit null
                                val stream = downloads.resolveStream(playable)
                                Triple(idx, playable, stream.url to stream.mimeType)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                null
                            }
                        }
                    }
                }.awaitAll().filterNotNull()
            }

            playbackRequestGate.runIfLatest(request) {
                if (resolvedEntries.isEmpty() || (songRadio && resolvedEntries.none { it.first == start })) {
                    val err = if (songRadio) "Could not play the starting song for this radio."
                    else "Could not play any songs from this list. Check your connection or download them."
                    _messageIsError.value = true
                    _message.value = err
                    PlayerController.reportError(err)
                } else {
                    if (!preserveRadio) radioSession = null
                    songRadioActive = songRadio
                    if (songRadio) PlayerController.setGlobalShuffle(false)
                    resetGlobalShuffle()
                    val resolvedTracks = resolvedEntries.map { it.second }
                    val paths = resolvedEntries.associate { it.second.id to it.third.first }
                    val mimes = resolvedEntries.mapNotNull { entry ->
                        entry.third.second?.let { entry.second.id to it }
                    }.toMap()
                    val resolvedStart = resolvedEntries.indexOfFirst { it.first == start }.coerceAtLeast(0)
                    val remainingCollection = if (source.size > windowLimit) {
                        val replacementByIdx = resolvedEntries.associate { it.first to it.second }
                        if (songRadio) {
                            source.mapIndexedNotNull { idx, item ->
                                replacementByIdx[idx] ?: item.takeIf { idx !in windowedOrder }
                            }
                        } else source.mapIndexed { idx, item -> replacementByIdx[idx] ?: item }
                    } else {
                        emptyList()
                    }
                    activeOnlineCollectionTracks = remainingCollection
                    PlayerController.setOnlineCollectionPlayback(remainingCollection.isNotEmpty())
                    PlayerController.setShuffle(preserveShuffleState)
                    recoveryRequestId = request
                    recoveryAttempts = 0
                    PlayerController.playTracks(resolvedTracks, paths, resolvedStart, mimeTypesById = mimes)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            playbackRequestGate.runIfLatest(request) {
                val err = e.message ?: "Could not start playback"
                _messageIsError.value = true
                _message.value = err
                PlayerController.reportError(err)
            }
        } finally {
            playbackRequestGate.runIfLatest(request) {
                PlayerController.setResolving(false)
            }
        }
    }

    /** Plays a downloaded set, keeping the clicked song first when shuffle is on. */
    fun playDownloadedTracks(
        tracks: List<DownloadedTrackEntity>,
        shuffle: Boolean = false,
        startTrackId: String? = null
    ) {
        if (tracks.isEmpty()) return
        val request = playbackRequestGate.begin()
        playRequestJob?.cancel()
        playRequestJob = viewModelScope.launch {
            startMixedWithStart(request, tracks.map { it.toTrack() }, shuffle, startTrackId)
        }
    }

    private suspend fun startMixedWithStart(
        request: Long,
        tracks: List<Track>,
        shuffle: Boolean,
        startTrackId: String?,
        preserveRadio: Boolean = false
    ) {
        if (tracks.isEmpty()) return
        val source = if (shuffle) shuffledWithoutRepeats(tracks) else tracks
        val start = if (startTrackId == null) {
            0
        } else {
            source.indexOfFirst { it.id == startTrackId }.coerceAtLeast(0)
        }
        startMixedPlayback(
            request = request,
            tracks = source,
            shuffle = false,
            startIndex = start,
            preserveRadio = preserveRadio,
            preserveShuffleState = shuffle
        )
    }

    private fun buildRadioOrder(
        source: List<Track>,
        startTrackId: String?,
        shuffle: Boolean
    ): RadioOrder {
        if (source.isEmpty()) return RadioOrder(emptyList(), emptyList(), null)
        val groups = source.groupBy { trackAlbum(it) }.toMutableMap()
        val start = startTrackId?.let { id -> source.firstOrNull { it.id == id } }
        val startAlbum = start?.let(::trackAlbum)
        val albums = groups.keys.toMutableList()
        if (startAlbum != null) {
            albums.remove(startAlbum)
            albums.add(0, startAlbum)
        } else if (shuffle) {
            albums.shuffle()
        }
        val ordered = mutableListOf<Track>()
        albums.forEach { name ->
            val tracks = groups[name].orEmpty().toMutableList()
            if (name == startAlbum && startTrackId != null) {
                val at = tracks.indexOfFirst { it.id == startTrackId }
                if (at > 0) tracks.add(0, tracks.removeAt(at))
            } else if (shuffle) {
                tracks.shuffle()
            }
            ordered += tracks
        }
        return RadioOrder(ordered, albums, startAlbum)
    }

    fun playSelected() {
        val tracks = _items.value.filter { it.key in _selected.value }.mapNotNull { it.track }
        if (tracks.isEmpty()) return
        if (tracks.size == 1) play(tracks.first()) else playMixed(tracks, false)
    }

    fun playCollection(collection: SearchCollection) {
        val request = playbackRequestGate.begin()
        playRequestJob?.cancel()
        playRequestJob = viewModelScope.launch {
            try {
                val rawTracks = loadCollectionTracks(collection)
                val tracks = resolveCollectionPlayableTracks(rawTracks)
                if (tracks.isEmpty()) {
                    playbackRequestGate.runIfLatest(request) {
                        _messageIsError.value = true
                        _message.value = "No songs found in this collection."
                    }
                    return@launch
                }
                startMixedPlayback(request, tracks, false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                playbackRequestGate.runIfLatest(request) {
                    _messageIsError.value = true
                    _message.value = e.message ?: "Could not play collection"
                }
            }
        }
    }

    fun showCollection(collection: SearchCollection) {
        collectionLoadJob?.cancel()
        _openCollection.value = collection
        _collectionTracks.value = emptyList()
        _collectionLoading.value = true
        collectionLoadJob = viewModelScope.launch {
            try {
                val cached = withContext(Dispatchers.IO) {
                    cachedCollection(collection)
                }
                if (_openCollection.value?.id == collection.id && cached != null) {
                    _collectionTracks.value = cached.tracks
                }
                val tracks = loadCollectionTracks(collection, cached)
                if (_openCollection.value?.id == collection.id) _collectionTracks.value = tracks
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _messageIsError.value = true
                _message.value = e.message ?: "Could not load collection"
            } finally {
                if (_openCollection.value?.id == collection.id) _collectionLoading.value = false
            }
        }
    }

    private fun cachedCollection(collection: SearchCollection): CollectionTrackSnapshot? {
        val snapshot = collectionTrackMetadataStore.load(collection.id) ?: return null
        return snapshot.copy(tracks = snapshot.tracks.map { LibraryMetadataPolicy.clean(it).inCollection(collection) })
    }

    private suspend fun loadCollectionTracks(
        collection: SearchCollection,
        cachedSnapshot: CollectionTrackSnapshot? = null
    ): List<Track> = withContext(Dispatchers.IO) {
        val cached = cachedSnapshot ?: cachedCollection(collection)
        if (!collectionTrackMetadataStore.shouldRefresh(cached, System.currentTimeMillis())) {
            return@withContext cached?.tracks.orEmpty()
        }
        val deferred = collectionLoadsMutex.withLock {
            inFlightCollectionLoads[collection.id] ?: viewModelScope.async(Dispatchers.IO) {
                try {
                    val tracks = searchProvider.collectionTracks(collection)
                    if (tracks.isNotEmpty()) {
                        collectionTrackMetadataStore.save(
                            collection.id,
                            CollectionTrackSnapshot(System.currentTimeMillis(), tracks)
                        )
                        tracks
                    } else {
                        cached?.tracks.orEmpty()
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (cached == null) throw e
                    android.util.Log.w("OpenfyCollectionTracks", "Using cached tracks for ${collection.title}", e)
                    cached.tracks
                } finally {
                    withContext(NonCancellable) {
                        collectionLoadsMutex.withLock { inFlightCollectionLoads.remove(collection.id) }
                    }
                }
            }.also { inFlightCollectionLoads[collection.id] = it }
        }
        deferred.await()
    }

    fun dismissCollection() {
        collectionLoadJob?.cancel()
        collectionLoadJob = null
        _openCollection.value = null
        _collectionTracks.value = emptyList()
        _collectionLoading.value = false
    }

    fun closeCollection() = dismissCollection()

    fun loadArtistAlbums(artistName: String, forceRefresh: Boolean = false) {
        val key = artistName.trim().lowercase(Locale.ROOT)
        if (key.isBlank() || !artistAlbumCatalogRequests.add(key)) return

        viewModelScope.launch {
            _artistAlbumCatalogLoading.value = _artistAlbumCatalogLoading.value + key
            var cached: ArtistAlbumCatalogSnapshot? = null
            try {
                val loadedCached = withContext(Dispatchers.IO) { artistAlbumCatalogStore.load(artistName) }
                cached = loadedCached
                if (loadedCached != null) {
                    _artistAlbumCatalogs.value = _artistAlbumCatalogs.value + (key to loadedCached)
                }
                if (_offlineOnly.value || !artistAlbumCatalogStore.shouldRefresh(cached, System.currentTimeMillis(), forceRefresh)) {
                    return@launch
                }
                if (!hasInternetConnection()) {
                    // Keep any cached catalog on screen and report the failed refresh non-fatally.
                    _messageIsError.value = true
                    _message.value = "Couldn't refresh artist albums. Check your connection."
                    return@launch
                }

                val albums = withContext(Dispatchers.IO) {
                    searchProvider.artistAlbums(artistName, limit = 500)
                }
                if (albums.isEmpty()) {
                    android.util.Log.w("OpenfyArtistAlbums", "No usable albums found for $artistName; keeping cached catalog")
                    _messageIsError.value = true
                    _message.value = "Couldn't refresh artist albums. Check your connection."
                    return@launch
                }
                val snapshot = ArtistAlbumCatalogSnapshot(System.currentTimeMillis(), albums)
                withContext(Dispatchers.IO) { artistAlbumCatalogStore.save(artistName, snapshot) }
                _artistAlbumCatalogs.value = _artistAlbumCatalogs.value + (key to snapshot)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("OpenfyArtistAlbums", "Could not refresh albums for $artistName", e)
                _messageIsError.value = true
                _message.value = "Couldn't refresh artist albums. Check your connection."
            } finally {
                artistAlbumCatalogRequests.remove(key)
                _artistAlbumCatalogLoading.value = _artistAlbumCatalogLoading.value - key
            }
        }
    }

    fun preloadArtistArtwork(artistName: String) {
        val key = artistName.trim().lowercase(Locale.ROOT)
        if (key.isBlank() ||
            _artistArtworks.value.containsKey(key) ||
            key in failedArtistArtworks ||
            !artistArtworkRequests.add(key)
        ) return

        viewModelScope.launch {
            try {
                val cachedImage = withContext(Dispatchers.IO) {
                    artistArtworkRepository.cachedArtwork(artistName)
                }
                if (!cachedImage.isNullOrBlank()) {
                    _artistArtworks.value = _artistArtworks.value + (key to cachedImage)
                    return@launch
                }
                if (_offlineOnly.value) return@launch

                val artistImage = artistArtworkRepository.fetchAndCache(artistName)
                if (!artistImage.isNullOrBlank()) {
                    _artistArtworks.value = _artistArtworks.value + (key to artistImage)
                } else {
                    failedArtistArtworks.add(key)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failedArtistArtworks.add(key)
                android.util.Log.w("OpenfyArtistArtwork", "Could not load artist image for $artistName", e)
            } finally {
                artistArtworkRequests.remove(key)
            }
        }
    }

    fun playFavorites(shuffle: Boolean = false) {
        val request = playbackRequestGate.begin()
        playRequestJob?.cancel()
        playRequestJob = viewModelScope.launch {
            try {
                val tracks = withContext(Dispatchers.IO) { favoriteDao.allOnce().map { it.toTrack() } }
                startMixedPlayback(request, tracks, shuffle)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                playbackRequestGate.runIfLatest(request) {
                    _messageIsError.value = true
                    _message.value = e.message ?: "Could not play liked songs"
                }
            }
        }
    }

    fun playPlaylist(playlistId: String, shuffle: Boolean = false, startTrackId: String? = null) {
        val request = playbackRequestGate.begin()
        playRequestJob?.cancel()
        playRequestJob = viewModelScope.launch {
            try {
                val tracks = withContext(Dispatchers.IO) {
                    val localById = dao.allOnce().associateBy { it.id }
                    playlistDao.tracksOnce(playlistId).map { item ->
                        val track = item.toTrack()
                        val liveLocal = track.localPath?.takeIf { File(it).exists() }
                            ?: localById[track.id]?.localPath?.takeIf { File(it).exists() }
                        track.copy(localPath = liveLocal)
                    }
                }
                startMixedWithStart(request, tracks, shuffle, startTrackId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                playbackRequestGate.runIfLatest(request) {
                    _messageIsError.value = true
                    _message.value = e.message ?: "Could not play playlist"
                }
            }
        }
    }

    fun playArtist(artistName: String, shuffle: Boolean = false, startTrackId: String? = null) {
        val request = playbackRequestGate.begin()
        playRequestJob?.cancel()
        playRequestJob = viewModelScope.launch {
            try {
                val tracks = withContext(Dispatchers.IO) {
                    val artistKey = LibraryGroupingPolicy.artistKey(artistName)
                    dao.allOnce().filter { LibraryGroupingPolicy.artistKey(it.artist) == artistKey }.map { it.toTrack() }
                }
                val ordered = buildRadioOrder(tracks, startTrackId, shuffle)
                if (ordered.tracks.isEmpty()) return@launch
                var isLatest = false
                playbackRequestGate.runIfLatest(request) {
                    isLatest = true
                    PlayerController.setGlobalShuffle(false)
                    resetGlobalShuffle()
                    radioSession = RadioSession("artist:$artistName", ordered.tracks, ordered.albums, ordered.startAlbum)
                }
                if (isLatest) {
                    startMixedWithStart(request, ordered.tracks, false, startTrackId, preserveRadio = true)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                playbackRequestGate.runIfLatest(request) {
                    _messageIsError.value = true
                    _message.value = e.message ?: "Could not play artist"
                }
            }
        }
    }

    fun playArtistAlbum(
        artistName: String,
        albumName: String,
        shuffle: Boolean = false,
        startTrackId: String? = null
    ) {
        val request = playbackRequestGate.begin()
        playRequestJob?.cancel()
        playRequestJob = viewModelScope.launch {
            try {
                val tracks = withContext(Dispatchers.IO) {
                    val artistKey = LibraryGroupingPolicy.artistKey(artistName)
                    val albumKey = LibraryGroupingPolicy.albumKey(artistName, albumName)
                    dao.allOnce()
                        .filter { LibraryGroupingPolicy.artistKey(it.artist) == artistKey && LibraryGroupingPolicy.albumKey(it) == albumKey }
                        .map { it.toTrack() }
                }
                startMixedWithStart(request, tracks, shuffle, startTrackId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                playbackRequestGate.runIfLatest(request) {
                    _messageIsError.value = true
                    _message.value = e.message ?: "Could not play album"
                }
            }
        }
    }

    fun playGenre(genreName: String, shuffle: Boolean = false, startTrackId: String? = null) {
        val request = playbackRequestGate.begin()
        playRequestJob?.cancel()
        playRequestJob = viewModelScope.launch {
            try {
                val tracks = withContext(Dispatchers.IO) {
                    dao.allOnce()
                        .filter { it.genre.equals(genreName, ignoreCase = true) }
                        .map { it.toTrack() }
                }
                val ordered = buildRadioOrder(tracks, startTrackId, shuffle)
                if (ordered.tracks.isEmpty()) return@launch
                var isLatest = false
                playbackRequestGate.runIfLatest(request) {
                    isLatest = true
                    PlayerController.setGlobalShuffle(false)
                    resetGlobalShuffle()
                    radioSession = RadioSession("genre:$genreName", ordered.tracks, ordered.albums, ordered.startAlbum)
                }
                if (isLatest) {
                    startMixedWithStart(request, ordered.tracks, false, startTrackId, preserveRadio = true)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                playbackRequestGate.runIfLatest(request) {
                    _messageIsError.value = true
                    _message.value = e.message ?: "Could not play genre"
                }
            }
        }
    }

    fun currentShuffleMode(): Boolean = PlayerController.shuffle.value

    /** Turns global shuffle on/off; enabling it changes the upcoming songs, not the current one. */
    fun toggleGlobalShuffle(force: Boolean? = null) {
        val enabled = force ?: !PlayerController.globalShuffle.value
        PlayerController.setGlobalShuffle(enabled)
        if (enabled) {
            radioSession = null
            songRadioActive = false
        }
        if (!enabled) {
            resetGlobalShuffle()
            return
        }
        globalShufflePrepJob?.cancel()
        globalShufflePrepJob = viewModelScope.launch {
            prepareGlobalShufflePool(PlayerController.currentTrack.value, restart = true)
            ensureGlobalShuffleNext(PlayerController.currentTrack.value)
        }
    }

    /** Keeps one run pool until every song in it has been heard once. */
    private suspend fun prepareGlobalShufflePool(current: Track?, restart: Boolean) {
        val libraryTracks = withContext(Dispatchers.IO) { dao.allOnce() }
        val poolIds = globalShufflePool.map { it.id }.toSet()
        val continueRun = !restart && globalShufflePool.isNotEmpty() && (current == null || current.id in poolIds)
        if (!continueRun) {
            val playlists = withContext(Dispatchers.IO) { playlistDao.playlistsOnce() }
            val playlistTracks = playlists.map { playlist ->
                withContext(Dispatchers.IO) { playlistDao.tracksOnce(playlist.id).map { it.toTrack() } }
            }
            val containers = mutableListOf<List<Track>>()
            if (current != null) {
                playlistTracks.filter { tracks -> tracks.any { it.id == current.id } }
                    .forEach { containers += it }
                if (activeOnlineCollectionTracks.any { it.id == current.id }) {
                    containers += activeOnlineCollectionTracks
                }
                val genre = current.genre?.takeIf { it.isNotBlank() }
                if (genre != null) {
                    val sameGenre = libraryTracks.filter { track -> track.genre.equals(genre, ignoreCase = true) }
                        .map { it.toTrack() }
                    if (sameGenre.isNotEmpty()) containers += sameGenre
                    playlistTracks.filter { tracks -> tracks.any { track -> track.genre?.equals(genre, ignoreCase = true) == true } }
                        .forEach { containers += it }
                }
            }
            if (containers.isEmpty()) containers += listOf(libraryTracks.map { it.toTrack() })
            globalShufflePool = containers.flatten().distinctBy { it.id }
            globalShufflePlayed.clear()
        }
        current?.let { globalShufflePlayed += it.id }
    }

    /** Picks a global-shuffle song and resolves a playable URI and optional MIME type for it. */
    private suspend fun pickGlobalShuffle(current: Track?, restart: Boolean): Triple<Track, String, String?>? =
        globalShuffleMutex.withLock {
            prepareGlobalShufflePool(current, restart)
            val avoided = recentlyAvoided()
            val remaining = globalShufflePool.filter { it.id !in globalShufflePlayed && it.id !in avoided }
            if (remaining.isEmpty() && globalShufflePool.isNotEmpty()) {
                globalShufflePlayed.clear()
                current?.let { globalShufflePlayed += it.id }
            }
            var available = globalShufflePool.filter { it.id !in globalShufflePlayed && it.id !in avoided }
            if (available.isEmpty()) available = globalShufflePool.filter { it.id !in globalShufflePlayed }
            val availableIds = available.map { it.id }.toSet()
            val playlists = withContext(Dispatchers.IO) { playlistDao.playlistsOnce() }
            val candidates = if (available.isEmpty()) {
                available
            } else {
                val containers = playlists.mapNotNull { playlist ->
                    val tracks = withContext(Dispatchers.IO) { playlistDao.tracksOnce(playlist.id).map { it.toTrack() } }
                    val unheard = tracks.filter { it.id in availableIds }
                    unheard.takeIf { it.isNotEmpty() }
                }
                (containers.randomOrNull() ?: available).filter { it.id in availableIds }
            }
            val choice = candidates.randomOrNull() ?: return@withLock null
            val playable = resolveDeferredTrack(choice) ?: return@withLock null
            val resolved = resolveTrackStream(playable) ?: return@withLock null
            globalShufflePlayed += choice.id
            globalShufflePlayed += playable.id
            Triple(playable, resolved.first, resolved.second)
        }

    /**
     * Global shuffle: pick a random song not heard in this run from a random
     * playlist containing the current song. The run keeps the same pool until
     * every song has been played once; only then does it start a new cycle.
     */
    fun playGlobalShuffle(
        current: Track? = PlayerController.currentTrack.value,
        restart: Boolean = false,
        insertNext: Boolean = false,
        playInserted: Boolean = false
    ) {
        val request = playbackRequestGate.begin()
        playRequestJob?.cancel()
        globalShufflePrepJob?.cancel()
        playRequestJob = viewModelScope.launch {
            try {
                performGlobalShuffle(request, current, restart, insertNext, playInserted)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                playbackRequestGate.runIfLatest(request) {
                    _messageIsError.value = true
                    _message.value = e.message ?: "Global shuffle failed"
                }
            }
        }
    }

    private suspend fun performGlobalShuffle(
        request: Long,
        current: Track?,
        restart: Boolean,
        insertNext: Boolean,
        playInserted: Boolean
    ) {
        globalShufflePrepJob?.cancel()
        val picked = pickGlobalShuffle(current, restart) ?: return
        playbackRequestGate.runIfLatest(request) {
            globalPreparedNextIds += picked.first.id
            when {
                insertNext && playInserted -> PlayerController.playNext(picked.first, picked.second, picked.third)
                insertNext -> PlayerController.replaceNext(picked.first, picked.second, picked.third)
                else -> {
                    val mimes = picked.third?.let { mapOf(picked.first.id to it) }.orEmpty()
                    PlayerController.playTracks(
                        listOf(picked.first),
                        mapOf(picked.first.id to picked.second),
                        mimeTypesById = mimes
                    )
                }
            }
        }
    }

    /** Keeps the next queue item globally shuffled while the mode is active. */
    private suspend fun ensureGlobalShuffleNext(current: Track?) {
        if (current == null) return
        val nextIndex = PlayerController.currentIndex.value + 1
        val existing = PlayerController.queueItems.value.getOrNull(nextIndex)
        if (existing != null && existing.id in PlayerController.userQueuedIds.value) return
        if (existing != null && existing.id in globalPreparedNextIds && existing.id != current.id) return
        val picked = pickGlobalShuffle(current, restart = false) ?: return
        // Re-check state after async resolution so stale results never overwrite a newer mode or user queue.
        if (!PlayerController.globalShuffle.value) return
        if (PlayerController.currentTrack.value?.id != current.id) return
        val updatedNext = PlayerController.queueItems.value.getOrNull(PlayerController.currentIndex.value + 1)
        if (updatedNext != null && updatedNext.id in PlayerController.userQueuedIds.value) return
        PlayerController.replaceNext(picked.first, picked.second, picked.third)
        globalPreparedNextIds += picked.first.id
    }

    private fun recentlyAvoided(): Set<String> =
        PlayerController.recentHistoryIds() + PlayerController.recentSkippedIds()

    private suspend fun resolveTrackStream(
        track: Track,
        forceRefresh: Boolean = false
    ): Pair<String, String?>? {
        val local = withContext(Dispatchers.IO) { findLocalTrack(track)?.localPath }
        if (!local.isNullOrBlank()) return local to null
        if (_offlineOnly.value) return null
        return withContext(Dispatchers.IO) {
            try {
                val resolved = downloads.resolveStream(track, forceRefresh = forceRefresh)
                resolved.url to resolved.mimeType
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
    }

    fun playNextInQueue(track: Track) {
        viewModelScope.launch {
            queueActionMutex.withLock {
                try {
                    val playable = resolveDeferredTrack(track)
                    val resolved = playable?.let { resolveTrackStream(it) }
                    if (playable == null || resolved == null || resolved.first.isBlank()) {
                        _messageIsError.value = true
                        _message.value = if (_offlineOnly.value) {
                            "Offline only is on. This song is not downloaded."
                        } else {
                            "Could not queue this song."
                        }
                        return@withLock
                    }
                    if (PlayerController.queueItems.value.isEmpty() || PlayerController.currentIndex.value < 0) {
                        val mimes = resolved.second?.let { mapOf(playable.id to it) }.orEmpty()
                        PlayerController.playTracks(
                            listOf(playable),
                            mapOf(playable.id to resolved.first),
                            mimeTypesById = mimes
                        )
                    } else {
                        val added = PlayerController.addToQueue(playable, resolvedUri = resolved.first, mimeType = resolved.second)
                        if (!added) {
                            _messageIsError.value = true
                            _message.value = "Could not queue this song."
                            return@withLock
                        }
                        val from = PlayerController.queueItems.value.lastIndex
                        val target = (PlayerController.currentIndex.value + 1).coerceIn(0, from)
                        if (from > target) {
                            PlayerController.moveQueueItem(from, target)
                        }
                    }
                    _messageIsError.value = false
                    _message.value = "Playing \"${playable.displayTitle}\" next"
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    _messageIsError.value = true
                    _message.value = e.message ?: "Could not queue song"
                }
            }
        }
    }

    fun enqueueTrack(track: Track) {
        viewModelScope.launch {
            queueActionMutex.withLock {
                try {
                    val playable = resolveDeferredTrack(track)
                    val resolved = playable?.let { resolveTrackStream(it) }
                    if (playable == null || resolved == null || resolved.first.isBlank()) {
                        _messageIsError.value = true
                        _message.value = if (_offlineOnly.value) {
                            "Offline only is on. This song is not downloaded."
                        } else {
                            "Could not queue this song."
                        }
                        return@withLock
                    }
                    if (PlayerController.queueItems.value.isEmpty() || PlayerController.currentIndex.value < 0) {
                        val mimes = resolved.second?.let { mapOf(playable.id to it) }.orEmpty()
                        PlayerController.playTracks(
                            listOf(playable),
                            mapOf(playable.id to resolved.first),
                            mimeTypesById = mimes
                        )
                    } else {
                        val added = PlayerController.addToQueue(playable, resolvedUri = resolved.first, mimeType = resolved.second)
                        if (!added) {
                            _messageIsError.value = true
                            _message.value = "Could not queue this song."
                            return@withLock
                        }
                    }
                    _messageIsError.value = false
                    _message.value = "Added \"${playable.displayTitle}\" to queue"
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    _messageIsError.value = true
                    _message.value = e.message ?: "Could not queue song"
                }
            }
        }
    }

    private suspend fun playSessionTrack(request: Long, track: Track): Boolean {
        var playedFromQueue = false
        playbackRequestGate.runIfLatest(request) {
            playedFromQueue = PlayerController.playQueuedTrack(track.id)
        }
        if (playedFromQueue) return true
        val playable = resolveDeferredTrack(track) ?: return false
        val resolved = resolveTrackStream(playable) ?: return false
        return playbackRequestGate.runIfLatest(request) {
            PlayerController.playNext(playable, resolved.first, resolved.second)
        }
    }

    /** Advances an artist/genre radio within its own collection and album order. */
    private suspend fun playRadioNext(request: Long, current: Track): Boolean {
        val session = radioSession ?: return false
        val recent = recentlyAvoided()
        val album = session.currentAlbum ?: session.albums.firstOrNull() ?: return false

        var index = session.position + 1
        while (index in session.tracks.indices) {
            val track = session.tracks[index]
            if (trackAlbum(track) == album && track.id != current.id && track.id !in recent) {
                if (playSessionTrack(request, track)) return true
            }
            index++
        }

        if (PlayerController.repeat.value) {
            session.played.clear()
            session.albumIndex = 0
            session.position = -1
            val first = session.tracks.firstOrNull() ?: return false
            return playSessionTrack(request, first)
        }

        while (session.albumIndex < session.albums.lastIndex) {
            session.albumIndex++
            val nextAlbum = session.currentAlbum ?: break
            val candidate = session.tracks.firstOrNull {
                trackAlbum(it) == nextAlbum && it.id !in session.played && it.id !in recent && it.id != current.id
            } ?: continue
            if (playSessionTrack(request, candidate)) return true
        }
        return false
    }

    /** Ends a radio run by turning global shuffle on and playing from its pool. */
    private suspend fun switchToGlobalShuffle(request: Long, current: Track) {
        val picked = pickGlobalShuffle(current, restart = true) ?: return
        playbackRequestGate.runIfLatest(request) {
            radioSession = null
            resetGlobalShuffle()
            PlayerController.setGlobalShuffle(true)
            globalPreparedNextIds += picked.first.id
            if (!PlayerController.playQueuedTrack(picked.first.id)) {
                PlayerController.playNext(picked.first, picked.second, picked.third)
            }
        }
    }

    private suspend fun playSmartNext(request: Long, current: Track) {
        try {
            if (radioSession != null) {
                if (playRadioNext(request, current)) return
                switchToGlobalShuffle(request, current)
                return
            }
            if (PlaybackModePolicy.usesGlobalRecommendation(
                    globalShuffle = PlayerController.globalShuffle.value,
                    localShuffle = PlayerController.shuffle.value
                )
            ) {
                performGlobalShuffle(request, current, restart = false, insertNext = true, playInserted = true)
                return
            }
            if (songRadioActive) {
                val start = activeOnlineCollectionTracks.indexOfFirst { it.id == current.id }
                if (start < 0) return
                for (candidate in activeOnlineCollectionTracks.drop(start + 1)) {
                    val playable = resolveDeferredTrack(candidate) ?: continue
                    val resolved = resolveTrackStream(playable) ?: continue
                    playbackRequestGate.runIfLatest(request) {
                        activeOnlineCollectionTracks = activeOnlineCollectionTracks.map {
                            if (it.id == candidate.id) playable else it
                        }
                        PlayerController.playNext(playable, resolved.first, resolved.second)
                    }
                    return
                }
                playbackRequestGate.runIfLatest(request) {
                    // The resolved radio is now entirely in the player queue.
                    activeOnlineCollectionTracks = emptyList()
                    PlayerController.setOnlineCollectionPlayback(false)
                    if (PlayerController.repeat.value) {
                        PlayerController.queueItems.value.firstOrNull()?.let { PlayerController.playQueuedTrack(it.id) }
                    }
                }
                return
            }
            // Local shuffle is handled by ExoPlayer's shuffled queue; only global shuffle
            // replaces the exhausted queue with cross-collection recommendations here.
            val onlineNext = OnlineCollectionPlaybackPolicy.nextSequentialTrack(
                tracks = activeOnlineCollectionTracks,
                currentTrackId = current.id,
                repeatEnabled = PlayerController.repeat.value
            )
            if (onlineNext != null) {
                val playableNext = resolveDeferredTrack(onlineNext)
                val resolved = playableNext?.let { resolveTrackStream(it) }
                if (playableNext != null && resolved != null) {
                    playbackRequestGate.runIfLatest(request) {
                        if (playableNext.id != onlineNext.id) {
                            activeOnlineCollectionTracks = activeOnlineCollectionTracks.map { item ->
                                if (item.id == onlineNext.id) playableNext else item
                            }
                        }
                        PlayerController.playNext(playableNext, resolved.first, resolved.second)
                    }
                    return
                }
            }
            val recent = recentlyAvoided()
            val locals = withContext(Dispatchers.IO) { dao.allOnce() }
            val playlists = withContext(Dispatchers.IO) { playlistDao.playlistsOnce() }
            val scope = PlayerController.recommendationScope.value
            val containers = mutableListOf<List<Track>>()
            for (playlist in playlists) {
                val tracks = withContext(Dispatchers.IO) { playlistDao.tracksOnce(playlist.id).map { it.toTrack() } }
                if (scope == RecommendationScope.SAME_COLLECTION) {
                    if (tracks.any { it.id == current.id }) containers += tracks
                } else {
                    containers += tracks
                }
            }
            locals.groupBy(LibraryGroupingPolicy::albumKey).values.forEach { group ->
                val tracks = group.map { it.toTrack() }
                if (scope == RecommendationScope.SAME_COLLECTION) {
                    if (tracks.any { it.id == current.id }) containers += tracks
                } else {
                    containers += tracks
                }
            }
            locals.groupBy { LibraryGroupingPolicy.artistKey(it.artist) }.values.forEach { group ->
                val tracks = group.map { it.toTrack() }
                if (scope == RecommendationScope.SAME_COLLECTION) {
                    if (tracks.any { it.id == current.id }) containers += tracks
                } else {
                    containers += tracks
                }
            }
            if (containers.isEmpty()) containers += listOf(locals.map { it.toTrack() })
            val pool = containers.randomOrNull().orEmpty()
                .filter { it.id != current.id && it.id !in recent }
                .shuffled()
            for (candidate in pool) {
                val playable = resolveDeferredTrack(candidate) ?: continue
                val resolved = resolveTrackStream(playable) ?: continue
                playbackRequestGate.runIfLatest(request) {
                    PlayerController.playNext(playable, resolved.first, resolved.second)
                }
                return
            }
            switchToGlobalShuffle(request, current)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            playbackRequestGate.runIfLatest(request) {
                _messageIsError.value = true
                _message.value = e.message ?: "Could not advance playback"
            }
        }
    }

    /** Shuffle that cycles every song once before any song can repeat. */
    private fun shuffledWithoutRepeats(tracks: List<Track>): List<Track> {
        if (tracks.size <= 1) return tracks
        return tracks.distinctBy { it.id }.shuffled()
    }

    // ---------------- Downloads ----------------

    fun downloadCollection(collection: SearchCollection) {
        viewModelScope.launch {
            if (!ensureDownloadNetworkAllowed()) return@launch
            try {
                val rawTracks = loadCollectionTracks(collection)
                val tracks = resolveCollectionPlayableTracks(rawTracks)
                if (tracks.isEmpty()) {
                    _messageIsError.value = true
                    _message.value = "No songs to download."
                    return@launch
                }
                downloadTracks("Download ${collection.title}", tracks)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _messageIsError.value = true
                _message.value = DownloadFailurePolicy.reasonFor(e)
            }
        }
    }

    fun downloadSelected() {
        val tracks = _items.value.filter { it.key in _selected.value }.mapNotNull { it.track }
        if (tracks.isNotEmpty()) downloadTracks("Selected songs", tracks)
    }

    fun downloadTrack(track: Track) = downloadTracks("Download", listOf(track))

    fun downloadOnlineAlbumTrack(track: Track) {
        viewModelScope.launch {
            if (!ensureDownloadNetworkAllowed()) return@launch
            try {
                val playable = resolveDeferredTrack(track)
                if (playable == null) {
                    _messageIsError.value = true
                    _message.value = "Couldn't find a playable version of \"${track.displayTitle}\"."
                    return@launch
                }
                downloadTracks("Download", listOf(playable))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _messageIsError.value = true
                _message.value = DownloadFailurePolicy.reasonFor(e)
            }
        }
    }

    /**
     * Loads the full online tracklist for a downloaded album so missing songs can be
     * shown dimmed in the album sheet without adding them to the automatic queue.
     * Cache-first (7-day TTL); skips network calls when Offline only or Low Data mode is on.
     */
    fun loadAlbumCatalogTracks(artistName: String, albumTitle: String, fallbackArtwork: String? = null) {
        val cleanArtist = artistName.trim()
        val cleanAlbum = albumTitle.trim()
        if (HomeFeedPolicy.isPlaceholderName(cleanArtist) || HomeFeedPolicy.isPlaceholderName(cleanAlbum)) {
            return
        }
        val key = AlbumTrackMergePolicy.albumKey(cleanArtist, cleanAlbum)
        if (_albumCatalogTracks.value.containsKey(key) || !inFlightAlbumCatalogKeys.add(key)) {
            return
        }
        viewModelScope.launch {
            try {
                val cachedArtistCatalog = withContext(Dispatchers.IO) {
                    artistAlbumCatalogStore.load(cleanArtist)
                }
                var matchingAlbum = cachedArtistCatalog?.albums?.firstOrNull {
                    ArtistAlbumCatalogPolicy.sameAlbumTitle(it.title, cleanAlbum)
                }
                if (matchingAlbum != null) {
                    val cachedTracks = withContext(Dispatchers.IO) {
                        cachedCollection(matchingAlbum!!)
                    }
                    if (cachedTracks != null && cachedTracks.tracks.isNotEmpty()) {
                        _albumCatalogTracks.value = _albumCatalogTracks.value + (key to cachedTracks.tracks)
                    }
                }
                if (_offlineOnly.value || isDataSaverActive()) return@launch
                // Cache-first: if we already populated cached tracks, stay silent; offline
                // or failed refreshes must never disrupt the downloaded-only view.
                if (!hasInternetConnection()) return@launch

                if (matchingAlbum == null) {
                    val freshAlbums = withContext(Dispatchers.IO) {
                        searchProvider.artistAlbums(cleanArtist, 500)
                    }
                    if (freshAlbums.isNotEmpty()) {
                        val snapshot = ArtistAlbumCatalogSnapshot(System.currentTimeMillis(), freshAlbums)
                        withContext(Dispatchers.IO) { artistAlbumCatalogStore.save(cleanArtist, snapshot) }
                        _artistAlbumCatalogs.value = _artistAlbumCatalogs.value +
                            (cleanArtist.lowercase(Locale.ROOT) to snapshot)
                        matchingAlbum = freshAlbums.firstOrNull {
                            ArtistAlbumCatalogPolicy.sameAlbumTitle(it.title, cleanAlbum)
                        }
                    }
                }
                val albumCollection = matchingAlbum?.let {
                    if (it.thumbnailUrl.isNullOrBlank() && !fallbackArtwork.isNullOrBlank()) {
                        it.copy(thumbnailUrl = fallbackArtwork)
                    } else {
                        it
                    }
                }
                if (albumCollection == null) {
                    if (!_albumCatalogTracks.value.containsKey(key)) {
                        _messageIsError.value = true
                        _message.value = "Couldn't load album tracks. Check your connection."
                    }
                    return@launch
                }
                val tracks = loadCollectionTracks(albumCollection)
                if (tracks.isNotEmpty()) {
                    _albumCatalogTracks.value = _albumCatalogTracks.value + (key to tracks)
                } else if (!_albumCatalogTracks.value.containsKey(key)) {
                    _messageIsError.value = true
                    _message.value = "Couldn't load album tracks. Check your connection."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w(
                    "OpenfyAlbumCatalog",
                    "Could not load album tracks for $cleanArtist / $cleanAlbum",
                    e
                )
                if (!_albumCatalogTracks.value.containsKey(key)) {
                    _messageIsError.value = true
                    _message.value = "Couldn't load album tracks. Check your connection."
                }
            } finally {
                inFlightAlbumCatalogKeys.remove(key)
            }
        }
    }

    fun downloadMissingTracks(tracks: List<Track>, label: String) {
        if (tracks.isEmpty()) return
        viewModelScope.launch {
            if (!ensureDownloadNetworkAllowed()) return@launch
            val downloadedIds = withContext(Dispatchers.IO) {
                dao.allOnce()
                    .filter { it.localPath.isNotBlank() && File(it.localPath).exists() }
                    .mapTo(mutableSetOf()) { it.id }
            }
            val activeQueueIds = DownloadQueueManager.queue.value
                .filter { DuplicateDownloadPolicy.isActiveQueueItem(it, DownloadQueueManager::isRetryPending) }
                .mapTo(mutableSetOf()) { it.trackId }
            val missing = tracks.filter { track ->
                track.id !in downloadedIds &&
                    track.id !in activeQueueIds &&
                    (!track.sourceUrl.isNullOrBlank() || DeferredTrackResolutionPolicy.requiresResolution(track))
            }
            if (missing.isEmpty()) {
                _messageIsError.value = false
                _message.value = "No downloadable missing songs in $label."
                return@launch
            }
            downloadTracks(label, missing)
        }
    }

    private fun downloadTracks(label: String, tracks: List<Track>) {
        viewModelScope.launch {
            if (!ensureDownloadNetworkAllowed()) return@launch
            val known = withContext(Dispatchers.IO) { dao.allOnce() }
            val existing = DuplicateDownloadPolicy.existingRecords(
                library = known,
                queue = DownloadQueueManager.queue.value,
                isRetryPending = DownloadQueueManager::isRetryPending
            )
            val duplicates = DuplicateDownloadPolicy.findDuplicateTitles(tracks, existing)
            if (duplicates.isNotEmpty() && _duplicateChoice.value == DuplicateChoice.ASK) {
                _duplicatePrompt.value = DuplicatePrompt(label, tracks, duplicates)
                return@launch
            }
            runDownloads(label, tracks, if (_duplicateChoice.value == DuplicateChoice.ASK) null else _duplicateChoice.value, known)
        }
    }

    fun setDuplicateChoice(choice: DuplicateChoice) {
        _duplicateChoice.value = choice
        prefs.edit().putString(KEY_DUPLICATE_CHOICE, choice.name).apply()
    }

    fun resolveDuplicateChoice(choice: DuplicateChoice, remember: Boolean) {
        val prompt = _duplicatePrompt.value ?: return
        _duplicatePrompt.value = null
        if (remember) setDuplicateChoice(choice)
        viewModelScope.launch {
            if (!ensureDownloadNetworkAllowed()) return@launch
            val known = withContext(Dispatchers.IO) { dao.allOnce() }
            runDownloads(prompt.label, prompt.tracks, choice, known)
        }
    }

    fun cancelDuplicatePrompt() { _duplicatePrompt.value = null }

    private suspend fun runDownloads(
        label: String,
        tracks: List<Track>,
        duplicateChoice: DuplicateChoice?,
        initial: List<DownloadedTrackEntity>
    ) {
        if (!ensureDownloadNetworkAllowed()) return
        val existing = DuplicateDownloadPolicy.existingRecords(
            library = initial,
            queue = DownloadQueueManager.queue.value,
            isRetryPending = DownloadQueueManager::isRetryPending
        )
        val plan = DuplicateDownloadPolicy.resolve(tracks, existing, duplicateChoice)
        if (plan.toRemove.isNotEmpty()) {
            withContext(Dispatchers.IO) {
                for (entity in plan.toRemove) downloads.remove(entity)
            }
        }
        val toDownload = plan.toDownload
        val skipped = plan.skippedCount
        if (toDownload.isNotEmpty()) {
            DownloadQueueManager.enqueue(getApplication(), toDownload)
            toDownload.map { it.displayArtist.trim() }
                .filter { it.isNotBlank() }
                .distinctBy { it.lowercase(Locale.ROOT) }
                .forEach(::loadArtistAlbums)
            _messageIsError.value = false
            _message.value = "Downloading ${UiTextPolicy.songs(toDownload.size)} from $label" +
                if (skipped > 0) " ($skipped skipped)" else ""
        } else {
            _messageIsError.value = skipped > 0
            _message.value = if (skipped > 0) "All selected songs were skipped." else "Nothing to download."
        }
    }

    fun cancelDownload(id: String) = DownloadQueueManager.cancel(id)
    fun retryDownload(id: String) = DownloadQueueManager.retry(id)
    fun dismissDownload(id: String) = DownloadQueueManager.dismiss(id)
    fun cancelAllDownloads() = DownloadQueueManager.cancelAll()
    fun clearFinishedDownloads() = DownloadQueueManager.clearFinished()

    // ---------------- Favorites ----------------

    fun toggleFavorite(id: String) {
        viewModelScope.launch {
            val track = favoriteDao.find(id)?.toTrack() ?: dao.find(id)?.toTrack() ?: return@launch
            setFavoriteInternal(track)
        }
    }

    fun toggleFavorite(track: Track) {
        viewModelScope.launch { setFavoriteInternal(track) }
    }

    fun toggleFavoriteTracks(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        viewModelScope.launch {
            val ids = tracks.map { it.id }.toSet()
            val existing = withContext(Dispatchers.IO) { favoriteDao.ids().first().toSet() }
            val allFavorite = ids.all { it in existing }
            for (track in tracks) {
                val isFavorite = track.id in existing
                if (allFavorite && isFavorite) {
                    withContext(Dispatchers.IO) {
                        favoriteDao.delete(track.id)
                        dao.setFavorite(track.id, false)
                    }
                } else if (!allFavorite && !isFavorite) {
                    withContext(Dispatchers.IO) {
                        favoriteDao.upsert(track.toFavoriteEntity())
                        dao.setFavorite(track.id, true)
                    }
                }
            }
        }
    }

    private suspend fun setFavoriteInternal(track: Track) {
        val isFavorite = withContext(Dispatchers.IO) { favoriteDao.find(track.id) != null }
        withContext(Dispatchers.IO) {
            if (isFavorite) favoriteDao.delete(track.id) else favoriteDao.upsert(track.toFavoriteEntity())
            if (dao.find(track.id) != null) dao.setFavorite(track.id, !isFavorite)
        }
    }

    // ---------------- Library ----------------

    fun addLibrarySelection(ids: List<String>) { _selectedLibrary.value = _selectedLibrary.value + ids }
    fun removeLibrarySelection(ids: List<String>) { _selectedLibrary.value = _selectedLibrary.value - ids.toSet() }
    fun toggleLibrarySelected(id: String) {
        _selectedLibrary.value = if (id in _selectedLibrary.value) _selectedLibrary.value - id else _selectedLibrary.value + id
    }
    fun clearLibrarySelection() { _selectedLibrary.value = emptySet() }
    fun selectAllLibrary(ids: List<String>) {
        _selectedLibrary.value = if (ids.isNotEmpty() && _selectedLibrary.value.containsAll(ids)) emptySet() else ids.toSet()
    }
    fun selectPlaylistTracks(playlistId: String) {
        viewModelScope.launch {
            addLibrarySelection(withContext(Dispatchers.IO) { playlistDao.tracksOnce(playlistId).map { it.trackId } })
        }
    }
    fun addSelectedLibraryToPlaylist(playlistId: String) {
        val ids = _selectedLibrary.value.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            val added = playlistMutationMutex.withLock {
                withContext(Dispatchers.IO) {
                    val before = playlistDao.tracksOnce(playlistId).size
                    playlistDao.addTracks(playlistId, ids)
                    val after = playlistDao.tracksOnce(playlistId).size
                    (after - before).coerceAtLeast(0)
                }
            }
            _selectedLibrary.value = emptySet()
            _messageIsError.value = false
            _message.value = if (added > 0) {
                "Added $added song${if (added == 1) "" else "s"} to playlist."
            } else {
                "Selected songs are already in this playlist."
            }
        }
    }

    fun deleteSelectedLibrary() {
        viewModelScope.launch {
            val ids = _selectedLibrary.value
            val tracks = withContext(Dispatchers.IO) { dao.allOnce().filter { it.id in ids } }
            PlayerController.removeTrackIdsFromQueue(tracks.mapTo(mutableSetOf()) { it.id })
            withContext(Dispatchers.IO) { tracks.forEach { downloads.remove(it) } }
            _selectedLibrary.value = emptySet()
            _messageIsError.value = false
            _message.value = "Deleted ${tracks.size} songs."
        }
    }
    fun delete(track: DownloadedTrackEntity) {
        viewModelScope.launch {
            PlayerController.removeTrackIdsFromQueue(setOf(track.id))
            withContext(Dispatchers.IO) { downloads.remove(track) }
        }
    }

    fun deleteCurrentTrack(track: Track) {
        viewModelScope.launch {
            val entity = withContext(Dispatchers.IO) { dao.find(track.id) } ?: return@launch
            val currentIndex = PlayerController.queueItems.value.indexOfFirst { it.id == track.id }
            if (currentIndex >= 0) {
                PlayerController.removeFromQueue(currentIndex)
            }
            withContext(Dispatchers.IO) { downloads.remove(entity) }
            _messageIsError.value = false
            _message.value = "Deleted \"${track.displayTitle}\" from device"
        }
    }
    fun saveTrackDetails(track: DownloadedTrackEntity) {
        viewModelScope.launch {
            val updated = db.withTransaction {
                val current = dao.find(track.id) ?: return@withTransaction false
                val metadataDao = db.libraryMetadataDao()
                if (current.title != track.title || current.artist != track.artist || current.album != track.album) {
                    metadataDao.protectManualCredits(LibraryMetadataOverrideEntity(track.id))
                }
                metadataDao.updateCredit(track.toTrack())
                dao.setGenre(track.id, track.genre)
                true
            }
            if (updated) PlayerController.refreshCredits(listOf(track.toTrack()))
        }
    }

    // ---------------- Playlists ----------------

    fun createPlaylist(name: String, onCreated: (String) -> Unit = {}) {
        viewModelScope.launch {
            val id = UUID.randomUUID().toString()
            withContext(Dispatchers.IO) { playlistDao.create(PlaylistEntity(id, name.trim().ifBlank { "New playlist" })) }
            onCreated(id)
        }
    }
    fun deletePlaylist(playlistId: String) {
        viewModelScope.launch {
            playlistMutationMutex.withLock {
                withContext(Dispatchers.IO) { playlistDao.deleteWithTracks(playlistId) }
            }
        }
    }
    fun renamePlaylist(playlistId: String, name: String) {
        val trimmed = name.trim()
        if (trimmed.isBlank()) return
        viewModelScope.launch {
            playlistMutationMutex.withLock {
                withContext(Dispatchers.IO) { playlistDao.rename(playlistId, trimmed) }
            }
        }
    }
    fun movePlaylistTrack(playlistId: String, fromIndex: Int, toIndex: Int) {
        viewModelScope.launch {
            playlistMutationMutex.withLock {
                withContext(Dispatchers.IO) {
                    val current = playlistDao.tracksOnce(playlistId)
                    if (fromIndex !in current.indices) return@withContext
                    val target = toIndex.coerceIn(0, current.lastIndex)
                    if (fromIndex == target) return@withContext
                    val reordered = QueueReorderPolicy.move(current, fromIndex, target)
                    playlistDao.updatePositions(playlistId, reordered.map { it.trackId })
                }
            }
        }
    }
    fun addTracksToPlaylist(playlistId: String, trackIds: List<String>) {
        if (trackIds.isEmpty()) return
        viewModelScope.launch {
            playlistMutationMutex.withLock {
                withContext(Dispatchers.IO) {
                    playlistDao.addTracks(playlistId, trackIds)
                }
            }
        }
    }
    @JvmName("addTrackItemsToPlaylist")
    fun addTracksToPlaylist(playlistId: String, tracks: List<Track>) {
        if (tracks.isEmpty()) return
        viewModelScope.launch {
            playlistMutationMutex.withLock {
                withContext(Dispatchers.IO) {
                    val entities = tracks.mapIndexed { idx, track ->
                        PlaylistTrackEntity(
                            playlistId = playlistId,
                            trackId = track.id,
                            title = track.displayTitle,
                            artist = track.displayArtist,
                            album = track.album,
                            durationSeconds = track.durationSeconds,
                            thumbnailUrl = track.thumbnailUrl,
                            sourceUrl = track.sourceUrl,
                            localPath = track.localPath,
                            position = idx
                        )
                    }
                    playlistDao.addTrackEntities(playlistId, entities)
                }
            }
        }
    }
    fun addTrackToPlaylist(playlistId: String, track: Track) {
        viewModelScope.launch {
            playlistMutationMutex.withLock {
                withContext(Dispatchers.IO) {
                    if (playlistDao.findTrackEntry(playlistId, track.id) != null) return@withContext
                    val position = playlistDao.nextPosition(playlistId)
                    playlistDao.addTrack(
                        PlaylistTrackEntity(
                            playlistId = playlistId,
                            trackId = track.id,
                            title = track.displayTitle,
                            artist = track.displayArtist,
                            album = track.album,
                            durationSeconds = track.durationSeconds,
                            thumbnailUrl = track.thumbnailUrl,
                            sourceUrl = track.sourceUrl,
                            localPath = track.localPath,
                            position = position
                        )
                    )
                }
            }
        }
    }
    fun removeTrackFromPlaylist(playlistId: String, trackId: String) {
        viewModelScope.launch {
            playlistMutationMutex.withLock {
                withContext(Dispatchers.IO) { playlistDao.removeTrack(playlistId, trackId) }
            }
        }
    }
    fun playlistTracks(playlistId: String): Flow<List<PlaylistTrackEntity>> = playlistDao.tracks(playlistId)
    suspend fun playlistTrackIds(playlistId: String): List<String> = withContext(Dispatchers.IO) {
        playlistDao.tracksOnce(playlistId).map { it.trackId }
    }

    // ---------------- Artwork ----------------

    fun loadArtwork(track: Track?, force: Boolean = false) {
        if (track == null) {
            artworkJob?.cancel()
            artworkJob = null
            loadedArtworkTrackId = null
            _playerArtwork.value = null
            return
        }
        if (!force && loadedArtworkTrackId == track.id && (artworkJob?.isActive == true || _playerArtwork.value != null)) {
            return
        }
        artworkJob?.cancel()
        if (loadedArtworkTrackId != track.id) {
            _playerArtwork.value = null
        }
        if (_offlineOnly.value) {
            loadedArtworkTrackId = null
            return
        }
        loadedArtworkTrackId = track.id
        artworkJob = viewModelScope.launch {
            val url = withContext(Dispatchers.IO) { metadata.highResArtwork(track) }
            if (PlayerController.currentTrack.value?.id == track.id && loadedArtworkTrackId == track.id) {
                _playerArtwork.value = url
                if (url == null) loadedArtworkTrackId = null
            }
        }
    }

    // ---------------- Lyrics ----------------

    fun loadLyrics(track: Track?, force: Boolean = false) {
        if (track == null) {
            lyricsJob?.cancel()
            lyricsJob = null
            loadedLyricsTrackId = null
            _lyrics.value = LyricsUiState()
            return
        }
        if (!force && loadedLyricsTrackId == track.id &&
            (lyricsJob?.isActive == true || _lyrics.value.lines.isNotEmpty() || _lyrics.value.message.isNotBlank())
        ) {
            return
        }
        lyricsJob?.cancel()
        loadedLyricsTrackId = track.id
        lyricsJob = viewModelScope.launch {
            _lyrics.value = LyricsUiState(loading = true)
            val offline = withContext(Dispatchers.IO) {
                _offlineOnly.value
            }
            val result = withContext(Dispatchers.IO) {
                lyricsRepo.fetch(track, forceRefresh = force, allowNetwork = !offline)
            }
            if (PlayerController.currentTrack.value?.id == track.id && loadedLyricsTrackId == track.id) {
                _lyrics.value = result.fold(
                    onSuccess = {
                        if (it.lines.isEmpty()) {
                            LyricsUiState(
                                message = if (offline) "Lyrics not saved for offline yet." else "No lyrics found."
                            )
                        } else {
                            LyricsUiState(lines = it.lines, loading = false, timed = it.timed)
                        }
                    },
                    onFailure = {
                        LyricsUiState(
                            message = if (offline) "Lyrics not saved for offline yet." else (it.message ?: "No lyrics found.")
                        )
                    }
                )
            }
        }
    }

    // ---------------- Playlist Import & Library Migration ----------------

    fun openImportSheet() {
        _showImportSheet.value = true
    }

    fun closeImportSheet() {
        importJob?.cancel()
        importJob = null
        _showImportSheet.value = false
        _importUiState.value = ImportPlaylistUiState()
        maybeShowStarPrompt()
    }

    fun clearImportState() {
        _importUiState.value = ImportPlaylistUiState()
    }

    fun importPlaylistUrl(rawUrl: String) {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank()) {
            _importUiState.value = ImportPlaylistUiState(errorMessage = "Paste a Spotify or YouTube playlist link.")
            return
        }
        if (_offlineOnly.value) {
            _importUiState.value = ImportPlaylistUiState(
                errorMessage = "Turn off Offline only mode to import playlists from links."
            )
            return
        }
        importJob?.cancel()
        importJob = viewModelScope.launch {
            _importUiState.value = ImportPlaylistUiState(loading = true, statusText = "Connecting...")
            try {
                val outcome = importRepository.importFromUrl(trimmed) { status ->
                    _importUiState.value = ImportPlaylistUiState(loading = true, statusText = status)
                }
                when (outcome) {
                    is UrlImportOutcome.Success -> {
                        _importUiState.value = ImportPlaylistUiState(success = outcome)
                        _messageIsError.value = false
                        _message.value = "Imported \"${outcome.playlistName}\" (${outcome.addedTracks} song${if (outcome.addedTracks == 1) "" else "s"})."
                    }
                    is UrlImportOutcome.Failure -> {
                        _importUiState.value = ImportPlaylistUiState(errorMessage = outcome.error.userMessage)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _importUiState.value = ImportPlaylistUiState(
                    errorMessage = e.message ?: "Could not import playlist."
                )
            }
        }
    }

    fun importLibraryExportUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        importJob?.cancel()
        importJob = viewModelScope.launch {
            _importUiState.value = ImportPlaylistUiState(loading = true, statusText = "Reading selected files...")
            try {
                val detected = importRepository.inspectUris(uris)
                val plan = detected.plan
                if (plan == null || plan.isEmpty) {
                    val warning = detected.warnings.firstOrNull()
                    _importUiState.value = ImportPlaylistUiState(
                        errorMessage = warning ?: "No valid Spotify playlists or Liked Songs were found in the selected files."
                    )
                    return@launch
                }
                _showImportSheet.value = false
                _importUiState.value = ImportPlaylistUiState()
                startLibraryMigration(plan)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _importUiState.value = ImportPlaylistUiState(
                    errorMessage = e.message ?: "Could not read selected files."
                )
            }
        }
    }

    fun checkFirstLaunchMigration() {
        if (firstLaunchMigrationChecked) return
        firstLaunchMigrationChecked = true
        viewModelScope.launch {
            try {
                when (val prompt = importRepository.detectFirstLaunchMigration()) {
                    is MigrationPromptState.Detected -> {
                        _migrationDialogState.value = LibraryMigrationDialogState.PromptDetected(
                            plan = prompt.plan,
                            matchedFiles = prompt.matchedFiles
                        )
                    }
                    is MigrationPromptState.ResumePending -> {
                        _migrationDialogState.value = LibraryMigrationDialogState.PromptResume(
                            plan = prompt.plan,
                            completedLikedCount = prompt.completedLikedCount,
                            completedPlaylistCount = prompt.completedPlaylistKeys.size
                        )
                    }
                    null -> maybeShowImportFeatureTip()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("OpenfyMigration", "First-launch Spotify detection skipped", e)
                maybeShowImportFeatureTip()
            }
        }
    }

    private fun maybeShowImportFeatureTip() {
        if (libraryPrefs.getBoolean(KEY_IMPORT_TIP_SEEN, false)) {
            maybeShowStarPrompt()
            return
        }
        if (_migrationDialogState.value !is LibraryMigrationDialogState.Hidden) return
        _showImportTip.value = true
    }

    fun dismissImportFeatureTip(openImportSheet: Boolean = false) {
        libraryPrefs.edit().putBoolean(KEY_IMPORT_TIP_SEEN, true).apply()
        _showImportTip.value = false
        if (openImportSheet) {
            _showImportSheet.value = true
        } else {
            maybeShowStarPrompt()
        }
    }

    fun dismissStarPrompt() {
        StarPromptPolicy.markDone(supportPrefs)
        _showStarPrompt.value = false
    }

    fun openGitHubRepo() {
        StarPromptPolicy.markDone(supportPrefs)
        _showStarPrompt.value = false
        val intent = android.content.Intent(
            android.content.Intent.ACTION_VIEW,
            android.net.Uri.parse("https://github.com/${com.openfy.app.BuildConfig.GITHUB_OWNER}/${com.openfy.app.BuildConfig.GITHUB_REPO}")
        ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { getApplication<Application>().startActivity(intent) }
            .onFailure {
                _messageIsError.value = true
                _message.value = "Could not open GitHub."
            }
    }

    private fun maybeShowStarPrompt() {
        if (_showLegalNotice.value) return
        if (_showImportTip.value) return
        if (_migrationDialogState.value !is LibraryMigrationDialogState.Hidden) return
        if (_showImportSheet.value) return
        _showStarPrompt.value = StarPromptPolicy.shouldShow(supportPrefs, System.currentTimeMillis())
    }

    fun scanDeviceForLibraryExports() {
        viewModelScope.launch {
            try {
                val result = importRepository.scanDeviceForExports()
                val plan = result.plan
                if (plan != null && !plan.isEmpty) {
                    _migrationDialogState.value = LibraryMigrationDialogState.PromptDetected(
                        plan = plan,
                        matchedFiles = result.matchedFiles
                    )
                } else {
                    _messageIsError.value = false
                    _message.value = "No accessible Spotify export files found. You can pick a file manually."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _messageIsError.value = true
                _message.value = e.message ?: "Could not scan for Spotify exports."
            }
        }
    }

    fun startLibraryMigration(plan: LibraryMigrationPlan) {
        if (migrationJob?.isActive == true) return
        migrationJob = viewModelScope.launch {
            _migrationDialogState.value = LibraryMigrationDialogState.Running(
                MigrationProgress(
                    stageLabel = "Preparing migration...",
                    completedSteps = 0,
                    totalSteps = (if (plan.likedSongCount > 0) 1 else 0) + plan.playlistCount,
                    importedLikedSongs = 0,
                    importedPlaylists = 0,
                    importedPlaylistTracks = 0
                )
            )
            try {
                val summary = importRepository.runMigration(plan) { progress ->
                    _migrationDialogState.value = LibraryMigrationDialogState.Running(progress)
                }
                _migrationDialogState.value = LibraryMigrationDialogState.Completed(summary)
                _messageIsError.value = false
                _message.value = "Imported ${summary.totalAddedTracks} Spotify song${if (summary.totalAddedTracks == 1) "" else "s"}."
            } catch (e: CancellationException) {
                _migrationDialogState.value = LibraryMigrationDialogState.Hidden
                throw e
            } catch (e: Exception) {
                _migrationDialogState.value = LibraryMigrationDialogState.Error(
                    e.message ?: "Migration failed."
                )
            }
        }
    }

    fun declineLibraryMigration() {
        viewModelScope.launch(Dispatchers.IO) { importRepository.declineMigration() }
        _migrationDialogState.value = LibraryMigrationDialogState.Hidden
        maybeShowStarPrompt()
    }

    fun dismissPendingMigration() {
        viewModelScope.launch(Dispatchers.IO) { importRepository.dismissPendingCheckpoint() }
        _migrationDialogState.value = LibraryMigrationDialogState.Hidden
        maybeShowStarPrompt()
    }

    fun cancelLibraryMigration() {
        migrationJob?.cancel()
        migrationJob = null
        _migrationDialogState.value = LibraryMigrationDialogState.Hidden
    }

    fun clearMigrationDialog() {
        _migrationDialogState.value = LibraryMigrationDialogState.Hidden
        maybeShowStarPrompt()
    }

    // ---------------- In-App Auto-Updater ----------------

    fun setAutoCheckUpdates(enabled: Boolean) {
        updateManager.setAutoCheckEnabled(enabled)
    }

    fun checkForUpdatesOnStartup() {
        if (startupUpdateChecked) return
        startupUpdateChecked = true
        viewModelScope.launch {
            delay(1_500L)
            updateManager.checkForUpdates(manual = false, offlineOnly = _offlineOnly.value)
        }
    }

    fun checkForUpdatesManual() {
        updateManager.checkForUpdates(manual = true, offlineOnly = _offlineOnly.value)
    }

    fun startUpdateDownload(release: AppRelease) = updateManager.startDownload(release)
    fun cancelUpdateDownload() = updateManager.cancelDownload()
    fun dismissUpdateSheet() = updateManager.dismissSheet()
    fun reopenUpdateSheet() = updateManager.reopenSheet()
    fun snoozeUpdate() = updateManager.snoozeUpdate()
    fun skipUpdateVersion(release: AppRelease) = updateManager.skipVersion(release)
    fun installReadyUpdate() = updateManager.installReadyApk()
    fun onReturnedFromUnknownSourcesSettings() = updateManager.onReturnedFromUnknownSourcesSettings()

    companion object {
        const val KEY_DOWNLOAD_QUALITY = "download_quality"
        const val KEY_STREAMING_QUALITY = "streaming_quality"
        const val KEY_DATA_SAVER_MODE = "data_saver_mode"
        const val KEY_DOWNLOAD_NETWORK_MODE = "download_network_mode"
        const val KEY_DUPLICATE_CHOICE = "duplicate_choice"
        const val KEY_OFFLINE_ONLY = "offline_only"
        private const val KEY_AUTOMATIC_METADATA_REPAIR = "automatic_metadata_repair"
        const val KEY_LIBRARY_SORT_ORDER = "sort_order"
        const val KEY_IMPORT_TIP_SEEN = "import_tip_seen"
    }
}

internal fun DownloadedTrackEntity.toTrack() = Track(
    id = id,
    title = title,
    artist = artist,
    durationSeconds = durationSeconds,
    thumbnailUrl = thumbnailUrl,
    sourceUrl = null,
    localPath = localPath,
    album = album,
    genre = genre
)

internal fun FavoriteTrackEntity.toTrack() = Track(
    id = id,
    title = title,
    artist = artist,
    durationSeconds = durationSeconds,
    thumbnailUrl = thumbnailUrl,
    sourceUrl = sourceUrl,
    localPath = null,
    album = album,
    genre = null
)

internal fun PlaylistTrackEntity.toTrack() = Track(
    id = trackId,
    title = title,
    artist = artist,
    durationSeconds = durationSeconds,
    thumbnailUrl = thumbnailUrl,
    sourceUrl = sourceUrl,
    localPath = localPath,
    album = album,
    genre = null
)

internal fun Track.toFavoriteEntity() = FavoriteTrackEntity(
    id = id,
    album = album,
    title = displayTitle,
    artist = displayArtist,
    durationSeconds = durationSeconds,
    thumbnailUrl = thumbnailUrl,
    sourceUrl = sourceUrl
)






