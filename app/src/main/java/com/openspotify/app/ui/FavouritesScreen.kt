@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.openspotify.app.ui

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.openspotify.app.data.db.DownloadedTrackEntity
import com.openspotify.app.data.db.FavoriteTrackEntity
import com.openspotify.app.data.db.PlaylistSummary
import com.openspotify.app.data.db.PlaylistTrackEntity
import com.openspotify.app.data.model.Track
import java.io.File

private const val LIKED_PLAYLIST_ID = "__liked__"

@Composable
fun FavouritesScreen(vm: AppViewModel, initialPlaylistId: String? = null) {
    val favorites by vm.favoriteTracks.collectAsState(initial = emptyList())
    val playlists by vm.playlists.collectAsState(initial = emptyList())
    var openKey by remember(initialPlaylistId) { mutableStateOf(initialPlaylistId) }
    var showCreate by remember { mutableStateOf(false) }
    var renamingPlaylist by remember { mutableStateOf<PlaylistSummary?>(null) }

    val likedOpen = openKey == LIKED_PLAYLIST_ID
    val openPlaylist = playlists.firstOrNull { it.id == openKey }

    Scaffold(
        containerColor = OpenfyColors.Background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        when {
                            likedOpen -> "Liked songs"
                            openPlaylist != null -> openPlaylist.name
                            else -> "Favourites"
                        },
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    if (openKey != null) {
                        IconButton(onClick = { openKey = null }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                        }
                    }
                },
                actions = {
                    SleepTimerStatus()
                    DownloadStatusControl(vm)
                    AudioOutputPickerButton()
                    OfflineOnlyToggle(vm)
                    TopBarMenu(vm) { close ->
                        if (openPlaylist != null) {
                            DropdownMenuItem(
                                leadingIcon = { Icon(Icons.Default.Edit, null) },
                                text = { Text("Rename playlist") },
                                onClick = {
                                    close()
                                    renamingPlaylist = openPlaylist
                                }
                            )
                            DropdownMenuItem(
                                leadingIcon = { Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error) },
                                text = { Text("Delete playlist", color = MaterialTheme.colorScheme.error) },
                                onClick = {
                                    close()
                                    vm.deletePlaylist(openPlaylist.id)
                                    openKey = null
                                }
                            )
                        } else if (openKey == null) {
                            DropdownMenuItem(
                                leadingIcon = { Icon(Icons.Default.Add, null) },
                                text = { Text("New playlist") },
                                onClick = {
                                    close()
                                    showCreate = true
                                }
                            )
                        }
                    }
                }
            )
        }
    ) { padding ->
        when {
            likedOpen || openPlaylist != null -> {
                if (likedOpen) {
                    LikedSongsDetail(vm, Modifier.padding(padding))
                } else {
                    PlaylistDetail(
                        vm = vm,
                        playlist = openPlaylist!!,
                        onRename = { renamingPlaylist = openPlaylist },
                        modifier = Modifier.padding(padding)
                    )
                }
            }
            else -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(padding),
                    contentPadding = PaddingValues(vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item {
                        PlaylistCard(
                            title = "Liked songs",
                            subtitle = "${favorites.size} song${if (favorites.size == 1) "" else "s"}",
                            artwork = favorites.firstOrNull { !it.thumbnailUrl.isNullOrBlank() }?.thumbnailUrl,
                            highlight = true,
                            onClick = { openKey = LIKED_PLAYLIST_ID },
                            onPlay = { vm.playFavorites() },
                            onShuffle = { vm.playFavorites(shuffle = true) }
                        )
                    }
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Playlists (${playlists.size})",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { showCreate = true }) {
                                Icon(Icons.Default.Add, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("New playlist")
                            }
                        }
                    }
                    items(playlists, key = { it.id }) { playlist ->
                        PlaylistCard(
                            title = playlist.name,
                            subtitle = "${playlist.trackCount} song${if (playlist.trackCount == 1) "" else "s"}",
                            artwork = playlist.artwork,
                            onClick = { openKey = playlist.id },
                            onPlay = { vm.playPlaylist(playlist.id) },
                            onShuffle = { vm.playPlaylist(playlist.id, shuffle = true) }
                        )
                    }
                }
            }
        }
    }

    if (showCreate) {
        CreatePlaylistDialog(
            vm = vm,
            onDismiss = { showCreate = false },
            onCreated = { id -> openKey = id }
        )
    }

    val toRename = renamingPlaylist
    if (toRename != null) {
        RenamePlaylistDialog(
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
private fun PlaylistCard(
    title: String,
    subtitle: String,
    artwork: String?,
    onClick: () -> Unit,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    highlight: Boolean = false
) {
    Card(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .clickable { onClick() },
        colors = CardDefaults.cardColors(
            containerColor = if (highlight) Color.Transparent else OpenfyColors.CardSurface
        ),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            1.dp,
            if (highlight) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f) else OpenfyColors.HairlineDivider
        )
    ) {
        val rowModifier = if (highlight) {
            Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        listOf(Color(0xFF143D25), Color(0xFF1C1C1F))
                    )
                )
                .padding(12.dp)
        } else {
            Modifier
                .fillMaxWidth()
                .padding(12.dp)
        }
        Row(rowModifier, verticalAlignment = Alignment.CenterVertically) {
            if (highlight) {
                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(OpenfyColors.PrimaryAccent, Color(0xFF0E4725))
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.Favorite,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(26.dp)
                    )
                }
            } else {
                TrackArtwork(url = artwork, size = 54.dp, corner = 8.dp)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleMedium,
                    color = OpenfyColors.TextPrimary
                )
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = OpenfyColors.TextMuted
                )
            }
            IconButton(onClick = onPlay) {
                Icon(
                    Icons.Default.PlayArrow,
                    "Play $title",
                    tint = if (highlight) OpenfyColors.BrightHighlight else MaterialTheme.colorScheme.onSurface
                )
            }
            IconButton(onClick = onShuffle) {
                Icon(
                    Icons.Default.Shuffle,
                    "Shuffle $title",
                    tint = OpenfyColors.TextMuted
                )
            }
        }
    }
}

