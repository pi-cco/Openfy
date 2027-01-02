@file:OptIn(ExperimentalFoundationApi::class)

package com.openfy.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.openfy.app.R
import com.openfy.app.data.artist.AlbumSheetTrack
import com.openfy.app.data.artist.AlbumTrackMergePolicy
import com.openfy.app.data.artist.ArtistAlbumCatalogPolicy
import com.openfy.app.data.library.LibraryGroupingPolicy
import com.openfy.app.data.db.DownloadedTrackEntity
import com.openfy.app.data.model.DownloadState
import com.openfy.app.data.model.SearchCollection
import com.openfy.app.data.model.Track
import com.openfy.app.player.PlayerController
import com.openfy.app.player.SongRadioPolicy
import java.io.File
import java.util.Calendar
import java.util.Locale

private enum class HomeFilter(val label: String) {
    ALL("All"),
    MUSIC("Music"),
    PLAYLISTS("Playlists"),
    ALBUMS("Albums"),
    ARTISTS("Artists")
}

@Composable
fun HomeScreen(vm: AppViewModel, nav: NavController) {
    val tracks by vm.library.collectAsState(initial = emptyList())
    val playlists by vm.playlists.collectAsState(initial = emptyList())
    val favoriteIds by vm.favoriteIds.collectAsState(initial = emptySet())
    val currentTrack by PlayerController.currentTrack.collectAsState()
    val isPlaying by PlayerController.isPlaying.collectAsState()
    var openCard by remember { mutableStateOf<HomeCard?>(null) }
    var activeFilter by remember { mutableStateOf(HomeFilter.ALL) }
    val bottomPadding = LocalBottomOverlayPadding.current
    val filterListState = rememberLazyListState()
    val density = LocalDensity.current

    LaunchedEffect(activeFilter) {
        val selectedIndex = HomeFilter.values().indexOf(activeFilter)
        if (selectedIndex < 0) return@LaunchedEffect
        val layoutInfo = filterListState.layoutInfo
        if (layoutInfo.totalItemsCount == 0) return@LaunchedEffect
        val itemInfo = layoutInfo.visibleItemsInfo.firstOrNull { it.index == selectedIndex }
        if (itemInfo == null) {
            filterListState.animateScrollToItem(selectedIndex)
        } else if (HomeUiPolicy.isChipClipped(
                itemOffset = itemInfo.offset,
                itemSize = itemInfo.size,
                viewportStart = layoutInfo.viewportStartOffset,
                viewportEnd = layoutInfo.viewportEndOffset
            )
        ) {
            val marginPx = with(density) { 16.dp.roundToPx() }
            val delta = if (itemInfo.offset < layoutInfo.viewportStartOffset) {
                itemInfo.offset - layoutInfo.viewportStartOffset - marginPx
            } else {
                (itemInfo.offset + itemInfo.size - layoutInfo.viewportEndOffset) + marginPx
            }
            if (delta != 0) filterListState.animateScrollBy(delta.toFloat())
        }
    }

    val openCardTarget: (HomeCard) -> Unit = { card ->
        when (card.kind) {
            HomeKind.ARTIST -> nav.openArtist(card.title)
            HomeKind.PLAYLIST -> {
                val id = card.playlistId
                if (!id.isNullOrBlank()) nav.openPlaylist(id) else openCard = card
            }
            HomeKind.LIKED -> nav.openSectionRoot(AppSection.FAVOURITES)
            else -> openCard = card
        }
    }

    val greeting = remember { timeOfDayGreeting() }

    val recentTracks = remember(tracks) {
        tracks.sortedByDescending { if (it.lastPlayedAt > 0) it.lastPlayedAt else it.addedAt }
    }
    val topPlayedTracks = remember(tracks) {
        HomeFeedPolicy.topPlayed(tracks, limit = 10)
    }
    val albums = remember(tracks) {
        val allAlbums = tracks.groupBy(LibraryGroupingPolicy::albumKey)
            .map { (key, items) ->
                val artist = LibraryGroupingPolicy.albumArtist(items.first())
                HomeCard(
                    key = "album:$key",
                    title = LibraryGroupingPolicy.albumName(items.first().album),
                    subtitle = UiTextPolicy.collectionSubtitle("Album", artist.ifBlank { UiTextPolicy.songs(items.size) }),
                    artwork = items.firstOrNull { !it.thumbnailUrl.isNullOrBlank() }?.thumbnailUrl,
                    kind = HomeKind.ALBUM,
                    tracks = items
                )
            }
            .sortedByDescending { it.tracks.maxOfOrNull { t -> maxOf(t.lastPlayedAt, t.addedAt) } ?: 0L }
        HomeFeedPolicy.filterNamed(allAlbums) { it.title }
    }
    val artists = remember(tracks) {
        val allArtists = tracks.groupBy { LibraryGroupingPolicy.artistKey(it.artist) }
            .values
            .map { items ->
                val name = LibraryGroupingPolicy.artistName(items.first().artist)
                HomeCard(
                    key = "artist:${name.lowercase(Locale.ROOT)}",
                    title = name,
                    subtitle = UiTextPolicy.collectionSubtitle("Artist", UiTextPolicy.songs(items.size)),
                    artwork = items.firstOrNull { !it.thumbnailUrl.isNullOrBlank() }?.thumbnailUrl,
                    kind = HomeKind.ARTIST,
                    tracks = items.sortedByDescending { t -> t.playCount }
                )
            }
            .sortedByDescending { it.tracks.sumOf { t -> t.playCount } }
        HomeFeedPolicy.filterNamed(allArtists) { it.title }
    }
    val recentCollections = remember(recentTracks, albums, artists) {
        val seen = mutableSetOf<String>()
        val result = mutableListOf<HomeCard>()
        for (track in recentTracks) {
            val albumKey = "album:${LibraryGroupingPolicy.albumKey(track)}"
            val albumCard = albums.firstOrNull { it.key == albumKey }
            if (albumCard != null && seen.add(albumCard.key)) {
                result += albumCard
                if (result.size >= 10) break
            }
            val artistKey = "artist:${LibraryGroupingPolicy.artistKey(track.artist)}"
            val artistCard = artists.firstOrNull { it.key == artistKey }
            if (artistCard != null && seen.add(artistCard.key)) {
                result += artistCard
                if (result.size >= 10) break
            }
        }
        result
    }
    val playlistCards = remember(playlists) {
        playlists.map {
            HomeCard(
                key = "playlist:${it.id}",
                title = it.name,
                subtitle = UiTextPolicy.collectionSubtitle("Playlist", UiTextPolicy.songs(it.trackCount)),
                artwork = it.artwork,
                kind = HomeKind.PLAYLIST,
                tracks = emptyList(),
                playlistId = it.id
            )
        }
    }
    val genreCards = remember(tracks) {
        val rawGenres = tracks.filter { it.genre.isNotBlank() }
            .groupBy { it.genre }
            .map { (name, items) ->
                HomeCard(
                    key = "genre:$name",
                    title = name,
                    subtitle = UiTextPolicy.songs(items.size),
                    artwork = items.firstOrNull { !it.thumbnailUrl.isNullOrBlank() }?.thumbnailUrl,
                    kind = HomeKind.GENRE,
                    tracks = items
                )
            }
            .sortedByDescending { it.tracks.sumOf { track -> track.playCount } }
        HomeFeedPolicy.filterNamed(rawGenres) { it.title }.take(10)
    }
    val quickCards = remember(albums, playlistCards, favoriteIds, tracks) {
        val liked = if (favoriteIds.isNotEmpty()) {
            val likedTracks = tracks.filter { it.id in favoriteIds }
            HomeCard(
                key = "liked",
                title = "Liked Songs",
                subtitle = UiTextPolicy.collectionSubtitle("Playlist", UiTextPolicy.songs(favoriteIds.size)),
                artwork = likedTracks.firstOrNull { !it.thumbnailUrl.isNullOrBlank() }?.thumbnailUrl,
                kind = HomeKind.LIKED,
                tracks = likedTracks
            )
        } else null
        (listOfNotNull(liked) + playlistCards + albums).take(6)
    }
    val recommended = remember(artists, albums) {
        val topArtists = artists.take(8)
        val topAlbums = albums.take(8)
        (topArtists + topAlbums).distinctBy { it.key }.take(10)
    }
    val songRadios = remember(tracks, favoriteIds) {
        SongRadioPolicy.recommendedSeeds(tracks, favoriteIds).map { seed ->
            HomeCard(
                key = "song-radio:${seed.id}",
                title = seed.title,
                subtitle = UiTextPolicy.collectionSubtitle("Song radio", seed.artist),
                artwork = seed.thumbnailUrl,
                kind = HomeKind.SONG_RADIO,
                tracks = listOf(seed)
            )
        }
    }

    val ambientSeed = currentTrack?.thumbnailUrl ?: quickCards.firstOrNull()?.artwork
    val ambientAccent = rememberArtworkAccentColor(ambientSeed, fallback = OpenfyColors.PrimaryAccent)
    val isEmpty = tracks.isEmpty() && playlists.isEmpty() && favoriteIds.isEmpty() && currentTrack == null

    OpenfyAmbientBackground(accent = ambientAccent, accentAlpha = 0.24f) {
        if (isEmpty) {
            Column(Modifier.fillMaxSize()) {
                HomeHeader(greeting = greeting, vm = vm)
                OpenfyEmptyState(
                    icon = Icons.Rounded.Headphones,
                    title = "Ready to listen?",
                    subtitle = "Search online to stream instantly or save your favourite tracks for offline playback.",
                    actionLabel = "Explore music",
                    onAction = { nav.openSectionRoot(AppSection.SEARCH) },
                    modifier = Modifier.padding(bottom = bottomPadding)
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = bottomPadding)
            ) {
                item(key = "home-header") {
                    HomeHeader(greeting = greeting, vm = vm)
                }

                item(key = "home-filters") {
                    LazyRow(
                        state = filterListState,
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(top = 4.dp, bottom = 14.dp)
                    ) {
                        items(HomeFilter.values()) { filter ->
                            OpenfyPillChip(
                                label = filter.label,
                                selected = activeFilter == filter,
                                onClick = {
                                    activeFilter = if (activeFilter == filter) HomeFilter.ALL else filter
                                }
                            )
                        }
                    }
                }

                val showQuick = activeFilter == HomeFilter.ALL || activeFilter == HomeFilter.MUSIC
                if (showQuick && quickCards.isNotEmpty()) {
                    item(key = "quick-grid") {
                        Column(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            quickCards.chunked(2).forEach { rowCards ->
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    rowCards.forEach { card ->
                                        val cardActive = currentTrack != null &&
                                            card.tracks.any { it.id == currentTrack?.id }
                                        QuickCard(
                                            card = card,
                                            vm = vm,
                                            active = cardActive,
                                            playing = isPlaying,
                                            modifier = Modifier.weight(1f),
                                            onClick = { openCardTarget(card) },
                                            onPlay = { playHomeCard(card, vm) }
                                        )
                                    }
                                    if (rowCards.size == 1 && quickCards.size > 1) Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }

                currentTrack?.let { activeTrack ->
                    if (activeFilter == HomeFilter.ALL || activeFilter == HomeFilter.MUSIC) {
                        item(key = "continue-listening") {
                            Spacer(Modifier.height(16.dp))
                            ContinueListeningCard(
                                track = activeTrack,
                                isPlaying = isPlaying,
                                onOpen = { nav.navigate("player") { launchSingleTop = true } },
                                onTogglePlay = { PlayerController.playPause() }
                            )
                        }
                    }
                }

                if (activeFilter == HomeFilter.PLAYLISTS) {
                    if (playlistCards.isEmpty()) {
                        item(key = "empty-playlists") {
                            FilterEmptyHint("No playlists yet. Create one from Favourites.")
                        }
                    } else {
                        item(key = "playlists-shelf") {
                            HomeCardShelf(
                                title = "Your playlists",
                                cards = playlistCards,
                                keyPrefix = "pl",
                                vm = vm,
                                onOpen = openCardTarget,
                                onPlay = { playHomeCard(it, vm) }
                            )
                        }
                    }
                }

                if (activeFilter == HomeFilter.ALBUMS) {
                    if (albums.isEmpty()) {
                        item(key = "empty-albums") {
                            FilterEmptyHint("No albums in your library yet.")
                        }
                    } else {
                        item(key = "albums-shelf") {
                            HomeCardShelf(
                                title = "Your albums",
                                cards = albums,
                                keyPrefix = "al",
                                vm = vm,
                                onOpen = openCardTarget,
                                onPlay = { playHomeCard(it, vm) }
                            )
                        }
                    }
                }

                if (activeFilter == HomeFilter.ARTISTS) {
                    if (artists.isEmpty()) {
                        item(key = "empty-artists") {
                            FilterEmptyHint("No artists in your library yet.")
                        }
                    } else {
                        item(key = "artists-shelf") {
                            HomeCardShelf(
                                title = "Your artists",
                                cards = artists,
                                keyPrefix = "ar",
                                vm = vm,
                                onOpen = openCardTarget,
                                onPlay = { playHomeCard(it, vm) }
                            )
                        }
                    }
                }

                if (activeFilter == HomeFilter.ALL || activeFilter == HomeFilter.MUSIC) {
                    if (topPlayedTracks.isNotEmpty()) {
                        item(key = "top-played-header") { SectionHeading("Jump back in") }
                        item(key = "top-played-row") {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                itemsIndexed(
                                    topPlayedTracks,
                                    key = { _, track -> "most-played-${track.id}" }
                                ) { idx, track ->
                                    TopPlayedCard(
                                        track = track,
                                        isCurrent = currentTrack?.id == track.id,
                                        isPlaying = isPlaying,
                                        onPlay = { vm.playLibrary(topPlayedTracks, idx) }
                                    )
                                }
                            }
                        }
                    }

                    if (songRadios.isNotEmpty()) {
                        item(key = "song-radio-shelf") {
                            HomeCardShelf(
                                title = "Song radios for you",
                                cards = songRadios,
                                keyPrefix = "song-radio",
                                vm = vm,
                                onOpen = { playHomeCard(it, vm) },
                                onPlay = { playHomeCard(it, vm) }
                            )
                        }
                    }

                    if (recommended.isNotEmpty() && activeFilter == HomeFilter.ALL) {
                        item(key = "recommended-shelf") {
                            HomeCardShelf(
                                title = "Made for you",
                                cards = recommended,
                                keyPrefix = "rec",
                                vm = vm,
                                onOpen = openCardTarget,
                                onPlay = { playHomeCard(it, vm) }
                            )
                        }
                    }

                    if (recentCollections.isNotEmpty()) {
                        item(key = "recent-shelf") {
                            HomeCardShelf(
                                title = "Recently played",
                                cards = recentCollections,
                                keyPrefix = "recent",
                                vm = vm,
                                onOpen = openCardTarget,
                                onPlay = { playHomeCard(it, vm) }
                            )
                        }
                    }

                    if (artists.isNotEmpty() && activeFilter == HomeFilter.ALL) {
                        item(key = "top-artists-shelf") {
                            HomeCardShelf(
                                title = "Your top artists",
                                cards = artists.take(10),
                                keyPrefix = "top-artist",
                                vm = vm,
                                onOpen = openCardTarget,
                                onPlay = { playHomeCard(it, vm) }
                            )
                        }
                    }

                    if (genreCards.isNotEmpty()) {
                        item(key = "genre-shelf") {
                            HomeCardShelf(
                                title = "Genre radios",
                                cards = genreCards,
                                keyPrefix = "genre",
                                vm = vm,
                                onOpen = { openCard = it },
                                onPlay = { playHomeCard(it, vm) }
                            )
                        }
                    }

                    val shelfCount = listOf(
                        topPlayedTracks.isNotEmpty(),
                        songRadios.isNotEmpty(),
                        recommended.isNotEmpty(),
                        recentCollections.isNotEmpty(),
                        artists.isNotEmpty(),
                        genreCards.isNotEmpty()
                    ).count { it }
                    if (shelfCount < 2) {
                        val starterMoods = listOf(
                            0 to "Lo-fi beats",
                            1 to "Pop hits",
                            3 to "Rock classics",
                            2 to "Chill playlist"
                        )
                        item(key = "discover-heading") {
                            SectionHeading("Discover & listen")
                        }
                        item(key = "discover-grid") {
                            Column(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                starterMoods.chunked(2).forEach { pair ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        pair.forEach { (paletteIdx, mood) ->
                                            BrowseCategoryTile(
                                                title = mood,
                                                paletteIndex = paletteIdx,
                                                onClick = {
                                                    vm.searchFromHistory(mood)
                                                    nav.openSectionRoot(AppSection.SEARCH)
                                                },
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    openCard?.let { selected ->
        val latest = if (selected.kind == HomeKind.ALBUM) albums.firstOrNull { it.key == selected.key } else selected
        if (latest != null) HomeCardSheet(card = latest, vm = vm, onDismiss = { openCard = null })
    }
}

@Composable
private fun HomeHeader(greeting: String, vm: AppViewModel) {
    val downloadQueue by vm.downloadQueue.collectAsState()
    val sleepRemaining by PlayerController.sleepRemainingSeconds.collectAsState()
    val sleepEndOfTrack by PlayerController.sleepEndOfTrack.collectAsState()
    val hasDownloadBanner = downloadQueue.any {
        it.state == DownloadState.QUEUED ||
            it.state == DownloadState.DOWNLOADING ||
            it.state == DownloadState.FAILED
    }
    val showSecondaryActions = hasDownloadBanner || sleepRemaining > 0L || sleepEndOfTrack

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(colorResource(R.color.ic_launcher_background)),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = R.mipmap.ic_launcher_foreground),
                    contentDescription = "Openfy",
                    modifier = Modifier.size(38.dp)
                )
            }
            Spacer(Modifier.width(10.dp))
            Text(
                text = greeting,
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold),
                color = OpenfyColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            OfflineOnlyToggle(vm)
            Spacer(Modifier.width(6.dp))
            TopBarMenu(vm)
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = if (showSecondaryActions) 8.dp else 0.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.End
        ) {
            SleepTimerStatus()
            DownloadStatusControl(vm)
        }
    }
}

@Composable
private fun FilterEmptyHint(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = OpenfyColors.TextSecondary,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 28.dp)
    )
}

@Composable
private fun HomeCardShelf(
    title: String,
    cards: List<HomeCard>,
    keyPrefix: String,
    vm: AppViewModel,
    onOpen: (HomeCard) -> Unit,
    onPlay: (HomeCard) -> Unit
) {
    Column(Modifier.fillMaxWidth()) {
        SectionHeading(title)
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            items(cards, key = { "$keyPrefix-${it.key}" }) { card ->
                EditorialCard(
                    card = card,
                    vm = vm,
                    onClick = { onOpen(card) },
                    onPlay = { onPlay(card) }
                )
            }
        }
    }
}

private enum class HomeKind { ALBUM, ARTIST, PLAYLIST, LIKED, GENRE, SONG_RADIO }

private data class HomeCard(
    val key: String,
    val title: String,
    val subtitle: String,
    val artwork: String?,
    val kind: HomeKind,
    val tracks: List<DownloadedTrackEntity>,
    val playlistId: String? = null
)

private fun timeOfDayGreeting(hour: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)): String = when (hour) {
    in 5..11 -> "Good morning"
    in 12..17 -> "Good afternoon"
    else -> "Good evening"
}

@Composable
private fun ContinueListeningCard(
    track: Track,
    isPlaying: Boolean,
    onOpen: () -> Unit,
    onTogglePlay: () -> Unit
) {
    val accent = rememberArtworkAccentColor(track.thumbnailUrl, fallback = OpenfyColors.PrimaryAccent)
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(shape)
            .background(
                Brush.horizontalGradient(
                    listOf(accent.toMiniPlayerTopTint(), accent.toMiniPlayerBottomTint())
                )
            )
            .border(0.75.dp, Color.White.copy(alpha = 0.08f), shape)
            .clickable(onClick = onOpen)
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TrackArtwork(
                    url = track.thumbnailUrl,
                    size = 56.dp,
                    corner = 10.dp,
                    modifier = Modifier.shadow(10.dp, RoundedCornerShape(10.dp))
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = if (isPlaying) "NOW PLAYING" else "PICK UP WHERE YOU LEFT OFF",
                        style = MaterialTheme.typography.labelSmall,
                        color = OpenfyColors.BrightHighlight,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = track.displayTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = track.displayArtist,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.72f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(10.dp))
                OpenfyPlayFab(
                    onClick = onTogglePlay,
                    playing = isPlaying,
                    size = 42.dp,
                    containerColor = Color.White,
                    contentColor = Color.Black,
                    elevation = 8.dp
                )
            }
            ContinueListeningProgressBar()
        }
    }
}

