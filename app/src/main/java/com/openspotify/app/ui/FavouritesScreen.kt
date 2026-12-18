@file:OptIn(ExperimentalMaterial3Api::class)

package com.openspotify.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.openspotify.app.data.db.DownloadedTrackEntity
import com.openspotify.app.data.db.FavoriteTrackEntity
import com.openspotify.app.data.db.PlaylistSummary
import com.openspotify.app.data.db.PlaylistTrackEntity
import com.openspotify.app.data.model.Track
import com.openspotify.app.player.PlayerController

private const val LIKED_PLAYLIST_ID = "__liked__"

@Composable
fun FavouritesScreen(vm: AppViewModel, initialPlaylistId: String? = null) {
    val favorites by vm.favoriteTracks.collectAsState(initial = emptyList())
    val playlists by vm.playlists.collectAsState(initial = emptyList())
    var openKey by remember(initialPlaylistId) { mutableStateOf(initialPlaylistId) }
    var showCreate by remember { mutableStateOf(false) }

    val likedOpen = openKey == LIKED_PLAYLIST_ID
    val openPlaylist = playlists.firstOrNull { it.id == openKey }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        when {
                            likedOpen -> "Liked songs"
                            openPlaylist != null -> openPlaylist.name
                            else -> "Favourites"
                        }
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
                            DropdownMenuItem(text = { Text("Delete playlist") }, onClick = {
                                close()
                                vm.deletePlaylist(openPlaylist.id)
                                openKey = null
                            })
                        } else if (openKey == null) {
                            DropdownMenuItem(text = { Text("New playlist") }, onClick = {
                                close()
                                showCreate = true
                            })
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
                    PlaylistDetail(vm, openPlaylist!!, Modifier.padding(padding))
                }
            }
            else -> {
                LazyColumn(Modifier.fillMaxSize().padding(padding)) {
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
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clickable { onClick() },
        colors = androidx.compose.material3.CardDefaults.cardColors(
            containerColor = if (highlight) MaterialTheme.colorScheme.primaryContainer
            else MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!artwork.isNullOrBlank()) {
                AsyncImage(
                    model = artwork,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(52.dp).clip(RoundedCornerShape(6.dp))
                )
            } else {
                Icon(
                    Icons.Default.LibraryMusic,
                    contentDescription = null,
                    modifier = Modifier.size(52.dp).padding(8.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onPlay) { Icon(Icons.Default.PlayArrow, "Play $title") }
            IconButton(onClick = onShuffle) { Icon(Icons.Default.Shuffle, "Shuffle $title") }
        }
    }
}

@Composable
private fun LikedSongsDetail(vm: AppViewModel, modifier: Modifier) {
    val favorites by vm.favoriteTracks.collectAsState(initial = emptyList())
    val downloads by vm.library.collectAsState(initial = emptyList())
    var addTarget by remember { mutableStateOf<Track?>(null) }

    Column(modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
            Button(onClick = { vm.playFavorites() }, enabled = favorites.isNotEmpty()) {
                Icon(Icons.Default.PlayArrow, null)
                Spacer(Modifier.width(8.dp))
                Text("Play all")
            }
            Spacer(Modifier.width(8.dp))
            Button(onClick = { vm.playFavorites(shuffle = true) }, enabled = favorites.isNotEmpty()) {
                Icon(Icons.Default.Shuffle, null)
                Spacer(Modifier.width(8.dp))
                Text("Shuffle")
            }
        }
        if (favorites.isEmpty()) {
            Text(
                "No liked songs yet. Tap the heart on a track to add it here.",
                Modifier.padding(16.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                items(favorites, key = { it.id }) { favorite ->
                    val downloaded = downloads.firstOrNull { it.id == favorite.id }
                    LikedTrackRow(
                        favorite = favorite,
                        downloaded = downloaded,
                        onPlay = {
                            if (downloaded != null) vm.playLibrary(listOf(downloaded))
                            else vm.play(favorite.toTrack())
                        },
                        onDownload = { vm.downloadTrack(favorite.toTrack()) },
                        onRemove = { vm.toggleFavorite(favorite.toTrack()) },
                        onAddToPlaylist = { addTarget = favorite.toTrackWithPath(downloaded?.localPath) }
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
private fun PlaylistDetail(vm: AppViewModel, playlist: PlaylistSummary, modifier: Modifier) {
    val tracks by vm.playlistTracks(playlist.id).collectAsState(initial = emptyList())
    var showAdd by remember { mutableStateOf(false) }

    Column(modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
            Button(onClick = { vm.playPlaylist(playlist.id) }, enabled = tracks.isNotEmpty()) {
                Icon(Icons.Default.PlayArrow, null)
                Spacer(Modifier.width(8.dp))
                Text("Play")
            }
            Spacer(Modifier.width(8.dp))
            Button(onClick = { vm.playPlaylist(playlist.id, shuffle = true) }, enabled = tracks.isNotEmpty()) {
                Icon(Icons.Default.Shuffle, null)
                Spacer(Modifier.width(8.dp))
                Text("Shuffle")
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { showAdd = true }) { Icon(Icons.Default.Add, "Add songs") }
        }
        if (tracks.isEmpty()) {
            Text(
                "This playlist is empty. Tap + to add liked songs or downloads.",
                Modifier.padding(16.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                items(tracks, key = { it.trackId }) { item ->
                    PlaylistTrackRow(
                        item = item,
                        onPlay = {
                            val track = item.toTrack()
                            if (item.localPath.isNullOrBlank()) vm.play(track)
                            else PlayerController.playLocal(listOf(track))
                        },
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
    onDownload: () -> Unit,
    onRemove: () -> Unit,
    onAddToPlaylist: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (!favorite.thumbnailUrl.isNullOrBlank()) {
            AsyncImage(
                model = favorite.thumbnailUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(46.dp).clip(RoundedCornerShape(4.dp))
            )
        } else {
            Spacer(Modifier.size(46.dp))
        }
        Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
            Text(favorite.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
        IconButton(onClick = onAddToPlaylist, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Default.Add, "Add to playlist")
        }
        if (downloaded == null) {
            IconButton(onClick = onDownload, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Default.Download, "Download")
            }
        }
        IconButton(onClick = onRemove, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Default.Favorite, "Remove from favourites", tint = MaterialTheme.colorScheme.primary)
        }
        IconButton(onClick = onPlay, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Default.PlayArrow, "Play")
        }
    }
}

@Composable
private fun PlaylistTrackRow(item: PlaylistTrackEntity, onPlay: () -> Unit, onRemove: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onPlay).padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (!item.thumbnailUrl.isNullOrBlank()) {
            AsyncImage(
                model = item.thumbnailUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(42.dp).clip(RoundedCornerShape(4.dp))
            )
        } else {
            Spacer(Modifier.size(42.dp))
        }
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(item.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val dur = formatFavDuration(item.durationSeconds)
            Text(
                if (dur.isEmpty()) item.artist else "${item.artist} • $dur",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(onClick = onRemove) { Icon(Icons.Default.Delete, "Remove from playlist") }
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
        title = { Text("New playlist") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Playlist name") },
                singleLine = true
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
internal fun AddToPlaylistDialog(vm: AppViewModel, track: Track, onDismiss: () -> Unit) {
    val playlists by vm.playlists.collectAsState(initial = emptyList())
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add to playlist") },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("New playlist") },
                    singleLine = true
                )
                TextButton(onClick = {
                    vm.createPlaylist(name) { id -> vm.addTrackToPlaylist(id, track) }
                    onDismiss()
                }) { Text("Create and add") }
                HorizontalDivider()
                if (playlists.isEmpty()) {
                    Text("No playlists yet", color = MaterialTheme.colorScheme.onSurfaceVariant)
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
        title = { Text("Add songs") },
        text = {
            if (candidates.isEmpty()) {
                Text("All liked songs and downloads are already in this playlist.")
            } else {
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(candidates, key = { it.id }) { track ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = track.id in selected,
                                onCheckedChange = { checked ->
                                    selected = if (checked) selected + track.id else selected - track.id
                                }
                            )
                            Column(Modifier.clickable {
                                selected = if (track.id in selected) selected - track.id else selected + track.id
                            }) {
                                Text(track.displayTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    track.displayArtist,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                candidates.filter { it.id in selected }.forEach { vm.addTrackToPlaylist(playlistId, it) }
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
