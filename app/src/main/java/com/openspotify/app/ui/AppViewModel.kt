package com.openspotify.app.ui

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.openspotify.app.OpenSpotifyApp
import com.openspotify.app.data.artist.AlbumTrackMergePolicy
import com.openspotify.app.data.artist.ArtistAlbumCatalogPolicy
import com.openspotify.app.data.artist.ArtistAlbumCatalogSnapshot
import com.openspotify.app.data.artist.ArtistAlbumCatalogStore
import com.openspotify.app.data.artist.ArtistArtworkRepository
import com.openspotify.app.data.artist.DeezerArtistAlbumSource
import com.openspotify.app.data.db.DownloadedTrackEntity
import com.openspotify.app.data.db.FavoriteTrackEntity
import com.openspotify.app.data.db.PlaylistEntity
import com.openspotify.app.data.db.PlaylistSummary
import com.openspotify.app.data.db.PlaylistTrackEntity
import com.openspotify.app.data.db.SearchHistoryEntity
import com.openspotify.app.data.library.LibrarySortOrder
import com.openspotify.app.data.download.DownloadManager
import com.openspotify.app.data.download.DownloadQueueManager
import com.openspotify.app.data.download.DownloadStorageKind
import com.openspotify.app.data.download.DownloadStoragePolicy
import com.openspotify.app.data.download.StorageOption
import com.openspotify.app.data.lyrics.LyricsRepository
import com.openspotify.app.data.metadata.MetadataEnricher
import com.openspotify.app.data.model.DataSaverMode
import com.openspotify.app.data.model.DownloadNetworkMode
import com.openspotify.app.data.model.DownloadQuality
import com.openspotify.app.data.model.DownloadQueueItem
import com.openspotify.app.data.model.DuplicateChoice
import com.openspotify.app.data.model.DuplicateDownloadPolicy
import com.openspotify.app.data.model.CollectionKind
import com.openspotify.app.data.model.LyricLine
import com.openspotify.app.data.model.RecommendationScope
import com.openspotify.app.data.model.SearchCollection
import com.openspotify.app.data.model.SearchItem
import com.openspotify.app.data.model.StreamingQuality
import com.openspotify.app.data.model.Track
import com.openspotify.app.data.search.InnertubeSearchProvider
import com.openspotify.app.data.search.CollectionTrackMetadataStore
import com.openspotify.app.data.search.CollectionTrackSnapshot
import com.openspotify.app.data.search.DeezerGenreCache
import com.openspotify.app.data.search.DiscoveryCard
import com.openspotify.app.data.search.DiscoveryPolicy
import com.openspotify.app.data.search.SearchProvider
import com.openspotify.app.player.PlaybackCache
import com.openspotify.app.player.PlaybackModePolicy
import com.openspotify.app.player.PlayerController
import com.openspotify.app.player.PlaybackRequestGate
import com.openspotify.app.player.OnlineCollectionPlaybackPolicy
import com.openspotify.app.player.QueueReorderPolicy
import com.openspotify.app.player.StreamPreloadPolicy
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import java.io.File
import java.util.Locale
import java.util.UUID