@Composable
private fun ContinueListeningProgressBar() {
    val positionMs by PlayerController.positionMs.collectAsState()
    val durationMs by PlayerController.durationMs.collectAsState()
    if (durationMs <= 0L) return
    val progress = (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .padding(bottom = 2.dp)
            .height(2.2.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.16f))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(progress)
                .fillMaxHeight()
                .clip(CircleShape)
                .background(Color.White)
        )
    }
}

@Composable
private fun QuickCard(
    card: HomeCard,
    vm: AppViewModel,
    active: Boolean,
    playing: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onPlay: () -> Unit
) {
    val shape = RoundedCornerShape(8.dp)
    Row(
        modifier = modifier
            .heightIn(min = 56.dp)
            .clip(shape)
            .background(Color.White.copy(alpha = if (active) 0.13f else 0.08f))
            .combinedClickable(onClick = onClick, onLongClick = onPlay),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.size(56.dp)) {
            HomeArtwork(card = card, size = 56.dp, corner = 0.dp, vm = vm)
            if (active) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(4.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.56f))
                        .padding(horizontal = 4.dp, vertical = 4.dp)
                ) {
                    PlayingIndicator(playing = playing)
                }
            }
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = card.title,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = if (active) OpenfyColors.BrightHighlight else OpenfyColors.TextPrimary,
            modifier = Modifier
                .weight(1f)
                .padding(end = 10.dp, top = 4.dp, bottom = 4.dp)
        )
    }
}

