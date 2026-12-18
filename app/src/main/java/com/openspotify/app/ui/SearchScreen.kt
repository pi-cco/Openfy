@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.openspotify.app.ui

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.navigation.NavController
import coil.compose.AsyncImage
import com.openspotify.app.R
import com.openspotify.app.data.model.DownloadState
import com.openspotify.app.data.model.SearchItem
import com.openspotify.app.data.model.SearchItemKind
import com.openspotify.app.data.model.Track
import com.openspotify.app.data.search.UploadAgeFilterPolicy

@Composable
fun SearchScreen(vm: AppViewModel, nav: NavController) {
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
    var playlistTarget by remember { mutableStateOf<Track?>(null) }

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
        containerColor = OpenfyColors.Background,
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(
                            painter = painterResource(id = R.mipmap.ic_launcher_foreground),
                            contentDescription = "Openfy",
                            modifier = Modifier.size(28.dp).clip(RoundedCornerShape(6.dp))
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Search online", fontWeight = FontWeight.Bold)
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
                shape = RoundedCornerShape(28.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = OpenfyColors.CardSurface,
                    unfocusedContainerColor = OpenfyColors.CardSurface,
                    focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                    unfocusedBorderColor = OpenfyColors.HairlineDivider
                ),
                leadingIcon = { Icon(Icons.Default.Search, null) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submitSearch() }),
                trailingIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { vm.setQuery(""); searchFocused = false }) {
                                Icon(Icons.Default.Close, "Clear search text")
                            }
                        }
                        IconButton(onClick = { submitSearch() }) {
                            Icon(Icons.Default.Search, "Search", tint = MaterialTheme.colorScheme.primary)
                        }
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
                    AnimatedVisibility(
                        visible = selected.isNotEmpty(),
                        enter = fadeIn(tween(180)) + expandVertically(tween(180)),
                        exit = fadeOut(tween(140)) + shrinkVertically(tween(140))
                    ) {
                        Surface(
                            color = OpenfyColors.CardSurface,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.32f)),
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    "${selected.size} selected",
                                    style = MaterialTheme.typography.labelLarge,
                                    modifier = Modifier.weight(1f)
                                )
                                Button(
                                    onClick = vm::playSelected,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Stream")
                                }
                                Button(
                                    onClick = vm::downloadSelected,
                                    enabled = !loading,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Icon(Icons.Default.Download, null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Download")
                                }
                                IconButton(
                                    onClick = vm::clearSelection,
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.Default.Close, "Clear selection")
                                }
                            }
                        }
                    }

                    if (loading) {
                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("Searching…", style = MaterialTheme.typography.bodySmall)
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
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            item {
                                FilterChip(
                                    selected = kindFilter == null,
                                    onClick = { kindFilter = null },
                                    label = { Text("All (${items.size})") }
                                )
                            }
                            items(SearchItemKind.values()) { kind ->
                                val count = items.count { it.kind == kind }
                                if (count > 0) {
                                    FilterChip(
                                        selected = kindFilter == kind,
                                        onClick = { kindFilter = kind },
                                        label = { Text("${kind.label}s ($count)") }
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            FilterChip(
                                selected = minUploadYears != null,
                                onClick = { showUploadFilter = true },
                                label = {
                                    Text(
                                        if (minUploadYears == null) "Upload date: Any"
                                        else "Older than ${minUploadYears}y"
                                    )
                                }
                            )
                            if (minUploadYears != null) {
                                Spacer(Modifier.width(8.dp))
                                TextButton(onClick = { minUploadYears = null }) { Text("Clear") }
                            }
                        }
                    }

                    val kindFiltered = if (kindFilter == null) items else items.filter { it.kind == kindFilter }
                    val visibleItems = kindFiltered.filter { item ->
                        if (item.kind != SearchItemKind.SONG) true
                        else UploadAgeFilterPolicy.matchesMinUploadYears(item.publishedTime, minUploadYears)
                    }

                    if (items.isEmpty() && !loading) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(vertical = 16.dp)
                        ) {
                            if (query.isBlank()) {
                                Text(
                                    "Discover online",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    "Stream instantly or download songs, albums, and playlists.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (recentQueries.isNotEmpty()) {
                                    Spacer(Modifier.height(16.dp))
                                    Text(
                                        "Recent searches",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        recentQueries.take(6).forEach { value ->
                                            AssistChip(
                                                onClick = { chooseSuggestion(value) },
                                                leadingIcon = {
                                                    Icon(
                                                        Icons.Default.History,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                },
                                                label = { Text(value, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                            )
                                        }
                                    }
                                }
                                Spacer(Modifier.height(16.dp))
                                Text(
                                    "Try searching for",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.height(8.dp))
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    recommendedQueries.forEach { value ->
                                        AssistChip(
                                            onClick = { chooseSuggestion(value) },
                                            leadingIcon = {
                                                Icon(
                                                    Icons.Default.Search,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            },
                                            label = { Text(value) }
                                        )
                                    }
                                }
                            } else if (message.isBlank()) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Icon(
                                            Icons.Default.Search,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(44.dp)
                                        )
                                        Spacer(Modifier.height(10.dp))
                                        Text(
                                            "No results for \"$query\"",
                                            style = MaterialTheme.typography.titleMedium
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            "Try different keywords or check your spelling.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    } else if (visibleItems.isEmpty() && !loading) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    "No results match the active filters",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Spacer(Modifier.height(6.dp))
                                TextButton(onClick = {
                                    kindFilter = null
                                    minUploadYears = null
                                }) {
                                    Text("Reset filters")
                                }
                            }
                        }
                    } else {
                        val listState = rememberLazyListState()
                        LaunchedEffect(listState.isScrollInProgress) {
                            if (listState.isScrollInProgress && (visibleRecent.isNotEmpty() || visibleRecommended.isNotEmpty())) {
                                searchFocused = false
                                focusManager.clearFocus()
                            }
                        }
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = 16.dp)
                        ) {
                            for (kind in SearchItemKind.values()) {
                                val section = visibleItems.filter { it.kind == kind }
                                if (section.isEmpty()) continue
                                item(key = "header-${kind.name}") {
                                    SectionHeading("${kind.label}s (${section.size})")
                                    if (kind != SearchItemKind.SONG) Spacer(Modifier.height(4.dp))
                                }
                                if (kind == SearchItemKind.SONG) {
                                    items(section, key = { it.key }) { item ->
                                        val trackId = item.track?.id ?: item.id
                                        SongRow(
                                            item = item,
                                            checked = item.key in selected,
                                            isDownloaded = trackId in downloadedTrackIds,
                                            isDownloading = trackId in downloadingTrackIds,
                                            vm = vm,
                                            onAddToPlaylist = { playlistTarget = it }
                                        )
                                    }
                                } else {
                                    item(key = "row-${kind.name}") {
                                        LazyRow(
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            contentPadding = PaddingValues(horizontal = 4.dp)
                                        ) {
                                            items(section, key = { it.key }) { item ->
                                                CollectionCard(
                                                    item = item,
                                                    onOpen = {
                                                        if (item.kind == SearchItemKind.ARTIST) {
                                                            nav.navigate("artist/${Uri.encode(item.title)}")
                                                        } else {
                                                            item.collection?.let(vm::showCollection)
                                                        }
                                                    },
                                                    onDownload = {
                                                        item.collection?.let(vm::downloadCollection)
                                                    }
                                                )
                                            }
                                        }
                                        Spacer(Modifier.height(10.dp))
                                    }
                                }
                            }
                        }
                    }
                }

                androidx.compose.animation.AnimatedVisibility(
                    visible = visibleRecent.isNotEmpty() || visibleRecommended.isNotEmpty(),
                    enter = fadeIn(tween(150)) + expandVertically(tween(180)),
                    exit = fadeOut(tween(120)) + shrinkVertically(tween(140)),
                    modifier = Modifier.zIndex(8f)
                ) {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp)
                            .heightIn(max = 340.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = OpenfyColors.CardSurface
                        ),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, OpenfyColors.HairlineDivider)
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
            containerColor = OpenfyColors.ElevatedSurface,
            shape = RoundedCornerShape(16.dp),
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
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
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
            containerColor = OpenfyColors.ElevatedSurface,
            shape = RoundedCornerShape(16.dp),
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
                        Spacer(Modifier.height(6.dp))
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
                                    TrackArtwork(url = track.thumbnailUrl, size = 40.dp, corner = 6.dp)
                                    Spacer(Modifier.width(10.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            track.displayTitle,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            color = if (isDownloaded) {
                                                MaterialTheme.colorScheme.onSurface
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
                                            }
                                        )
                                        Text(
                                            listOf(track.displayArtist, track.durationText).filter { it.isNotBlank() }.joinToString(" • "),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(
                                                alpha = if (isDownloaded) 1f else 0.7f
                                            ),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    when {
                                        isDownloaded -> Icon(
                                            Icons.Default.CheckCircle,
                                            contentDescription = "Downloaded",
                                            tint = MaterialTheme.colorScheme.primary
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
                        onClick = {
                            vm.playCollection(collection)
                            vm.closeCollection()
                        },
                        enabled = collectionTracks.isNotEmpty()
                    ) { Text("Play all") }
                    TextButton(onClick = vm::closeCollection) { Text("Close") }
                }
            }
        )
    }

    val pt = playlistTarget
    if (pt != null) {
        AddToPlaylistDialog(vm = vm, track = pt, onDismiss = { playlistTarget = null })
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
private fun SongRow(
    item: SearchItem,
    checked: Boolean,
    isDownloaded: Boolean,
    isDownloading: Boolean,
    vm: AppViewModel,
    onAddToPlaylist: (Track) -> Unit
) {
    val track = item.track ?: return
    var menuOpen by remember { mutableStateOf(false) }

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
        Spacer(Modifier.width(4.dp))
        TrackArtwork(url = item.thumbnailUrl, size = 48.dp, corner = 8.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                track.displayTitle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontWeight = FontWeight.Medium
            )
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
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                    maxLines = 1
                )
            }
        }
        when {
            isDownloaded -> Icon(
                Icons.Default.CheckCircle,
                contentDescription = "Downloaded",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 6.dp).size(20.dp)
            )
            isDownloading -> CircularProgressIndicator(
                modifier = Modifier.padding(horizontal = 6.dp).size(20.dp),
                strokeWidth = 2.dp
            )
        }
        Box {
            IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Default.MoreVert, contentDescription = "More options")
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    leadingIcon = { Icon(Icons.Default.PlayArrow, null) },
                    text = { Text("Play") },
                    onClick = { menuOpen = false; vm.play(track) }
                )
                DropdownMenuItem(
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.QueueMusic, null) },
                    text = { Text("Play next") },
                    onClick = { menuOpen = false; vm.playNextInQueue(track) }
                )
                DropdownMenuItem(
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.PlaylistPlay, null) },
                    text = { Text("Add to queue") },
                    onClick = { menuOpen = false; vm.enqueueTrack(track) }
                )
                DropdownMenuItem(
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, null) },
                    text = { Text("Add to playlist") },
                    onClick = { menuOpen = false; onAddToPlaylist(track) }
                )
                if (!isDownloaded && !isDownloading) {
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Default.Download, null) },
                        text = { Text("Download") },
                        onClick = { menuOpen = false; vm.downloadTrack(track) }
                    )
                }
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
    val isArtist = item.kind == SearchItemKind.ARTIST
    Card(
        modifier.width(176.dp).clickable { onOpen() },
        colors = CardDefaults.cardColors(containerColor = OpenfyColors.CardSurface),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, OpenfyColors.HairlineDivider)
    ) {
        Column(Modifier.padding(10.dp)) {
            if (!item.thumbnailUrl.isNullOrBlank()) {
                AsyncImage(
                    model = artworkForSize(item.thumbnailUrl, 480),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = if (isArtist) {
                        Modifier.size(104.dp).align(Alignment.CenterHorizontally).clip(CircleShape)
                    } else {
                        Modifier.fillMaxWidth().height(104.dp).clip(RoundedCornerShape(8.dp))
                    }
                )
            } else {
                Box(
                    modifier = if (isArtist) {
                        Modifier.size(104.dp).align(Alignment.CenterHorizontally).clip(CircleShape)
                    } else {
                        Modifier.fillMaxWidth().height(104.dp).clip(RoundedCornerShape(8.dp))
                    },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = when (item.kind) {
                            SearchItemKind.ALBUM -> Icons.Default.Album
                            SearchItemKind.ARTIST -> Icons.Default.Person
                            SearchItemKind.PLAYLIST -> Icons.AutoMirrored.Filled.PlaylistPlay
                            SearchItemKind.SONG -> Icons.Default.MusicNote
                        },
                        contentDescription = null,
                        modifier = Modifier.size(48.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                item.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                if (item.subtitle.isBlank()) item.kind.label else "${item.kind.label} · ${item.subtitle}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onOpen, modifier = Modifier.weight(1f)) {
                    Text(if (isArtist) "Open artist" else "Open")
                }
                if (!isArtist && item.collection != null) {
                    IconButton(onClick = onDownload) {
                        Icon(Icons.Default.Download, "Download ${item.kind.label} ${item.title}")
                    }
                }
            }
        }
    }
}