class AppViewModel(app: Application) : AndroidViewModel(app) {
    data class LibraryGroup(
        val name: String,
        val artwork: String?,
        val tracks: List<DownloadedTrackEntity>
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
    private val db = (app as OpenSpotifyApp).database
    private val dao = db.downloadedTrackDao()
    private val historyDao = db.searchHistoryDao()
    private val favoriteDao = db.favoriteTrackDao()
    private val playlistDao = db.playlistDao()
    private val searchProvider: SearchProvider = InnertubeSearchProvider()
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
    private val lyricsRepo = LyricsRepository()
    private val playbackRequestGate = PlaybackRequestGate()
    private var playRequestJob: Job? = null
    private val streamPreloadQueue = Channel<Track>(capacity = 12)
    private val scheduledStreamPreloads = mutableSetOf<String>()
    private var activeOnlineCollectionTracks: List<Track> = emptyList()
    private val artistArtworkRequests = mutableSetOf<String>()
    private val artistAlbumCatalogRequests = mutableSetOf<String>()
    private val playlistMutationMutex = Mutex()
    private var artworkJob: Job? = null
    private var loadedArtworkTrackId: String? = null
    private var lyricsJob: Job? = null
    private var loadedLyricsTrackId: String? = null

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
    private val _searchFocusRequests = MutableStateFlow(0)
    val searchFocusRequests: StateFlow<Int> = _searchFocusRequests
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
        list.groupBy { it.artist.ifBlank { "Unknown artist" } }
            .map { (name, tracks) -> LibraryGroup(name, tracks.firstOrNull()?.thumbnailUrl, tracks.sortedByDescending { it.addedAt }) }
            .sortedBy { it.name.lowercase() }
    }
    val albums: Flow<List<LibraryGroup>> = library.map { list ->
        list.groupBy { it.album.ifBlank { "Unknown album" } }
            .map { (name, tracks) -> LibraryGroup(name, tracks.firstOrNull()?.thumbnailUrl, tracks.sortedByDescending { it.addedAt }) }
            .sortedBy { it.name.lowercase() }
    }
    val genres: Flow<List<LibraryGroup>> = library.map { list ->
        list.groupBy { it.genre.ifBlank { "Uncategorized" } }
            .map { (name, tracks) -> LibraryGroup(name, tracks.firstOrNull()?.thumbnailUrl, tracks.sortedByDescending { it.addedAt }) }
            .sortedBy { it.name.lowercase() }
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

    private fun trackAlbum(track: Track): String =
        track.album?.takeIf { it.isNotBlank() } ?: "Uncategorized"

    private fun resetGlobalShuffle() {
        globalShufflePrepJob?.cancel()
        globalShufflePrepJob = null
        globalShufflePlayed.clear()
        globalPreparedNextIds.clear()
        globalShufflePool = emptyList()
    }

    init {
        refreshStorageStats()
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
                tracks.asSequence()
                    .map { it.artist.trim() }
                    .filter { it.isNotBlank() }
                    .distinctBy { it.lowercase() }
                    .forEach(::preloadArtistArtwork)
            }
        }
        repeat(2) {
            viewModelScope.launch {
                for (track in streamPreloadQueue) {
                    try {
                        if (StreamPreloadPolicy.shouldPreload(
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
        PlayerController.onTrackPlayed = { track ->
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
        PlayerController.onNextRequested = { track ->
            val request = playbackRequestGate.begin()
            playRequestJob?.cancel()
            playRequestJob = viewModelScope.launch { playSmartNext(request, track) }
        }
        PlayerController.onResumeRequested = { track ->
            val request = playbackRequestGate.begin()
            playRequestJob?.cancel()
            playRequestJob = viewModelScope.launch {
                try {
                    val uri = resolveTrackUri(track)
                    playbackRequestGate.runIfLatest(request) {
                        if (uri == null) {
                            _messageIsError.value = true
                            _message.value = "Could not resume this song. Check your connection or download it."
                        } else {
                            PlayerController.playTracks(listOf(track), mapOf(track.id to uri))
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    playbackRequestGate.runIfLatest(request) {
                        _messageIsError.value = true
                        _message.value = e.message ?: "Could not resume this song."
                    }
                }
            }
        }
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
    fun requestSearchFocus() { _searchFocusRequests.value = _searchFocusRequests.value + 1 }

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

    fun canDownloadOnCurrentNetwork(): Boolean {
        val mode = _downloadNetworkMode.value
        if (mode == DownloadNetworkMode.WIFI_OR_MOBILE) return true
        val cm = getApplication<Application>().getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }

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
            _items.value = emptyList()
            _messageIsError.value = true
            _message.value = "Offline only is on. Search online is unavailable."
            return
        }
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _loading.value = true
            _messageIsError.value = false
            _message.value = ""
            try {
                val now = System.currentTimeMillis()
                val cached = searchCache[q]?.takeIf { now - it.first < 120_000L }?.second
                val results = cached ?: withContext(Dispatchers.IO) {
                    searchProvider.searchItems(q, 40)
                }.also {
                    searchCache[q] = now to it
                    if (searchCache.size > 40) searchCache.remove(searchCache.keys.first())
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
                _message.value = e.message ?: "Search failed"
            } finally {
                _loading.value = false
            }
        }
    }

    fun searchFromHistory(value: String) {
        if (_offlineOnly.value) {
            _messageIsError.value = true
            _message.value = "Offline only is on. Search online is unavailable."
            return
        }
        _query.value = value
        search(value)
    }

    fun toggleSelected(key: String) {
        _selected.value = if (key in _selected.value) _selected.value - key else _selected.value + key
    }

    fun clearSelection() { _selected.value = emptySet() }
    fun clearHistory() { viewModelScope.launch { withContext(Dispatchers.IO) { historyDao.clear() } } }

    private fun enrichItems(items: List<SearchItem>) {
        if (isDataSaverActive() || _offlineOnly.value) return
        viewModelScope.launch {
            val q = _query.value.trim()
            if (q.isBlank()) return@launch
            val top = items.take(5).mapNotNull { it.track }
            val enriched = withContext(Dispatchers.IO) { top.map { metadata.enrich(it) } }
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
        }
    }

    // ---------------- Playback ----------------

    private fun isUnresolvedDeezerTrack(track: Track): Boolean =
        track.id.startsWith("deezer-track:") || track.sourceUrl?.startsWith("https://api.deezer.com/album/") == true

    private suspend fun resolveIfDeezer(track: Track): Track? {
        if (!isUnresolvedDeezerTrack(track)) return track
        return withContext(Dispatchers.IO) { searchProvider.resolve(track) }
    }

    private suspend fun resolveCollectionPlayableTracks(tracks: List<Track>): List<Track> {
        if (tracks.none(::isUnresolvedDeezerTrack)) return tracks
        val semaphore = Semaphore(5)
        return coroutineScope {
            tracks.map { track ->
                async(Dispatchers.IO) {
                    if (!isUnresolvedDeezerTrack(track)) {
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
        resetGlobalShuffle()
        playRequestJob = viewModelScope.launch {
            try {
                val path = track.localPath?.takeIf { File(it).exists() }
                    ?: withContext(Dispatchers.IO) {
                        dao.find(track.id)?.localPath?.takeIf { File(it).exists() }
                    }
                if (path != null) {
                    playbackRequestGate.runIfLatest(request) {
                        activeOnlineCollectionTracks = collectionTracks
                        PlayerController.setOnlineCollectionPlayback(collectionTracks.isNotEmpty())
                        PlayerController.playTracks(listOf(track), mapOf(track.id to path))
                    }
                    return@launch
                }
                if (_offlineOnly.value) {
                    playbackRequestGate.runIfLatest(request) {
                        _messageIsError.value = true
                        _message.value = "Offline only is on. Play downloaded songs only."
                    }
                    return@launch
                }
                val playableTrack = resolveIfDeezer(track)
                if (playableTrack == null) {
                    playbackRequestGate.runIfLatest(request) {
                        _messageIsError.value = true
                        _message.value = "Could not find an exact playable match for \"${track.displayTitle}\"."
                    }
                    return@launch
                }
                val resolved = withContext(Dispatchers.IO) { downloads.resolveStream(playableTrack) }
                playbackRequestGate.runIfLatest(request) {
                    activeOnlineCollectionTracks = collectionTracks
                    PlayerController.setOnlineCollectionPlayback(collectionTracks.isNotEmpty())
                    PlayerController.playTracks(listOf(playableTrack), mapOf(playableTrack.id to resolved.url))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                playbackRequestGate.runIfLatest(request) {
                    _messageIsError.value = true
                    _message.value = e.message ?: "Could not play track"
                }
            }
        }
    }

    fun playLibrary(tracks: List<DownloadedTrackEntity>, startIndex: Int = 0) {
        if (tracks.isEmpty()) return
        playbackRequestGate.begin()
        playRequestJob?.cancel()
        playRequestJob = null
        radioSession = null
        activeOnlineCollectionTracks = emptyList()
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
        preserveRadio: Boolean = false
    ) {
        if (tracks.isEmpty()) return
        val source = if (shuffle) shuffledWithoutRepeats(tracks) else tracks
        val start = startIndex.coerceIn(0, source.lastIndex)
        try {
            val locals = withContext(Dispatchers.IO) { dao.allOnce().associateBy { it.id } }
            val localUris = locals.mapNotNull { (id, track) ->
                track.localPath.takeIf { File(it).exists() }?.let { id to it }
            }.toMap()
            val paths = PlaybackModePolicy.resolveUris(
                tracks = source,
                localUris = localUris,
                offlineOnly = _offlineOnly.value
            ) { track ->
                withContext(Dispatchers.IO) { downloads.resolveStream(track).url }
            }
            playbackRequestGate.runIfLatest(request) {
                if (paths == null) {
                    _messageIsError.value = true
                    _message.value = "These songs are not downloaded."
                } else {
                    if (!preserveRadio) {
                        radioSession = null
                    }
                    // Global shuffle is a mode: only an explicit radio play or the user turns it
                    // off. Local shuffle must stay in sync with the order we are about to play.
                    resetGlobalShuffle()
                    activeOnlineCollectionTracks = emptyList()
                    PlayerController.setOnlineCollectionPlayback(false)
                    PlayerController.setShuffle(shuffle)
                    PlayerController.playTracks(source, paths, start)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            playbackRequestGate.runIfLatest(request) {
                _messageIsError.value = true
                _message.value = e.message ?: "Could not start playback"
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
        startMixedPlayback(request, source, false, start, preserveRadio)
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
            if (name == startAlbum) {
                val at = startTrackId?.let { id -> tracks.indexOfFirst { it.id == id } } ?: -1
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
                    collectionTrackMetadataStore.load(collection.id)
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

    private suspend fun loadCollectionTracks(
        collection: SearchCollection,
        cachedSnapshot: CollectionTrackSnapshot? = null
    ): List<Track> = withContext(Dispatchers.IO) {
        val cached = cachedSnapshot ?: collectionTrackMetadataStore.load(collection.id)
        if (!collectionTrackMetadataStore.shouldRefresh(cached, System.currentTimeMillis())) {
            return@withContext cached?.tracks.orEmpty()
        }
        val deferred = collectionLoadsMutex.withLock {
            inFlightCollectionLoads[collection.id] ?: async(Dispatchers.IO) {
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
                    collectionLoadsMutex.withLock { inFlightCollectionLoads.remove(collection.id) }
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
            try {
                val cached = withContext(Dispatchers.IO) { artistAlbumCatalogStore.load(artistName) }
                if (cached != null) {
                    _artistAlbumCatalogs.value = _artistAlbumCatalogs.value + (key to cached)
                }
                if (_offlineOnly.value || !artistAlbumCatalogStore.shouldRefresh(cached, System.currentTimeMillis(), forceRefresh)) {
                    return@launch
                }

                val albums = withContext(Dispatchers.IO) {
                    searchProvider.artistAlbums(artistName, limit = 500)
                }
                if (albums.isEmpty()) {
                    android.util.Log.w("OpenfyArtistAlbums", "No usable albums found for $artistName; keeping cached catalog")
                    return@launch
                }
                val snapshot = ArtistAlbumCatalogSnapshot(System.currentTimeMillis(), albums)
                withContext(Dispatchers.IO) { artistAlbumCatalogStore.save(artistName, snapshot) }
                _artistAlbumCatalogs.value = _artistAlbumCatalogs.value + (key to snapshot)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("OpenfyArtistAlbums", "Could not refresh albums for $artistName", e)
            } finally {
                artistAlbumCatalogRequests.remove(key)
                _artistAlbumCatalogLoading.value = _artistAlbumCatalogLoading.value - key
            }
        }
    }

    fun preloadArtistArtwork(artistName: String) {
        val key = artistName.trim().lowercase()
        if (key.isBlank() || _artistArtworks.value.containsKey(key) || !artistArtworkRequests.add(key)) return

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
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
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

    fun playAlbum(albumName: String, shuffle: Boolean = false, startTrackId: String? = null) {
        val request = playbackRequestGate.begin()
        playRequestJob?.cancel()
        playRequestJob = viewModelScope.launch {
            try {
                val tracks = withContext(Dispatchers.IO) { dao.allOnce().filter { it.album == albumName }.map { it.toTrack() } }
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

    fun playArtist(artistName: String, shuffle: Boolean = false, startTrackId: String? = null) {
        val request = playbackRequestGate.begin()
        playRequestJob?.cancel()
        playRequestJob = viewModelScope.launch {
            try {
                val tracks = withContext(Dispatchers.IO) {
                    dao.allOnce().filter { it.artist.equals(artistName, ignoreCase = true) }.map { it.toTrack() }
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
                    dao.allOnce()
                        .filter { it.artist.equals(artistName, ignoreCase = true) && it.album.ifBlank { "Uncategorized" } == albumName }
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
        if (enabled) radioSession = null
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

    /** Picks a global-shuffle song and resolves a playable URI for it. */
    private suspend fun pickGlobalShuffle(current: Track?, restart: Boolean): Pair<Track, String>? {
        prepareGlobalShufflePool(current, restart)
        // Prefer a container that still has unheard songs. Once none remain,
        // finish the cycle with any remaining pool song, then reset.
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
        val choice = candidates.randomOrNull() ?: return null
        val localById = withContext(Dispatchers.IO) { dao.allOnce().associateBy { it.id } }
        // Resolve on IO, but call MediaController from the main thread.
        val uri = withContext(Dispatchers.IO) {
            val local = localById[choice.id]?.localPath?.takeIf { File(it).exists() }
            when {
                local != null -> local
                _offlineOnly.value -> null
                else -> try {
                    downloads.resolveStream(choice).url
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    _messageIsError.value = true
                    _message.value = e.message ?: "Global shuffle failed"
                    null
                }
            }
        }
        if (uri.isNullOrBlank()) return null
        globalShufflePlayed += choice.id
        return choice to uri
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
        val picked = pickGlobalShuffle(current, restart) ?: return
        playbackRequestGate.runIfLatest(request) {
            globalPreparedNextIds += picked.first.id
            when {
                insertNext && playInserted -> PlayerController.playNext(picked.first, picked.second)
                insertNext -> PlayerController.replaceNext(picked.first, picked.second)
                else -> PlayerController.playTracks(listOf(picked.first), mapOf(picked.first.id to picked.second))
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
        PlayerController.replaceNext(picked.first, picked.second)
        globalPreparedNextIds += picked.first.id
    }

    private fun recentlyAvoided(): Set<String> =
        PlayerController.recentHistoryIds() + PlayerController.recentSkippedIds()

    private suspend fun resolveTrackUri(track: Track): String? {
        val local = track.localPath?.takeIf { File(it).exists() }
            ?: withContext(Dispatchers.IO) {
                dao.find(track.id)?.localPath?.takeIf { File(it).exists() }
            }
        if (!local.isNullOrBlank()) return local
        if (_offlineOnly.value) return null
        return withContext(Dispatchers.IO) {
            try {
                downloads.resolveStream(track).url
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
                    val playable = resolveIfDeezer(track)
                    val uri = playable?.let { resolveTrackUri(it) }
                    if (playable == null || uri.isNullOrBlank()) {
                        _messageIsError.value = true
                        _message.value = if (_offlineOnly.value) {
                            "Offline only is on. This song is not downloaded."
                        } else {
                            "Could not queue this song."
                        }
                        return@withLock
                    }
                    if (PlayerController.queueItems.value.isEmpty() || PlayerController.currentIndex.value < 0) {
                        PlayerController.playTracks(listOf(playable), mapOf(playable.id to uri))
                    } else {
                        val added = PlayerController.addToQueue(playable, resolvedUri = uri)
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
                    val playable = resolveIfDeezer(track)
                    val uri = playable?.let { resolveTrackUri(it) }
                    if (playable == null || uri.isNullOrBlank()) {
                        _messageIsError.value = true
                        _message.value = if (_offlineOnly.value) {
                            "Offline only is on. This song is not downloaded."
                        } else {
                            "Could not queue this song."
                        }
                        return@withLock
                    }
                    if (PlayerController.queueItems.value.isEmpty() || PlayerController.currentIndex.value < 0) {
                        PlayerController.playTracks(listOf(playable), mapOf(playable.id to uri))
                    } else {
                        val added = PlayerController.addToQueue(playable, resolvedUri = uri)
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
        val uri = resolveTrackUri(track) ?: return false
        return playbackRequestGate.runIfLatest(request) {
            PlayerController.playNext(track, uri)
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
                PlayerController.playNext(picked.first, picked.second)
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
            // Local shuffle is handled by ExoPlayer's shuffled queue; only global shuffle
            // replaces the exhausted queue with cross-collection recommendations here.
            val onlineNext = OnlineCollectionPlaybackPolicy.nextSequentialTrack(
                tracks = activeOnlineCollectionTracks,
                currentTrackId = current.id,
                repeatEnabled = PlayerController.repeat.value
            )
            if (onlineNext != null) {
                val uri = resolveTrackUri(onlineNext)
                if (uri != null) {
                    playbackRequestGate.runIfLatest(request) {
                        PlayerController.playNext(onlineNext, uri)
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
            locals.groupBy { it.album }.values.forEach { group ->
                val tracks = group.map { it.toTrack() }
                if (scope == RecommendationScope.SAME_COLLECTION) {
                    if (tracks.any { it.id == current.id }) containers += tracks
                } else {
                    containers += tracks
                }
            }
            locals.groupBy { it.artist }.values.forEach { group ->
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
                val uri = resolveTrackUri(candidate) ?: continue
                playbackRequestGate.runIfLatest(request) {
                    PlayerController.playNext(candidate, uri)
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
            if (!canDownloadOnCurrentNetwork()) {
                _messageIsError.value = true
                _message.value = "Downloads are set to Wi-Fi only."
                return@launch
            }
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
                _message.value = e.message ?: "Could not download collection"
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
            if (!canDownloadOnCurrentNetwork()) {
                _messageIsError.value = true
                _message.value = "Downloads are set to Wi-Fi only."
                return@launch
            }
            try {
                val playable = resolveIfDeezer(track)
                if (playable == null) {
                    _messageIsError.value = true
                    _message.value = "Could not find an exact match for \"${track.displayTitle}\"."
                    return@launch
                }
                downloadTracks("Download", listOf(playable))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _messageIsError.value = true
                _message.value = e.message ?: "Could not download track"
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
        if (cleanArtist.isBlank() || cleanAlbum.isBlank() || cleanAlbum.equals("Uncategorized", ignoreCase = true)) {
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
                        collectionTrackMetadataStore.load(matchingAlbum!!.id)
                    }
                    if (cachedTracks != null && cachedTracks.tracks.isNotEmpty()) {
                        _albumCatalogTracks.value = _albumCatalogTracks.value + (key to cachedTracks.tracks)
                    }
                }
                if (_offlineOnly.value || isDataSaverActive()) return@launch

                if (matchingAlbum == null) {
                    val freshAlbums = withContext(Dispatchers.IO) {
                        try {
                            searchProvider.artistAlbums(cleanArtist, 40)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            emptyList()
                        }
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
                } ?: return@launch
                val tracks = loadCollectionTracks(albumCollection)
                if (tracks.isNotEmpty()) {
                    _albumCatalogTracks.value = _albumCatalogTracks.value + (key to tracks)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Keep downloaded-only view silently if online catalog lookup fails.
            } finally {
                inFlightAlbumCatalogKeys.remove(key)
            }
        }
    }

    fun downloadMissingTracks(tracks: List<Track>, label: String) {
        if (tracks.isEmpty()) return
        viewModelScope.launch {
            val known = withContext(Dispatchers.IO) { dao.allOnce() }
            val downloadedIds = known
                .filter { it.localPath.isNotBlank() && File(it.localPath).exists() }
                .mapTo(mutableSetOf()) { it.id }
            val activeQueueIds = DownloadQueueManager.queue.value
                .filter { DuplicateDownloadPolicy.isActiveQueueItem(it, DownloadQueueManager::isRetryPending) }
                .mapTo(mutableSetOf()) { it.trackId }
            val missing = tracks.filter { track ->
                track.id !in downloadedIds &&
                    track.id !in activeQueueIds &&
                    !track.sourceUrl.isNullOrBlank()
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
            if (!canDownloadOnCurrentNetwork()) {
                _messageIsError.value = true
                _message.value = "Downloads are set to Wi-Fi only."
                return@launch
            }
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
            _message.value = "Downloading ${toDownload.size} song${if (toDownload.size == 1) "" else "s"} from $label" +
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
            withContext(Dispatchers.IO) { tracks.forEach { downloads.remove(it) } }
            _selectedLibrary.value = emptySet()
            _messageIsError.value = false
            _message.value = "Deleted ${tracks.size} songs."
        }
    }
    fun delete(track: DownloadedTrackEntity) {
        viewModelScope.launch { withContext(Dispatchers.IO) { downloads.remove(track) } }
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
    fun setAlbum(id: String, album: String) {
        viewModelScope.launch { withContext(Dispatchers.IO) { dao.setAlbum(id, album.trim().ifBlank { "Uncategorized" }) } }
    }
    fun setGenre(id: String, genre: String) {
        viewModelScope.launch { withContext(Dispatchers.IO) { dao.setGenre(id, genre.trim().ifBlank { "Uncategorized" }) } }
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
                    val position = playlistDao.nextPosition(playlistId)
                    playlistDao.addTrack(
                        PlaylistTrackEntity(
                            playlistId = playlistId,
                            trackId = track.id,
                            title = track.displayTitle,
                            artist = track.displayArtist,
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
            val result = withContext(Dispatchers.IO) { lyricsRepo.fetch(track) }
            if (PlayerController.currentTrack.value?.id == track.id && loadedLyricsTrackId == track.id) {
                _lyrics.value = result.fold(
                    onSuccess = { LyricsUiState(lines = it.lines, loading = false, timed = it.timed) },
                    onFailure = { LyricsUiState(message = it.message ?: "No lyrics found") }
                )
            }
        }
    }

    companion object {
        const val KEY_DOWNLOAD_QUALITY = "download_quality"
        const val KEY_STREAMING_QUALITY = "streaming_quality"
        const val KEY_DATA_SAVER_MODE = "data_saver_mode"
        const val KEY_DOWNLOAD_NETWORK_MODE = "download_network_mode"
        const val KEY_DUPLICATE_CHOICE = "duplicate_choice"
        const val KEY_OFFLINE_ONLY = "offline_only"
        const val KEY_LIBRARY_SORT_ORDER = "sort_order"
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
    album = null,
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
    album = null,
    genre = null
)

internal fun Track.toFavoriteEntity() = FavoriteTrackEntity(
    id = id,
    title = displayTitle,
    artist = displayArtist,
    durationSeconds = durationSeconds,
    thumbnailUrl = thumbnailUrl,
    sourceUrl = sourceUrl
)