@Composable
private fun TopPlayedCard(
    track: DownloadedTrackEntity,
    isCurrent: Boolean,
    isPlaying: Boolean,
    onPlay: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(150.dp)
            .pressableScale(0.97f, onClick = onPlay)
    ) {
        Box(modifier = Modifier.size(150.dp)) {
            TrackArtwork(
                url = track.thumbnailUrl,
                size = 150.dp,
                corner = 10.dp,
                modifier = Modifier.shadow(10.dp, RoundedCornerShape(10.dp))
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(54.dp)
                    .clip(RoundedCornerShape(bottomStart = 10.dp, bottomEnd = 10.dp))
                    .background(
                        Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f)))
                    )
            )
            OpenfyPlayFab(
                onClick = onPlay,
                playing = isCurrent && isPlaying,
                size = 38.dp,
                elevation = 10.dp,
                contentDescription = "Play ${track.title}",
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp)
            )
        }
        Spacer(Modifier.height(9.dp))
        Text(
            text = track.title,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = if (isCurrent) OpenfyColors.BrightHighlight else OpenfyColors.TextPrimary
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = listOfNotNull(
                track.artist.takeIf { it.isNotBlank() },
                UiTextPolicy.plays(track.playCount)
            ).joinToString(" · "),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodySmall,
            color = OpenfyColors.TextSecondary
        )
    }
}

