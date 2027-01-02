@file:OptIn(ExperimentalFoundationApi::class)

package com.openfy.app.ui

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.openfy.app.data.artist.AlbumSheetTrack
import com.openfy.app.data.artist.AlbumTrackMergePolicy
import com.openfy.app.data.db.DownloadedTrackEntity
import com.openfy.app.data.db.PlaylistSummary
import com.openfy.app.data.library.LibrarySortOrder
import com.openfy.app.data.library.LibrarySortPolicy
import com.openfy.app.data.model.DownloadQuality
import com.openfy.app.data.model.Track
import com.openfy.app.player.PlayerController
import java.io.File

private const val LIBRARY_PREFS = "library_prefs"
private const val LIBRARY_MODE_KEY = "group_by"

@Composable
fun LibraryScreen(vm: AppViewModel, nav: NavController) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(LIBRARY_PREFS, Context.MODE_PRIVATE) }
    val modes = remember { listOf("All", "Artists", "Albums", "Genres", "Playlists", "Recent") }
    var mode by remember {
        val saved = prefs.getString(LIBRARY_MODE_KEY, "Artists") ?: "Artists"
        mutableStateOf(if (saved in modes) saved else "Artists")
    }

    val tracks by vm.library.collectAsState(initial = emptyList())
    val artistGroups by vm.artists.collectAsState(initial = emptyList())
    val albumGroups by vm.albums.collectAsState(initial = emptyList())
    val genreGroups by vm.genres.collectAsState(initial = emptyList())
    val playlists by vm.playlists.collectAsState(initial = emptyList())
    val recentTracks by vm.recentlyPlayed.collectAsState(initial = emptyList())
    val selected by vm.selectedLibrary.collectAsState(initial = emptySet())
    val favoriteIds by vm.favoriteIds.collectAsState(initial = emptySet())
    val sortOrder by vm.librarySortOrder.collectAsState()
    val currentTrack by PlayerController.currentTrack.collectAsState()
    val isPlaying by PlayerController.isPlaying.collectAsState()
    val bottomPadding = LocalBottomOverlayPadding.current

    var editing by remember { mutableStateOf<DownloadedTrackEntity?>(null) }
    var selectionMode by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var pendingDeleteTrack by remember { mutableStateOf<DownloadedTrackEntity?>(null) }
    var pendingDeletePlaylist by remember { mutableStateOf<PlaylistSummary?>(null) }
    var pendingUnfavoriteTrack by remember { mutableStateOf<DownloadedTrackEntity?>(null) }
    var pendingUnfavoriteGroup by remember { mutableStateOf<AppViewModel.LibraryGroup?>(null) }
    var showBatchPlaylistPicker by remember { mutableStateOf(false) }
    var searchOpen by remember { mutableStateOf(false) }
    var searchText by remember { mutableStateOf("") }
    var playlistTarget by remember { mutableStateOf<DownloadedTrackEntity?>(null) }
    var openGroup by remember(mode) { mutableStateOf<String?>(null) }
    var selectionExpandedGroups by remember { mutableStateOf(setOf<String>()) }
    var showSortSheet by remember { mutableStateOf(false) }
    var showQualitySheet by remember { mutableStateOf(false) }
    var optionsTrack by remember { mutableStateOf<DownloadedTrackEntity?>(null) }
    var optionsOnlineTrack by remember { mutableStateOf<Track?>(null) }
    var optionsPlaylist by remember { mutableStateOf<PlaylistSummary?>(null) }
    val albumCatalogTracks by vm.albumCatalogTracks.collectAsState()
    val trackFileSizes by vm.trackFileSizes.collectAsState()
    val searchFocusRequester = remember { FocusRequester() }
    val modeListState = rememberLazyListState()

    LaunchedEffect(searchOpen) {
        if (searchOpen) runCatching { searchFocusRequester.requestFocus() }
    }

    LaunchedEffect(mode) {
        val index = modes.indexOf(mode)
        if (index >= 0) {
            modeListState.animateScrollToItem((index - 1).coerceAtLeast(0))
        }
    }

    DisposableEffect(Unit) {
        onDispose { vm.clearLibrarySelection() }
    }

    fun enterSelectionWith(id: String, groupKey: String? = null) {
        selectionMode = true
        vm.addLibrarySelection(listOf(id))
        if (groupKey != null) selectionExpandedGroups = selectionExpandedGroups + groupKey
    }

    fun exitSelection() {
        selectionMode = false
        vm.clearLibrarySelection()
    }

    fun selectMode(value: String) {
        mode = value
        prefs.edit().putString(LIBRARY_MODE_KEY, value).apply()
        if (value == "Playlists" && selectionMode) exitSelection()
    }

    val sortedTracks = remember(tracks, sortOrder) { LibrarySortPolicy.sort(tracks, sortOrder) }
    val sourceTracks = when (mode) {
        "Recent" -> recentTracks
        "Artists" -> artistGroups.flatMap { it.tracks }
        "Albums" -> albumGroups.flatMap { it.tracks }
        "Genres" -> genreGroups.flatMap { it.tracks }
        else -> sortedTracks
    }
    val query = searchText.trim()
    val visibleTracks = remember(sourceTracks, sortedTracks, query) {
        if (query.isBlank()) sourceTracks
        else sortedTracks.filter { track ->
            listOf(track.title, track.artist, track.album, track.genre)
                .any { it.contains(query, ignoreCase = true) }
        }
    }
    val totalBytes = remember(tracks, trackFileSizes) { tracks.sumOf { trackFileSizes[it.id] ?: 0L } }
    val totalPlays = remember(tracks) { tracks.sumOf { it.playCount } }
    val summary = remember(tracks.size, totalPlays, totalBytes) {
        buildString {
            append(UiTextPolicy.songs(tracks.size))
            if (totalPlays > 0) append(" · ${UiTextPolicy.plays(totalPlays)}")
            if (totalBytes > 0) append(" · ${formatBytes(totalBytes)}")
        }
    }
    val groupedSelectionModes = remember { setOf("Artists", "Albums", "Genres") }
    val visibleIds = remember(visibleTracks) { visibleTracks.mapTo(mutableSetOf()) { it.id } }
    val selectionGroups = remember(mode, artistGroups, albumGroups, genreGroups, visibleIds) {
        when (mode) {
            "Artists" -> artistGroups
            "Albums" -> albumGroups
            "Genres" -> genreGroups
            else -> emptyList()
        }.map { group -> group.copy(tracks = group.tracks.filter { it.id in visibleIds }) }
            .filter { it.tracks.isNotEmpty() }
    }

    OpenfyAmbientBackground(accent = OpenfyColors.PrimaryAccent, accentAlpha = 0.16f) {
        Column(Modifier.fillMaxSize()) {
            if (selectionMode) {
                OpenfyScreenHeader(
                    title = "${selected.size} selected",
                    leading = {
                        OpenfyCircleIconButton(
                            icon = Icons.Rounded.Close,
                            contentDescription = "Exit selection",
                            onClick = ::exitSelection
                        )
                    },
                    actions = {
                        SleepTimerStatus()
                        OpenfyCircleIconButton(
                            icon = Icons.Rounded.Tune,
                            contentDescription = "Download quality",
                            onClick = { showQualitySheet = true }
                        )
                        DownloadStatusControl(vm)
                        OfflineOnlyToggle(vm)
                    }
                )
            } else {
                OpenfyScreenHeader(
                    title = "Library",
                    actions = {
                        SleepTimerStatus()
                        DownloadStatusControl(vm)
                        OpenfyCircleIconButton(
                            icon = if (searchOpen) Icons.Rounded.Close else Icons.Rounded.Search,
                            contentDescription = if (searchOpen) "Close search" else "Search library",
                            onClick = {
                                if (searchOpen) {
                                    searchText = ""
                                    searchOpen = false
                                } else {
                                    searchOpen = true
                                }
                            },
                            containerColor = if (searchOpen) OpenfyColors.PrimaryAccent.copy(alpha = 0.18f) else OpenfyColors.SubtleGlass,
                            contentColor = if (searchOpen) OpenfyColors.BrightHighlight else Color.White
                        )
                        OfflineOnlyToggle(vm)
                        TopBarMenu(vm)
                    }
                )
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = OpenfyColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                )
            }

            AnimatedVisibility(
                visible = searchOpen || searchText.isNotEmpty(),
                enter = fadeIn(tween(160)) + expandVertically(tween(180)),
                exit = fadeOut(tween(120)) + shrinkVertically(tween(150))
            ) {
                OpenfyPillSearchBar(
                    value = searchText,
                    onValueChange = { searchText = it },
                    placeholder = "Find in your library",
                    onClear = { searchText = "" },
                    fieldModifier = Modifier.focusRequester(searchFocusRequester),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )
            }

            // Modern modern pill category filters (replaces underlined ScrollableTabRow)
            LazyRow(
                state = modeListState,
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 6.dp, bottom = 8.dp)
            ) {
                items(modes, key = { it }) { title ->
                    OpenfyPillChip(
                        label = title,
                        selected = mode == title,
                        onClick = { selectMode(title) }
                    )
                }
            }

            if (selectionMode) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(vertical = 6.dp)
                ) {
                    if (sourceTracks.isNotEmpty() && (mode != "Playlists" || query.isNotBlank())) {
                        item(key = "sel-all") {
                            OpenfyPillChip(
                                label = "Select all",
                                leadingIcon = Icons.Rounded.SelectAll,
                                selected = false,
                                onClick = { vm.selectAllLibrary(visibleTracks.map { it.id }) }
                            )
                        }
                    }
                    item(key = "sel-pl") {
                        OpenfyPillChip(
                            label = "Add to playlist",
                            leadingIcon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                            selected = selected.isNotEmpty(),
                            onClick = { if (selected.isNotEmpty()) showBatchPlaylistPicker = true }
                        )
                    }
                    item(key = "sel-del") {
                        OpenfyTonalPillButton(
                            text = "Delete",
                            icon = Icons.Rounded.Delete,
                            enabled = selected.isNotEmpty(),
                            containerColor = OpenfyColors.ErrorRed.copy(alpha = 0.16f),
                            contentColor = OpenfyColors.ErrorRed,
                            onClick = { confirmDelete = true },
                            modifier = Modifier.height(34.dp)
                        )
                    }
                    item(key = "sel-clear") {
                        OpenfyPillChip(
                            label = "Clear",
                            selected = false,
                            onClick = vm::clearLibrarySelection
                        )
                    }
                }
            } else if (mode == "Playlists" && query.isBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = UiTextPolicy.playlists(playlists.size),
                        style = MaterialTheme.typography.labelLarge,
                        color = OpenfyColors.TextSecondary,
                        modifier = Modifier.padding(start = 2.dp)
                    )
                    Spacer(Modifier.weight(1f))
                    OpenfyPillChip(
                        label = "Import",
                        leadingIcon = Icons.Rounded.Link,
                        selected = false,
                        onClick = { vm.openImportSheet() },
                        height = 34.dp
                    )
                }
            } else if ((mode != "Playlists" || query.isNotBlank()) && (tracks.isNotEmpty() || query.isNotBlank())) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (mode == "All" || query.isNotBlank()) {
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable { showSortSheet = true }
                                .padding(horizontal = 6.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Sort,
                                contentDescription = "Sort",
                                tint = if (sortOrder != LibrarySortOrder.RECENTLY_ADDED) OpenfyColors.BrightHighlight else OpenfyColors.TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = sortOrder.label,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (sortOrder != LibrarySortOrder.RECENTLY_ADDED) OpenfyColors.BrightHighlight else OpenfyColors.TextSecondary
                            )
                        }
                    } else {
                        val label = when (mode) {
                            "Artists" -> UiTextPolicy.artists(artistGroups.size)
                            "Albums" -> UiTextPolicy.albums(albumGroups.size)
                            "Genres" -> UiTextPolicy.countNoun(genreGroups.size, "genre")
                            else -> UiTextPolicy.songs(visibleTracks.size)
                        }
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge,
                            color = OpenfyColors.TextSecondary,
                            modifier = Modifier.padding(start = 2.dp)
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    OpenfyCircleIconButton(
                        icon = Icons.Rounded.Shuffle,
                        contentDescription = "Shuffle all",
                        onClick = { vm.playDownloadedTracks(visibleTracks, shuffle = true) },
                        enabled = visibleTracks.isNotEmpty(),
                        size = 40.dp,
                        iconSize = 20.dp
                    )
                    Spacer(Modifier.width(10.dp))
                    OpenfyPlayFab(
                        onClick = { vm.playLibrary(visibleTracks) },
                        enabled = visibleTracks.isNotEmpty(),
                        size = 44.dp,
                        elevation = 10.dp,
                        contentDescription = "Play all"
                    )
                }
            }

            Box(Modifier.fillMaxWidth().weight(1f)) {
                when {
                    selectionMode && mode == "Playlists" -> PlaylistList(
                        playlists = playlists,
                        nav = nav,
                        vm = vm,
                        selectionMode = true,
                        selectedIds = selected,
                        bottomPadding = bottomPadding,
                        onLongPress = { selectionMode = true },
                        onOpenOptions = { optionsPlaylist = it }
                    )
                    selectionMode -> if (mode in groupedSelectionModes && selectionGroups.isNotEmpty()) {
                        SelectionGroupList(
                            groups = selectionGroups,
                            selected = selected,
                            vm = vm,
                            genreArtwork = mode == "Genres",
                            artistArtwork = mode == "Artists",
                            expandedGroups = selectionExpandedGroups,
                            bottomPadding = bottomPadding,
                            onToggleExpanded = { name ->
                                selectionExpandedGroups = if (name in selectionExpandedGroups) selectionExpandedGroups - name else selectionExpandedGroups + name
                            }
                        )
                    } else {
                        TrackList(
                            tracks = visibleTracks,
                            fileSizes = trackFileSizes,
                            currentTrackId = currentTrack?.id,
                            isPlaying = isPlaying,
                            emptyText = "No songs to select.",
                            selectionMode = true,
                            selected = selected,
                            bottomPadding = bottomPadding,
                            onPlay = { _, _ -> },
                            onToggleSelected = vm::toggleLibrarySelected,
                            onLongPress = { id -> enterSelectionWith(id) },
                            onOpenOptions = { optionsTrack = it },
                            favoriteIds = favoriteIds
                        )
                    }
                    query.isNotBlank() -> TrackList(
                        tracks = visibleTracks,
                        fileSizes = trackFileSizes,
                        currentTrackId = currentTrack?.id,
                        isPlaying = isPlaying,
                        emptyText = "No downloaded songs match \"$query\".",
                        bottomPadding = bottomPadding,
                        onPlay = { list, idx -> vm.playLibrary(list, idx) },
                        onLongPress = { id -> enterSelectionWith(id) },
                        onOpenOptions = { optionsTrack = it },
                        favoriteIds = favoriteIds
                    )
                    else -> when (mode) {
                        "All" -> TrackList(
                            tracks = sortedTracks,
                            fileSizes = trackFileSizes,
                            currentTrackId = currentTrack?.id,
                            isPlaying = isPlaying,
                            emptyText = "No downloads yet. Search online to save music for offline playback.",
                            emptyActionLabel = "Explore music",
                            onEmptyAction = { nav.navigate(AppSection.SEARCH.route) { launchSingleTop = true } },
                            bottomPadding = bottomPadding,
                            onPlay = { list, idx -> vm.playLibrary(list, idx) },
                            onLongPress = { id -> enterSelectionWith(id) },
                            onOpenOptions = { optionsTrack = it },
                            favoriteIds = favoriteIds
                        )
                        "Artists" -> LibraryCollectionGrid(
                            groups = artistGroups,
                            vm = vm,
                            favoriteIds = favoriteIds,
                            artistArtwork = true,
                            emptyText = "No artists in your library yet.",
                            emptyActionLabel = "Explore music",
                            onEmptyAction = { nav.navigate(AppSection.SEARCH.route) { launchSingleTop = true } },
                            bottomPadding = bottomPadding,
                            onOpen = { nav.openArtist(it.name) },
                            onLongPress = { ids -> selectionMode = true; vm.addLibrarySelection(ids) },
                            onPlay = { vm.playLibrary(it.tracks) }
                        )
                        "Albums" -> LibraryCollectionGrid(
                            groups = albumGroups,
                            vm = vm,
                            favoriteIds = favoriteIds,
                            emptyText = "No albums yet. Edit a track to assign its album.",
                            bottomPadding = bottomPadding,
                            onOpen = { openGroup = it.key },
                            onLongPress = { ids -> selectionMode = true; vm.addLibrarySelection(ids) },
                            onPlay = { vm.playLibrary(it.tracks) }
                        )
                        "Genres" -> LibraryCollectionGrid(
                            groups = genreGroups,
                            vm = vm,
                            favoriteIds = favoriteIds,
                            genreArtwork = true,
                            emptyText = "No genres yet.",
                            bottomPadding = bottomPadding,
                            onOpen = { openGroup = it.key },
                            onLongPress = { ids -> selectionMode = true; vm.addLibrarySelection(ids) },
                            onPlay = { vm.playLibrary(it.tracks) }
                        )
                        "Playlists" -> PlaylistList(
                            playlists = playlists,
                            nav = nav,
                            vm = vm,
                            bottomPadding = bottomPadding,
                            onLongPress = { selectionMode = true },
                            onOpenOptions = { optionsPlaylist = it }
                        )
                        "Recent" -> TrackList(
                            tracks = recentTracks,
                            fileSizes = trackFileSizes,
                            currentTrackId = currentTrack?.id,
                            isPlaying = isPlaying,
                            emptyText = "Nothing played yet.",
                            bottomPadding = bottomPadding,
                            onPlay = { list, idx -> vm.playLibrary(list, idx) },
                            onLongPress = { id -> enterSelectionWith(id) },
                            onOpenOptions = { optionsTrack = it },
                            favoriteIds = favoriteIds
                        )
                    }
                }
            }
        }
    }

    if (showSortSheet) {
        OpenfyModalSheet(onDismissRequest = { showSortSheet = false }) {
            Column(Modifier.fillMaxWidth()) {
                Text(
                    text = "Sort by",
                    style = MaterialTheme.typography.headlineSmall,
                    color = OpenfyColors.TextPrimary,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
                )
                LibrarySortOrder.values().forEach { option ->
                    val isSelected = option == sortOrder
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                showSortSheet = false
                                vm.setLibrarySortOrder(option)
                            }
                            .padding(horizontal = 20.dp, vertical = 15.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = option.label,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) OpenfyColors.BrightHighlight else OpenfyColors.TextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        if (isSelected) {
                            Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = OpenfyColors.BrightHighlight)
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }

    if (showQualitySheet) {
        val quality by vm.downloadQuality.collectAsState()
        OpenfyModalSheet(onDismissRequest = { showQualitySheet = false }) {
            Column(Modifier.fillMaxWidth()) {
                Text(
                    text = "Download quality",
                    style = MaterialTheme.typography.headlineSmall,
                    color = OpenfyColors.TextPrimary,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp)
                )
                Text(
                    text = "Applies to new downloads",
                    style = MaterialTheme.typography.bodySmall,
                    color = OpenfyColors.TextSecondary,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                )
                Spacer(Modifier.height(6.dp))
                DownloadQuality.values().forEach { option ->
                    val isSelected = option == quality
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                showQualitySheet = false
                                vm.setDownloadQuality(option)
                            }
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = option.menuLabel,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) OpenfyColors.BrightHighlight else OpenfyColors.TextPrimary
                            )
                            Text(
                                text = option.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = OpenfyColors.TextSecondary
                            )
                        }
                        if (isSelected) {
                            Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = OpenfyColors.BrightHighlight)
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }

    optionsTrack?.let { track ->
        val isFav = track.id in favoriteIds
        TrackOptionsSheet(
            title = track.title,
            subtitle = track.artist,
            artworkUrl = track.thumbnailUrl,
            actions = listOf(
                SheetAction("Play now", Icons.Rounded.PlayArrow) { vm.playLibrary(listOf(track)) },
                SheetAction("Start song radio", Icons.Rounded.Headphones) { vm.startSongRadio(track.toTrack()) },
                SheetAction(
                    if (isFav) "Remove from liked" else "Add to liked",
                    if (isFav) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                    tint = if (isFav) OpenfyColors.BrightHighlight else null
                ) {
                    if (isFav) {
                        openGroup = null
                        pendingUnfavoriteTrack = track
                    } else {
                        vm.toggleFavorite(track.id)
                    }
                },
                SheetAction("Play next", Icons.AutoMirrored.Rounded.QueueMusic) { vm.playNextInQueue(track.toTrack()) },
                SheetAction("Add to queue", Icons.AutoMirrored.Rounded.PlaylistPlay) { vm.enqueueTrack(track.toTrack()) },
                SheetAction("Add to playlist", Icons.AutoMirrored.Rounded.PlaylistAdd) { playlistTarget = track },
                SheetAction("Edit album & genre", Icons.Rounded.Edit) { editing = track },
                SheetAction("Select multiple", Icons.Rounded.SelectAll) { enterSelectionWith(track.id) },
                SheetAction("Delete from device", Icons.Rounded.Delete, destructive = true) {
                    openGroup = null
                    pendingDeleteTrack = track
                }
            ),
            onDismiss = { optionsTrack = null }
        )
    }

    optionsPlaylist?.let { playlist ->
        TrackOptionsSheet(
            title = playlist.name,
            subtitle = UiTextPolicy.songs(playlist.trackCount),
            artworkUrl = playlist.artwork,
            actions = listOf(
                SheetAction("Play", Icons.Rounded.PlayArrow) { vm.playPlaylist(playlist.id) },
                SheetAction("Shuffle", Icons.Rounded.Shuffle) { vm.playPlaylist(playlist.id, shuffle = true) },
                SheetAction("Open playlist", Icons.Rounded.LibraryMusic) { nav.openPlaylist(playlist.id) },
                SheetAction("Delete playlist", Icons.Rounded.Delete, destructive = true) {
                    pendingDeletePlaylist = playlist
                }
            ),
            onDismiss = { optionsPlaylist = null }
        )
    }

    optionsOnlineTrack?.let { onlineTrack ->
        TrackOptionsSheet(
            title = onlineTrack.displayTitle,
            subtitle = onlineTrack.displayArtist,
            artworkUrl = onlineTrack.thumbnailUrl,
            actions = listOf(
                SheetAction("Play now", Icons.Rounded.PlayArrow) {
                    vm.play(onlineTrack)
                    openGroup = null
                },
                SheetAction("Start song radio", Icons.Rounded.Headphones) {
                    vm.startSongRadio(onlineTrack)
                    openGroup = null
                },
                SheetAction("Download", Icons.Rounded.Download) { vm.downloadOnlineAlbumTrack(onlineTrack) },
                SheetAction("Play next", Icons.AutoMirrored.Rounded.QueueMusic) { vm.playNextInQueue(onlineTrack) },
                SheetAction("Add to queue", Icons.AutoMirrored.Rounded.PlaylistPlay) { vm.enqueueTrack(onlineTrack) }
            ),
            onDismiss = { optionsOnlineTrack = null }
        )
    }

    openGroup?.let { key ->
        val isGenreMode = mode == "Genres"
        val latestGroup = (if (isGenreMode) genreGroups else albumGroups).firstOrNull { it.key == key }
        if (latestGroup == null) {
            LaunchedEffect(key) { openGroup = null }
            return@let
        }
        val albumArtist = latestGroup.albumArtist
        LaunchedEffect(isGenreMode, albumArtist, latestGroup.name) {
            if (!isGenreMode && albumArtist.isNotBlank()) {
                vm.loadAlbumCatalogTracks(albumArtist, latestGroup.name, latestGroup.artwork)
            }
        }
        val onlineTracks = if (!isGenreMode && albumArtist.isNotBlank()) {
            albumCatalogTracks[AlbumTrackMergePolicy.albumKey(albumArtist, latestGroup.name)].orEmpty()
        } else {
            emptyList()
        }
        if (latestGroup.tracks.isEmpty()) {
            openGroup = null
        } else {
            LibraryCollectionSheet(
                group = latestGroup,
                isGenre = isGenreMode,
                onlineTracks = onlineTracks,
                favoriteIds = favoriteIds,
                currentTrackId = currentTrack?.id,
                isPlaying = isPlaying,
                onDismiss = { openGroup = null },
                onPlayDownloaded = { queue, index -> vm.playLibrary(queue, index); openGroup = null },
                onPlayOnlineTrack = { track -> vm.play(track); openGroup = null },
                onDownloadOnlineTrack = { track -> vm.downloadOnlineAlbumTrack(track) },
                onOpenOnlineOptions = { track -> optionsOnlineTrack = track },
                onOpenOptions = { track -> optionsTrack = track },
                onLongPress = { track ->
                    openGroup = null
                    enterSelectionWith(track.id, latestGroup.key)
                },
                onToggleFavorite = {
                    val allFavorite = latestGroup.tracks.isNotEmpty() &&
                        latestGroup.tracks.all { track -> track.id in favoriteIds }
                    if (allFavorite) {
                        openGroup = null
                        pendingUnfavoriteGroup = latestGroup
                    } else {
                        vm.toggleFavoriteTracks(latestGroup.tracks.map { track -> track.toTrack() })
                    }
                }
            )
        }
    }

    editing?.let { editingTrack ->
        TrackDetailsSheet(
            track = editingTrack,
            onDismiss = { editing = null },
            onSave = vm::saveTrackDetails
        )
    }

    if (confirmDelete) {
        ConfirmDeleteSheet(
            title = "Delete ${UiTextPolicy.songs(selected.size)}?",
            message = "The downloaded audio files and library entries will be permanently removed from this device.",
            confirmLabel = "Delete",
            onDismiss = { confirmDelete = false },
            onConfirm = {
                vm.deleteSelectedLibrary()
                confirmDelete = false
                exitSelection()
            }
        )
    }

    pendingDeleteTrack?.let { track ->
        ConfirmDeleteSheet(
            title = "Delete song?",
            message = "\"${track.title}\" and its downloaded audio file will be permanently removed from this device.",
            confirmLabel = "Delete",
            onDismiss = { pendingDeleteTrack = null },
            onConfirm = {
                vm.delete(track)
                pendingDeleteTrack = null
            }
        )
    }

    pendingDeletePlaylist?.let { playlist ->
        ConfirmDeleteSheet(
            title = "Delete playlist?",
            message = "\"${playlist.name}\" will be permanently deleted. Downloaded songs in it stay in your library.",
            confirmLabel = "Delete",
            onDismiss = { pendingDeletePlaylist = null },
            onConfirm = {
                vm.deletePlaylist(playlist.id)
                pendingDeletePlaylist = null
            }
        )
    }

    pendingUnfavoriteTrack?.let { track ->
        ConfirmDeleteSheet(
            title = "Remove from Liked Songs?",
            message = "\"${track.title}\" will be removed from your Liked Songs.",
            confirmLabel = "Remove",
            onDismiss = { pendingUnfavoriteTrack = null },
            onConfirm = {
                vm.toggleFavorite(track.id)
                pendingUnfavoriteTrack = null
            }
        )
    }

    pendingUnfavoriteGroup?.let { group ->
        ConfirmDeleteSheet(
            title = "Remove from Liked Songs?",
            message = "\"${group.name}\" (${UiTextPolicy.songs(group.tracks.size)}) will be removed from your Liked Songs.",
            confirmLabel = "Remove",
            onDismiss = { pendingUnfavoriteGroup = null },
            onConfirm = {
                vm.toggleFavoriteTracks(group.tracks.map { track -> track.toTrack() })
                pendingUnfavoriteGroup = null
            }
        )
    }

    if (showBatchPlaylistPicker) {
        AddSelectedToPlaylistSheet(
            vm = vm,
            selectedCount = selected.size,
            onDismiss = { showBatchPlaylistPicker = false },
            onAdded = ::exitSelection
        )
    }

    playlistTarget?.let { pt ->
        AddToPlaylistDialog(vm = vm, track = pt.toTrack(), onDismiss = { playlistTarget = null })
    }
}

