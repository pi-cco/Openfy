@file:OptIn(ExperimentalMaterial3Api::class)

package com.openspotify.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.zIndex
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import coil.compose.AsyncImage
import com.openspotify.app.data.model.SearchItem
import com.openspotify.app.data.model.DownloadState
import com.openspotify.app.data.model.SearchItemKind
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.offset

@Composable
fun SearchScreen(vm: AppViewModel) {
    val focusManager = LocalFocusManager.current
    val searchFocusRequester = remember { FocusRequester() }
    val query by vm.query.collectAsState()
    val items by vm.items.collectAsState()
    val selected by vm.selected.collectAsState()
    val loading by vm.loading.collectAsState()
    val message by vm.message.collectAsState()
    val isError by vm.messageIsError.collectAsState()
    val history by vm.recentSearches.collectAsState(initial = emptyList())
    val openCollection by vm.openCollection.collectAsState()
    val collectionTracks by vm.collectionTracks.collectAsState()
    val collectionLoading by vm.collectionLoading.collectAsState()
    val downloadedTracks by vm.library.collectAsState(initial = emptyList())
    val downloadQueue by vm.downloadQueue.collectAsState()
    val offlineOnly by vm.offlineOnly.collectAsState()
    val downloadedTrackIds = remember(downloadedTracks) { downloadedTracks.mapTo(mutableSetOf()) { it.id } }
    val downloadingTrackIds = remember(downloadQueue) {
        downloadQueue
            .filter { it.state == DownloadState.QUEUED || it.state == DownloadState.DOWNLOADING }
            .mapTo(mutableSetOf()) { it.trackId }
    }
    var kindFilter by remember { mutableStateOf<SearchItemKind?>(null) }

    var minUploadYears by remember { mutableStateOf<Int?>(null) }
    var showUploadFilter by remember { mutableStateOf(false) }
    var searchFocused by remember { mutableStateOf(false) }
    val recentQueries = history.map { it.query }
    val visibleRecent = if (!searchFocused) {
        emptyList()
    } else if (query.isBlank()) {
        recentQueries.take(6)
    } else {
        recentQueries.filter { it.contains(query.trim(), ignoreCase = true) }.take(6)
    }
    val recommendedQueries = listOf(
        "Lo-fi beats",
        "Jazz",
        "Rock classics",
        "Chill playlist",
        "Pop hits",
        "Pinguini Tattici Nucleari"
    )
    val visibleRecommended = if (searchFocused && query.isBlank()) {
        recommendedQueries.filterNot { suggested ->
            recentQueries.any { it.equals(suggested, ignoreCase = true) }
        }.take(5)
    } else {
        emptyList()
    }

    fun chooseSuggestion(value: String) {
        searchFocused = false
        focusManager.clearFocus()
        vm.searchFromHistory(value)
    }

    fun submitSearch() {
        searchFocused = false
        focusManager.clearFocus()
        vm.search()
    }

    LaunchedEffect(Unit) {
        vm.refreshProviders()
    }

    val focusRequests by vm.searchFocusRequests.collectAsState()
    LaunchedEffect(focusRequests) {
        if (focusRequests > 0) {
            runCatching { searchFocusRequester.requestFocus() }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.foundation.Image(
                            painter = androidx.compose.ui.res.painterResource(id = com.openspotify.app.R.mipmap.ic_launcher_foreground),
                            contentDescription = "Openfy",
                            modifier = Modifier.size(28.dp).clip(RoundedCornerShape(6.dp))
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Search online")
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
        if (offlineOnly) {
            Box(
                Modifier.fillMaxSize().padding(padding).padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        Icons.Default.CloudOff,
                        contentDescription = null,
                        modifier = Modifier.size(48.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "Online search is disabled",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Offline only is on. Turn it off with the cloud toggle above to search YouTube, or use Library / Favourites for downloaded music.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            return@Scaffold
        }

        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 12.dp)
                .clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) {
                    searchFocused = false
                    focusManager.clearFocus()
                }
        ) {


            OutlinedTextField(
                value = query,
                onValueChange = { vm.onQueryChanged(it) },
                placeholder = { Text("Artists, songs, albums or playlists") },
                singleLine = true,
                leadingIcon = { Icon(Icons.Default.Search, null) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submitSearch() }),
                trailingIcon = {
                    Row {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { vm.setQuery(""); searchFocused = false }) {
                                Icon(Icons.Default.Close, "Clear search text")
                            }
                        }
                        IconButton(onClick = { submitSearch() }) { Icon(Icons.Default.Search, "Search") }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .focusRequester(searchFocusRequester)
                    .onFocusChanged { searchFocused = it.isFocused }
            )

            Box(Modifier.fillMaxWidth().weight(1f)) {
                Column(Modifier.fillMaxSize()) {
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Button(onClick = { submitSearch() }, enabled = !loading && query.isNotBlank()) {
                            Text("Search")
                        }
                        Spacer(Modifier.width(8.dp))
                        Button(onClick = vm::playSelected, enabled = selected.isNotEmpty()) {
                            Icon(Icons.Default.PlayArrow, null)
                            Spacer(Modifier.width(4.dp))
                            Text("Stream (${selected.size})")
                        }
                        Spacer(Modifier.width(8.dp))
                        Button(onClick = vm::downloadSelected, enabled = selected.isNotEmpty() && !loading) {
                            Icon(Icons.Default.Download, null)
                            Spacer(Modifier.width(4.dp))
                            Text("Download (${selected.size})")
                        }
                    }

                    if (loading) {
                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("Working...", style = MaterialTheme.typography.bodySmall)
                        }
                    }

                    if (message.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            message,
                            color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }

                    if (items.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        LazyRow {
                            item {
                                FilterChip(
                                    selected = kindFilter == null,
                                    onClick = { kindFilter = null },
                                    label = { Text("All (${items.size})") },
                                    modifier = Modifier.padding(end = 8.dp)
                                )
                            }
                            items(SearchItemKind.values()) { kind ->
                                val count = items.count { it.kind == kind }
                                if (count > 0) {
                                    FilterChip(
                                        selected = kindFilter == kind,
                                        onClick = { kindFilter = kind },
                                        label = { Text("${kind.label}s ($count)") },
                                        modifier = Modifier.padding(end = 8.dp)
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            FilterChip(
                                selected = minUploadYears != null,
                                onClick = { showUploadFilter = true },
                                label = { Text(if (minUploadYears == null) "Upload date: Any" else "Older than ${minUploadYears}y") }
                            )
                            if (minUploadYears != null) {
                                Spacer(Modifier.width(8.dp))
                                TextButton(onClick = { minUploadYears = null }) { Text("Clear") }
                            }
                        }
                    }

                    val kindFiltered = if (kindFilter == null) items else items.filter { it.kind == kindFilter }
                    val visibleItems = kindFiltered.filter { matchesMinUploadYears(it, minUploadYears) }

                    val listState = rememberLazyListState()
                    LaunchedEffect(listState.isScrollInProgress) {
                        if (listState.isScrollInProgress && (visibleRecent.isNotEmpty() || visibleRecommended.isNotEmpty())) {
                            searchFocused = false
                            focusManager.clearFocus()
                        }
                    }
                    LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                        for (kind in SearchItemKind.values()) {
                            val section = visibleItems.filter { it.kind == kind }
                            if (section.isEmpty()) continue
                            item {
                                SectionHeading("${kind.label}s (${section.size})")
                                if (kind != SearchItemKind.SONG) Spacer(Modifier.height(4.dp))
                            }
                            if (kind == SearchItemKind.SONG) {
                                items(section, key = { it.key }) { item ->
                                    SongRow(item, item.key in selected, vm)
                                }
                            } else {
                                item {
                                    LazyRow {
                                        items(section, key = { it.key }) { item ->
                                            CollectionCard(
                                                item = item,
                                                onOpen = { vm.showCollection(item.collection!!) },
                                                onDownload = { vm.downloadCollection(item.collection!!) },
                                                modifier = Modifier.padding(end = 8.dp)
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(10.dp))
                                }
                            }
                        }
                    }
                }

                if (visibleRecent.isNotEmpty() || visibleRecommended.isNotEmpty()) {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp)
                            .heightIn(max = 340.dp)
                            .zIndex(8f),
                        colors = androidx.compose.material3.CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    ) {
                        LazyColumn {
                            if (visibleRecent.isNotEmpty()) {
                                item {
                                    Row(
                                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            if (query.isBlank()) "Recent searches" else "Matching searches",
                                            style = MaterialTheme.typography.titleSmall,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (query.isBlank()) {
                                            IconButton(onClick = vm::clearHistory) {
                                                Icon(Icons.Default.Close, "Clear search history")
                                            }
                                        }
                                    }
                                }
                                items(visibleRecent, key = { "recent-$it" }) { value ->
                                    SuggestionRow(value, recent = true) { chooseSuggestion(value) }
                                }
                            }
                            if (visibleRecommended.isNotEmpty()) {
                                item {
                                    Text(
                                        "Recommended",
                                        style = MaterialTheme.typography.titleSmall,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                    )
                                }
                                items(visibleRecommended, key = { "recommended-$it" }) { value ->
                                    SuggestionRow(value, recent = false) { chooseSuggestion(value) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showUploadFilter) {
        val current = minUploadYears ?: 1
        var yearsText by remember { mutableStateOf(current.toString()) }
        AlertDialog(
            onDismissRequest = { showUploadFilter = false },
            title = { Text("Upload date filter") },
            text = {
                Column {
                    Text(
                        "Show songs older than a number of years. Useful to avoid very recent AI-generated uploads.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = yearsText,
                        onValueChange = { yearsText = it.filter { c -> c.isDigit() }.take(2) },
                        label = { Text("Minimum age (years)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Examples: 1 = older than 1 year, 5 = older than 5 years.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val v = yearsText.toIntOrNull()?.coerceIn(0, 50)
                    minUploadYears = if (v == null || v <= 0) null else v
                    showUploadFilter = false
                }) { Text("Apply") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { minUploadYears = null; showUploadFilter = false }) { Text("Any") }
                    TextButton(onClick = { showUploadFilter = false }) { Text("Cancel") }
                }
            }
        )
    }

    val collection = openCollection
    if (collection != null) {
        AlertDialog(
            onDismissRequest = vm::closeCollection,
            title = { Text("${collection.kind.label}: ${collection.title}") },
            text = {
                Column {
                    if (collectionLoading && collectionTracks.isEmpty()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("Loading songs...", style = MaterialTheme.typography.bodySmall)
                        }
                    } else if (collectionTracks.isEmpty()) {
                        Text("No songs found.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        val downloadedCount = collectionTracks.count { it.id in downloadedTrackIds }
                        Text(
                            "${collectionTracks.size} songs · $downloadedCount downloaded",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        LazyColumn(Modifier.heightIn(max = 380.dp)) {
                            items(collectionTracks, key = { it.id }) { track ->
                                LaunchedEffect(track.id) {
                                    vm.preloadTrack(track)
                                }
                                val isDownloaded = track.id in downloadedTrackIds
                                val isDownloading = track.id in downloadingTrackIds
                                Row(
                                    Modifier.fillMaxWidth().padding(vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            track.displayTitle,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            color = if (isDownloaded) {
                                                MaterialTheme.colorScheme.onSurface
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
                                            }
                                        )
                                        Text(
                                            listOf(track.displayArtist, track.durationText).filter { it.isNotBlank() }.joinToString(" • "),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(
                                                alpha = if (isDownloaded) 1f else 0.65f
                                            ),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    when {
                                        isDownloaded -> Icon(
                                            Icons.Default.CheckCircle,
                                            contentDescription = "Downloaded"
                                        )
                                        isDownloading -> CircularProgressIndicator(
                                            Modifier.padding(12.dp).size(24.dp),
                                            strokeWidth = 2.dp
                                        )
                                        else -> IconButton(onClick = { vm.downloadTrack(track) }) {
                                            Icon(Icons.Default.Download, "Download ${track.displayTitle}")
                                        }
                                    }
                                    IconButton(onClick = { vm.play(track, collectionTracks) }) {
                                        Icon(Icons.Default.PlayArrow, "Play ${track.displayTitle}")
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { vm.downloadCollection(collection) },
                    enabled = collectionTracks.isNotEmpty() && !collectionLoading
                ) { Text("Download all (${collectionTracks.size})") }
            },
            dismissButton = {
                Row {
                    TextButton(
                        onClick = { vm.playCollection(collection) },
                        enabled = collectionTracks.isNotEmpty()
                    ) { Text("Play all") }
                    TextButton(onClick = vm::closeCollection) { Text("Close") }
                }
            }
        )
    }
}

@Composable
private fun SuggestionRow(text: String, recent: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            if (recent) Icons.Default.History else Icons.Default.Search,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.width(12.dp))
        Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SongRow(item: SearchItem, checked: Boolean, vm: AppViewModel) {
    val track = item.track ?: return
    LaunchedEffect(track.id) {
        vm.preloadTrack(track)
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { vm.play(track) }
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, onCheckedChange = { vm.toggleSelected(item.key) })
        Spacer(Modifier.width(6.dp))
        if (item.kind == SearchItemKind.ARTIST) {
            Box(
                Modifier.fillMaxWidth().height(100.dp),
                contentAlignment = Alignment.Center
            ) {
                if (!item.thumbnailUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = item.thumbnailUrl,
                        contentDescription = "Artist image for ${item.title}",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(88.dp).clip(CircleShape)
                    )
                } else {
                    Icon(
                        Icons.Default.Person,
                        contentDescription = null,
                        modifier = Modifier.size(88.dp).clip(CircleShape).padding(20.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else if (!item.thumbnailUrl.isNullOrBlank()) {
            AsyncImage(
                model = item.thumbnailUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(48.dp).clip(RoundedCornerShape(4.dp))
            )
        } else {
            Spacer(Modifier.size(48.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(track.displayTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val dur = track.durationText.takeIf { track.durationSeconds > 0 && it.isNotBlank() }
            val base = item.subtitle.ifBlank { "Song • ${track.displayArtist}" }
            Text(
                if (dur == null) base else "$base • $dur",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val published = item.publishedTime
            if (!published.isNullOrBlank()) {
                Text(
                    published,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun CollectionCard(
    item: SearchItem,
    onOpen: () -> Unit,
    onDownload: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier.width(190.dp).clickable { onOpen() },
        colors = androidx.compose.material3.CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(Modifier.padding(10.dp)) {
            if (!item.thumbnailUrl.isNullOrBlank()) {
                AsyncImage(
                    model = item.thumbnailUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(100.dp)
                        .clip(RoundedCornerShape(6.dp))
                )
            } else {
                Icon(
                    imageVector = when (item.kind) {
                        SearchItemKind.ALBUM -> Icons.Default.Album
                        SearchItemKind.ARTIST -> Icons.Default.Person
                        SearchItemKind.PLAYLIST -> Icons.Default.PlaylistPlay
                        SearchItemKind.SONG -> Icons.Default.MusicNote
                    },
                    contentDescription = null,
                    modifier = Modifier.size(100.dp).padding(20.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "${item.kind.label}: ${item.title}",
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                item.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(4.dp))
            Row {
                TextButton(onClick = onOpen, modifier = Modifier.weight(1f)) { Text("Open") }
                IconButton(onClick = onDownload) {
                    Icon(Icons.Default.Download, "Download ${item.kind.label} ${item.title}")
                }
            }
        }
    }
}


@Composable
private fun DownloadingIndicator(active: Boolean = true) {
    val transition = rememberInfiniteTransition(label = "dl")
    val offsetY by transition.animateFloat(
        initialValue = -4f,
        targetValue = 4f,
        animationSpec = infiniteRepeatable(tween(600, easing = LinearEasing), RepeatMode.Reverse),
        label = "dl-offset"
    )
    Icon(
        Icons.Default.Download,
        contentDescription = null,
        tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(22.dp).offset { IntOffset(0, if (active) offsetY.toInt() else 0) }
    )
}

private fun formatSpeed(bytesPerSecond: Long): String {
    if (bytesPerSecond <= 0) return ""
    val kb = bytesPerSecond / 1024.0
    val mb = kb / 1024.0
    return if (mb >= 1) "%.1f MB/s".format(mb) else "%.0f KB/s".format(kb)
}

private fun matchesMinUploadYears(item: SearchItem, minYears: Int?): Boolean {
    if (minYears == null) return true
    if (item.kind != SearchItemKind.SONG) return true
    val p = item.publishedTime?.lowercase()?.trim().orEmpty()
    if (p.isBlank()) return false // unknown date: hide when age filter is active
    val currentYear = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)

    val year = Regex("(19|20)\\d{2}").find(p)?.value?.toIntOrNull()
    if (year != null) return (currentYear - year) >= minYears

    val yearsAgo = Regex("(\\d+)\\s+year").find(p)?.groupValues?.getOrNull(1)?.toIntOrNull()
    if (yearsAgo != null) return yearsAgo >= minYears

    // Relative recent values (hours/days/weeks/months) mean < 1 year.
    val isRecent = listOf("hour", "day", "week", "month", "today", "yesterday", "minute").any { it in p }
    if (isRecent) return minYears <= 0

    // Unknown textual date format: keep only when filter is very permissive.
    return minYears <= 0
}