@Composable
private fun EditorialCard(
    card: HomeCard,
    vm: AppViewModel,
    onClick: () -> Unit,
    onPlay: () -> Unit
) {
    val isArtist = card.kind == HomeKind.ARTIST
    Column(
        modifier = Modifier
            .width(150.dp)
            .pressableScale(0.97f, onClick = onClick),
        horizontalAlignment = if (isArtist) Alignment.CenterHorizontally else Alignment.Start
    ) {
        Box(modifier = Modifier.size(150.dp)) {
            HomeArtwork(
                card = card,
                size = 150.dp,
                corner = 10.dp,
                vm = vm,
                modifier = Modifier.shadow(
                    elevation = 10.dp,
                    shape = if (isArtist) CircleShape else RoundedCornerShape(10.dp)
                )
            )
            OpenfyPlayFab(
                onClick = onPlay,
                size = 38.dp,
                elevation = 10.dp,
                contentDescription = "Play ${card.title}",
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(if (isArtist) 4.dp else 8.dp)
            )
        }
        Spacer(Modifier.height(9.dp))
        Text(
            text = card.title,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = OpenfyColors.TextPrimary,
            textAlign = if (isArtist) TextAlign.Center else TextAlign.Start
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = card.subtitle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodySmall,
            color = OpenfyColors.TextSecondary,
            textAlign = if (isArtist) TextAlign.Center else TextAlign.Start
        )
    }
}

@Composable
private fun HomeArtwork(
    card: HomeCard,
    size: Dp,
    corner: Dp,
    vm: AppViewModel,
    modifier: Modifier = Modifier
) {
    when {
        card.kind == HomeKind.GENRE -> GenreArtwork(
            name = card.title,
            size = size,
            corner = corner,
            modifier = modifier
        )
        card.kind == HomeKind.ARTIST -> ArtistAvatar(
            name = card.title,
            vm = vm,
            size = size,
            modifier = modifier
        )
        card.kind == HomeKind.LIKED -> Box(
            modifier = modifier
                .size(size)
                .clip(RoundedCornerShape(corner))
                .background(
                    Brush.linearGradient(
                        listOf(OpenfyColors.BrightHighlight, Color(0xFF0E6B38), Color(0xFF0A2E1B))
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Rounded.Favorite,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(size * 0.42f)
            )
        }
        !card.artwork.isNullOrBlank() -> TrackArtwork(
            url = card.artwork,
            size = size,
            corner = corner,
            modifier = modifier
        )
        card.kind == HomeKind.ALBUM -> Box(
            modifier = modifier
                .size(size)
                .clip(RoundedCornerShape(corner))
                .background(Brush.linearGradient(listOf(Color(0xFF2C2C36), Color(0xFF16161C)))),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.Album, null, tint = Color.White.copy(alpha = 0.72f), modifier = Modifier.size(size * 0.40f))
        }
        else -> Box(
            modifier = modifier
                .size(size)
                .clip(RoundedCornerShape(corner))
                .background(Brush.linearGradient(listOf(Color(0xFF198541), Color(0xFF0C351C)))),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.LibraryMusic, null, tint = Color.White, modifier = Modifier.size(size * 0.40f))
        }
    }
}

private fun playHomeCard(card: HomeCard, vm: AppViewModel) {
    when (card.kind) {
        HomeKind.PLAYLIST -> {
            val playlistId = card.playlistId
            if (!playlistId.isNullOrBlank()) {
                vm.playPlaylist(playlistId, shuffle = vm.currentShuffleMode())
            } else {
                val tracks = card.tracks.map { it.toTrack() }
                if (tracks.isNotEmpty()) vm.playMixed(tracks, vm.currentShuffleMode())
            }
        }
        HomeKind.LIKED -> vm.playFavorites(shuffle = vm.currentShuffleMode())
        HomeKind.ARTIST -> if (card.tracks.isNotEmpty()) vm.playArtist(card.title, shuffle = vm.currentShuffleMode())
        HomeKind.GENRE -> if (card.tracks.isNotEmpty()) vm.playGenre(card.title, shuffle = true)
        HomeKind.SONG_RADIO -> card.tracks.firstOrNull()?.let { vm.startSongRadio(it.toTrack()) }
        HomeKind.ALBUM -> {
            val tracks = card.tracks.map { it.toTrack() }
            if (tracks.isNotEmpty()) vm.playMixed(tracks, vm.currentShuffleMode())
        }
    }
}