@Composable
private fun ConfirmDeleteSheet(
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

@Composable
private fun SelectionCheckDot(checked: Boolean) {
    Box(
        modifier = Modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(if (checked) OpenfyColors.BrightHighlight else Color.Transparent)
            .border(
                width = 1.6.dp,
                color = if (checked) OpenfyColors.BrightHighlight else OpenfyColors.TextTertiary,
                shape = CircleShape
            ),
        contentAlignment = Alignment.Center
    ) {
        if (checked) {
            Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = Color.Black, modifier = Modifier.size(14.dp))
        }
    }
}

@Composable
private fun AddSelectedToPlaylistSheet(
    vm: AppViewModel,
    selectedCount: Int,
    onDismiss: () -> Unit,
    onAdded: () -> Unit
) {
    val playlists by vm.playlists.collectAsState(initial = emptyList())
    var name by remember { mutableStateOf("") }
    OpenfyModalSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Add ${UiTextPolicy.songs(selectedCount)} to playlist",
                style = MaterialTheme.typography.headlineSmall,
                color = OpenfyColors.TextPrimary
            )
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
                        vm.createPlaylist(name) { id ->
                            vm.addSelectedLibraryToPlaylist(id)
                            onAdded()
                            onDismiss()
                        }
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
                                    vm.addSelectedLibraryToPlaylist(playlist.id)
                                    onAdded()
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

