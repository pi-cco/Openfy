package com.openfy.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.openfy.app.data.db.FavoriteTrackEntity
import com.openfy.app.data.db.PlaylistSummary
import com.openfy.app.data.db.PlaylistTrackEntity
import com.openfy.app.data.model.Track
import com.openfy.app.player.PlayerController

private const val LIKED_PLAYLIST_ID = "__liked__"

@Composable
fun FavouritesScreen(
    vm: AppViewModel,
    nav: NavController? = null,
    initialPlaylistId: String? = null
) {
    val favorites by vm.favoriteTracks.collectAsState(initial = emptyList())
    val playlistsState by vm.playlists.collectAsState(initial = null)
    val playlists = playlistsState.orEmpty()
    var openKey by remember(initialPlaylistId) { mutableStateOf(initialPlaylistId) }
    var showCreate by remember { mutableStateOf(false) }
    var renamingPlaylist by remember { mutableStateOf<PlaylistSummary?>(null) }
    var optionsPlaylist by remember { mutableStateOf<PlaylistSummary?>(null) }
    var pendingDeletePlaylist by remember { mutableStateOf<PlaylistSummary?>(null) }
    val bottomPadding = LocalBottomOverlayPadding.current

    fun handleDetailBack() {
        if (initialPlaylistId != null && nav != null) {
            nav.popBackStack()
        } else {
            openKey = null
        }
    }

    BackHandler(enabled = openKey != null) {
        handleDetailBack()
    }

    val likedOpen = openKey == LIKED_PLAYLIST_ID
    val openPlaylist = playlists.firstOrNull { it.id == openKey }

    when {
        likedOpen -> LikedSongsDetail(
            vm = vm,
            onBack = ::handleDetailBack,
            bottomPadding = bottomPadding
        )
        openPlaylist != null -> PlaylistDetail(
            vm = vm,
            playlist = openPlaylist,
            onBack = ::handleDetailBack,
            onRename = { renamingPlaylist = openPlaylist },
            onDelete = { pendingDeletePlaylist = openPlaylist },
            bottomPadding = bottomPadding
        )
        initialPlaylistId != null && playlistsState == null -> {
            OpenfyAmbientBackground(accent = OpenfyColors.PrimaryAccent, accentAlpha = 0.20f) {
                Box(Modifier.fillMaxSize())
            }
        }
        else -> {
            OpenfyAmbientBackground(accent = OpenfyColors.PrimaryAccent, accentAlpha = 0.20f) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = bottomPadding)
                ) {
                    item(key = "fav-header") {
                        OpenfyScreenHeader(
                            title = "Favourites",
                            actions = {
                                SleepTimerStatus()
                                DownloadStatusControl(vm)
                                OpenfyCircleIconButton(
                                    icon = Icons.Rounded.Add,
                                    contentDescription = "New playlist",
                                    onClick = { showCreate = true }
                                )
                                OfflineOnlyToggle(vm)
                                TopBarMenu(vm)
                            }
                        )
                    }

                    item(key = "liked-hero") {
                        Spacer(Modifier.height(6.dp))
                        val heroShape = RoundedCornerShape(18.dp)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .shadow(14.dp, heroShape, ambientColor = OpenfyColors.PrimaryAccent.copy(alpha = 0.3f))
                                .clip(heroShape)
                                .background(
                                    Brush.linearGradient(
                                        listOf(Color(0xFF1A8F46), Color(0xFF0E4D27), Color(0xFF0B2416))
                                    )
                                )
                                .border(0.75.dp, Color.White.copy(alpha = 0.12f), heroShape)
                                .clickable { openKey = LIKED_PLAYLIST_ID }
                                .padding(16.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(60.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Color.White.copy(alpha = 0.16f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Favorite,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(30.dp)
                                    )
                                }
                                Spacer(Modifier.width(14.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = "Liked Songs",
                                        style = MaterialTheme.typography.titleLarge,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = UiTextPolicy.songs(favorites.size),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color.White.copy(alpha = 0.78f)
                                    )
                                }
                                OpenfyCircleIconButton(
                                    icon = Icons.Rounded.Shuffle,
                                    contentDescription = "Shuffle Liked Songs",
                                    onClick = { vm.playFavorites(shuffle = true) },
                                    size = 38.dp,
                                    containerColor = Color.White.copy(alpha = 0.14f),
                                    contentColor = Color.White,
                                    enabled = favorites.isNotEmpty()
                                )
                                Spacer(Modifier.width(8.dp))
                                OpenfyPlayFab(
                                    onClick = { vm.playFavorites() },
                                    enabled = favorites.isNotEmpty(),
                                    size = 44.dp,
                                    containerColor = Color.White,
                                    contentColor = Color.Black,
                                    elevation = 8.dp,
                                    contentDescription = "Play Liked Songs"
                                )
                            }
                        }
                    }

                    item(key = "pl-section") {
                        SectionHeading(
                            title = "Playlists",
                            action = {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OpenfyPillChip(
                                        label = "Import",
                                        leadingIcon = Icons.Rounded.Link,
                                        selected = false,
                                        onClick = { vm.openImportSheet() },
                                        height = 32.dp
                                    )
                                    OpenfyPillChip(
                                        label = "New",
                                        leadingIcon = Icons.Rounded.Add,
                                        selected = false,
                                        onClick = { showCreate = true },
                                        height = 32.dp
                                    )
                                }
                            }
                        )
                    }

                    if (playlists.isEmpty()) {
                        item(key = "pl-empty") {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(OpenfyColors.CardSurface)
                                        .clickable { showCreate = true }
                                        .padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(50.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(OpenfyColors.PrimaryAccent.copy(alpha = 0.16f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Rounded.Add, contentDescription = null, tint = OpenfyColors.BrightHighlight, modifier = Modifier.size(26.dp))
                                    }
                                    Spacer(Modifier.width(14.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            text = "Create your first playlist",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = OpenfyColors.TextPrimary
                                        )
                                        Text(
                                            text = "Group downloaded and streamed tracks",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = OpenfyColors.TextSecondary
                                        )
                                    }
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(OpenfyColors.CardSurface)
                                        .clickable { vm.openImportSheet() }
                                        .padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(50.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(OpenfyColors.PrimaryAccent.copy(alpha = 0.16f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Rounded.Link, contentDescription = null, tint = OpenfyColors.BrightHighlight, modifier = Modifier.size(24.dp))
                                    }
                                    Spacer(Modifier.width(14.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            text = "Import a playlist",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = OpenfyColors.TextPrimary
                                        )
                                        Text(
                                            text = "Paste a Spotify or YouTube link, or import an export file",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = OpenfyColors.TextSecondary
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        items(playlists, key = { it.id }) { playlist ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { openKey = playlist.id }
                                    .padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TrackArtwork(url = playlist.artwork, size = 56.dp, corner = 10.dp)
                                Spacer(Modifier.width(14.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = playlist.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = OpenfyColors.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    val dur = formatFavTotalDuration(playlist.totalDurationSeconds)
                                    Text(
                                        text = buildString {
                                            append(UiTextPolicy.songs(playlist.trackCount))
                                            if (dur.isNotEmpty()) append(" · $dur")
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = OpenfyColors.TextSecondary
                                    )
                                }
                                IconButton(
                                    onClick = { optionsPlaylist = playlist },
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(Icons.Rounded.MoreVert, "Playlist options", tint = OpenfyColors.TextSecondary, modifier = Modifier.size(20.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    optionsPlaylist?.let { playlist ->
        TrackOptionsSheet(
            title = playlist.name,
            subtitle = UiTextPolicy.songs(playlist.trackCount),
            artworkUrl = playlist.artwork,
            actions = listOf(
                SheetAction("Play", Icons.Rounded.PlayArrow) { vm.playPlaylist(playlist.id) },
                SheetAction("Shuffle", Icons.Rounded.Shuffle) { vm.playPlaylist(playlist.id, shuffle = true) },
                SheetAction("Rename playlist", Icons.Rounded.Edit) { renamingPlaylist = playlist },
                SheetAction("Delete playlist", Icons.Rounded.Delete, destructive = true) {
                    pendingDeletePlaylist = playlist
                }
            ),
            onDismiss = { optionsPlaylist = null }
        )
    }

    pendingDeletePlaylist?.let { playlist ->
        ConfirmRemoveSheet(
            title = "Delete playlist?",
            message = "\"${playlist.name}\" will be permanently deleted. Your liked songs and downloads stay intact.",
            confirmLabel = "Delete",
            onDismiss = { pendingDeletePlaylist = null },
            onConfirm = {
                vm.deletePlaylist(playlist.id)
                pendingDeletePlaylist = null
                handleDetailBack()
            }
        )
    }

    if (showCreate) {
        CreatePlaylistSheet(
            vm = vm,
            onDismiss = { showCreate = false },
            onCreated = { id -> openKey = id }
        )
    }

    renamingPlaylist?.let { toRename ->
        RenamePlaylistSheet(
            currentName = toRename.name,
            onDismiss = { renamingPlaylist = null },
            onRename = { newName ->
                vm.renamePlaylist(toRename.id, newName)
                renamingPlaylist = null
            }
        )
    }
}

@Composable
private fun LikedSongsDetail(
    vm: AppViewModel,
    onBack: () -> Unit,
    bottomPadding: androidx.compose.ui.unit.Dp
) {
    val favorites by vm.favoriteTracks.collectAsState(initial = emptyList())
    val downloads by vm.library.collectAsState(initial = emptyList())
    val currentTrack by PlayerController.currentTrack.collectAsState()
    val isPlaying by PlayerController.isPlaying.collectAsState()
    var addTarget by remember { mutableStateOf<Track?>(null) }
    var optionsTarget by remember { mutableStateOf<FavoriteTrackEntity?>(null) }
    var pendingRemoveFavorite by remember { mutableStateOf<FavoriteTrackEntity?>(null) }
    var searchText by remember { mutableStateOf("") }

    val trackFileSizes by vm.trackFileSizes.collectAsState()
    val downloadedById = remember(downloads) { downloads.associateBy { it.id } }
    val missingTracks = remember(favorites, downloadedById, trackFileSizes) {
        favorites.filter { fav ->
            val dl = downloadedById[fav.id]
            dl == null || (trackFileSizes[dl.id] ?: 0L) <= 0L
        }.map { it.toTrack() }
    }
    val query = searchText.trim()
    val filteredFavorites = remember(favorites, query) {
        if (query.isBlank()) favorites
        else favorites.filter {
            it.title.contains(query, ignoreCase = true) ||
                it.artist.contains(query, ignoreCase = true)
        }
    }

    OpenfyAmbientBackground(accent = OpenfyColors.PrimaryAccent, accentAlpha = 0.34f) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = bottomPadding)
        ) {
            item(key = "liked-top") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OpenfyBackButton(onClick = onBack)
                    Spacer(Modifier.weight(1f))
                    SleepTimerStatus()
                    DownloadStatusControl(vm)
                    TopBarMenu(vm)
                }
            }

            item(key = "liked-title") {
                Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp)) {
                    Text(
                        text = "Liked Songs",
                        style = MaterialTheme.typography.displaySmall,
                        color = Color.White
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = UiTextPolicy.songs(favorites.size),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.72f)
                    )
                }
            }

            item(key = "liked-search") {
                OpenfyPillSearchBar(
                    value = searchText,
                    onValueChange = { searchText = it },
                    placeholder = "Find in Liked Songs",
                    onClear = { searchText = "" },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                )
            }

            item(key = "liked-actions") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (missingTracks.isNotEmpty()) {
                        OpenfyPillChip(
                            label = "Download (${missingTracks.size})",
                            leadingIcon = Icons.Rounded.Download,
                            selected = false,
                            onClick = { vm.downloadMissingTracks(missingTracks, "Liked songs") }
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Spacer(Modifier.weight(1f))
                    OpenfyCircleIconButton(
                        icon = Icons.Rounded.Shuffle,
                        contentDescription = "Shuffle",
                        onClick = { vm.playFavorites(shuffle = true) },
                        enabled = favorites.isNotEmpty(),
                        size = 44.dp
                    )
                    Spacer(Modifier.width(10.dp))
                    OpenfyPlayFab(
                        onClick = { vm.playFavorites() },
                        enabled = favorites.isNotEmpty(),
                        size = 54.dp,
                        contentDescription = "Play all"
                    )
                }
                Spacer(Modifier.height(6.dp))
            }

            when {
                favorites.isEmpty() -> item(key = "liked-empty") {
                    Text(
                        text = "Songs you like will appear here. Tap the heart on any track to save it.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = OpenfyColors.TextSecondary,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 28.dp)
                    )
                }
                filteredFavorites.isEmpty() -> item(key = "liked-nomatch") {
                    Text(
                        text = "No liked songs match \"$query\".",
                        style = MaterialTheme.typography.bodyMedium,
                        color = OpenfyColors.TextSecondary,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 24.dp)
                    )
                }
                else -> items(filteredFavorites, key = { it.id }) { favorite ->
                    val downloaded = downloadedById[favorite.id]
                    val isDownloaded = downloaded != null && (trackFileSizes[downloaded.id] ?: 0L) > 0L
                    val track = favorite.toTrackWithPath(downloaded?.localPath)
                    val isCurrent = currentTrack?.id == favorite.id
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (isDownloaded && downloaded != null) vm.playLibrary(listOf(downloaded))
                                else vm.play(track)
                            }
                            .padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TrackArtwork(url = favorite.thumbnailUrl, size = 50.dp, corner = 8.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (isCurrent) {
                                    PlayingIndicator(playing = isPlaying, modifier = Modifier.padding(end = 6.dp))
                                }
                                Text(
                                    text = favorite.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.SemiBold,
                                    color = if (isCurrent) OpenfyColors.BrightHighlight else OpenfyColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(Modifier.height(2.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (isDownloaded) {
                                    DownloadedMiniBadge(modifier = Modifier.padding(end = 6.dp))
                                }
                                val dur = formatFavDuration(favorite.durationSeconds)
                                Text(
                                    text = if (dur.isEmpty()) favorite.artist else "${favorite.artist} · $dur",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = OpenfyColors.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        IconButton(
                            onClick = { pendingRemoveFavorite = favorite },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Favorite,
                                contentDescription = "Remove from favourites",
                                tint = OpenfyColors.BrightHighlight,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        IconButton(
                            onClick = { optionsTarget = favorite },
                            modifier = Modifier.size(38.dp)
                        ) {
                            Icon(Icons.Rounded.MoreVert, "More options", tint = OpenfyColors.TextSecondary, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        }
    }

    optionsTarget?.let { favorite ->
        val downloaded = downloadedById[favorite.id]
        val isDownloaded = downloaded != null && (trackFileSizes[downloaded.id] ?: 0L) > 0L
        val track = favorite.toTrackWithPath(downloaded?.localPath)
        TrackOptionsSheet(
            title = favorite.title,
            subtitle = favorite.artist,
            artworkUrl = favorite.thumbnailUrl,
            actions = buildList {
                add(SheetAction("Play now", Icons.Rounded.PlayArrow) {
                    if (isDownloaded && downloaded != null) vm.playLibrary(listOf(downloaded)) else vm.play(track)
                })
                add(SheetAction("Start song radio", Icons.Rounded.Headphones) { vm.startSongRadio(track) })
                add(SheetAction("Play next", Icons.AutoMirrored.Rounded.QueueMusic) { vm.playNextInQueue(track) })
                add(SheetAction("Add to queue", Icons.AutoMirrored.Rounded.PlaylistPlay) { vm.enqueueTrack(track) })
                add(SheetAction("Add to playlist", Icons.AutoMirrored.Rounded.PlaylistAdd) { addTarget = track })
                if (!isDownloaded) {
                    add(SheetAction("Download", Icons.Rounded.Download) { vm.downloadTrack(favorite.toTrack()) })
                }
                add(SheetAction("Remove from liked", Icons.Rounded.Favorite, destructive = true) {
                    pendingRemoveFavorite = favorite
                })
            },
            onDismiss = { optionsTarget = null }
        )
    }

    pendingRemoveFavorite?.let { favorite ->
        ConfirmRemoveSheet(
            title = "Remove from Liked Songs?",
            message = "\"${favorite.title}\" will be removed from your Liked Songs.",
            confirmLabel = "Remove",
            onDismiss = { pendingRemoveFavorite = null },
            onConfirm = {
                vm.toggleFavorite(favorite.toTrack())
                pendingRemoveFavorite = null
            }
        )
    }

    addTarget?.let { target ->
        AddToPlaylistDialog(vm, target, onDismiss = { addTarget = null })
    }
}

@Composable
private fun PlaylistDetail(
    vm: AppViewModel,
    playlist: PlaylistSummary,
    onBack: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    bottomPadding: androidx.compose.ui.unit.Dp
) {
    val tracks by vm.playlistTracks(playlist.id).collectAsState(initial = emptyList())
    val downloads by vm.library.collectAsState(initial = emptyList())
    val currentTrack by PlayerController.currentTrack.collectAsState()
    val isPlaying by PlayerController.isPlaying.collectAsState()
    var showAdd by remember { mutableStateOf(false) }
    var searchText by remember { mutableStateOf("") }
    var reorderMode by remember { mutableStateOf(false) }
    var optionsItem by remember { mutableStateOf<Pair<Int, PlaylistTrackEntity>?>(null) }
    var pendingRemoveTrack by remember { mutableStateOf<PlaylistTrackEntity?>(null) }

    val trackFileSizes by vm.trackFileSizes.collectAsState()
    val downloadedIds = remember(downloads, trackFileSizes) {
        downloads.filter { (trackFileSizes[it.id] ?: 0L) > 0L }.mapTo(mutableSetOf()) { it.id }
    }
    val missingTracks = remember(tracks, downloadedIds) {
        tracks.filter { it.trackId !in downloadedIds && !it.sourceUrl.isNullOrBlank() }
            .map { it.toTrack() }
    }
    val query = searchText.trim()
    val filteredTracks = remember(tracks, query) {
        if (query.isBlank()) tracks
        else tracks.filter {
            it.title.contains(query, ignoreCase = true) ||
                it.artist.contains(query, ignoreCase = true)
        }
    }
    val canReorder = query.isBlank()
    val accent = rememberArtworkAccentColor(playlist.artwork, fallback = OpenfyColors.PrimaryAccent)
    val totalDur = remember(tracks) { formatFavTotalDuration(tracks.sumOf { it.durationSeconds }) }

    OpenfyAmbientBackground(accent = accent, accentAlpha = 0.30f) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = bottomPadding)
        ) {
            item(key = "pl-top") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OpenfyBackButton(onClick = onBack)
                    Spacer(Modifier.weight(1f))
                    SleepTimerStatus()
                    DownloadStatusControl(vm)
                    TopBarMenu(
                        vm = vm,
                        extraActions = listOf(
                            SheetAction("Add songs", Icons.Rounded.Add) { showAdd = true },
                            SheetAction("Rename playlist", Icons.Rounded.Edit, onClick = onRename),
                            SheetAction("Delete playlist", Icons.Rounded.Delete, destructive = true, onClick = onDelete)
                        )
                    )
                }
            }

            item(key = "pl-hero") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    TrackArtwork(
                        url = playlist.artwork,
                        size = 186.dp,
                        corner = 14.dp,
                        modifier = Modifier.shadow(22.dp, RoundedCornerShape(14.dp))
                    )
                    Spacer(Modifier.height(18.dp))
                    Text(
                        text = playlist.name,
                        style = MaterialTheme.typography.headlineMedium,
                        color = Color.White,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = buildString {
                            append(UiTextPolicy.songs(tracks.size))
                            if (totalDur.isNotEmpty()) append(" · $totalDur")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.72f)
                    )
                }
            }

            item(key = "pl-actions") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OpenfyCircleIconButton(
                        icon = Icons.Rounded.Add,
                        contentDescription = "Add songs",
                        onClick = { showAdd = true },
                        size = 40.dp
                    )
                    if (missingTracks.isNotEmpty()) {
                        Spacer(Modifier.width(8.dp))
                        OpenfyCircleIconButton(
                            icon = Icons.Rounded.Download,
                            contentDescription = "Download missing (${missingTracks.size})",
                            onClick = { vm.downloadMissingTracks(missingTracks, playlist.name) },
                            size = 40.dp
                        )
                    }
                    if (canReorder && tracks.size > 1) {
                        Spacer(Modifier.width(8.dp))
                        OpenfyCircleIconButton(
                            icon = Icons.Rounded.SwapVert,
                            contentDescription = "Reorder songs",
                            onClick = { reorderMode = !reorderMode },
                            size = 40.dp,
                            containerColor = if (reorderMode) OpenfyColors.PrimaryAccent.copy(alpha = 0.18f) else OpenfyColors.SubtleGlass,
                            contentColor = if (reorderMode) OpenfyColors.BrightHighlight else Color.White,
                            showActiveDot = reorderMode
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    OpenfyCircleIconButton(
                        icon = Icons.Rounded.Shuffle,
                        contentDescription = "Shuffle",
                        onClick = { vm.playPlaylist(playlist.id, shuffle = true) },
                        enabled = tracks.isNotEmpty(),
                        size = 44.dp
                    )
                    Spacer(Modifier.width(10.dp))
                    OpenfyPlayFab(
                        onClick = { vm.playPlaylist(playlist.id) },
                        enabled = tracks.isNotEmpty(),
                        size = 54.dp,
                        contentDescription = "Play"
                    )
                }
            }

            item(key = "pl-search") {
                OpenfyPillSearchBar(
                    value = searchText,
                    onValueChange = { searchText = it },
                    placeholder = "Filter songs in playlist",
                    onClear = { searchText = "" },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                )
                Spacer(Modifier.height(6.dp))
            }

            when {
                tracks.isEmpty() -> item(key = "pl-tracks-empty") {
                    Text(
                        text = "This playlist is empty. Tap + to add liked songs or downloads.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = OpenfyColors.TextSecondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 28.dp)
                    )
                }
                filteredTracks.isEmpty() -> item(key = "pl-tracks-nomatch") {
                    Text(
                        text = "No songs match \"$query\".",
                        style = MaterialTheme.typography.bodyMedium,
                        color = OpenfyColors.TextSecondary,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 24.dp)
                    )
                }
                else -> itemsIndexed(filteredTracks, key = { _, item -> item.trackId }) { index, item ->
                    val isCurrent = currentTrack?.id == item.trackId
                    val isDownloaded = item.trackId in downloadedIds
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { vm.playPlaylist(playlist.id, startTrackId = item.trackId) }
                            .padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TrackArtwork(url = item.thumbnailUrl, size = 50.dp, corner = 8.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (isCurrent) {
                                    PlayingIndicator(playing = isPlaying, modifier = Modifier.padding(end = 6.dp))
                                }
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.SemiBold,
                                    color = if (isCurrent) OpenfyColors.BrightHighlight else OpenfyColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(Modifier.height(2.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (isDownloaded) {
                                    DownloadedMiniBadge(modifier = Modifier.padding(end = 6.dp))
                                }
                                val dur = formatFavDuration(item.durationSeconds)
                                Text(
                                    text = if (dur.isEmpty()) item.artist else "${item.artist} · $dur",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = OpenfyColors.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        AnimatedVisibility(
                            visible = canReorder && reorderMode,
                            enter = fadeIn(tween(140)) + expandHorizontally(tween(160)),
                            exit = fadeOut(tween(120)) + shrinkHorizontally(tween(140))
                        ) {
                            Row {
                                IconButton(
                                    onClick = { vm.movePlaylistTrack(playlist.id, index, index - 1) },
                                    enabled = index > 0,
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(Icons.Rounded.KeyboardArrowUp, "Move up", tint = if (index > 0) Color.White else OpenfyColors.TextTertiary)
                                }
                                IconButton(
                                    onClick = { vm.movePlaylistTrack(playlist.id, index, index + 1) },
                                    enabled = index < filteredTracks.lastIndex,
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(Icons.Rounded.KeyboardArrowDown, "Move down", tint = if (index < filteredTracks.lastIndex) Color.White else OpenfyColors.TextTertiary)
                                }
                            }
                        }
                        IconButton(
                            onClick = { optionsItem = index to item },
                            modifier = Modifier.size(38.dp)
                        ) {
                            Icon(Icons.Rounded.MoreVert, "Track options", tint = OpenfyColors.TextSecondary, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        }
    }

    optionsItem?.let { (index, item) ->
        val track = item.toTrack()
        TrackOptionsSheet(
            title = item.title,
            subtitle = item.artist,
            artworkUrl = item.thumbnailUrl,
            actions = buildList {
                add(SheetAction("Play now", Icons.Rounded.PlayArrow) { vm.playPlaylist(playlist.id, startTrackId = item.trackId) })
                add(SheetAction("Start song radio", Icons.Rounded.Headphones) { vm.startSongRadio(track) })
                add(SheetAction("Play next", Icons.AutoMirrored.Rounded.QueueMusic) { vm.playNextInQueue(track) })
                add(SheetAction("Add to queue", Icons.AutoMirrored.Rounded.PlaylistPlay) { vm.enqueueTrack(track) })
                if (canReorder && index > 0) {
                    add(SheetAction("Move up", Icons.Rounded.KeyboardArrowUp) { vm.movePlaylistTrack(playlist.id, index, index - 1) })
                }
                if (canReorder && index < filteredTracks.lastIndex) {
                    add(SheetAction("Move down", Icons.Rounded.KeyboardArrowDown) { vm.movePlaylistTrack(playlist.id, index, index + 1) })
                }
                add(SheetAction("Remove from playlist", Icons.Rounded.Delete, destructive = true) {
                    pendingRemoveTrack = item
                })
            },
            onDismiss = { optionsItem = null }
        )
    }

    pendingRemoveTrack?.let { item ->
        ConfirmRemoveSheet(
            title = "Remove from playlist?",
            message = "\"${item.title}\" will be removed from \"${playlist.name}\". The song itself is not deleted.",
            confirmLabel = "Remove",
            onDismiss = { pendingRemoveTrack = null },
            onConfirm = {
                vm.removeTrackFromPlaylist(playlist.id, item.trackId)
                pendingRemoveTrack = null
            }
        )
    }

    if (showAdd) {
        AddTracksSheet(
            vm = vm,
            playlistId = playlist.id,
            existingIds = tracks.mapTo(mutableSetOf()) { it.trackId },
            onDismiss = { showAdd = false }
        )
    }
}

@Composable
private fun CreatePlaylistSheet(
    vm: AppViewModel,
    onDismiss: () -> Unit,
    onCreated: (String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    OpenfyModalSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
            Spacer(Modifier.height(6.dp))
            Text("New playlist", style = MaterialTheme.typography.headlineSmall, color = OpenfyColors.TextPrimary)
            Spacer(Modifier.height(14.dp))
            OpenfyTextField(
                value = name,
                onValueChange = { name = it },
                placeholder = "Give your playlist a name",
                onDone = {
                    if (name.trim().isNotBlank()) {
                        vm.createPlaylist(name) { id -> onCreated(id); onDismiss() }
                    }
                }
            )
            Spacer(Modifier.height(18.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OpenfyTonalPillButton("Cancel", onClick = onDismiss, modifier = Modifier.weight(1f))
                OpenfyPrimaryPillButton(
                    text = "Create",
                    enabled = name.trim().isNotBlank(),
                    onClick = { vm.createPlaylist(name) { id -> onCreated(id); onDismiss() } },
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(14.dp))
        }
    }
}

@Composable
private fun RenamePlaylistSheet(
    currentName: String,
    onDismiss: () -> Unit,
    onRename: (String) -> Unit
) {
    var name by remember(currentName) { mutableStateOf(currentName) }
    OpenfyModalSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
            Spacer(Modifier.height(6.dp))
            Text("Rename playlist", style = MaterialTheme.typography.headlineSmall, color = OpenfyColors.TextPrimary)
            Spacer(Modifier.height(14.dp))
            OpenfyTextField(
                value = name,
                onValueChange = { name = it },
                placeholder = "Playlist name",
                onDone = { if (name.trim().isNotBlank()) onRename(name) }
            )
            Spacer(Modifier.height(18.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OpenfyTonalPillButton("Cancel", onClick = onDismiss, modifier = Modifier.weight(1f))
                OpenfyPrimaryPillButton(
                    text = "Save",
                    enabled = name.trim().isNotBlank(),
                    onClick = { onRename(name) },
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(14.dp))
        }
    }
}

@Composable
internal fun AddToPlaylistDialog(vm: AppViewModel, track: Track, onDismiss: () -> Unit) {
    val playlists by vm.playlists.collectAsState(initial = emptyList())
    var name by remember { mutableStateOf("") }
    OpenfyModalSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
            Spacer(Modifier.height(6.dp))
            Text("Add to playlist", style = MaterialTheme.typography.headlineSmall, color = OpenfyColors.TextPrimary)
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OpenfyTextField(
                    value = name,
                    onValueChange = { name = it },
                    placeholder = "New playlist name",
                    modifier = Modifier.weight(1f)
                )
                OpenfyCircleIconButton(
                    icon = Icons.Rounded.Add,
                    contentDescription = "Create and add",
                    enabled = name.trim().isNotBlank(),
                    size = 46.dp,
                    iconSize = 22.dp,
                    containerColor = OpenfyColors.BrightHighlight,
                    contentColor = Color.Black,
                    onClick = {
                        vm.createPlaylist(name) { id -> vm.addTrackToPlaylist(id, track) }
                        onDismiss()
                    }
                )
            }
            Spacer(Modifier.height(14.dp))
            HorizontalDivider(color = OpenfyColors.HairlineDivider)
            if (playlists.isEmpty()) {
                Text(
                    text = "No playlists yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = OpenfyColors.TextSecondary,
                    modifier = Modifier.padding(vertical = 18.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 280.dp),
                    contentPadding = PaddingValues(vertical = 8.dp)
                ) {
                    items(playlists, key = { it.id }) { playlist ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    vm.addTrackToPlaylist(playlist.id, track)
                                    onDismiss()
                                }
                                .padding(vertical = 10.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TrackArtwork(url = playlist.artwork, size = 44.dp, corner = 8.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(playlist.name, style = MaterialTheme.typography.titleSmall, color = OpenfyColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(UiTextPolicy.songs(playlist.trackCount), style = MaterialTheme.typography.bodySmall, color = OpenfyColors.TextSecondary)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun AddTracksSheet(
    vm: AppViewModel,
    playlistId: String,
    existingIds: Set<String>,
    onDismiss: () -> Unit
) {
    val favorites by vm.favoriteTracks.collectAsState(initial = emptyList())
    val downloads by vm.library.collectAsState(initial = emptyList())
    val candidates = remember(favorites, downloads, existingIds) {
        (downloads.map { it.toTrack() } + favorites.map { it.toTrack() })
            .distinctBy { it.id }
            .filterNot { it.id in existingIds }
    }
    var selected by remember(playlistId) { mutableStateOf(emptySet<String>()) }

    OpenfyModalSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
            Spacer(Modifier.height(6.dp))
            Text("Add songs", style = MaterialTheme.typography.headlineSmall, color = OpenfyColors.TextPrimary)
            Spacer(Modifier.height(10.dp))
            if (candidates.isEmpty()) {
                Text(
                    text = "All liked songs and downloads are already in this playlist.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = OpenfyColors.TextSecondary,
                    modifier = Modifier.padding(vertical = 20.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 360.dp),
                    contentPadding = PaddingValues(vertical = 4.dp)
                ) {
                    items(candidates, key = { it.id }) { track ->
                        val checked = track.id in selected
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (checked) OpenfyColors.PrimaryAccent.copy(alpha = 0.12f) else Color.Transparent)
                                .clickable {
                                    selected = if (checked) selected - track.id else selected + track.id
                                }
                                .padding(horizontal = 6.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(if (checked) OpenfyColors.BrightHighlight else Color.Transparent)
                                    .border(
                                        1.6.dp,
                                        if (checked) OpenfyColors.BrightHighlight else OpenfyColors.TextTertiary,
                                        CircleShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (checked) {
                                    Icon(Icons.Rounded.Check, null, tint = Color.Black, modifier = Modifier.size(14.dp))
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            TrackArtwork(url = track.thumbnailUrl, size = 42.dp, corner = 7.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(track.displayTitle, style = MaterialTheme.typography.titleSmall, color = OpenfyColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(track.displayArtist, style = MaterialTheme.typography.bodySmall, color = OpenfyColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OpenfyTonalPillButton("Cancel", onClick = onDismiss, modifier = Modifier.weight(1f))
                OpenfyPrimaryPillButton(
                    text = if (selected.isEmpty()) "Add" else "Add (${selected.size})",
                    enabled = selected.isNotEmpty(),
                    onClick = {
                        val selectedTracks = candidates.filter { it.id in selected }
                        if (selectedTracks.isNotEmpty()) {
                            vm.addTracksToPlaylist(playlistId, selectedTracks)
                        }
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(14.dp))
        }
    }
}

@Composable
private fun ConfirmRemoveSheet(
    title: String,
    message: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    OpenfyModalSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                color = OpenfyColors.TextPrimary
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = OpenfyColors.TextSecondary
            )
            Spacer(Modifier.height(20.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OpenfyTonalPillButton(
                    text = "Cancel",
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                )
                OpenfyPrimaryPillButton(
                    text = confirmLabel,
                    containerColor = OpenfyColors.ErrorRed,
                    contentColor = Color.White,
                    onClick = onConfirm,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(14.dp))
        }
    }
}

private fun FavoriteTrackEntity.toTrackWithPath(localPath: String? = null) = Track(
    id = id,
    title = title,
    artist = artist,
    durationSeconds = durationSeconds,
    thumbnailUrl = thumbnailUrl,
    sourceUrl = sourceUrl,
    localPath = localPath
)

private fun formatFavDuration(seconds: Long): String {
    if (seconds <= 0) return ""
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    val s = seconds % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

private fun formatFavTotalDuration(seconds: Long): String {
    if (seconds <= 0) return ""
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    return if (h > 0) "${h}h ${m}m" else "${m} min"
}
