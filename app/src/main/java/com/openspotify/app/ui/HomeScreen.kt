@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.openspotify.app.ui

import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Pause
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.openspotify.app.R
import com.openspotify.app.data.artist.ArtistAlbumCatalogPolicy
import com.openspotify.app.data.db.DownloadedTrackEntity
import com.openspotify.app.data.model.DownloadState
import com.openspotify.app.data.model.SearchCollection
import com.openspotify.app.data.model.Track
import com.openspotify.app.player.PlayerController
import java.util.Calendar
import java.util.Locale

@Composable
fun HomeScreen(vm: AppViewModel, nav: NavController) {
    val tracks by vm.library.collectAsState(initial = emptyList())
    val playlists by vm.playlists.collectAsState(initial = emptyList())
    val favoriteIds by vm.favoriteIds.collectAsState(initial = emptySet())
    val currentTrack by PlayerController.currentTrack.collectAsState()
    val isPlaying by PlayerController.isPlaying.collectAsState()
    val positionMs by PlayerController.positionMs.collectAsState()
    val durationMs by PlayerController.durationMs.collectAsState()
    var openCard by remember { mutableStateOf<HomeCard?>(null) }

    val openCardTarget: (HomeCard) -> Unit = { card ->
        when (card.kind) {
            HomeKind.ARTIST -> nav.navigate("artist/${Uri.encode(card.title)}")
            HomeKind.PLAYLIST -> {
                val id = card.playlistId
                if (!id.isNullOrBlank()) nav.navigate("favourites/$id") else openCard = card
            }
            HomeKind.LIKED -> nav.navigate("favourites")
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
        val allAlbums = tracks.groupBy { it.album.ifBlank { "Uncategorized" } }
            .map { (name, items) ->
                HomeCard(
                    key = "album:$name",
                    title = name,
                    subtitle = "Album • ${items.size} song${if (items.size == 1) "" else "s"}",
                    artwork = items.firstOrNull { !it.thumbnailUrl.isNullOrBlank() }?.thumbnailUrl,
                    kind = HomeKind.ALBUM,
                    tracks = items
                )
            }
            .sortedByDescending { it.tracks.maxOfOrNull { t -> maxOf(t.lastPlayedAt, t.addedAt) } ?: 0L }
        HomeFeedPolicy.filterNamed(allAlbums) { it.title }
    }
    val artists = remember(tracks) {
        val allArtists = tracks.groupBy { it.artist.ifBlank { "Unknown artist" } }
            .map { (name, items) ->
                HomeCard(
                    key = "artist:$name",
                    title = name,
                    subtitle = "Artist radio • ${items.size} song${if (items.size == 1) "" else "s"}",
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
            val albumName = track.album.takeIf { it.isNotBlank() } ?: "Uncategorized"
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
                subtitle = "Playlist • ${it.trackCount} song${if (it.trackCount == 1) "" else "s"}",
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
                    subtitle = "Radio • ${items.size} song${if (items.size == 1) "" else "s"}",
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
                title = "Liked songs",
                subtitle = "Playlist • ${favoriteIds.size} song${if (favoriteIds.size == 1) "" else "s"}",
                artwork = likedTracks.firstOrNull { !it.thumbnailUrl.isNullOrBlank() }?.thumbnailUrl,
                kind = HomeKind.LIKED,
                tracks = likedTracks
            )
        } else null
        (listOfNotNull(liked) + playlistCards + albums).take(8)
    }

    val recommended = remember(artists, albums) {
        val topArtists = artists.take(8)
        val topAlbums = albums.take(8)
        (topArtists + topAlbums).distinctBy { it.key }.take(10)
    }

    Scaffold(
        containerColor = OpenfyColors.Background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(
                            painter = painterResource(id = R.mipmap.ic_launcher_foreground),
                            contentDescription = "Openfy",
                            modifier = Modifier.size(30.dp).clip(RoundedCornerShape(7.dp))
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Openfy", fontWeight = FontWeight.Bold)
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
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to OpenfyColors.PrimaryAccent.copy(alpha = 0.17f),
                            0.26f to OpenfyColors.SoftAccentContainer.copy(alpha = 0.18f),
                            0.55f to OpenfyColors.Background,
                            1.0f to OpenfyColors.Background
                        )
                    )
                )
                .padding(padding)
        ) {
            if (tracks.isEmpty() && playlists.isEmpty() && favoriteIds.isEmpty() && currentTrack == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(28.dp)
                    ) {
                        Surface(
                            color = OpenfyColors.SoftAccentContainer,
                            shape = CircleShape,
                            modifier = Modifier.size(64.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Default.LibraryMusic,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        Text(
                            greeting,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Your home will appear here once you download or stream some music.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 20.dp)
                ) {
                    item {
                        Text(
                            text = greeting,
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                        )
                    }

                    currentTrack?.let { activeTrack ->
                        item(key = "continue-listening") {
                            ContinueListeningCard(
                                track = activeTrack,
                                isPlaying = isPlaying,
                                positionMs = positionMs,
                                durationMs = durationMs,
                                onOpen = { nav.navigate("player") },
                                onTogglePlay = { PlayerController.playPause() }
                            )
                        }
                    }

                    if (quickCards.isNotEmpty()) {
                        item {
                            Column(
                                Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                quickCards.chunked(2).forEach { rowCards ->
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        rowCards.forEach { card ->
                                            QuickCard(
                                                card = card,
                                                vm = vm,
                                                modifier = Modifier.weight(1f),
                                                onClick = { openCardTarget(card) },
                                                onPlay = { playHomeCard(card, vm) }
                                            )
                                        }
                                        if (rowCards.size == 1) Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }

                    if (topPlayedTracks.isNotEmpty()) {
                        item { SectionTitle("Most played") }
                        item {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                itemsIndexed(
                                    topPlayedTracks,
                                    key = { _, track -> "most-played-${track.id}" }
                                ) { idx, track ->
                                    TopPlayedCard(
                                        track = track,
                                        onPlay = { vm.playLibrary(topPlayedTracks, idx) }
                                    )
                                }
                            }
                        }
                    }

                    if (recommended.isNotEmpty()) {
                        item { SectionTitle("Recommended for you") }
                        item {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(recommended, key = { it.key }) { card ->
                                    SquareCard(
                                        card = card,
                                        vm = vm,
                                        onClick = { openCardTarget(card) },
                                        onPlay = { playHomeCard(card, vm) }
                                    )
                                }
                            }
                        }
                    }

                    if (recentCollections.isNotEmpty()) {
                        item { SectionTitle("Recently played") }
                        item {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(recentCollections, key = { "recent-${it.key}" }) { card ->
                                    SquareCard(
                                        card = card,
                                        vm = vm,
                                        onClick = { openCardTarget(card) },
                                        onPlay = { playHomeCard(card, vm) }
                                    )
                                }
                            }
                        }
                    }

                    if (artists.isNotEmpty()) {
                        item { SectionTitle("Most listened artists") }
                        item {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(artists.take(10), key = { "top-artist-${it.key}" }) { card ->
                                    SquareCard(
                                        card = card,
                                        vm = vm,
                                        onClick = { openCardTarget(card) },
                                        onPlay = { playHomeCard(card, vm) }
                                    )
                                }
                            }
                        }
                    }

                    if (genreCards.isNotEmpty()) {
                        item { SectionTitle("Genre radios") }
                        item {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(genreCards, key = { it.key }) { card ->
                                    SquareCard(
                                        card = card,
                                        vm = vm,
                                        onClick = { openCard = card },
                                        onPlay = { playHomeCard(card, vm) }
                                    )
                                }
                            }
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

private fun timeOfDayGreeting(hour: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)): String = when (hour) {
    in 5..11 -> "Good morning"
    in 12..17 -> "Good afternoon"
    else -> "Good evening"
}

@Composable
private fun ContinueListeningCard(
    track: Track,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    onOpen: () -> Unit,
    onTogglePlay: () -> Unit
) {
    val progress = if (durationMs > 0L) {
        (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .clickable(onClick = onOpen),
        colors = CardDefaults.cardColors(containerColor = OpenfyColors.CardSurface),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, OpenfyColors.HairlineDivider)
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth().padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TrackArtwork(url = track.thumbnailUrl, size = 54.dp, corner = 8.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = if (isPlaying) "NOW PLAYING" else "CONTINUE LISTENING",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = track.displayTitle,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = track.displayArtist,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(8.dp))
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(40.dp)
                ) {
                    IconButton(onClick = onTogglePlay) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Resume",
                            tint = Color.Black
                        )
                    }
                }
            }
            if (durationMs > 0L) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth().height(2.5.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = Color.White.copy(alpha = 0.10f)
                )
            }
        }
    }
}

