@file:OptIn(ExperimentalMaterial3Api::class)

package com.openspotify.app.ui

import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import coil.compose.AsyncImage
import com.openspotify.app.data.db.DownloadedTrackEntity
import com.openspotify.app.data.artist.ArtistAlbumCatalogPolicy
import com.openspotify.app.data.model.DownloadState
import com.openspotify.app.data.model.SearchCollection
import com.openspotify.app.player.PlayerController

@Composable
fun HomeScreen(vm: AppViewModel, nav: NavController) {
    val tracks by vm.library.collectAsState(initial = emptyList())
    val playlists by vm.playlists.collectAsState(initial = emptyList())
    val favoriteIds by vm.favoriteIds.collectAsState(initial = emptySet())
    var openCard by remember { mutableStateOf<HomeCard?>(null) }
    val openCardOrArtist: (HomeCard) -> Unit = { card ->
        if (card.kind == HomeKind.ARTIST) {
            nav.navigate("artist/${Uri.encode(card.title)}")
        } else {
            openCard = card
        }
    }

    val recentTracks = remember(tracks) {
        tracks.sortedByDescending { if (it.lastPlayedAt > 0) it.lastPlayedAt else it.addedAt }
    }
    val albums = remember(tracks) {
        tracks.groupBy { it.album.ifBlank { "Uncategorized" } }
            .map { (name, items) ->
                HomeCard(
                    key = "album:$name",
                    title = name,
                    subtitle = "Album • ${items.size} songs",
                    artwork = items.firstOrNull { !it.thumbnailUrl.isNullOrBlank() }?.thumbnailUrl,
                    kind = HomeKind.ALBUM,
                    tracks = items
                )
            }
            .sortedByDescending { it.tracks.maxOfOrNull { t -> maxOf(t.lastPlayedAt, t.addedAt) } ?: 0L }
    }
    val artists = remember(tracks) {
        tracks.groupBy { it.artist.ifBlank { "Unknown artist" } }
            .map { (name, items) ->
                HomeCard(
                    key = "artist:$name",
                    title = name,
                    subtitle = "Artist radio • ${items.size} songs",
                    artwork = items.firstOrNull { !it.thumbnailUrl.isNullOrBlank() }?.thumbnailUrl,
                    kind = HomeKind.ARTIST,
                    tracks = items.sortedByDescending { t -> t.playCount }
                )
            }
            .sortedByDescending { it.tracks.sumOf { t -> t.playCount } }
    }
    val recentCollections = remember(recentTracks, albums, artists) {
        val seen = mutableSetOf<String>()
        val result = mutableListOf<HomeCard>()
        for (track in recentTracks) {
            val albumName = track.album?.takeIf { it.isNotBlank() } ?: "Uncategorized"
            val albumCard = albums.firstOrNull { it.title == albumName }
            if (albumCard != null && seen.add(albumCard.key)) {
                result += albumCard
                if (result.size >= 10) break
            }
            val artistCard = artists.firstOrNull { it.title.equals(track.artist, ignoreCase = true) }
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
                subtitle = "Playlist • ${it.trackCount} songs",
                artwork = it.artwork,
                kind = HomeKind.PLAYLIST,
                tracks = emptyList(),
                playlistId = it.id
            )
        }
    }

    val genreCards = remember(tracks) {
        tracks.filter { !it.genre.isNullOrBlank() }
            .groupBy { it.genre.orEmpty() }
            .map { (name, items) ->
                HomeCard(
                    key = "genre:$name",
                    title = name,
                    subtitle = "Radio • ${items.size} songs",
                    artwork = items.firstOrNull { !it.thumbnailUrl.isNullOrBlank() }?.thumbnailUrl,
                    kind = HomeKind.GENRE,
                    tracks = items
                )
            }
            .sortedByDescending { it.tracks.sumOf { track -> track.playCount } }
            .take(10)
    }

    val quickCards = remember(albums, playlistCards, favoriteIds, tracks) {
        val liked = if (favoriteIds.isNotEmpty()) {
            val likedTracks = tracks.filter { it.id in favoriteIds }
            HomeCard("liked", "Liked songs", "Playlist • ${favoriteIds.size} songs", likedTracks.firstOrNull()?.thumbnailUrl, HomeKind.LIKED, likedTracks)
        } else null
        (listOfNotNull(liked) + playlistCards + albums).take(8)
    }

    val recommended = remember(artists, albums, tracks) {
        // Mix artists user listens to most and some albums; local only.
        val topArtists = artists.take(8)
        val topAlbums = albums.take(8)
        (topArtists + topAlbums).distinctBy { it.key }.take(10)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.foundation.Image(
                            painter = androidx.compose.ui.res.painterResource(id = com.openspotify.app.R.mipmap.ic_launcher_foreground),
                            contentDescription = "Openfy",
                            modifier = Modifier.size(30.dp).clip(RoundedCornerShape(7.dp))
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Openfy")
                    }
                },
                actions = {
                    SleepTimerStatus()
                    DownloadStatusControl(vm)
                    AudioOutputPickerButton()
                    OfflineOnlyToggle(vm)
                    TopBarMenu(vm)
                }
            )
        }
    ) { padding ->
        if (tracks.isEmpty() && playlists.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text(
                    "Your home will appear here once you download some music.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(24.dp)
                )
            }
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(bottom = 16.dp)
        ) {
            if (quickCards.isNotEmpty()) {
                item { SectionTitle("Home") }
                item {
                    Column(Modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        quickCards.chunked(2).forEach { rowCards ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                rowCards.forEach { card ->
                                    QuickCard(
                                        card = card,
                                        vm = vm,
                                        modifier = Modifier.weight(1f),
                                        onClick = { openCardOrArtist(card) },
                                        onPlay = { playHomeCard(card, vm) }
                                    )
                                }
                                if (rowCards.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            if (recommended.isNotEmpty()) {
                item { SectionTitle("Recommended for you") }
                item {
                    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(recommended, key = { it.key }) { card ->
                            SquareCard(card = card, vm = vm, onClick = { openCardOrArtist(card) }, onPlay = { playHomeCard(card, vm) })
                        }
                    }
                }
            }

            if (recentCollections.isNotEmpty()) {
                item { SectionTitle("Recently played") }
                item {
                    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(recentCollections, key = { "recent-${it.key}" }) { card ->
                            SquareCard(card = card, vm = vm, onClick = { openCardOrArtist(card) }, onPlay = { playHomeCard(card, vm) })
                        }
                    }
                }
            }

            if (artists.isNotEmpty()) {
                item { SectionTitle("Most listened artists") }
                item {
                    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(artists.take(10), key = { "top-artist-${it.key}" }) { card ->
                            SquareCard(card = card, vm = vm, onClick = { openCardOrArtist(card) }, onPlay = { playHomeCard(card, vm) })
                        }
                    }
                }
            }

            if (genreCards.isNotEmpty()) {
                item { SectionTitle("Genre radios") }
                item {
                    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(genreCards, key = { it.key }) { card ->
                            SquareCard(card = card, vm = vm, onClick = { openCard = card }, onPlay = { playHomeCard(card, vm) })
                        }
                    }
                }
            }
        }
    }

    openCard?.let { selectedHomeCard ->
        HomeCardDialog(card = selectedHomeCard, vm = vm, onDismiss = { openCard = null })
    }
}

