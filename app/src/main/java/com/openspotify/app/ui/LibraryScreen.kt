@file:OptIn(ExperimentalMaterial3Api::class)

package com.openspotify.app.ui

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import coil.compose.AsyncImage
import com.openspotify.app.data.db.DownloadedTrackEntity
import com.openspotify.app.data.db.PlaylistSummary
import com.openspotify.app.data.model.DownloadQuality
import com.openspotify.app.player.PlayerController
import java.io.File

private const val LIBRARY_PREFS = "library_prefs"
private const val LIBRARY_MODE_KEY = "group_by"

@Composable
fun LibraryScreen(vm: AppViewModel, nav: NavController) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(LIBRARY_PREFS, Context.MODE_PRIVATE) }
    val modes = listOf("All", "Artists", "Albums", "Genres", "Playlists", "Recent")
    var mode by remember {
        val saved = prefs.getString(LIBRARY_MODE_KEY, "Artists") ?: "Artists"
        mutableStateOf(if (saved in modes) saved else "Artists")
    }
    fun selectMode(value: String) {
        mode = value
        prefs.edit().putString(LIBRARY_MODE_KEY, value).apply()
    }

    val tracks by vm.library.collectAsState(initial = emptyList())
    val artistGroups by vm.artists.collectAsState(initial = emptyList())
    val albumGroups by vm.albums.collectAsState(initial = emptyList())
    val genreGroups by vm.genres.collectAsState(initial = emptyList())
    val playlists by vm.playlists.collectAsState(initial = emptyList())
    val recentTracks by vm.recentlyPlayed.collectAsState(initial = emptyList())
    val selected by vm.selectedLibrary.collectAsState(initial = emptySet())
    val favoriteIds by vm.favoriteIds.collectAsState(initial = emptySet())

    var editing by remember { mutableStateOf<DownloadedTrackEntity?>(null) }
    var selectionMode by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var searchText by remember { mutableStateOf("") }
    var playlistTarget by remember { mutableStateOf<DownloadedTrackEntity?>(null) }
    var openGroup by remember { mutableStateOf<AppViewModel.LibraryGroup?>(null) }
    var selectionExpandedGroups by remember { mutableStateOf(setOf<String>()) }

    fun enterSelectionWith(id: String, groupName: String? = null) {
        selectionMode = true
        vm.addLibrarySelection(listOf(id))
        if (groupName != null) selectionExpandedGroups = selectionExpandedGroups + groupName
    }

    val sourceTracks = when (mode) {
        "Recent" -> recentTracks
        "Artists" -> artistGroups.flatMap { it.tracks }
        "Albums" -> albumGroups.flatMap { it.tracks }
        "Genres" -> genreGroups.flatMap { it.tracks }
        else -> tracks
    }
    val query = searchText.trim()
    val visibleTracks = if (query.isBlank()) sourceTracks else tracks.filter { track ->
        listOf(track.title, track.artist, track.album, track.genre)
            .any { it.contains(query, ignoreCase = true) }
    }
    val totalBytes = tracks.sumOf { fileSize(it) }
    val summary = buildString {
        append("${tracks.size} song${if (tracks.size == 1) "" else "s"}")
        append(" · ${artistGroups.size} artist${if (artistGroups.size == 1) "" else "s"}")
        append(" · ${albumGroups.size} album${if (albumGroups.size == 1) "" else "s"}")
        append(" · ${genreGroups.size} genre${if (genreGroups.size == 1) "" else "s"}")
        append(" · ${playlists.size} playlist${if (playlists.size == 1) "" else "s"}")
        if (totalBytes > 0) append(" · ${formatBytes(totalBytes)}")
    }
    val groupedSelectionModes = setOf("Artists", "Albums", "Genres")
    val visibleIds = visibleTracks.map { it.id }.toSet()
    val selectionGroups = when (mode) {
        "Artists" -> artistGroups
        "Albums" -> albumGroups
        "Genres" -> genreGroups
        else -> emptyList()
    }.map { group ->
        group.copy(tracks = group.tracks.filter { it.id in visibleIds })
    }.filter { it.tracks.isNotEmpty() }

    fun exitSelection() {
        selectionMode = false
        vm.clearLibrarySelection()
    }

    Scaffold(
        topBar = {
            if (selectionMode) {
                TopAppBar(
                    title = { Text("${selected.size} selected") },
                    navigationIcon = {
                        IconButton(onClick = { exitSelection() }) {
                            Icon(Icons.Default.Close, "Exit selection")
                        }
                    },
                    actions = {
                        SleepTimerStatus()
                        QualityMenu(vm)
                        IconButton(onClick = { vm.selectAllLibrary(visibleTracks.map { it.id }) }) {
                            Icon(Icons.Default.SelectAll, "Select all")
                        }
                        IconButton(
                            onClick = { confirmDelete = true },
                            enabled = selected.isNotEmpty()
                        ) {
                            Icon(Icons.Default.Delete, "Delete selected")
                        }
                        DownloadStatusControl(vm)
                        AudioOutputPickerButton()
                        OfflineOnlyToggle(vm)
                    }
                )
            } else {
                TopAppBar(
                    title = { Text("Your Library") },
                    actions = {
                        SleepTimerStatus()
                        DownloadStatusControl(vm)
                        AudioOutputPickerButton()
                        OfflineOnlyToggle(vm)
                        TopBarMenu(vm)
                    }
                )
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            OutlinedTextField(
                value = searchText,
                onValueChange = { searchText = it },
                placeholder = { Text("Search downloaded songs") },
                leadingIcon = { Icon(Icons.Default.Search, null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)
            )
            Text(
                summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp)
            )

            if (selectionMode) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = { vm.selectAllLibrary(visibleTracks.map { it.id }) }) {
                        Text("Select all")
                    }
                    TextButton(onClick = vm::clearLibrarySelection) { Text("Clear") }
                    Spacer(Modifier.weight(1f))
                    Text(
                        "${visibleTracks.size} songs",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                    Button(onClick = { vm.playLibrary(visibleTracks) }, enabled = visibleTracks.isNotEmpty()) {
                        Icon(Icons.Default.PlayArrow, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Play all")
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = {
                        vm.playLibrary(visibleTracks.shuffled())
                        PlayerController.setShuffle(true)
                    }, enabled = visibleTracks.isNotEmpty()) {
                        Icon(Icons.Default.Shuffle, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Shuffle")
                    }
                }
            }

            ScrollableTabRow(
                selectedTabIndex = modes.indexOf(mode).coerceAtLeast(0),
                edgePadding = 12.dp
            ) {
                modes.forEach { title ->
                    Tab(
                        selected = mode == title,
                        onClick = { selectMode(title) },
                        text = { Text(title) }
                    )
                }
            }

            when {
                selectionMode && mode == "Playlists" -> PlaylistList(
                    playlists = playlists,
                    nav = nav,
                    vm = vm,
                    selectionMode = true,
                    selectedIds = selected,
                    onLongPress = { selectionMode = true }
                )
                selectionMode -> if (mode in groupedSelectionModes && selectionGroups.isNotEmpty()) {
                    SelectionGroupList(
                        groups = selectionGroups,
                        selected = selected,
                        vm = vm,
                        genreArtwork = mode == "Genres",
                        artistArtwork = mode == "Artists",
                        expandedGroups = selectionExpandedGroups,
                        onToggleExpanded = { name ->
                            selectionExpandedGroups = if (name in selectionExpandedGroups) selectionExpandedGroups - name else selectionExpandedGroups + name
                        }
                    )
                } else {
                    TrackList(
                        tracks = visibleTracks,
                        vm = vm,
                        emptyText = "No songs to select.",
                        onEdit = {},
                        selectionMode = true,
                        selected = selected,
                        onToggleSelected = vm::toggleLibrarySelected,
                        onLongPress = { id -> enterSelectionWith(id) },
                        onAddToPlaylist = { playlistTarget = it },
                        favoriteIds = favoriteIds
                    )
                }
                query.isNotBlank() -> TrackList(
                    tracks = visibleTracks,
                    vm = vm,
                    emptyText = "No downloaded songs match \"$query\".",
                    onEdit = { editing = it },
                    onLongPress = { id -> enterSelectionWith(id) },
                    onAddToPlaylist = { playlistTarget = it },
                    favoriteIds = favoriteIds
                )
                else -> when (mode) {
                    "All" -> TrackList(tracks, vm, "No downloads yet.", onEdit = { editing = it }, onLongPress = { id -> enterSelectionWith(id) }, onAddToPlaylist = { playlistTarget = it }, favoriteIds = favoriteIds)
                    "Artists" -> LibraryCollectionGrid(
                        groups = artistGroups,
                        vm = vm,
                        favoriteIds = favoriteIds,
                        artistArtwork = true,
                        emptyText = "No artists yet.",
                        onOpen = { nav.navigate("artist/${Uri.encode(it.name)}") },
                        onLongPress = { ids -> selectionMode = true; vm.addLibrarySelection(ids) },
                        onPlay = { vm.playLibrary(it.tracks) },
                        onToggleFavorite = { vm.toggleFavoriteTracks(it.tracks.map { track -> track.toTrack() }) }
                    )
                    "Albums" -> LibraryCollectionGrid(
                        groups = albumGroups,
                        vm = vm,
                        favoriteIds = favoriteIds,
                        emptyText = "No albums yet. Edit a track to set its album.",
                        onOpen = { openGroup = it },
                        onLongPress = { ids -> selectionMode = true; vm.addLibrarySelection(ids) },
                        onPlay = { vm.playLibrary(it.tracks) },
                        onToggleFavorite = { vm.toggleFavoriteTracks(it.tracks.map { track -> track.toTrack() }) }
                    )
                    "Genres" -> LibraryCollectionGrid(
                        groups = genreGroups,
                        vm = vm,
                        favoriteIds = favoriteIds,
                        genreArtwork = true,
                        emptyText = "No genres yet.",
                        onOpen = { openGroup = it },
                        onLongPress = { ids -> selectionMode = true; vm.addLibrarySelection(ids) },
                        onPlay = { vm.playLibrary(it.tracks) },
                        onToggleFavorite = { vm.toggleFavoriteTracks(it.tracks.map { track -> track.toTrack() }) }
                    )
                    "Playlists" -> PlaylistList(playlists, nav, vm, onLongPress = { selectionMode = true })
                    "Recent" -> TrackList(recentTracks, vm, "Nothing played yet.", onEdit = { editing = it }, onLongPress = { id -> enterSelectionWith(id) }, onAddToPlaylist = { playlistTarget = it }, favoriteIds = favoriteIds)
                }
            }
        }
    }

    openGroup?.let { group ->
        LibraryCollectionDialog(
            group = group,
            favoriteIds = favoriteIds,
            onDismiss = { openGroup = null },
            onPlayAll = { vm.playLibrary(group.tracks) },
            onPlayTrack = { index -> vm.playLibrary(group.tracks, index) },
            onEdit = { editing = it },
            onToggleFavorite = { vm.toggleFavoriteTracks(group.tracks.map { track -> track.toTrack() }) }
        )
    }

    val editingTrack = editing
    if (editingTrack != null) {
        TrackDetailsDialog(
            track = editingTrack,
            onDismiss = { editing = null },
            onSave = { album, genre ->
                vm.setAlbum(editingTrack.id, album)
                vm.setGenre(editingTrack.id, genre)
            }
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete ${selected.size} song${if (selected.size == 1) "" else "s"}?") },
            text = { Text("The downloaded files and library entries will be removed from this device.") },
            confirmButton = {
                TextButton(onClick = {
                    vm.deleteSelectedLibrary()
                    confirmDelete = false
                    exitSelection()
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } }
        )
    }

    val pt = playlistTarget
    if (pt != null) {
        AddToPlaylistDialog(
            vm = vm,
            track = com.openspotify.app.data.model.Track(
                id = pt.id, title = pt.title, artist = pt.artist, durationSeconds = pt.durationSeconds,
                thumbnailUrl = pt.thumbnailUrl, localPath = pt.localPath, album = pt.album, genre = pt.genre
            ),
            onDismiss = { playlistTarget = null }
        )
    }
}

@Composable
private fun QualityMenu(vm: AppViewModel) {
    var expanded by remember { mutableStateOf(false) }
    val quality by vm.downloadQuality.collectAsState()
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(Icons.Default.MoreVert, "Download quality")
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                enabled = false,
                text = { Text("Download quality · ${quality.label}") },
                onClick = {}
            )
            DownloadQuality.values().forEach { option ->
                DropdownMenuItem(
                    leadingIcon = {
                        if (option == quality) {
                            Icon(
                                Icons.Default.Check,
                                "Selected",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    },
                    text = {
                        Column {
                            Text(option.menuLabel)
                            Text(
                                option.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    onClick = {
                        expanded = false
                        vm.setDownloadQuality(option)
                    }
                )
            }
            DropdownMenuItem(
                enabled = false,
                text = {
                    Text(
                        "Applies to new downloads",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                onClick = {}
            )
        }
    }
}

private fun fileSize(track: DownloadedTrackEntity): Long =
    runCatching { File(track.localPath).takeIf { it.exists() }?.length() ?: 0L }.getOrDefault(0L)

private fun formatBytes(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "%.1f KB".format(bytes / 1024.0)
    bytes < 1024 * 1024 * 1024 -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
    else -> "%.2f GB".format(bytes / (1024.0 * 1024.0 * 1024.0))
}

@Composable
private fun TrackList(
    tracks: List<DownloadedTrackEntity>,
    vm: AppViewModel,
    emptyText: String,
    onEdit: (DownloadedTrackEntity) -> Unit,
    selectionMode: Boolean = false,
    selected: Set<String> = emptySet(),
    onToggleSelected: (String) -> Unit = {},
    onLongPress: (String) -> Unit = {},
    onAddToPlaylist: (DownloadedTrackEntity) -> Unit = {},
    favoriteIds: Set<String> = emptySet()
) {
    if (tracks.isEmpty()) {
        Text(emptyText, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    LazyColumn(Modifier.fillMaxSize()) {
        items(tracks, key = { it.id }) { track ->
            LibraryTrackRow(
                track = track,
                isFavorite = track.id in favoriteIds,
                onPlay = { vm.playLibrary(listOf(track)) },
                onToggleFavorite = { vm.toggleFavorite(track.id) },
                onEdit = { onEdit(track) },
                onDelete = { vm.delete(track) },
                onAddToPlaylist = { onAddToPlaylist(track) },
                selectionMode = selectionMode,
                checked = track.id in selected,
                onToggleSelected = { onToggleSelected(track.id) },
                onLongPress = { onLongPress(track.id) }
            )
        }
    }
}

@Composable
private fun SelectionGroupList(
    groups: List<AppViewModel.LibraryGroup>,
    selected: Set<String>,
    vm: AppViewModel,
    genreArtwork: Boolean = false,
    artistArtwork: Boolean = false,
    expandedGroups: Set<String> = emptySet(),
    onToggleExpanded: (String) -> Unit = {}
) {
    if (groups.isEmpty()) {
        Text("No songs to select.", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    LazyColumn(Modifier.fillMaxSize()) {
        items(groups, key = { it.name }) { group ->
            val expanded = group.name in expandedGroups
            val ids = group.tracks.map { it.id }
            val selectedCount = ids.count { it in selected }
            val allSelected = selectedCount == ids.size && ids.isNotEmpty()
            fun toggleGroup() {
                if (allSelected) vm.removeLibrarySelection(ids) else vm.addLibrarySelection(ids)
            }
            Card(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                colors = androidx.compose.material3.CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                )
            ) {
                Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = allSelected, onCheckedChange = { toggleGroup() })
                    Spacer(Modifier.width(8.dp))
                    if (genreArtwork) {
                        GenreArtwork(name = group.name, size = 42.dp)
                    } else if (artistArtwork) {
                        ArtistAvatar(name = group.name, vm = vm, size = 42.dp)
                    } else if (!group.artwork.isNullOrBlank()) {
                        AsyncImage(
                            model = group.artwork,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(42.dp).clip(RoundedCornerShape(4.dp))
                        )
                    } else {
                        Icon(
                            Icons.Default.LibraryMusic,
                            contentDescription = null,
                            modifier = Modifier.size(42.dp).padding(6.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(
                        Modifier.weight(1f).clickable { toggleGroup() }
                    ) {
                        Text(group.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "$selectedCount of ${group.tracks.size} selected · ${formatBytes(group.tracks.sumOf { fileSize(it) })}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { onToggleExpanded(group.name) }) {
                        Icon(
                            if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                            contentDescription = if (expanded) "Collapse" else "Show songs"
                        )
                    }
                }
                if (expanded) {
                    group.tracks.forEach { track ->
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = track.id in selected,
                                onCheckedChange = { vm.toggleLibrarySelected(track.id) }
                            )
                            Spacer(Modifier.width(6.dp))
                            val dur = formatTrackDuration(track.durationSeconds)
                            Text(
                                if (dur.isEmpty()) track.title else "${track.title} • $dur",
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f).clickable { vm.toggleLibrarySelected(track.id) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LibraryCollectionGrid(
    groups: List<AppViewModel.LibraryGroup>,
    vm: AppViewModel,
    favoriteIds: Set<String>,
    emptyText: String,
    onOpen: (AppViewModel.LibraryGroup) -> Unit,
    onLongPress: (List<String>) -> Unit,
    onPlay: (AppViewModel.LibraryGroup) -> Unit,
    onToggleFavorite: (AppViewModel.LibraryGroup) -> Unit,
    artistArtwork: Boolean = false,
    genreArtwork: Boolean = false
) {
    if (groups.isEmpty()) {
        Text(emptyText, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val columns = if (maxWidth < 600.dp) GridCells.Fixed(2) else GridCells.Adaptive(minSize = 200.dp)
        LazyVerticalGrid(
            columns = columns,
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(groups, key = { it.name }) { group ->
                Card(
                    Modifier.fillMaxWidth().combinedClickable(
                        onClick = { onOpen(group) },
                        onLongClick = { onLongPress(group.tracks.map { it.id }) }
                    ),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Column {
                        Box(
                            Modifier.fillMaxWidth().aspectRatio(1f),
                            contentAlignment = Alignment.Center
                        ) {
                            when {
                                artistArtwork -> ArtistAvatar(name = group.name, vm = vm, size = 132.dp)
                                genreArtwork -> GenreArtwork(name = group.name, size = 132.dp)
                                !group.artwork.isNullOrBlank() -> AsyncImage(
                                    model = group.artwork,
                                    contentDescription = "Artwork for ${group.name}",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                else -> Icon(
                                    Icons.Default.LibraryMusic,
                                    contentDescription = null,
                                    modifier = Modifier.size(72.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Text(
                            group.name,
                            Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            "${group.tracks.size} song${if (group.tracks.size == 1) "" else "s"}",
                            Modifier.padding(horizontal = 10.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            val allFavorite = group.tracks.isNotEmpty() && group.tracks.all { it.id in favoriteIds }
                            IconButton(onClick = { onToggleFavorite(group) }) {
                                Icon(
                                    if (allFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                    contentDescription = "Favourite ${group.name}",
                                    tint = if (allFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.weight(1f))
                            IconButton(onClick = { onPlay(group) }) {
                                Icon(Icons.Default.PlayArrow, contentDescription = "Play ${group.name}")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryCollectionDialog(
    group: AppViewModel.LibraryGroup,
    favoriteIds: Set<String>,
    onDismiss: () -> Unit,
    onPlayAll: () -> Unit,
    onPlayTrack: (Int) -> Unit,
    onEdit: (DownloadedTrackEntity) -> Unit,
    onToggleFavorite: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(group.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column {
                Text(
                    "${group.tracks.size} songs",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyColumn(Modifier.heightIn(max = 400.dp)) {
                    items(group.tracks, key = { it.id }) { track ->
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                onPlayTrack(group.tracks.indexOf(track))
                                onDismiss()
                            }.padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    track.artist,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(onClick = { onEdit(track) }) {
                                Icon(Icons.Default.Edit, contentDescription = "Edit ${track.title}")
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Row {
                TextButton(onClick = onToggleFavorite) {
                    Text(if (group.tracks.isNotEmpty() && group.tracks.all { it.id in favoriteIds }) "Unfavourite" else "Favourite")
                }
                TextButton(onClick = onPlayAll) { Text("Play all") }
                TextButton(onClick = onDismiss) { Text("Close") }
            }
        }
    )
}

@Composable
private fun GroupList(
    groups: List<AppViewModel.LibraryGroup>,
    vm: AppViewModel,
    emptyText: String,
    onEdit: (DownloadedTrackEntity) -> Unit,
    onLongPressGroup: (List<String>) -> Unit = {},
    onLongPressTrack: (String, String) -> Unit = { _, _ -> },
    genreArtwork: Boolean = false,
    artistArtwork: Boolean = false,
    favoriteIds: Set<String> = emptySet()
) {
    if (groups.isEmpty()) {
        Text(emptyText, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    LazyColumn(Modifier.fillMaxSize()) {
        items(groups, key = { it.name }) { group ->
            LibraryGroupCard(
                group = group,
                vm = vm,
                onPlayAll = { vm.playLibrary(group.tracks) },
                onPlayTrack = { _, index -> vm.playLibrary(group.tracks, index) },
                onEdit = onEdit,
                onLongPressGroup = { onLongPressGroup(group.tracks.map { it.id }) },
                onLongPressTrack = { id -> onLongPressTrack(id, group.name) },
                genreArtwork = genreArtwork,
                artistArtwork = artistArtwork,
                favoriteIds = favoriteIds,
                onToggleFavoriteGroup = { vm.toggleFavoriteTracks(group.tracks.map { it.toTrack() }) },
                onToggleFavoriteTrack = { vm.toggleFavorite(it.toTrack()) }
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PlaylistList(
    playlists: List<PlaylistSummary>,
    nav: NavController,
    vm: AppViewModel,
    selectionMode: Boolean = false,
    selectedIds: Set<String> = emptySet(),
    onLongPress: (String) -> Unit = {}
) {
    if (playlists.isEmpty()) {
        Text(
            "No playlists yet. Create one in the Favourites tab.",
            Modifier.padding(16.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        return
    }
    LazyColumn(Modifier.fillMaxSize()) {
        items(playlists, key = { it.id }) { playlist ->
            var trackIds by remember(playlist.id, playlist.trackCount) { mutableStateOf<List<String>>(emptyList()) }
            LaunchedEffect(playlist.id, selectionMode, selectedIds.size) {
                trackIds = vm.playlistTrackIds(playlist.id)
            }
            val selectedCount = trackIds.count { it in selectedIds }
            val allSelected = trackIds.isNotEmpty() && selectedCount == trackIds.size
            Card(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp)
                    .combinedClickable(
                        onClick = {
                            if (selectionMode) {
                                if (allSelected) vm.removeLibrarySelection(trackIds) else vm.addLibrarySelection(trackIds)
                            } else {
                                nav.navigate("favourites/${playlist.id}")
                            }
                        },
                        onLongClick = {
                            onLongPress(playlist.id)
                            if (trackIds.isNotEmpty()) vm.addLibrarySelection(trackIds) else vm.selectPlaylistTracks(playlist.id)
                        }
                    )
            ) {
                Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (selectionMode) {
                        Checkbox(
                            checked = allSelected,
                            onCheckedChange = {
                                if (allSelected) vm.removeLibrarySelection(trackIds) else vm.addLibrarySelection(trackIds)
                            }
                        )
                        Spacer(Modifier.width(4.dp))
                    }
                    if (!playlist.artwork.isNullOrBlank()) {
                        AsyncImage(
                            model = playlist.artwork,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(48.dp).clip(RoundedCornerShape(5.dp))
                        )
                    } else {
                        Icon(
                            Icons.Default.LibraryMusic,
                            contentDescription = null,
                            modifier = Modifier.size(48.dp).padding(8.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(playlist.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            if (selectionMode && trackIds.isNotEmpty())
                                "$selectedCount of ${trackIds.size} selected"
                            else
                                buildString {
                                    append("${playlist.trackCount} song${if (playlist.trackCount == 1) "" else "s"}")
                                    val dur = formatTotalDuration(playlist.totalDurationSeconds)
                                    if (dur.isNotEmpty()) { append(" • "); append(dur) }
                                },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (!selectionMode) {
                        IconButton(onClick = { vm.playPlaylist(playlist.id) }) {
                            Icon(Icons.Default.PlayArrow, "Play playlist")
                        }
                        IconButton(onClick = { vm.playPlaylist(playlist.id, shuffle = true) }) {
                            Icon(Icons.Default.Shuffle, "Shuffle playlist")
                        }
                        var menuOpen by remember { mutableStateOf(false) }
                        Box {
                            IconButton(onClick = { menuOpen = true }) { Icon(Icons.Default.MoreVert, "Playlist options") }
                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                DropdownMenuItem(text = { Text("Open") }, onClick = { menuOpen = false; nav.navigate("favourites/${playlist.id}") })

                                DropdownMenuItem(text = { Text("Delete playlist") }, onClick = {
                                    menuOpen = false
                                    vm.deletePlaylist(playlist.id)
                                })
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LibraryTrackRow(
    track: DownloadedTrackEntity,
    onPlay: () -> Unit,
    isFavorite: Boolean = false,
    onToggleFavorite: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onAddToPlaylist: () -> Unit,
    selectionMode: Boolean = false,
    checked: Boolean = false,
    onToggleSelected: () -> Unit = {},
    onLongPress: () -> Unit = {}
) {
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = { if (selectionMode) onToggleSelected() else onPlay() },
                onLongClick = onLongPress
            )
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (selectionMode) {
            Checkbox(checked = checked, onCheckedChange = { onToggleSelected() })
            Spacer(Modifier.width(4.dp))
        }
        if (!track.thumbnailUrl.isNullOrBlank()) {
            AsyncImage(
                model = track.thumbnailUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(46.dp).clip(RoundedCornerShape(4.dp))
            )
        } else {
            Spacer(Modifier.size(46.dp))
        }
        Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
            Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val dur = formatTrackDuration(track.durationSeconds)
            Text(
                buildString {
                    append(track.artist)
                    append(" • ")
                    append(track.album)
                    if (dur.isNotEmpty()) { append(" • "); append(dur) }
                    append(" • ")
                    append(formatBytes(fileSize(track)))
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (!selectionMode) {
            IconButton(onClick = onToggleFavorite, modifier = Modifier.size(40.dp)) {
                Icon(
                    if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    contentDescription = "Favorite",
                    tint = if (isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onPlay, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Default.PlayArrow, "Play")
            }
            Box {
                IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Default.MoreVert, "More options")
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(text = { Text("Play") }, onClick = { menuOpen = false; onPlay() })
                    DropdownMenuItem(text = { Text("Add to queue") }, onClick = {
                        menuOpen = false
                        PlayerController.addToQueue(com.openspotify.app.data.model.Track(id = track.id, title = track.title, artist = track.artist, durationSeconds = track.durationSeconds, thumbnailUrl = track.thumbnailUrl, localPath = track.localPath, album = track.album, genre = track.genre))
                    })
                    DropdownMenuItem(text = { Text("Add to playlist") }, onClick = { menuOpen = false; onAddToPlaylist() })
                    DropdownMenuItem(text = { Text("Edit album/genre") }, onClick = { menuOpen = false; onEdit() })
                    DropdownMenuItem(text = { Text("Select") }, onClick = { menuOpen = false; onLongPress() })
                    DropdownMenuItem(text = { Text("Delete") }, onClick = { menuOpen = false; onDelete() })
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LibraryGroupCard(
    group: AppViewModel.LibraryGroup,
    vm: AppViewModel,
    onPlayAll: () -> Unit,
    onPlayTrack: (DownloadedTrackEntity, Int) -> Unit,
    onEdit: (DownloadedTrackEntity) -> Unit,
    onLongPressGroup: () -> Unit = {},
    onLongPressTrack: (String) -> Unit = {},
    genreArtwork: Boolean = false,
    artistArtwork: Boolean = false,
    favoriteIds: Set<String> = emptySet(),
    onToggleFavoriteGroup: () -> Unit = {},
    onToggleFavoriteTrack: (DownloadedTrackEntity) -> Unit = {}
) {
    var expanded by remember { mutableStateOf(false) }
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Row(
            Modifier.fillMaxWidth().combinedClickable(onClick = { expanded = !expanded }, onLongClick = onLongPressGroup).padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (genreArtwork) {
                GenreArtwork(name = group.name, size = 52.dp)
            } else if (artistArtwork) {
                ArtistAvatar(name = group.name, vm = vm, size = 48.dp)
            } else if (!group.artwork.isNullOrBlank()) {
                AsyncImage(
                    model = group.artwork,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(48.dp).clip(RoundedCornerShape(4.dp))
                )
            } else {
                Icon(
                    Icons.Default.LibraryMusic,
                    contentDescription = null,
                    modifier = Modifier.size(48.dp).padding(8.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(group.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    buildString {
                        append("${group.tracks.size} song${if (group.tracks.size == 1) "" else "s"}")
                        val total = group.tracks.sumOf { it.durationSeconds }
                        val dur = formatTotalDuration(total)
                        if (dur.isNotEmpty()) { append(" • "); append(dur) }
                        append(" • ")
                        append(formatBytes(group.tracks.sumOf { fileSize(it) }))
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            val allFav = group.tracks.isNotEmpty() && group.tracks.all { it.id in favoriteIds }
            IconButton(onClick = onToggleFavoriteGroup, modifier = Modifier.size(40.dp)) {
                Icon(
                    if (allFav) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    contentDescription = "Favourite group",
                    tint = if (allFav) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.width(4.dp))
            IconButton(onClick = onPlayAll, modifier = Modifier.size(40.dp)) { Icon(Icons.Default.PlayArrow, "Play all") }
        }
        if (expanded) {
            group.tracks.forEachIndexed { index, track ->
                Row(
                    Modifier.fillMaxWidth().combinedClickable(onClick = { onPlayTrack(track, index) }, onLongClick = { onLongPressTrack(track.id) }).padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("${index + 1}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val dur = formatTrackDuration(track.durationSeconds)
                        Text(
                            if (dur.isEmpty()) track.artist else "${track.artist} • $dur",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    val fav = track.id in favoriteIds
                    IconButton(onClick = { onToggleFavoriteTrack(track) }, modifier = Modifier.size(36.dp)) {
                        Icon(if (fav) Icons.Default.Favorite else Icons.Default.FavoriteBorder, "Favorite", tint = if (fav) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { onEdit(track) }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Default.Edit, "Edit album and genre")
                    }
                }
            }
        }
    }
}

@Composable
private fun TrackDetailsDialog(
    track: DownloadedTrackEntity,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit
) {
    var album by remember(track.id) { mutableStateOf(track.album) }
    var genre by remember(track.id) { mutableStateOf(track.genre) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Details for ${track.title}") },
        text = {
            Column {
                OutlinedTextField(
                    value = album,
                    onValueChange = { album = it },
                    label = { Text("Album") },
                    placeholder = { Text("Uncategorized") },
                    singleLine = true
                )
                Spacer(Modifier.width(4.dp))
                OutlinedTextField(
                    value = genre,
                    onValueChange = { genre = it },
                    label = { Text("Genre") },
                    placeholder = { Text("Uncategorized") },
                    singleLine = true
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(album, genre); onDismiss() }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}


private fun formatTrackDuration(seconds: Long): String {
    if (seconds <= 0) return ""
    val minutes = maxOf(1, ((seconds + 30) / 60).toInt())
    return "$minutes min"
}

private fun formatTotalDuration(seconds: Long): String {
    if (seconds <= 0) return ""
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    return if (h > 0) "${h}h ${m}m" else "${m} min"
}