@Composable
private fun TopPlayedCard(
    track: DownloadedTrackEntity,
    onPlay: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(148.dp)
            .clickable(onClick = onPlay)
    ) {
        Box(modifier = Modifier.size(148.dp).clip(RoundedCornerShape(10.dp))) {
            TrackArtwork(url = track.thumbnailUrl, size = 148.dp, corner = 10.dp)
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(56.dp)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.68f))
                        )
                    )
            )
            Surface(
                color = Color.Black.copy(alpha = 0.65f),
                shape = RoundedCornerShape(50),
                modifier = Modifier.align(Alignment.TopStart).padding(6.dp)
            ) {
                Text(
                    text = "${track.playCount} play${if (track.playCount == 1) "" else "s"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                )
            }
            IconButton(
                onClick = onPlay,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(6.dp)
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
            ) {
                Icon(
                    Icons.Default.PlayArrow,
                    contentDescription = "Play ${track.title}",
                    tint = Color.Black,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            track.title,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            track.artist,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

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
private fun QuickCard(
    card: HomeCard,
    vm: AppViewModel,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onPlay: () -> Unit = {}
) {
    Card(
        modifier = modifier.height(58.dp).clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = OpenfyColors.CardSurface),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, OpenfyColors.HairlineDivider)
    ) {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            HomeArtwork(card = card, size = 58.dp, corner = 8.dp, vm = vm)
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
                modifier = Modifier.size(38.dp).padding(end = 2.dp)
            ) {
                Icon(
                    Icons.Default.PlayArrow,
                    contentDescription = "Play ${card.title}",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

@Composable
private fun SquareCard(card: HomeCard, vm: AppViewModel, onClick: () -> Unit, onPlay: () -> Unit) {
    Column(Modifier.width(150.dp).clickable(onClick = onClick)) {
        Box(modifier = Modifier.size(150.dp)) {
            HomeArtwork(card = card, size = 150.dp, corner = 10.dp, vm = vm)
            if (card.kind != HomeKind.ARTIST) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(56.dp)
                        .clip(RoundedCornerShape(bottomStart = 10.dp, bottomEnd = 10.dp))
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.65f))
                            )
                        )
                )
            }
            IconButton(
                onClick = onPlay,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(6.dp)
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
            ) {
                Icon(
                    Icons.Default.PlayArrow,
                    contentDescription = "Play ${card.title}",
                    tint = Color.Black,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            card.title,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            card.subtitle,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun HomeArtwork(card: HomeCard, size: Dp, corner: Dp, vm: AppViewModel) {
    when {
        card.kind == HomeKind.GENRE -> GenreArtwork(
            name = card.title,
            size = size,
            modifier = Modifier.clip(RoundedCornerShape(corner))
        )
        card.kind == HomeKind.ARTIST -> ArtistAvatar(name = card.title, vm = vm, size = size)
        !card.artwork.isNullOrBlank() -> TrackArtwork(
            url = card.artwork,
            size = size,
            corner = corner
        )
        card.kind == HomeKind.LIKED -> Box(
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(corner))
                .background(Brush.linearGradient(listOf(Color(0xFF1DB954), Color(0xFF143D25)))),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Default.Favorite, null, tint = Color.White, modifier = Modifier.size(size * 0.44f))
        }
        card.kind == HomeKind.ALBUM -> Box(
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(corner))
                .background(Brush.linearGradient(listOf(Color(0xFF28282E), Color(0xFF16161A)))),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Default.Album, null, tint = Color.White, modifier = Modifier.size(size * 0.44f))
        }
        else -> Box(
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(corner))
                .background(Brush.linearGradient(listOf(Color(0xFF1DB954), Color(0xFF0F5132)))),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Default.LibraryMusic, null, tint = Color.White, modifier = Modifier.size(size * 0.44f))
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
        HomeKind.ALBUM -> {
            val tracks = card.tracks.map { it.toTrack() }
            if (tracks.isNotEmpty()) vm.playMixed(tracks, vm.currentShuffleMode())
        }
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
        containerColor = OpenfyColors.ElevatedSurface,
        shape = RoundedCornerShape(16.dp),
        title = { Text(card.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column {
                Text(
                    card.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(onClick = { playHomeCard(card, vm); onDismiss() }) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Play")
                    }
                    OutlinedButton(
                        onClick = { PlayerController.setShuffle(!shuffle) },
                        border = BorderStroke(1.dp, shuffleTint),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = shuffleTint),
                        modifier = Modifier.background(ModeBackground(shuffle), RoundedCornerShape(20.dp))
                    ) {
                        Icon(Icons.Default.Shuffle, contentDescription = null, tint = shuffleTint)
                        Spacer(Modifier.width(6.dp))
                        Text("Shuffle", color = shuffleTint)
                    }
                    OutlinedButton(
                        onClick = { vm.toggleGlobalShuffle() },
                        border = BorderStroke(1.dp, globalTint),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = globalTint),
                        modifier = Modifier.background(ModeBackground(globalShuffle), RoundedCornerShape(20.dp))
                    ) {
                        GlobalShuffleIcon(tint = globalTint)
                        Spacer(Modifier.width(6.dp))
                        Text("Global shuffle", color = globalTint)
                    }
                }
                Spacer(Modifier.height(10.dp))
                LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                    items(tracks, key = { it.id }) { track ->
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
                            TrackArtwork(url = track.thumbnailUrl, size = 40.dp, corner = 6.dp)
                            Spacer(Modifier.width(10.dp))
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
    val artistKey = artistName.trim().lowercase(Locale.ROOT)
    val catalog = artistAlbumCatalogs[artistKey]
    var showAllOnlineAlbums by remember(artistKey) { mutableStateOf(false) }
    val downloadedTrackIds = remember(tracks) { tracks.mapTo(mutableSetOf()) { it.id } }
    val downloadingTrackIds = remember(downloadQueue) {
        downloadQueue.filter { it.state == DownloadState.QUEUED || it.state == DownloadState.DOWNLOADING }
            .mapTo(mutableSetOf()) { it.trackId }
    }
    val albums = remember(artistTracks) {
        artistTracks
            .groupBy { it.album.takeIf { name -> name.isNotBlank() } ?: "Uncategorized" }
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
                subtitle = "Album • ${albumTracks.size} song${if (albumTracks.size == 1) "" else "s"}",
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
        containerColor = OpenfyColors.Background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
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
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        OpenfyColors.PrimaryAccent.copy(alpha = 0.20f),
                                        OpenfyColors.SoftAccentContainer.copy(alpha = 0.14f),
                                        OpenfyColors.Background
                                    )
                                )
                            )
                    ) {
                        Column(Modifier.padding(horizontal = 14.dp, vertical = 14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Surface(
                                    shape = CircleShape,
                                    border = BorderStroke(2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                                    color = Color.Transparent
                                ) {
                                    ArtistAvatar(name = artistName, vm = vm, size = 96.dp)
                                }
                                Spacer(Modifier.width(14.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        "ARTIST",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        artistName,
                                        style = MaterialTheme.typography.headlineSmall,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        "${artistTracks.size} song${if (artistTracks.size == 1) "" else "s"} • ${albums.size} album${if (albums.size == 1) "" else "s"}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Spacer(Modifier.height(16.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = { vm.playArtist(artistName, shuffle) },
                                    enabled = artistTracks.isNotEmpty()
                                ) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Play all")
                                }
                                OutlinedButton(
                                    onClick = { PlayerController.toggleShuffle() },
                                    border = BorderStroke(1.dp, shuffleTint),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = shuffleTint),
                                    modifier = Modifier.background(ModeBackground(shuffle), RoundedCornerShape(20.dp))
                                ) {
                                    Icon(Icons.Default.Shuffle, contentDescription = null, tint = shuffleTint)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Shuffle", color = shuffleTint)
                                }
                                OutlinedButton(
                                    onClick = { vm.toggleGlobalShuffle() },
                                    border = BorderStroke(1.dp, globalTint),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = globalTint),
                                    modifier = Modifier.background(ModeBackground(globalShuffle), RoundedCornerShape(20.dp))
                                ) {
                                    GlobalShuffleIcon(tint = globalTint)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Global shuffle", color = globalTint)
                                }
                            }
                        }
                    }
                    SectionTitle("Albums")
                }

                item {
                    if (albumCards.isEmpty()) {
                        Text(
                            "No downloaded albums for this artist yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
                        )
                    } else {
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
                }

                item {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 12.dp, end = 8.dp, top = 10.dp, bottom = 2.dp),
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
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TrackArtwork(url = track.thumbnailUrl, size = 46.dp, corner = 8.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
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
                        IconButton(onClick = { vm.playArtist(artistName, shuffle, startTrackId = track.id) }) {
                            Icon(Icons.Default.PlayArrow, contentDescription = "Play ${track.title}")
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
        Modifier.width(152.dp),
        colors = CardDefaults.cardColors(containerColor = OpenfyColors.CardSurface),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, OpenfyColors.HairlineDivider)
    ) {
        Column {
            Box(Modifier.fillMaxWidth().height(152.dp).clickable(onClick = onOpen)) {
                TrackArtwork(
                    url = album.thumbnailUrl,
                    size = 152.dp,
                    corner = 0.dp,
                    contentDescription = "Artwork for ${album.title}"
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(54.dp)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f))
                            )
                        )
                )
                IconButton(
                    onClick = onDownload,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                ) {
                    Icon(
                        Icons.Default.Download,
                        contentDescription = "Download ${album.title}",
                        tint = Color.Black,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
            Text(
                album.title,
                Modifier.padding(start = 10.dp, end = 10.dp, top = 8.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                album.subtitle.ifBlank { "Album" },
                Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(
                onClick = onOpen,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)
            ) {
                Text("View tracks")
            }
        }
    }
}