private enum class HomeKind { ALBUM, ARTIST, PLAYLIST, LIKED, GENRE }

private data class HomeCard(
    val key: String,
    val title: String,
    val subtitle: String,
    val artwork: String?,
    val kind: HomeKind,
    val tracks: List<DownloadedTrackEntity>,
    val playlistId: String? = null
)

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp)
    )
}

@Composable
private fun QuickCard(card: HomeCard, vm: AppViewModel, modifier: Modifier = Modifier, onClick: () -> Unit, onPlay: () -> Unit = {}) {
    Card(
        modifier = modifier.height(56.dp).clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = RoundedCornerShape(4.dp)
    ) {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            HomeArtwork(card = card, size = 56.dp, corner = 0.dp, vm = vm)
            Spacer(Modifier.width(8.dp))
            Text(
                card.title,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = onPlay,
                modifier = Modifier.size(40.dp).padding(end = 4.dp)
            ) {
                Icon(
                    Icons.Default.PlayArrow,
                    contentDescription = "Play",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(Modifier.width(4.dp))
        }
    }
}

@Composable
private fun SquareCard(card: HomeCard, vm: AppViewModel, onClick: () -> Unit, onPlay: () -> Unit) {
    Column(Modifier.width(150.dp).clickable(onClick = onClick)) {
        Box {
            HomeArtwork(card = card, size = 150.dp, corner = 6.dp, vm = vm)
            IconButton(
                onClick = onPlay,
                modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp).size(34.dp)
                    .clip(RoundedCornerShape(17.dp)).background(MaterialTheme.colorScheme.primary)
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = "Play", tint = Color.Black, modifier = Modifier.size(20.dp))
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(card.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
        Text(card.subtitle, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun HomeArtwork(card: HomeCard, size: androidx.compose.ui.unit.Dp, corner: androidx.compose.ui.unit.Dp, vm: AppViewModel) {
    val shape = if (card.kind == HomeKind.ARTIST) CircleShape else RoundedCornerShape(corner)
    val mod = Modifier.size(size).clip(shape)
    when {
        card.kind == HomeKind.GENRE -> GenreArtwork(name = card.title, size = size, modifier = mod)
        card.kind == HomeKind.ARTIST -> ArtistAvatar(name = card.title, vm = vm, size = size)
        !card.artwork.isNullOrBlank() -> {
            AsyncImage(model = artworkForSize(card.artwork, 720), contentDescription = null, contentScale = ContentScale.Crop, modifier = mod)
        }
        card.kind == HomeKind.ALBUM -> {
            Box(mod.background(Brush.linearGradient(listOf(Color(0xFF232526), Color(0xFF414345)))), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Album, null, tint = Color.White, modifier = Modifier.size(size * 0.45f))
            }
        }
        else -> {
            Box(mod.background(Brush.linearGradient(listOf(Color(0xFF1DB954), Color(0xFF0F5132)))), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.LibraryMusic, null, tint = Color.White, modifier = Modifier.size(size * 0.45f))
            }
        }
    }
}


private fun playHomeCard(card: HomeCard, vm: AppViewModel) {
    val tracks = card.tracks.map { it.toTrack() }
    if (tracks.isEmpty()) return
    when (card.kind) {
        HomeKind.PLAYLIST -> card.playlistId?.let { vm.playPlaylist(it, shuffle = vm.currentShuffleMode()) } ?: vm.playMixed(tracks, vm.currentShuffleMode())
        HomeKind.ARTIST -> vm.playArtist(card.title, shuffle = vm.currentShuffleMode())
        HomeKind.GENRE -> vm.playGenre(card.title, shuffle = true)
        else -> vm.playMixed(tracks, vm.currentShuffleMode())
    }
}

@Composable
private fun HomeCardDialog(card: HomeCard, vm: AppViewModel, onDismiss: () -> Unit) {
    val tracks = card.tracks
    val shuffle by PlayerController.shuffle.collectAsState()
    val globalShuffle by PlayerController.globalShuffle.collectAsState()
    val shuffleTint = ModeTint(shuffle)
    val globalTint = ModeTint(globalShuffle)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(card.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column {
                Text(
                    card.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Button(onClick = { playHomeCard(card, vm); onDismiss() }) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Play")
                    }
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(
                        onClick = { PlayerController.setShuffle(!shuffle) },
                        border = BorderStroke(1.dp, shuffleTint),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = shuffleTint),
                        modifier = Modifier.background(ModeBackground(shuffle), RoundedCornerShape(4.dp))
                    ) {
                        Icon(Icons.Default.Shuffle, contentDescription = null, tint = shuffleTint)
                        Spacer(Modifier.width(6.dp))
                        Text("Shuffle", color = shuffleTint)
                    }
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(
                        onClick = { vm.toggleGlobalShuffle() },
                        border = BorderStroke(1.dp, globalTint),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = globalTint),
                        modifier = Modifier.background(ModeBackground(globalShuffle), RoundedCornerShape(4.dp))
                    ) {
                        GlobalShuffleIcon(tint = globalTint)
                        Spacer(Modifier.width(6.dp))
                        Text("Global shuffle", color = globalTint)
                    }
                }
                Spacer(Modifier.height(10.dp))
                LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                    items(tracks) { track ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (card.kind == HomeKind.GENRE) {
                                        vm.playGenre(card.title, shuffle = true, startTrackId = track.id)
                                    } else {
                                        vm.playDownloadedTracks(
                                            card.tracks,
                                            shuffle = vm.currentShuffleMode(),
                                            startTrackId = track.id
                                        )
                                    }
                                    onDismiss()
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val dur = if (track.durationSeconds > 0) {
                                    "${maxOf(1, ((track.durationSeconds + 30) / 60).toInt())} min"
                                } else ""
                                Text(
                                    if (dur.isEmpty()) track.artist else track.artist + " • " + dur,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
fun ArtistScreen(vm: AppViewModel, nav: NavController, artistName: String) {
    val tracks by vm.library.collectAsState(initial = emptyList())
    val artistAlbumCatalogs by vm.artistAlbumCatalogs.collectAsState()
    val artistAlbumCatalogLoading by vm.artistAlbumCatalogLoading.collectAsState()
    val collectionTracks by vm.collectionTracks.collectAsState()
    val collectionLoading by vm.collectionLoading.collectAsState()
    val downloadQueue by vm.downloadQueue.collectAsState()
    val shuffle by PlayerController.shuffle.collectAsState()
    val globalShuffle by PlayerController.globalShuffle.collectAsState()
    val shuffleTint = ModeTint(shuffle)
    val globalTint = ModeTint(globalShuffle)
    val artistTracks = remember(tracks, artistName) {
        tracks.filter { it.artist.equals(artistName, ignoreCase = true) }
    }
    val artistKey = artistName.trim().lowercase(java.util.Locale.ROOT)
    val catalog = artistAlbumCatalogs[artistKey]
    var showAllOnlineAlbums by remember(artistKey) { mutableStateOf(false) }
    val downloadedTrackIds = remember(tracks) { tracks.mapTo(mutableSetOf()) { it.id } }
    val downloadingTrackIds = remember(downloadQueue) {
        downloadQueue.filter { it.state == DownloadState.QUEUED || it.state == DownloadState.DOWNLOADING }
            .mapTo(mutableSetOf()) { it.trackId }
    }
    val albums = remember(artistTracks) {
        artistTracks
            .groupBy { it.album?.takeIf { name -> name.isNotBlank() } ?: "Uncategorized" }
            .toList()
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
                subtitle = "Album • ${albumTracks.size} songs",
                artwork = albumTracks.firstOrNull { !it.thumbnailUrl.isNullOrBlank() }?.thumbnailUrl,
                kind = HomeKind.ALBUM,
                tracks = albumTracks
            )
        }
    }
    var openAlbum by remember { mutableStateOf<HomeCard?>(null) }
    var selectedOnlineAlbum by remember { mutableStateOf<SearchCollection?>(null) }

    LaunchedEffect(artistName) { vm.loadArtistAlbums(artistName) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(artistName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = { nav.popBackStack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                    }
                },
                actions = {
                    SleepTimerStatus()
                    DownloadStatusControl(vm)
                    AudioOutputPickerButton()
                    OfflineOnlyToggle(vm)
                    TopBarMenu(vm)
                }
            )
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                item {
                    Column(Modifier.padding(horizontal = 12.dp, vertical = 12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ArtistAvatar(name = artistName, vm = vm, size = 80.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Artist", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                Text(
                                    "${artistTracks.size} songs • ${albums.size} albums",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Button(onClick = { vm.playArtist(artistName, shuffle) }) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Play all")
                            }
                            Spacer(Modifier.width(8.dp))
                            OutlinedButton(
                                onClick = { PlayerController.toggleShuffle() },
                                border = BorderStroke(1.dp, shuffleTint),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = shuffleTint),
                                modifier = Modifier.background(ModeBackground(shuffle), RoundedCornerShape(4.dp))
                            ) {
                                Icon(Icons.Default.Shuffle, contentDescription = null, tint = shuffleTint)
                                Spacer(Modifier.width(6.dp))
                                Text("Shuffle", color = shuffleTint)
                            }
                            Spacer(Modifier.width(8.dp))
                            OutlinedButton(
                                onClick = { vm.toggleGlobalShuffle() },
                                border = BorderStroke(1.dp, globalTint),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = globalTint),
                                modifier = Modifier.background(ModeBackground(globalShuffle), RoundedCornerShape(4.dp))
                            ) {
                                GlobalShuffleIcon(tint = globalTint)
                                Spacer(Modifier.width(6.dp))
                                Text("Global shuffle", color = globalTint)
                            }
                        }
                    }
                    SectionTitle("Albums")
                }

                item {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(albumCards, key = { it.key }) { card ->
                            SquareCard(
                                card = card,
                                vm = vm,
                                onClick = { openAlbum = card },
                                onPlay = { vm.playArtistAlbum(artistName, card.title, shuffle) }
                            )
                        }
                    }
                }

                item {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Albums not downloaded",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        if (allNotDownloadedAlbums.size > ArtistAlbumCatalogPolicy.MAX_DISPLAYED_ONLINE_ALBUMS) {
                            TextButton(onClick = { showAllOnlineAlbums = !showAllOnlineAlbums }) {
                                Text(if (showAllOnlineAlbums) "Show less" else "Load all")
                            }
                        }
                        if (artistKey in artistAlbumCatalogLoading) {
                            CircularProgressIndicator(Modifier.padding(12.dp).size(20.dp), strokeWidth = 2.dp)
                        } else {
                            IconButton(onClick = { vm.loadArtistAlbums(artistName, forceRefresh = true) }) {
                                Icon(Icons.Default.Refresh, contentDescription = "Refresh artist albums")
                            }
                        }
                    }
                }
                if (availableOnlineAlbums.isNotEmpty()) {
                    item {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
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
                    item {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            when {
                                artistKey in artistAlbumCatalogLoading -> {
                                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(10.dp))
                                    Text("Looking for more albums…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                catalog != null -> Text(
                                    "No additional albums found.",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                else -> Text(
                                    "Connect to the internet to find more albums.",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                item { SectionTitle("Songs") }
                if (artistTracks.isEmpty()) {
                    item {
                        Text(
                            "No downloaded songs for this artist.",
                            Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                items(artistTracks, key = { it.id }) { track ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { vm.playArtist(artistName, shuffle, startTrackId = track.id) }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val duration = if (track.durationSeconds > 0) {
                                "${maxOf(1, ((track.durationSeconds + 30) / 60).toInt())} min"
                            } else ""
                            Text(
                                if (duration.isEmpty()) track.artist else "${track.artist} • $duration",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            openAlbum?.let { selected ->
                HomeCardDialog(card = selected, vm = vm, onDismiss = { openAlbum = null })
            }
            selectedOnlineAlbum?.let { selected ->
                OnlineArtistAlbumDialog(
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
}

@Composable
private fun OnlineArtistAlbumCard(
    album: SearchCollection,
    onOpen: () -> Unit,
    onDownload: () -> Unit
) {
    Card(
        Modifier.width(150.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column {
            Box(Modifier.fillMaxWidth().height(150.dp).clickable(onClick = onOpen)) {
                if (!album.thumbnailUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = album.thumbnailUrl,
                        contentDescription = "Artwork for ${album.title}",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Album, contentDescription = null, modifier = Modifier.size(56.dp))
                    }
                }
            }
            Text(
                album.title,
                Modifier.padding(start = 8.dp, end = 8.dp, top = 8.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                album.subtitle.ifBlank { "Album" },
                Modifier.padding(horizontal = 8.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onOpen, modifier = Modifier.weight(1f)) { Text("Open") }
                IconButton(onClick = onDownload) {
                    Icon(Icons.Default.Download, contentDescription = "Download ${album.title}")
                }
            }
        }
    }
}

@Composable
private fun OnlineArtistAlbumDialog(
    collection: SearchCollection,
    tracks: List<com.openspotify.app.data.model.Track>,
    loading: Boolean,
    downloadedTrackIds: Set<String>,
    downloadingTrackIds: Set<String>,
    vm: AppViewModel,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(collection.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column {
                when {
                    loading && tracks.isEmpty() -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("Loading songs…")
                        }
                    }
                    tracks.isEmpty() -> Text("No songs found.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else -> {
                        Text(
                            "${tracks.size} songs · ${tracks.count { it.id in downloadedTrackIds }} downloaded",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        LazyColumn(Modifier.heightIn(max = 380.dp)) {
                            items(tracks, key = { it.id }) { track ->
                                Row(
                                    Modifier.fillMaxWidth().padding(vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(track.displayTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            listOf(track.displayArtist, track.durationText).filter { it.isNotBlank() }.joinToString(" • "),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    when {
                                        track.id in downloadedTrackIds -> Icon(Icons.Default.CheckCircle, "Downloaded")
                                        track.id in downloadingTrackIds -> CircularProgressIndicator(
                                            Modifier.padding(12.dp).size(24.dp),
                                            strokeWidth = 2.dp
                                        )
                                        else -> IconButton(onClick = { vm.downloadTrack(track) }) {
                                            Icon(Icons.Default.Download, "Download ${track.displayTitle}")
                                        }
                                    }
                                    IconButton(onClick = { vm.play(track, tracks) }) {
                                        Icon(Icons.Default.PlayArrow, "Play ${track.displayTitle}")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { vm.downloadCollection(collection) }, enabled = tracks.isNotEmpty() && !loading) {
                Text("Download all (${tracks.size})")
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { vm.playCollection(collection) }, enabled = tracks.isNotEmpty()) { Text("Play all") }
                TextButton(onClick = onDismiss) { Text("Close") }
            }
        }
    )
}