private fun formatBytes(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "%.1f KB".format(bytes / 1024.0)
    bytes < 1024 * 1024 * 1024 -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
    else -> "%.2f GB".format(bytes / (1024.0 * 1024.0 * 1024.0))
}

@Composable
private fun TrackList(
    tracks: List<DownloadedTrackEntity>,
    currentTrackId: String?,
    isPlaying: Boolean,
    emptyText: String,
    bottomPadding: androidx.compose.ui.unit.Dp,
    onPlay: (List<DownloadedTrackEntity>, Int) -> Unit,
    fileSizes: Map<String, Long> = emptyMap(),
    emptyActionLabel: String? = null,
    onEmptyAction: (() -> Unit)? = null,
    selectionMode: Boolean = false,
    selected: Set<String> = emptySet(),
    onToggleSelected: (String) -> Unit = {},
    onLongPress: (String) -> Unit = {},
    onOpenOptions: (DownloadedTrackEntity) -> Unit = {},
    favoriteIds: Set<String> = emptySet()
) {
    if (tracks.isEmpty()) {
        OpenfyEmptyState(
            icon = Icons.Rounded.LibraryMusic,
            title = "Nothing here yet",
            subtitle = emptyText,
            actionLabel = emptyActionLabel,
            onAction = onEmptyAction,
            modifier = Modifier.padding(bottom = bottomPadding)
        )
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 4.dp, bottom = bottomPadding)
    ) {
        itemsIndexed(tracks, key = { _, track -> track.id }) { index, track ->
            LibraryTrackRow(
                track = track,
                sizeBytes = fileSizes[track.id] ?: 0L,
                isCurrent = currentTrackId == track.id,
                isPlaying = isPlaying,
                isFavorite = track.id in favoriteIds,
                onPlay = { onPlay(tracks, index) },
                onOpenOptions = { onOpenOptions(track) },
                selectionMode = selectionMode,
                checked = track.id in selected,
                onToggleSelected = { onToggleSelected(track.id) },
                onLongPress = { onLongPress(track.id) },
                modifier = Modifier.animateItemPlacement()
            )
        }
    }
}