@Composable
private fun HomeCardSheet(card: HomeCard, vm: AppViewModel, onDismiss: () -> Unit) {
    val tracks = card.tracks
    val shuffle by PlayerController.shuffle.collectAsState()
    val globalShuffle by PlayerController.globalShuffle.collectAsState()
    val currentTrack by PlayerController.currentTrack.collectAsState()
    val albumCatalogTracks by vm.albumCatalogTracks.collectAsState()
    val accent = rememberArtworkAccentColor(card.artwork, fallback = OpenfyColors.PrimaryAccent)
    val isAlbum = card.kind == HomeKind.ALBUM
    val albumArtist = remember(tracks) { tracks.firstOrNull()?.let(LibraryGroupingPolicy::albumArtist).orEmpty() }
    LaunchedEffect(isAlbum, albumArtist, card.title) {
        if (isAlbum && albumArtist.isNotBlank()) {
            vm.loadAlbumCatalogTracks(albumArtist, card.title, card.artwork)
        }
    }
    val onlineTracks = if (isAlbum && albumArtist.isNotBlank()) {
        albumCatalogTracks[AlbumTrackMergePolicy.albumKey(albumArtist, card.title)].orEmpty()
    } else {
        emptyList()
    }
    val mergedTracks = remember(tracks, onlineTracks, isAlbum) {
        if (isAlbum) AlbumTrackMergePolicy.merge(tracks, onlineTracks)
        else tracks.map { AlbumSheetTrack.Downloaded(it) }
    }
    val totalDurationSeconds = remember(mergedTracks) {
        mergedTracks.sumOf { it.durationSeconds }
    }
    val sheetSubtitle = if (isAlbum) {
        HomeUiPolicy.albumSheetSubtitle(
            artist = albumArtist,
            trackCount = mergedTracks.size,
            totalDurationSeconds = totalDurationSeconds
        )
    } else {
        HomeUiPolicy.sheetDetailSubtitle(
            kindLabel = if (card.kind == HomeKind.LIKED) "Playlist" else card.kind.name,
            cardSubtitle = card.subtitle
        )
    }
    val queueableTracks = remember(mergedTracks) {
        AlbumTrackMergePolicy.downloadedQueue(mergedTracks)
    }
    var optionsOnlineTrack by remember { mutableStateOf<Track?>(null) }

    optionsOnlineTrack?.let { onlineTrack ->
        TrackOptionsSheet(
            title = onlineTrack.displayTitle,
            subtitle = onlineTrack.displayArtist,
            artworkUrl = onlineTrack.thumbnailUrl,
            actions = listOf(
                SheetAction("Play now", Icons.Rounded.PlayArrow) {
                    vm.play(onlineTrack)
                    onDismiss()
                },
                SheetAction("Start song radio", Icons.Rounded.Headphones) {
                    vm.startSongRadio(onlineTrack)
                    onDismiss()
                },
                SheetAction("Download", Icons.Rounded.Download) { vm.downloadOnlineAlbumTrack(onlineTrack) },
                SheetAction("Play next", Icons.AutoMirrored.Rounded.QueueMusic) { vm.playNextInQueue(onlineTrack) },
                SheetAction("Add to queue", Icons.AutoMirrored.Rounded.PlaylistPlay) { vm.enqueueTrack(onlineTrack) }
            ),
            onDismiss = { optionsOnlineTrack = null }
        )
    }

    OpenfyModalSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to accent.copy(alpha = 0.22f),
                            0.45f to Color.Transparent
                        )
                    )
                )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (card.kind == HomeKind.GENRE) {
                    GenreArtwork(name = card.title, size = 76.dp, corner = 12.dp)
                } else {
                    TrackArtwork(
                        url = card.artwork,
                        size = 76.dp,
                        corner = 12.dp,
                        modifier = Modifier.shadow(14.dp, RoundedCornerShape(12.dp))
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = card.kind.name,
                        style = MaterialTheme.typography.labelSmall,
                        color = OpenfyColors.BrightHighlight
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = card.title,
                        style = MaterialTheme.typography.headlineSmall,
                        color = OpenfyColors.TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = sheetSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = OpenfyColors.TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OpenfyCircleIconButton(
                    icon = Icons.Rounded.Shuffle,
                    contentDescription = "Shuffle",
                    onClick = { PlayerController.setShuffle(!shuffle) },
                    size = 42.dp,
                    iconSize = 21.dp,
                    containerColor = if (shuffle) OpenfyColors.PrimaryAccent.copy(alpha = 0.18f) else OpenfyColors.InteractiveSurface,
                    contentColor = ModeTint(shuffle),
                    showActiveDot = shuffle
                )
                Spacer(Modifier.width(10.dp))
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(if (globalShuffle) OpenfyColors.PrimaryAccent.copy(alpha = 0.18f) else OpenfyColors.InteractiveSurface)
                        .clickable { vm.toggleGlobalShuffle() },
                    contentAlignment = Alignment.Center
                ) {
                    GlobalShuffleIcon(tint = ModeTint(globalShuffle))
                }
                Spacer(Modifier.weight(1f))
                OpenfyPlayFab(
                    onClick = {
                        if (isAlbum) {
                            vm.playDownloadedTracks(
                                queueableTracks,
                                shuffle = vm.currentShuffleMode()
                            )
                        } else {
                            playHomeCard(card, vm)
                        }
                        onDismiss()
                    },
                    size = 50.dp,
                    enabled = tracks.isNotEmpty() || card.playlistId != null
                )
            }

            HorizontalDivider(
                color = OpenfyColors.HairlineDivider,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)
            )

            LazyColumn(
                modifier = Modifier.heightIn(max = 380.dp),
                contentPadding = PaddingValues(bottom = 12.dp)
            ) {
                itemsIndexed(mergedTracks, key = { _, item -> item.key }) { idx, item ->
                    when (item) {
                        is AlbumSheetTrack.Downloaded -> {
                            val track = item.entity
                            val isCurrent = currentTrack?.id == track.id
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (card.kind == HomeKind.GENRE) {
                                            vm.playGenre(card.title, shuffle = true, startTrackId = track.id)
                                        } else {
                                            vm.playDownloadedTracks(
                                                queueableTracks,
                                                shuffle = vm.currentShuffleMode(),
                                                startTrackId = track.id
                                            )
                                        }
                                        onDismiss()
                                    }
                                    .padding(horizontal = 20.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${idx + 1}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (isCurrent) OpenfyColors.BrightHighlight else OpenfyColors.TextTertiary,
                                    modifier = Modifier.width(24.dp),
                                    textAlign = TextAlign.Center
                                )
                                Spacer(Modifier.width(8.dp))
                                TrackArtwork(url = track.thumbnailUrl, size = 44.dp, corner = 7.dp)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = track.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.SemiBold,
                                        color = if (isCurrent) OpenfyColors.BrightHighlight else OpenfyColors.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val dur = if (track.durationSeconds > 0) formatTime(track.durationSeconds * 1000L) else ""
                                    Text(
                                        text = if (dur.isEmpty()) track.artist else "${track.artist} · $dur",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = OpenfyColors.TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        is AlbumSheetTrack.OnlineOnly -> {
                            val onlineTrack = item.track
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .combinedClickable(
                                        onClick = {
                                            vm.play(onlineTrack)
                                            onDismiss()
                                        },
                                        onLongClick = { optionsOnlineTrack = onlineTrack }
                                    )
                                    .padding(start = 20.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${idx + 1}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = OpenfyColors.TextTertiary,
                                    modifier = Modifier.width(24.dp),
                                    textAlign = TextAlign.Center
                                )
                                Spacer(Modifier.width(8.dp))
                                Box(modifier = Modifier.graphicsLayer { alpha = 0.52f }) {
                                    TrackArtwork(url = onlineTrack.thumbnailUrl, size = 44.dp, corner = 7.dp)
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = onlineTrack.displayTitle,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Medium,
                                        color = OpenfyColors.TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val dur = if (onlineTrack.durationSeconds > 0) formatTime(onlineTrack.durationSeconds * 1000L) else ""
                                    Text(
                                        text = listOfNotNull(
                                            "Not downloaded",
                                            onlineTrack.displayArtist.takeIf { it.isNotBlank() },
                                            dur.takeIf { it.isNotEmpty() }
                                        ).joinToString(" · "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = OpenfyColors.TextTertiary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(
                                    onClick = { vm.downloadOnlineAlbumTrack(onlineTrack) },
                                    modifier = Modifier.size(38.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Download,
                                        contentDescription = "Download ${onlineTrack.displayTitle}",
                                        tint = OpenfyColors.TextSecondary,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { optionsOnlineTrack = onlineTrack },
                                    modifier = Modifier.size(38.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.MoreVert,
                                        contentDescription = "More options",
                                        tint = OpenfyColors.TextSecondary,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// ArtistScreen — full-bleed modern hero banner + editorial shelves
// ---------------------------------------------------------------------------

@Composable
fun ArtistScreen(vm: AppViewModel, nav: NavController, artistCredit: String) {
    val artistName = LibraryGroupingPolicy.artistName(artistCredit)
    val context = LocalContext.current
    val tracks by vm.library.collectAsState(initial = emptyList())
    val artistArtworks by vm.artistArtworks.collectAsState()
    val artistAlbumCatalogs by vm.artistAlbumCatalogs.collectAsState()
    val artistAlbumCatalogLoading by vm.artistAlbumCatalogLoading.collectAsState()
    val collectionTracks by vm.collectionTracks.collectAsState()
    val collectionLoading by vm.collectionLoading.collectAsState()
    val downloadQueue by vm.downloadQueue.collectAsState()
    val currentTrack by PlayerController.currentTrack.collectAsState()
    val isPlaying by PlayerController.isPlaying.collectAsState()
    val shuffle by PlayerController.shuffle.collectAsState()
    val globalShuffle by PlayerController.globalShuffle.collectAsState()
    val bottomPadding = LocalBottomOverlayPadding.current

    val artistKey = LibraryGroupingPolicy.artistKey(artistName)
    val artistTracks = remember(tracks, artistKey) {
        tracks.filter { LibraryGroupingPolicy.artistKey(it.artist) == artistKey }
    }
    val heroImageUrl = artistArtworks[artistKey]
    val catalog = artistAlbumCatalogs[artistKey]
    var showAllOnlineAlbums by remember(artistKey) { mutableStateOf(false) }
    val downloadedTrackIds = remember(tracks) { tracks.mapTo(mutableSetOf()) { it.id } }
    val downloadingTrackIds = remember(downloadQueue) {
        downloadQueue.filter { it.state == DownloadState.QUEUED || it.state == DownloadState.DOWNLOADING }
            .mapTo(mutableSetOf()) { it.trackId }
    }
    val albums = remember(artistTracks) {
        artistTracks
            .groupBy(LibraryGroupingPolicy::albumKey)
            .values.map { LibraryGroupingPolicy.albumName(it.first().album) to it }
            .sortedBy { (name, _) -> name.lowercase() }
    }
    val allNotDownloadedAlbums = remember(catalog, albums) {
        ArtistAlbumCatalogPolicy.notDownloaded(
            catalog?.albums.orEmpty(),
            albums.mapTo(mutableSetOf()) { it.first },
            limit = Int.MAX_VALUE
        )
    }
    val availableOnlineAlbums = remember(allNotDownloadedAlbums, showAllOnlineAlbums) {
        if (showAllOnlineAlbums) allNotDownloadedAlbums
        else allNotDownloadedAlbums.take(ArtistAlbumCatalogPolicy.MAX_DISPLAYED_ONLINE_ALBUMS)
    }
    val albumCards = remember(albums) {
        albums.map { (albumName, albumTracks) ->
            HomeCard(
                key = "artist-album-card:$albumName",
                title = albumName,
                subtitle = UiTextPolicy.songs(albumTracks.size),
                artwork = albumTracks.firstOrNull { !it.thumbnailUrl.isNullOrBlank() }?.thumbnailUrl,
                kind = HomeKind.ALBUM,
                tracks = albumTracks
            )
        }
    }
    var openAlbumKey by remember(artistKey) { mutableStateOf<String?>(null) }
    var selectedOnlineAlbum by remember { mutableStateOf<SearchCollection?>(null) }

    LaunchedEffect(artistName) {
        vm.preloadArtistArtwork(artistName)
        vm.loadArtistAlbums(artistName)
    }

    val accent = rememberArtworkAccentColor(
        heroImageUrl ?: artistTracks.firstOrNull()?.thumbnailUrl,
        fallback = OpenfyColors.PrimaryAccent
    )
    val listState = rememberLazyListState()
    val showCollapsedBar by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 380 }
    }
    val topBarBg by animateColorAsState(
        targetValue = if (showCollapsedBar) OpenfyColors.Background.copy(alpha = 0.94f) else Color.Transparent,
        animationSpec = tween(220),
        label = "artist-bar-bg"
    )
    val topBarTitleAlpha by animateFloatAsState(
        targetValue = if (showCollapsedBar) 1f else 0f,
        animationSpec = tween(200),
        label = "artist-bar-title"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(OpenfyColors.Background)
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = bottomPadding)
        ) {
            item(key = "artist-hero") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(310.dp)
                ) {
                    if (!heroImageUrl.isNullOrBlank()) {
                        val model = remember(heroImageUrl) {
                            if (heroImageUrl.startsWith("/")) File(heroImageUrl) else heroImageUrl
                        }
                        AsyncImage(
                            model = ImageRequest.Builder(context).data(model).crossfade(300).build(),
                            contentDescription = artistName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        listOf(accent.toPlayerBackdropTop(), OpenfyColors.Background)
                                    )
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            ArtistAvatar(name = artistName, vm = vm, size = 132.dp)
                        }
                    }
                    // Smooth editorial scrim into dark background
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colorStops = arrayOf(
                                        0.0f to Color.Black.copy(alpha = 0.42f),
                                        0.40f to Color.Transparent,
                                        0.72f to OpenfyColors.Background.copy(alpha = 0.72f),
                                        1.0f to OpenfyColors.Background
                                    )
                                )
                            )
                    )
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(horizontal = 18.dp, vertical = 14.dp)
                    ) {
                        Text(
                            text = artistName,
                            style = MaterialTheme.typography.displaySmall,
                            color = Color.White,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "${UiTextPolicy.countNoun(artistTracks.size, "downloaded song")} · ${UiTextPolicy.albums(albums.size)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.76f)
                        )
                    }
                }
            }

            item(key = "artist-actions") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(accent.copy(alpha = 0.14f), Color.Transparent)
                            )
                        )
                        .padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OpenfyCircleIconButton(
                        icon = Icons.Rounded.Shuffle,
                        contentDescription = "Shuffle",
                        onClick = { PlayerController.toggleShuffle() },
                        size = 44.dp,
                        iconSize = 22.dp,
                        containerColor = if (shuffle) OpenfyColors.PrimaryAccent.copy(alpha = 0.18f) else OpenfyColors.InteractiveSurface,
                        contentColor = ModeTint(shuffle),
                        showActiveDot = shuffle
                    )
                    Spacer(Modifier.width(10.dp))
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(if (globalShuffle) OpenfyColors.PrimaryAccent.copy(alpha = 0.18f) else OpenfyColors.InteractiveSurface)
                            .clickable { vm.toggleGlobalShuffle() },
                        contentAlignment = Alignment.Center
                    ) {
                        GlobalShuffleIcon(tint = ModeTint(globalShuffle))
                    }
                    Spacer(Modifier.weight(1f))
                    OpenfyPlayFab(
                        onClick = { vm.playArtist(artistName, shuffle) },
                        enabled = artistTracks.isNotEmpty(),
                        size = 56.dp,
                        contentDescription = "Play all"
                    )
                }
            }

            if (albumCards.isNotEmpty()) {
                item(key = "artist-albums-shelf") {
                    HomeCardShelf(
                        title = "In your library",
                        cards = albumCards,
                        keyPrefix = "artist-lib",
                        vm = vm,
                        onOpen = { openAlbumKey = it.key },
                        onPlay = { vm.playArtistAlbum(artistName, it.title, shuffle) }
                    )
                }
            }

            item(key = "artist-online-header") {
                SectionHeading(
                    title = "Discography",
                    action = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (allNotDownloadedAlbums.size > ArtistAlbumCatalogPolicy.MAX_DISPLAYED_ONLINE_ALBUMS) {
                                TextButton(onClick = { showAllOnlineAlbums = !showAllOnlineAlbums }) {
                                    Text(
                                        text = if (showAllOnlineAlbums) "Show less" else "Load all",
                                        color = OpenfyColors.TextSecondary,
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                }
                            }
                            if (artistKey in artistAlbumCatalogLoading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.padding(10.dp).size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = OpenfyColors.BrightHighlight
                                )
                            } else {
                                OpenfyCircleIconButton(
                                    icon = Icons.Rounded.Refresh,
                                    contentDescription = "Refresh artist albums",
                                    onClick = { vm.loadArtistAlbums(artistName, forceRefresh = true) },
                                    size = 34.dp,
                                    iconSize = 18.dp
                                )
                            }
                        }
                    }
                )
            }

            if (availableOnlineAlbums.isNotEmpty()) {
                item(key = "artist-online-row") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        items(availableOnlineAlbums, key = { "online-album:${it.id}" }) { album ->
                            OnlineArtistAlbumCard(
                                album = album,
                                onOpen = {
                                    selectedOnlineAlbum = album
                                    vm.showCollection(album)
                                },
                                onDownload = { vm.downloadCollection(album) }
                            )
                        }
                    }
                }
            } else {
                item(key = "artist-online-status") {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        when {
                            artistKey in artistAlbumCatalogLoading -> {
                                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = OpenfyColors.BrightHighlight)
                                Spacer(Modifier.width(10.dp))
                                Text("Looking for more albums…", style = MaterialTheme.typography.bodySmall, color = OpenfyColors.TextSecondary)
                            }
                            catalog != null -> Text(
                                "No additional albums found.",
                                style = MaterialTheme.typography.bodySmall,
                                color = OpenfyColors.TextSecondary
                            )
                            else -> Text(
                                "Connect to the internet to browse more releases.",
                                style = MaterialTheme.typography.bodySmall,
                                color = OpenfyColors.TextSecondary
                            )
                        }
                    }
                }
            }

            item(key = "artist-songs-header") { SectionHeading("Songs") }
            if (artistTracks.isEmpty()) {
                item(key = "artist-songs-empty") {
                    Text(
                        text = "No downloaded songs for this artist yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = OpenfyColors.TextSecondary,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp)
                    )
                }
            }
            itemsIndexed(artistTracks, key = { _, it -> it.id }) { idx, track ->
                val isCurrent = currentTrack?.id == track.id
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { vm.playArtist(artistName, shuffle, startTrackId = track.id) }
                        .padding(horizontal = 16.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(modifier = Modifier.width(24.dp), contentAlignment = Alignment.Center) {
                        if (isCurrent) {
                            PlayingIndicator(playing = isPlaying)
                        } else {
                            Text(
                                text = "${idx + 1}",
                                style = MaterialTheme.typography.labelMedium,
                                color = OpenfyColors.TextTertiary
                            )
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    TrackArtwork(url = track.thumbnailUrl, size = 48.dp, corner = 8.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = track.title,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.SemiBold,
                            color = if (isCurrent) OpenfyColors.BrightHighlight else OpenfyColors.TextPrimary
                        )
                        Spacer(Modifier.height(2.dp))
                        val dur = if (track.durationSeconds > 0) formatTime(track.durationSeconds * 1000L) else ""
                        Text(
                            text = listOf(track.album.takeIf { it.isNotBlank() && !it.equals("Uncategorized", true) } ?: track.artist, dur)
                                .filter { it.isNotBlank() }
                                .joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = OpenfyColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // Floating / collapsing transparent top bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(topBarBg)
                .statusBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OpenfyBackButton(onClick = { nav.popBackStack() }, overMedia = !showCollapsedBar)
            Spacer(Modifier.width(12.dp))
            Text(
                text = artistName,
                style = MaterialTheme.typography.titleLarge,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .graphicsLayer { alpha = topBarTitleAlpha }
            )
            SleepTimerStatus()
            DownloadStatusControl(vm)
            TopBarMenu(vm, overMedia = !showCollapsedBar)
        }

        albumCards.firstOrNull { it.key == openAlbumKey }?.let { selected ->
            HomeCardSheet(card = selected, vm = vm, onDismiss = { openAlbumKey = null })
        }
        selectedOnlineAlbum?.let { selected ->
            OnlineArtistAlbumSheet(
                collection = selected,
                tracks = collectionTracks,
                loading = collectionLoading,
                downloadedTrackIds = downloadedTrackIds,
                downloadingTrackIds = downloadingTrackIds,
                vm = vm,
                onDismiss = {
                    selectedOnlineAlbum = null
                    vm.closeCollection()
                }
            )
        }
    }
}

@Composable
private fun OnlineArtistAlbumCard(
    album: SearchCollection,
    onOpen: () -> Unit,
    onDownload: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(148.dp)
            .pressableScale(0.97f, onClick = onOpen)
    ) {
        Box(Modifier.size(148.dp)) {
            TrackArtwork(
                url = album.thumbnailUrl,
                size = 148.dp,
                corner = 10.dp,
                contentDescription = "Artwork for ${album.title}",
                modifier = Modifier.shadow(10.dp, RoundedCornerShape(10.dp))
            )
            OpenfyCircleIconButton(
                icon = Icons.Rounded.Download,
                contentDescription = "Download ${album.title}",
                onClick = onDownload,
                size = 36.dp,
                iconSize = 18.dp,
                containerColor = Color.Black.copy(alpha = 0.65f),
                contentColor = Color.White,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp)
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = album.title,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = OpenfyColors.TextPrimary
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = album.subtitle.ifBlank { "Album" },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodySmall,
            color = OpenfyColors.TextSecondary
        )
    }
}

@Composable
private fun OnlineArtistAlbumSheet(
    collection: SearchCollection,
    tracks: List<Track>,
    loading: Boolean,
    downloadedTrackIds: Set<String>,
    downloadingTrackIds: Set<String>,
    vm: AppViewModel,
    onDismiss: () -> Unit
) {
    CollectionPreviewSheet(
        title = collection.title,
        kindLabel = collection.kind.label,
        artworkUrl = collection.thumbnailUrl,
        tracks = tracks,
        loading = loading,
        downloadedTrackIds = downloadedTrackIds,
        downloadingTrackIds = downloadingTrackIds,
        onPlayAll = {
            vm.playCollection(collection)
            onDismiss()
        },
        onDownloadAll = { vm.downloadCollection(collection) },
        onPlayTrack = { track -> vm.play(track, tracks) },
        onDownloadTrack = { track -> vm.downloadOnlineAlbumTrack(track) },
        onPreloadTrack = { },
        onDismiss = onDismiss
    )
}

/** Shared modern bottom sheet for previewing online albums/playlists from Artist or Search. */
@Composable
internal fun CollectionPreviewSheet(
    title: String,
    kindLabel: String,
    artworkUrl: String?,
    tracks: List<Track>,
    loading: Boolean,
    downloadedTrackIds: Set<String>,
    downloadingTrackIds: Set<String>,
    onPlayAll: () -> Unit,
    onDownloadAll: () -> Unit,
    onPlayTrack: (Track) -> Unit,
    onDownloadTrack: (Track) -> Unit,
    @Suppress("UNUSED_PARAMETER") onPreloadTrack: (Track) -> Unit = {},
    onDismiss: () -> Unit
) {
    val accent = rememberArtworkAccentColor(artworkUrl, fallback = OpenfyColors.PrimaryAccent)
    val downloadedCount = remember(tracks, downloadedTrackIds) { tracks.count { it.id in downloadedTrackIds } }

    OpenfyModalSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to accent.copy(alpha = 0.22f),
                            0.45f to Color.Transparent
                        )
                    )
                )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TrackArtwork(
                    url = artworkUrl,
                    size = 76.dp,
                    corner = 12.dp,
                    modifier = Modifier.shadow(14.dp, RoundedCornerShape(12.dp))
                )
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = kindLabel.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = OpenfyColors.BrightHighlight
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineSmall,
                        color = OpenfyColors.TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = if (tracks.isEmpty() && loading) "Loading tracks…"
                        else "${UiTextPolicy.songs(tracks.size)} · ${UiTextPolicy.countNoun(downloadedCount, "downloaded", "downloaded")}",
                        style = MaterialTheme.typography.bodySmall,
                        color = OpenfyColors.TextSecondary
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OpenfyTonalPillButton(
                    text = "Download all",
                    icon = Icons.Rounded.Download,
                    onClick = onDownloadAll,
                    enabled = tracks.isNotEmpty() && !loading
                )
                Spacer(Modifier.weight(1f))
                OpenfyPlayFab(
                    onClick = onPlayAll,
                    enabled = tracks.isNotEmpty(),
                    size = 50.dp,
                    contentDescription = "Play all"
                )
            }

            HorizontalDivider(
                color = OpenfyColors.HairlineDivider,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)
            )

            when {
                loading && tracks.isEmpty() -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 32.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = OpenfyColors.BrightHighlight)
                        Spacer(Modifier.width(12.dp))
                        Text("Loading songs…", style = MaterialTheme.typography.bodyMedium, color = OpenfyColors.TextSecondary)
                    }
                }
                tracks.isEmpty() -> {
                    Text(
                        text = "No songs found.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = OpenfyColors.TextSecondary,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 28.dp)
                    )
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 380.dp),
                        contentPadding = PaddingValues(bottom = 12.dp)
                    ) {
                        itemsIndexed(tracks, key = { _, it -> it.id }) { idx, track ->
                            val isDownloaded = track.id in downloadedTrackIds
                            val isDownloading = track.id in downloadingTrackIds
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onPlayTrack(track) }
                                    .padding(horizontal = 20.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${idx + 1}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = OpenfyColors.TextTertiary,
                                    modifier = Modifier.width(24.dp),
                                    textAlign = TextAlign.Center
                                )
                                Spacer(Modifier.width(8.dp))
                                TrackArtwork(url = track.thumbnailUrl, size = 42.dp, corner = 7.dp)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = track.displayTitle,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = OpenfyColors.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = listOf(track.displayArtist, track.durationText)
                                            .filter { it.isNotBlank() }
                                            .joinToString(" · "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = OpenfyColors.TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                when {
                                    isDownloaded -> Icon(
                                        Icons.Rounded.CheckCircle,
                                        contentDescription = "Downloaded",
                                        tint = OpenfyColors.BrightHighlight,
                                        modifier = Modifier.padding(horizontal = 8.dp).size(20.dp)
                                    )
                                    isDownloading -> CircularProgressIndicator(
                                        Modifier.padding(horizontal = 8.dp).size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = OpenfyColors.BrightHighlight
                                    )
                                    else -> IconButton(
                                        onClick = { onDownloadTrack(track) },
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.Download,
                                            contentDescription = "Download ${track.displayTitle}",
                                            tint = OpenfyColors.TextSecondary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