@Composable
private fun OnlineArtistAlbumDialog(
    collection: SearchCollection,
    tracks: List<Track>,
    loading: Boolean,
    downloadedTrackIds: Set<String>,
    downloadingTrackIds: Set<String>,
    vm: AppViewModel,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = OpenfyColors.ElevatedSurface,
        shape = RoundedCornerShape(16.dp),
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
                            "${tracks.size} song${if (tracks.size == 1) "" else "s"} · ${tracks.count { it.id in downloadedTrackIds }} downloaded",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(6.dp))
                        LazyColumn(Modifier.heightIn(max = 380.dp)) {
                            items(tracks, key = { it.id }) { track ->
                                Row(
                                    Modifier.fillMaxWidth().padding(vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    TrackArtwork(url = track.thumbnailUrl, size = 40.dp, corner = 6.dp)
                                    Spacer(Modifier.width(10.dp))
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
                                        track.id in downloadedTrackIds -> Icon(
                                            Icons.Default.CheckCircle,
                                            contentDescription = "Downloaded",
                                            tint = MaterialTheme.colorScheme.primary
                                        )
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
                TextButton(
                    onClick = {
                        vm.playCollection(collection)
                        onDismiss()
                    },
                    enabled = tracks.isNotEmpty()
                ) { Text("Play all") }
                TextButton(onClick = onDismiss) { Text("Close") }
            }
        }
    )
}