@Composable
private fun SelectionGroupList(
    groups: List<AppViewModel.LibraryGroup>,
    selected: Set<String>,
    vm: AppViewModel,
    bottomPadding: androidx.compose.ui.unit.Dp,
    genreArtwork: Boolean = false,
    artistArtwork: Boolean = false,
    expandedGroups: Set<String> = emptySet(),
    onToggleExpanded: (String) -> Unit = {}
) {
    val trackFileSizes by vm.trackFileSizes.collectAsState()
    if (groups.isEmpty()) {
        OpenfyEmptyState(
            icon = Icons.Rounded.SelectAll,
            title = "No songs to select",
            subtitle = "Switch tabs or clear your filter.",
            modifier = Modifier.padding(bottom = bottomPadding)
        )
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(groups, key = { it.key }) { group ->
            val expanded = group.key in expandedGroups
            val ids = remember(group.tracks) { group.tracks.map { it.id } }
            val selectedCount = ids.count { it in selected }
            val allSelected = selectedCount == ids.size && ids.isNotEmpty()
            val groupBytes = remember(group.tracks, trackFileSizes) {
                group.tracks.sumOf { trackFileSizes[it.id] ?: 0L }
            }
            fun toggleGroup() {
                if (allSelected) vm.removeLibrarySelection(ids) else vm.addLibrarySelection(ids)
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (allSelected) OpenfyColors.PrimaryAccent.copy(alpha = 0.12f) else OpenfyColors.CardSurface)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { toggleGroup() }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SelectionCheckDot(allSelected)
                    Spacer(Modifier.width(12.dp))
                    when {
                        genreArtwork -> GenreArtwork(name = group.name, size = 44.dp, corner = 8.dp)
                        artistArtwork -> ArtistAvatar(name = group.name, vm = vm, size = 44.dp)
                        else -> TrackArtwork(url = group.artwork, size = 44.dp, corner = 8.dp)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = listOf(group.name, group.albumArtist).filter { it.isNotBlank() }.joinToString(" · "),
                            style = MaterialTheme.typography.titleSmall,
                            color = OpenfyColors.TextPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "$selectedCount of ${group.tracks.size} · ${formatBytes(groupBytes)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = OpenfyColors.TextSecondary
                        )
                    }
                    IconButton(onClick = { onToggleExpanded(group.key) }, modifier = Modifier.size(34.dp)) {
                        Icon(
                            if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                            contentDescription = if (expanded) "Collapse" else "Show songs",
                            tint = OpenfyColors.TextSecondary
                        )
                    }
                }
                if (expanded) {
                    group.tracks.forEach { track ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { vm.toggleLibrarySelected(track.id) }
                                .padding(start = 24.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SelectionCheckDot(track.id in selected)
                            Spacer(Modifier.width(12.dp))
                            val dur = if (track.durationSeconds > 0) formatTime(track.durationSeconds * 1000L) else ""
                            Text(
                                text = if (dur.isEmpty()) track.title else "${track.title} · $dur",
                                style = MaterialTheme.typography.bodySmall,
                                color = OpenfyColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                }
            }
        }
    }
}