@Composable
private fun LikedSongsDetail(vm: AppViewModel, modifier: Modifier) {
    val favorites by vm.favoriteTracks.collectAsState(initial = emptyList())
    val downloads by vm.library.collectAsState(initial = emptyList())
    var addTarget by remember { mutableStateOf<Track?>(null) }
    var searchText by remember { mutableStateOf("") }

    val downloadedById = remember(downloads) { downloads.associateBy { it.id } }
    val missingTracks = remember(favorites, downloadedById) {
        favorites.filter { fav ->
            val dl = downloadedById[fav.id]
            dl == null || !File(dl.localPath).exists()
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

    Column(modifier.fillMaxSize()) {
        OutlinedTextField(
            value = searchText,
            onValueChange = { searchText = it },
            placeholder = { Text("Search liked songs") },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            trailingIcon = {
                if (searchText.isNotEmpty()) {
                    IconButton(onClick = { searchText = "" }) {
                        Icon(Icons.Default.Close, "Clear search")
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(26.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = OpenfyColors.CardSurface,
                unfocusedContainerColor = OpenfyColors.CardSurface,
                focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                unfocusedBorderColor = OpenfyColors.HairlineDivider
            ),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(onClick = { vm.playFavorites() }, enabled = favorites.isNotEmpty()) {
                Icon(Icons.Default.PlayArrow, null)
                Spacer(Modifier.width(6.dp))
                Text("Play all")
            }
            OutlinedButton(onClick = { vm.playFavorites(shuffle = true) }, enabled = favorites.isNotEmpty()) {
                Icon(Icons.Default.Shuffle, null)
                Spacer(Modifier.width(6.dp))
                Text("Shuffle")
            }
            if (missingTracks.isNotEmpty()) {
                OutlinedButton(
                    onClick = { vm.downloadMissingTracks(missingTracks, "Liked songs") }
                ) {
                    Icon(Icons.Default.Download, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Download missing (${missingTracks.size})")
                }
            }
        }
        when {
            favorites.isEmpty() -> Text(
                "No liked songs yet. Tap the heart on a track to add it here.",
                Modifier.padding(16.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            filteredFavorites.isEmpty() -> Text(
                "No liked songs match \"$query\".",
                Modifier.padding(16.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            else -> LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                items(filteredFavorites, key = { it.id }) { favorite ->
                    val downloaded = downloadedById[favorite.id]
                    val track = favorite.toTrackWithPath(downloaded?.localPath)
                    LikedTrackRow(
                        favorite = favorite,
                        downloaded = downloaded,
                        onPlay = {
                            if (downloaded != null && File(downloaded.localPath).exists()) {
                                vm.playLibrary(listOf(downloaded))
                            } else {
                                vm.play(track)
                            }
                        },
                        onPlayNext = { vm.playNextInQueue(track) },
                        onAddToQueue = { vm.enqueueTrack(track) },
                        onDownload = { vm.downloadTrack(favorite.toTrack()) },
                        onRemove = { vm.toggleFavorite(favorite.toTrack()) },
                        onAddToPlaylist = { addTarget = track }
                    )
                }
            }
        }
    }

    val target = addTarget
    if (target != null) {
        AddToPlaylistDialog(vm, target, onDismiss = { addTarget = null })
    }
}

@Composable
private fun PlaylistDetail(
    vm: AppViewModel,
    playlist: PlaylistSummary,
    onRename: () -> Unit,
    modifier: Modifier
) {
    val tracks by vm.playlistTracks(playlist.id).collectAsState(initial = emptyList())
    val downloads by vm.library.collectAsState(initial = emptyList())
    var showAdd by remember { mutableStateOf(false) }
    var searchText by remember { mutableStateOf("") }

    val downloadedIds = remember(downloads) {
        downloads.filter { File(it.localPath).exists() }.mapTo(mutableSetOf()) { it.id }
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

    Column(modifier.fillMaxSize()) {
        Surface(
            color = OpenfyColors.CardSurface,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, OpenfyColors.HairlineDivider),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TrackArtwork(url = playlist.artwork, size = 56.dp, corner = 8.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        playlist.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val totalDur = formatFavTotalDuration(tracks.sumOf { it.durationSeconds })
                    Text(
                        buildString {
                            append("${tracks.size} song${if (tracks.size == 1) "" else "s"}")
                            if (totalDur.isNotEmpty()) append(" • $totalDur")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onRename) {
                    Icon(Icons.Default.Edit, contentDescription = "Rename playlist")
                }
                IconButton(onClick = { showAdd = true }) {
                    Icon(Icons.Default.Add, contentDescription = "Add songs")
                }
            }
        }

        OutlinedTextField(
            value = searchText,
            onValueChange = { searchText = it },
            placeholder = { Text("Filter playlist songs") },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            trailingIcon = {
                if (searchText.isNotEmpty()) {
                    IconButton(onClick = { searchText = "" }) {
                        Icon(Icons.Default.Close, "Clear search")
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(26.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = OpenfyColors.CardSurface,
                unfocusedContainerColor = OpenfyColors.CardSurface,
                focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                unfocusedBorderColor = OpenfyColors.HairlineDivider
            ),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
        )

        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(onClick = { vm.playPlaylist(playlist.id) }, enabled = tracks.isNotEmpty()) {
                Icon(Icons.Default.PlayArrow, null)
                Spacer(Modifier.width(6.dp))
                Text("Play")
            }
            OutlinedButton(onClick = { vm.playPlaylist(playlist.id, shuffle = true) }, enabled = tracks.isNotEmpty()) {
                Icon(Icons.Default.Shuffle, null)
                Spacer(Modifier.width(6.dp))
                Text("Shuffle")
            }
            if (missingTracks.isNotEmpty()) {
                OutlinedButton(
                    onClick = { vm.downloadMissingTracks(missingTracks, playlist.name) }
                ) {
                    Icon(Icons.Default.Download, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Download missing (${missingTracks.size})")
                }
            }
        }

        when {
            tracks.isEmpty() -> Text(
                "This playlist is empty. Tap + to add liked songs or downloads.",
                Modifier.padding(16.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            filteredTracks.isEmpty() -> Text(
                "No playlist songs match \"$query\".",
                Modifier.padding(16.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            else -> LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                itemsIndexed(filteredTracks, key = { _, item -> item.trackId }) { index, item ->
                    val track = item.toTrack()
                    PlaylistTrackRow(
                        item = item,
                        canReorder = canReorder,
                        canMoveUp = canReorder && index > 0,
                        canMoveDown = canReorder && index < filteredTracks.lastIndex,
                        onPlay = { vm.playPlaylist(playlist.id, startTrackId = item.trackId) },
                        onPlayNext = { vm.playNextInQueue(track) },
                        onAddToQueue = { vm.enqueueTrack(track) },
                        onMoveUp = { vm.movePlaylistTrack(playlist.id, index, index - 1) },
                        onMoveDown = { vm.movePlaylistTrack(playlist.id, index, index + 1) },
                        onRemove = { vm.removeTrackFromPlaylist(playlist.id, item.trackId) }
                    )
                }
            }
        }
    }

    if (showAdd) {
        AddTracksDialog(
            vm = vm,
            playlistId = playlist.id,
            existingIds = tracks.map { it.trackId }.toSet(),
            onDismiss = { showAdd = false }
        )
    }
}

@Composable
private fun LikedTrackRow(
    favorite: FavoriteTrackEntity,
    downloaded: DownloadedTrackEntity?,
    onPlay: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onDownload: () -> Unit,
    onRemove: () -> Unit,
    onAddToPlaylist: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onPlay)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TrackArtwork(url = favorite.thumbnailUrl, size = 46.dp, corner = 8.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(favorite.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
            val duration = formatFavDuration(favorite.durationSeconds)
            Text(
                buildString {
                    append(favorite.artist)
                    if (duration.isNotEmpty()) { append(" • "); append(duration) }
                    append(" • ")
                    append(if (downloaded == null) "not downloaded" else "downloaded")
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (downloaded == null) {
            IconButton(onClick = onDownload, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Default.Download, "Download")
            }
        }
        IconButton(onClick = onRemove, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Default.Favorite, "Remove from favourites", tint = MaterialTheme.colorScheme.primary)
        }
        Box {
            IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Default.MoreVert, "More options")
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    leadingIcon = { Icon(Icons.Default.PlayArrow, null) },
                    text = { Text("Play") },
                    onClick = { menuOpen = false; onPlay() }
                )
                DropdownMenuItem(
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.QueueMusic, null) },
                    text = { Text("Play next") },
                    onClick = { menuOpen = false; onPlayNext() }
                )
                DropdownMenuItem(
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.PlaylistPlay, null) },
                    text = { Text("Add to queue") },
                    onClick = { menuOpen = false; onAddToQueue() }
                )
                DropdownMenuItem(
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, null) },
                    text = { Text("Add to playlist") },
                    onClick = { menuOpen = false; onAddToPlaylist() }
                )
                DropdownMenuItem(
                    leadingIcon = { Icon(Icons.Default.Favorite, null) },
                    text = { Text("Remove from liked") },
                    onClick = { menuOpen = false; onRemove() }
                )
            }
        }
    }
}

@Composable
private fun PlaylistTrackRow(
    item: PlaylistTrackEntity,
    canReorder: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onPlay: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onPlay)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TrackArtwork(url = item.thumbnailUrl, size = 46.dp, corner = 8.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(item.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
            val dur = formatFavDuration(item.durationSeconds)
            Text(
                if (dur.isEmpty()) item.artist else "${item.artist} • $dur",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (canReorder) {
            IconButton(onClick = onMoveUp, enabled = canMoveUp, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.KeyboardArrowUp, "Move up")
            }
            IconButton(onClick = onMoveDown, enabled = canMoveDown, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.KeyboardArrowDown, "Move down")
            }
        }
        Box {
            IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Default.MoreVert, "Track options")
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    leadingIcon = { Icon(Icons.Default.PlayArrow, null) },
                    text = { Text("Play") },
                    onClick = { menuOpen = false; onPlay() }
                )
                DropdownMenuItem(
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.QueueMusic, null) },
                    text = { Text("Play next") },
                    onClick = { menuOpen = false; onPlayNext() }
                )
                DropdownMenuItem(
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.PlaylistPlay, null) },
                    text = { Text("Add to queue") },
                    onClick = { menuOpen = false; onAddToQueue() }
                )
                DropdownMenuItem(
                    leadingIcon = { Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error) },
                    text = { Text("Remove from playlist", color = MaterialTheme.colorScheme.error) },
                    onClick = { menuOpen = false; onRemove() }
                )
            }
        }
    }
}

