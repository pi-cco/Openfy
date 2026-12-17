@file:OptIn(ExperimentalMaterial3Api::class)

package com.openspotify.app.ui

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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

@Composable
fun HomeScreen(vm: AppViewModel, nav: NavController) {
    val tracks by vm.library.collectAsState(initial = emptyList())
    val playlists by vm.playlists.collectAsState(initial = emptyList())
    val favoriteIds by vm.favoriteIds.collectAsState(initial = emptySet())
    var openCard by remember { mutableStateOf<HomeCard?>(null) }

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
                item { SectionTitle("Good evening") }
                item {
                    Column(Modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        quickCards.chunked(2).forEach { rowCards ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                rowCards.forEach { card ->
                                    QuickCard(
                                        card = card,
                                        modifier = Modifier.weight(1f),
                                        onClick = { openCard = card },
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
                            SquareCard(card = card, onClick = { openCard = card }, onPlay = { playHomeCard(card, vm) })
                        }
                    }
                }
            }

            if (recentTracks.isNotEmpty()) {
                item { SectionTitle("Recently played") }
                item {
                    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(recentTracks.take(10), key = { "recent-${it.id}" }) { track ->
                            SmallTrackCard(track = track, onClick = { vm.playLibrary(listOf(track)) })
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

private enum class HomeKind { ALBUM, ARTIST, PLAYLIST, LIKED }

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
private fun QuickCard(card: HomeCard, modifier: Modifier = Modifier, onClick: () -> Unit, onPlay: () -> Unit = {}) {
    Card(
        modifier = modifier.height(56.dp).clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = RoundedCornerShape(4.dp)
    ) {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            HomeArtwork(card = card, size = 56.dp, corner = 0.dp)
            Spacer(Modifier.width(8.dp))
            Text(
                card.title,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onPlay, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Default.PlayArrow, contentDescription = "Play", tint = MaterialTheme.colorScheme.primary)
            }
            Spacer(Modifier.width(2.dp))
        }
    }
}

@Composable
private fun SquareCard(card: HomeCard, onClick: () -> Unit, onPlay: () -> Unit) {
    Column(Modifier.width(150.dp).clickable(onClick = onClick)) {
        Box {
            HomeArtwork(card = card, size = 150.dp, corner = 6.dp)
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
private fun SmallTrackCard(track: DownloadedTrackEntity, onClick: () -> Unit) {
    Column(Modifier.width(140.dp).clickable(onClick = onClick)) {
        if (!track.thumbnailUrl.isNullOrBlank()) {
            AsyncImage(
                model = artworkForSize(track.thumbnailUrl, 512),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(140.dp).clip(RoundedCornerShape(6.dp))
            )
        } else {
            Box(Modifier.size(140.dp).clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.LibraryMusic, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
        Text(track.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun HomeArtwork(card: HomeCard, size: androidx.compose.ui.unit.Dp, corner: androidx.compose.ui.unit.Dp) {
    val mod = Modifier.size(size).clip(RoundedCornerShape(corner))
    when {
        !card.artwork.isNullOrBlank() -> {
            AsyncImage(model = artworkForSize(card.artwork, 720), contentDescription = null, contentScale = ContentScale.Crop, modifier = mod)
        }
        card.kind == HomeKind.ARTIST -> {
            Box(mod.background(Brush.linearGradient(listOf(Color(0xFF5B247A), Color(0xFF1BCEDF)))), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Person, null, tint = Color.White, modifier = Modifier.size(size * 0.45f))
            }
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
        else -> vm.playMixed(tracks, vm.currentShuffleMode())
    }
}

@Composable
private fun HomeCardDialog(card: HomeCard, vm: AppViewModel, onDismiss: () -> Unit) {
    val tracks = card.tracks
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
                Row {
                    Button(onClick = { playHomeCard(card, vm); onDismiss() }) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Play")
                    }
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(onClick = {
                        val tks = card.tracks.map { it.toTrack() }
                        if (tks.isNotEmpty()) vm.playMixed(tks, true)
                        onDismiss()
                    }) {
                        Icon(Icons.Default.Shuffle, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Shuffle")
                    }
                }
                Spacer(Modifier.height(10.dp))
                LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                    items(tracks) { track ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    vm.playLibrary(card.tracks, card.tracks.indexOf(track).coerceAtLeast(0))
                                    onDismiss()
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val dur = if (track.durationSeconds > 0) {
                                    val m = track.durationSeconds / 60
                                    val s = track.durationSeconds % 60
                                    "%d:%02d".format(m, s)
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