@Composable
private fun LibraryCollectionGrid(
    groups: List<AppViewModel.LibraryGroup>,
    vm: AppViewModel,
    favoriteIds: Set<String>,
    emptyText: String,
    bottomPadding: androidx.compose.ui.unit.Dp,
    onOpen: (AppViewModel.LibraryGroup) -> Unit,
    onLongPress: (List<String>) -> Unit,
    onPlay: (AppViewModel.LibraryGroup) -> Unit,
    emptyActionLabel: String? = null,
    onEmptyAction: (() -> Unit)? = null,
    artistArtwork: Boolean = false,
    genreArtwork: Boolean = false
) {
    if (groups.isEmpty()) {
        OpenfyEmptyState(
            icon = Icons.Rounded.LibraryMusic,
            title = "Nothing here yet",
            subtitle = emptyText,
            actionLabel = emptyActionLabel,
            onAction = onEmptyAction,
            modifier = Modifier.padding(bottom = bottomPadding)
        )
        return
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val columns = if (maxWidth < 600.dp) GridCells.Fixed(2) else GridCells.Adaptive(minSize = 180.dp)
        LazyVerticalGrid(
            columns = columns,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = bottomPadding),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            items(groups, key = { it.key }) { group ->
                val allFavorite = remember(group.tracks, favoriteIds) {
                    group.tracks.isNotEmpty() && group.tracks.all { it.id in favoriteIds }
                }
                val shape = if (artistArtwork) CircleShape else RoundedCornerShape(12.dp)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateItemPlacement()
                        .combinedClickable(
                            onClick = { onOpen(group) },
                            onLongClick = { onLongPress(group.tracks.map { it.id }) }
                        ),
                    horizontalAlignment = if (artistArtwork) Alignment.CenterHorizontally else Alignment.Start
                ) {
                    BoxWithConstraints(
                        modifier = Modifier.fillMaxWidth().aspectRatio(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        val cellSize = maxWidth
                        when {
                            artistArtwork -> ArtistAvatar(
                                name = group.name,
                                vm = vm,
                                size = cellSize,
                                modifier = Modifier.shadow(10.dp, CircleShape)
                            )
                            genreArtwork -> GenreArtwork(
                                name = group.name,
                                size = cellSize,
                                corner = 12.dp,
                                modifier = Modifier.shadow(10.dp, shape)
                            )
                            else -> TrackArtwork(
                                url = group.artwork,
                                size = cellSize,
                                corner = 12.dp,
                                contentDescription = "Artwork for ${group.name}",
                                modifier = Modifier.shadow(10.dp, shape)
                            )
                        }
                        if (allFavorite) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(8.dp)
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.58f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Rounded.Favorite,
                                    contentDescription = "Favourited",
                                    tint = OpenfyColors.BrightHighlight,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                        OpenfyPlayFab(
                            onClick = { onPlay(group) },
                            size = 38.dp,
                            elevation = 10.dp,
                            contentDescription = "Play ${group.name}",
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(if (artistArtwork) 6.dp else 8.dp)
                        )
                    }
                    Spacer(Modifier.height(9.dp))
                    Text(
                        text = group.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = OpenfyColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = if (artistArtwork) TextAlign.Center else TextAlign.Start
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = listOf(group.albumArtist, UiTextPolicy.songs(group.tracks.size))
                            .filter { it.isNotBlank() }.joinToString(" · "),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall,
                        color = OpenfyColors.TextSecondary,
                        textAlign = if (artistArtwork) TextAlign.Center else TextAlign.Start
                    )
                }
            }
        }
    }
}