@Composable
private fun CreatePlaylistDialog(
    vm: AppViewModel,
    onDismiss: () -> Unit,
    onCreated: (String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = OpenfyColors.ElevatedSurface,
        shape = RoundedCornerShape(16.dp),
        title = { Text("New playlist") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Playlist name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(onClick = {
                vm.createPlaylist(name) { id ->
                    onCreated(id)
                    onDismiss()
                }
            }) { Text("Create") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun RenamePlaylistDialog(
    currentName: String,
    onDismiss: () -> Unit,
    onRename: (String) -> Unit
) {
    var name by remember(currentName) { mutableStateOf(currentName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = OpenfyColors.ElevatedSurface,
        shape = RoundedCornerShape(16.dp),
        title = { Text("Rename playlist") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Playlist name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onRename(name) },
                enabled = name.trim().isNotBlank()
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
internal fun AddToPlaylistDialog(vm: AppViewModel, track: Track, onDismiss: () -> Unit) {
    val playlists by vm.playlists.collectAsState(initial = emptyList())
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = OpenfyColors.ElevatedSurface,
        shape = RoundedCornerShape(16.dp),
        title = { Text("Add to playlist") },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("New playlist") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                TextButton(onClick = {
                    vm.createPlaylist(name) { id -> vm.addTrackToPlaylist(id, track) }
                    onDismiss()
                }) { Text("Create and add") }
                HorizontalDivider(color = OpenfyColors.HairlineDivider)
                if (playlists.isEmpty()) {
                    Text(
                        "No playlists yet",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                } else {
                    LazyColumn(Modifier.heightIn(max = 280.dp)) {
                        items(playlists, key = { it.id }) { playlist ->
                            TextButton(
                                onClick = {
                                    vm.addTrackToPlaylist(playlist.id, track)
                                    onDismiss()
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text(playlist.name, modifier = Modifier.fillMaxWidth()) }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } }
    )
}

@Composable
private fun AddTracksDialog(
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

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = OpenfyColors.ElevatedSurface,
        shape = RoundedCornerShape(16.dp),
        title = { Text("Add songs") },
        text = {
            if (candidates.isEmpty()) {
                Text("All liked songs and downloads are already in this playlist.")
            } else {
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(candidates, key = { it.id }) { track ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selected = if (track.id in selected) selected - track.id else selected + track.id
                                }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = track.id in selected,
                                onCheckedChange = { checked ->
                                    selected = if (checked) selected + track.id else selected - track.id
                                }
                            )
                            TrackArtwork(url = track.thumbnailUrl, size = 38.dp, corner = 6.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(track.displayTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    track.displayArtist,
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
        confirmButton = {
            TextButton(onClick = {
                val selectedTracks = candidates.filter { it.id in selected }
                if (selectedTracks.isNotEmpty()) {
                    vm.addTracksToPlaylist(playlistId, selectedTracks)
                }
                onDismiss()
            }) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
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