@Composable
private fun LibraryCollectionSheet(
    group: AppViewModel.LibraryGroup,
    isGenre: Boolean,
    onlineTracks: List<Track> = emptyList(),
    favoriteIds: Set<String>,
    currentTrackId: String?,
    isPlaying: Boolean,
    onDismiss: () -> Unit,
    onPlayDownloaded: (List<DownloadedTrackEntity>, Int) -> Unit,
    onPlayOnlineTrack: (Track) -> Unit = {},
    onDownloadOnlineTrack: (Track) -> Unit = {},
    onOpenOnlineOptions: (Track) -> Unit = {},
    onOpenOptions: (DownloadedTrackEntity) -> Unit,
    onLongPress: (DownloadedTrackEntity) -> Unit,
    onToggleFavorite: () -> Unit
) {
    val allFav = group.tracks.isNotEmpty() && group.tracks.all { it.id in favoriteIds }
    val accent = rememberArtworkAccentColor(group.artwork, fallback = OpenfyColors.PrimaryAccent)
    val mergedTracks = remember(group.tracks, onlineTracks, isGenre) {
        if (isGenre) group.tracks.map { AlbumSheetTrack.Downloaded(it) }
        else AlbumTrackMergePolicy.merge(group.tracks, onlineTracks)
    }
    val queue = remember(mergedTracks) {
        AlbumTrackMergePolicy.downloadedQueue(mergedTracks)
    }
    val sheetDuration = remember(mergedTracks) { mergedTracks.sumOf { it.durationSeconds } }
    val sheetSubtitle = if (isGenre) {
        UiTextPolicy.songs(group.tracks.size)
    } else {
        HomeUiPolicy.albumSheetSubtitle(
            artist = group.albumArtist,
            trackCount = mergedTracks.size,
            totalDurationSeconds = sheetDuration
        )
    }

    OpenfyModalSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(0.0f to accent.copy(alpha = 0.22f), 0.45f to Color.Transparent)
                    )
                )
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isGenre) {
                    GenreArtwork(name = group.name, size = 74.dp, corner = 12.dp)
                } else {
                    TrackArtwork(
                        url = group.artwork,
                        size = 74.dp,
                        corner = 12.dp,
                        modifier = Modifier.shadow(12.dp, RoundedCornerShape(12.dp))
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = if (isGenre) "GENRE" else "ALBUM",
                        style = MaterialTheme.typography.labelSmall,
                        color = OpenfyColors.BrightHighlight
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = group.name,
                        style = MaterialTheme.typography.headlineSmall,
                        color = OpenfyColors.TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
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
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OpenfyCircleIconButton(
                    icon = if (allFav) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                    contentDescription = if (allFav) "Unfavourite" else "Favourite",
                    onClick = onToggleFavorite,
                    size = 42.dp,
                    iconSize = 21.dp,
                    containerColor = if (allFav) OpenfyColors.PrimaryAccent.copy(alpha = 0.18f) else OpenfyColors.InteractiveSurface,
                    contentColor = if (allFav) OpenfyColors.BrightHighlight else Color.White
                )
                Spacer(Modifier.weight(1f))
                OpenfyPlayFab(onClick = { onPlayDownloaded(queue, 0) }, size = 50.dp, contentDescription = "Play all")
            }
            HorizontalDivider(color = OpenfyColors.HairlineDivider, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
            LazyColumn(
                modifier = Modifier.heightIn(max = 380.dp),
                contentPadding = PaddingValues(bottom = 12.dp)
            ) {
                itemsIndexed(mergedTracks, key = { _, item -> item.key }) { _, item ->
                    when (item) {
                        is AlbumSheetTrack.Downloaded -> {
                            val dlTrack = item.entity
                            LibraryTrackRow(
                                track = dlTrack,
                                isCurrent = currentTrackId == dlTrack.id,
                                isPlaying = isPlaying,
                                isFavorite = dlTrack.id in favoriteIds,
                                onPlay = {
                                    onPlayDownloaded(queue, queue.indexOf(dlTrack))
                                },
                                onOpenOptions = { onOpenOptions(dlTrack) },
                                onLongPress = { onLongPress(dlTrack) }
                            )
                        }
                        is AlbumSheetTrack.OnlineOnly -> {
                            val onlineTrack = item.track
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .combinedClickable(
                                        onClick = { onPlayOnlineTrack(onlineTrack) },
                                        onLongClick = { onOpenOnlineOptions(onlineTrack) }
                                    )
                                    .padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(modifier = Modifier.graphicsLayer { alpha = 0.52f }) {
                                    TrackArtwork(url = onlineTrack.thumbnailUrl, size = 50.dp, corner = 8.dp)
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = onlineTrack.displayTitle,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Medium,
                                        color = OpenfyColors.TextSecondary
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = buildList {
                                            add("Not downloaded")
                                            if (onlineTrack.displayArtist.isNotBlank()) {
                                                add(onlineTrack.displayArtist)
                                            }
                                            if (onlineTrack.durationSeconds > 0L) {
                                                add(formatTime(onlineTrack.durationSeconds * 1000L))
                                            }
                                        }.joinToString(" · "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = OpenfyColors.TextTertiary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(
                                    onClick = { onDownloadOnlineTrack(onlineTrack) },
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
                                    onClick = { onOpenOnlineOptions(onlineTrack) },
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

@Composable
private fun PlaylistList(
    playlists: List<PlaylistSummary>,
    nav: NavController,
    vm: AppViewModel,
    bottomPadding: androidx.compose.ui.unit.Dp,
    selectionMode: Boolean = false,
    selectedIds: Set<String> = emptySet(),
    onLongPress: (String) -> Unit = {},
    onOpenOptions: (PlaylistSummary) -> Unit = {}
) {
    if (playlists.isEmpty()) {
        OpenfyEmptyState(
            icon = Icons.AutoMirrored.Rounded.PlaylistPlay,
            title = "No playlists yet",
            subtitle = "Create a playlist in Favourites or import one from Spotify or YouTube.",
            actionLabel = "Import playlist",
            onAction = { vm.openImportSheet() },
            modifier = Modifier.padding(bottom = bottomPadding)
        )
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 6.dp, bottom = bottomPadding)
    ) {
        items(playlists, key = { it.id }) { playlist ->
            var trackIds by remember(playlist.id, playlist.trackCount) { mutableStateOf<List<String>>(emptyList()) }
            LaunchedEffect(playlist.id, playlist.trackCount, selectionMode) {
                if (selectionMode) {
                    trackIds = vm.playlistTrackIds(playlist.id)
                }
            }
            val selectedCount = trackIds.count { it in selectedIds }
            val allSelected = trackIds.isNotEmpty() && selectedCount == trackIds.size
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .animateItemPlacement()
                    .background(if (selectionMode && allSelected) OpenfyColors.PrimaryAccent.copy(alpha = 0.12f) else Color.Transparent)
                    .combinedClickable(
                        onClick = {
                            if (selectionMode) {
                                if (allSelected) vm.removeLibrarySelection(trackIds) else vm.addLibrarySelection(trackIds)
                            } else {
                                nav.openPlaylist(playlist.id)
                            }
                        },
                        onLongClick = {
                            onLongPress(playlist.id)
                            if (trackIds.isNotEmpty()) vm.addLibrarySelection(trackIds) else vm.selectPlaylistTracks(playlist.id)
                        }
                    )
                    .padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (selectionMode) {
                    SelectionCheckDot(allSelected)
                    Spacer(Modifier.width(12.dp))
                }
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
                    Text(
                        text = if (selectionMode && trackIds.isNotEmpty()) {
                            "$selectedCount of ${trackIds.size} selected"
                        } else {
                            val detail = buildString {
                                append(UiTextPolicy.songs(playlist.trackCount))
                                val dur = formatTotalDuration(playlist.totalDurationSeconds)
                                if (dur.isNotEmpty()) append(" · $dur")
                            }
                            UiTextPolicy.collectionSubtitle("Playlist", detail)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = OpenfyColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (!selectionMode) {
                    IconButton(onClick = { onOpenOptions(playlist) }, modifier = Modifier.size(40.dp)) {
                        Icon(Icons.Rounded.MoreVert, "Playlist options", tint = OpenfyColors.TextSecondary, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryTrackRow(
    track: DownloadedTrackEntity,
    isCurrent: Boolean,
    isPlaying: Boolean,
    onPlay: () -> Unit,
    onOpenOptions: () -> Unit,
    sizeBytes: Long = 0L,
    isFavorite: Boolean = false,
    selectionMode: Boolean = false,
    checked: Boolean = false,
    onToggleSelected: () -> Unit = {},
    onLongPress: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val subtitle = remember(track.title, track.artist, track.album, track.durationSeconds, sizeBytes) {
        buildList {
            add(track.artist)
            val cleanAlbum = track.album.takeIf { it.isNotBlank() && !it.equals("Uncategorized", ignoreCase = true) }
            if (cleanAlbum != null && !cleanAlbum.equals(track.title, ignoreCase = true)) add(cleanAlbum)
            if (track.durationSeconds > 0L) add(formatTime(track.durationSeconds * 1000L))
            if (sizeBytes > 0L) add(formatBytes(sizeBytes))
        }.joinToString(" · ")
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(if (selectionMode && checked) OpenfyColors.PrimaryAccent.copy(alpha = 0.12f) else Color.Transparent)
            .combinedClickable(
                onClick = { if (selectionMode) onToggleSelected() else onPlay() },
                onLongClick = onLongPress
            )
            .padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (selectionMode) {
            SelectionCheckDot(checked)
            Spacer(Modifier.width(12.dp))
        }
        TrackArtwork(url = track.thumbnailUrl, size = 50.dp, corner = 8.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isCurrent) {
                    PlayingIndicator(playing = isPlaying, modifier = Modifier.padding(end = 6.dp))
                }
                Text(
                    text = track.title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.SemiBold,
                    color = if (isCurrent) OpenfyColors.BrightHighlight else OpenfyColors.TextPrimary
                )
            }
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                DownloadedMiniBadge(modifier = Modifier.padding(end = 6.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = OpenfyColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (!selectionMode) {
            if (isFavorite) {
                Icon(
                    imageVector = Icons.Rounded.Favorite,
                    contentDescription = "Favourited",
                    tint = OpenfyColors.BrightHighlight,
                    modifier = Modifier.padding(end = 4.dp).size(16.dp)
                )
            }
            IconButton(onClick = onOpenOptions, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Rounded.MoreVert, "More options", tint = OpenfyColors.TextSecondary, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun TrackDetailsSheet(
    track: DownloadedTrackEntity,
    onDismiss: () -> Unit,
    onSave: (DownloadedTrackEntity) -> Unit
) {
    var title by remember(track.id) { mutableStateOf(track.title) }
    var artist by remember(track.id) { mutableStateOf(track.artist) }
    var album by remember(track.id) { mutableStateOf(track.album) }
    var genre by remember(track.id) { mutableStateOf(track.genre) }
    OpenfyModalSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            Spacer(Modifier.height(6.dp))
            Text("Edit details", style = MaterialTheme.typography.headlineSmall, color = OpenfyColors.TextPrimary)
            Text(
                text = "Also updates this song in playlists and favourites.",
                style = MaterialTheme.typography.bodySmall,
                color = OpenfyColors.TextSecondary,
            )
            Spacer(Modifier.height(16.dp))
            OpenfyTextField(value = title, onValueChange = { title = it }, label = "Title")
            Spacer(Modifier.height(12.dp))
            OpenfyTextField(value = artist, onValueChange = { artist = it }, label = "Artist")
            Spacer(Modifier.height(12.dp))
            OpenfyTextField(
                value = album,
                onValueChange = { album = it },
                label = "Album",
                placeholder = "Uncategorized"
            )
            Spacer(Modifier.height(12.dp))
            OpenfyTextField(
                value = genre,
                onValueChange = { genre = it },
                label = "Genre",
                placeholder = "e.g. Indie, Electronic"
            )
            Spacer(Modifier.height(20.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OpenfyTonalPillButton(text = "Cancel", onClick = onDismiss, modifier = Modifier.weight(1f))
                OpenfyPrimaryPillButton(
                    text = "Save",
                    enabled = title.isNotBlank() && artist.isNotBlank(),
                    onClick = {
                        onSave(track.copy(
                            title = title.trim(),
                            artist = artist.trim(),
                            album = album.trim().ifBlank { "Uncategorized" },
                            genre = genre.trim().ifBlank { "Uncategorized" }
                        ))
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(14.dp))
        }
    }
}

private fun formatTotalDuration(seconds: Long): String {
    if (seconds <= 0) return ""
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    return if (h > 0) "${h}h ${m}m" else "${m} min"
}
