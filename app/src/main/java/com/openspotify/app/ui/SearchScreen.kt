@file:OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)

package com.openspotify.app.ui

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.navigation.NavController
import com.openspotify.app.data.model.DownloadState
import com.openspotify.app.data.model.SearchItem
import com.openspotify.app.data.model.SearchItemKind
import com.openspotify.app.data.model.Track
import com.openspotify.app.data.search.UploadAgeFilterPolicy
import com.openspotify.app.player.PlayerController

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
    val currentTrack by PlayerController.currentTrack.collectAsState()
    val isPlaying by PlayerController.isPlaying.collectAsState()
    val bottomPadding = LocalBottomOverlayPadding.current

    val downloadedTrackIds = remember(downloadedTracks) { downloadedTracks.mapTo(mutableSetOf()) { it.id } }
    val downloadingTrackIds = remember(downloadQueue) {
        downloadQueue
            .filter { it.state == DownloadState.QUEUED || it.state == DownloadState.DOWNLOADING }
            .mapTo(mutableSetOf()) { it.trackId }
    }
    var kindFilter by remember { mutableStateOf<SearchItemKind?>(null) }
    var playlistTarget by remember { mutableStateOf<Track?>(null) }
    var optionsTarget by remember { mutableStateOf<SearchItem?>(null) }
    var minUploadYears by remember { mutableStateOf<Int?>(null) }
    var showUploadFilter by remember { mutableStateOf(false) }
    var searchFocused by remember { mutableStateOf(false) }

    val recentQueries = remember(history) { history.map { it.query } }
    val visibleRecent = remember(searchFocused, query, recentQueries) {
        if (!searchFocused) emptyList()
        else if (query.isBlank()) recentQueries.take(6)
        else recentQueries.filter { it.contains(query.trim(), ignoreCase = true) }.take(6)
    }
    val browseCategories by vm.browseGenres.collectAsState()
    val discoveryCards by vm.discoveryCards.collectAsState()
    LaunchedEffect(offlineOnly) {
        if (!offlineOnly) vm.refreshDiscoveryGenresIfNeeded()
    }
    val visibleRecommended = remember(searchFocused, query, recentQueries, browseCategories) {
        if (searchFocused && query.isBlank()) {
            browseCategories.filterNot { suggested ->
                recentQueries.any { it.equals(suggested, ignoreCase = true) }
            }.take(5)
        } else emptyList()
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

    LaunchedEffect(Unit) { vm.refreshProviders() }

    val focusRequests by vm.searchFocusRequests.collectAsState()
    LaunchedEffect(focusRequests) {
        if (focusRequests > 0) {
            runCatching { searchFocusRequester.requestFocus() }
        }
    }

    OpenfyAmbientBackground(accent = Color(0xFF157A56), accentAlpha = 0.16f) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() }
                ) {
                    searchFocused = false
                    focusManager.clearFocus()
                }
        ) {
            OpenfyScreenHeader(
                title = "Search",
                actions = {
                    SleepTimerStatus()
                    DownloadStatusControl(vm)
                    OfflineOnlyToggle(vm)
                    TopBarMenu(vm)
                }
            )

            if (offlineOnly) {
                OpenfyEmptyState(
                    icon = Icons.Rounded.CloudOff,
                    title = "You're offline",
                    subtitle = "Offline-only mode is enabled. Switch back online to search and stream new tracks.",
                    actionLabel = "Go online",
                    onAction = { vm.setOfflineOnly(false) },
                    modifier = Modifier.padding(bottom = bottomPadding)
                )
                return@OpenfyAmbientBackground
            }

            OpenfyPillSearchBar(
                value = query,
                onValueChange = { vm.onQueryChanged(it) },
                placeholder = "What do you want to listen to?",
                onSubmit = ::submitSearch,
                onClear = {
                    vm.setQuery("")
                    searchFocused = false
                },
                onFocusChanged = { searchFocused = it },
                showSubmitButton = true,
                fieldModifier = Modifier.focusRequester(searchFocusRequester),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
            )

            Box(Modifier.fillMaxWidth().weight(1f)) {
                Column(Modifier.fillMaxSize()) {
                    AnimatedVisibility(
                        visible = selected.isNotEmpty(),
                        enter = fadeIn(tween(180)) + expandVertically(tween(180)),
                        exit = fadeOut(tween(140)) + shrinkVertically(tween(140))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(OpenfyColors.CardSurface)
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = UiTextPolicy.countNoun(selected.size, "selected", "selected"),
                                style = MaterialTheme.typography.titleSmall,
                                color = OpenfyColors.TextPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            OpenfyPrimaryPillButton(
                                text = "Stream",
                                icon = Icons.Rounded.PlayArrow,
                                onClick = vm::playSelected,
                                modifier = Modifier.height(36.dp)
                            )
                            OpenfyCircleIconButton(
                                icon = Icons.Rounded.Download,
                                contentDescription = "Download selected",
                                onClick = vm::downloadSelected,
                                enabled = !loading,
                                size = 36.dp,
                                containerColor = OpenfyColors.InteractiveSurface
                            )
                            OpenfyCircleIconButton(
                                icon = Icons.Rounded.Close,
                                contentDescription = "Clear selection",
                                onClick = vm::clearSelection,
                                size = 34.dp,
                                containerColor = Color.Transparent
                            )
                        }
                    }

                    if (loading) {
                        Row(
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = OpenfyColors.BrightHighlight
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = "Searching…",
                                style = MaterialTheme.typography.bodySmall,
                                color = OpenfyColors.TextSecondary
                            )
                        }
                    }

                    if (message.isNotBlank()) {
                        val bannerColor = if (isError) OpenfyColors.ErrorRed else OpenfyColors.BrightHighlight
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(bannerColor.copy(alpha = if (isError) 0.14f else 0.10f))
                                .border(0.75.dp, bannerColor.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                                .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (isError) {
                                Icon(
                                    imageVector = Icons.Rounded.CloudOff,
                                    contentDescription = null,
                                    tint = bannerColor,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                            }
                            Text(
                                text = message,
                                color = bannerColor,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (isError) FontWeight.Medium else FontWeight.Normal,
                                modifier = Modifier.weight(1f)
                            )
                            if (isError && query.isNotBlank() && !loading) {
                                TextButton(
                                    onClick = ::submitSearch,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                                ) {
                                    Text(
                                        text = "Retry",
                                        color = bannerColor,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }

                    if (items.isNotEmpty()) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(top = 8.dp, bottom = 6.dp)
                        ) {
                            item(key = "filter-all") {
                                OpenfyPillChip(
                                    label = "All",
                                    selected = kindFilter == null,
                                    onClick = { kindFilter = null }
                                )
                            }
                            items(SearchItemKind.values(), key = { it.name }) { kind ->
                                val count = items.count { it.kind == kind }
                                if (count > 0) {
                                    OpenfyPillChip(
                                        label = kind.pluralLabel(),
                                        selected = kindFilter == kind,
                                        onClick = { kindFilter = if (kindFilter == kind) null else kind }
                                    )
                                }
                            }
                            item(key = "filter-age") {
                                OpenfyPillChip(
                                    label = if (minUploadYears == null) "Upload date" else ">${minUploadYears}y",
                                    leadingIcon = Icons.Rounded.Tune,
                                    selected = minUploadYears != null,
                                    onClick = { showUploadFilter = true }
                                )
                            }
                        }
                    }

                    val kindFiltered = remember(items, kindFilter) {
                        if (kindFilter == null) items else items.filter { it.kind == kindFilter }
                    }
                    val visibleItems = remember(kindFiltered, minUploadYears) {
                        kindFiltered.filter { item ->
                            if (item.kind != SearchItemKind.SONG) true
                            else UploadAgeFilterPolicy.matchesMinUploadYears(item.publishedTime, minUploadYears)
                        }
                    }

                    when {
                        items.isEmpty() && !loading && query.isBlank() -> {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(bottom = bottomPadding)
                            ) {
                                // Keep item 0 keyed stably so async Room emissions never shift scroll anchor.
                                item(key = "recent-section") {
                                    androidx.compose.animation.AnimatedVisibility(
                                        visible = recentQueries.isNotEmpty(),
                                        enter = fadeIn(tween(180)) + expandVertically(tween(180)),
                                        exit = fadeOut(tween(120)) + shrinkVertically(tween(140))
                                    ) {
                                        Column(Modifier.fillMaxWidth()) {
                                            SectionHeading(
                                                title = "Recent searches",
                                                action = {
                                                    TextButton(onClick = vm::clearHistory) {
                                                        Text("Clear", color = OpenfyColors.TextSecondary, style = MaterialTheme.typography.labelLarge)
                                                    }
                                                }
                                            )
                                            FlowRow(
                                                modifier = Modifier.padding(horizontal = 16.dp),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                recentQueries.take(6).forEach { value ->
                                                    OpenfyPillChip(
                                                        label = value,
                                                        leadingIcon = Icons.Rounded.History,
                                                        selected = false,
                                                        onClick = { chooseSuggestion(value) }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                if (discoveryCards.isNotEmpty()) {
                                    item(key = "discover-heading") {
                                        SectionHeading("Discover for you")
                                    }
                                    items(discoveryCards.chunked(2), key = { pair -> "disc-" + pair.joinToString("-") { it.id } }) { pair ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 5.dp),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            pair.forEachIndexed { colIdx, card ->
                                                BrowseCategoryTile(
                                                    title = card.title,
                                                    paletteIndex = colIdx + 4,
                                                    onClick = { chooseSuggestion(card.query) },
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                                        }
                                    }
                                }
                                item(key = "browse-heading") {
                                    SectionHeading("Browse all")
                                }
                                val indexedCategories = browseCategories.mapIndexed { idx, cat -> idx to cat }
                                items(indexedCategories.chunked(2), key = { pair -> pair.joinToString("-") { it.second } }) { pair ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 5.dp),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        pair.forEach { (idx, cat) ->
                                            BrowseCategoryTile(
                                                title = cat,
                                                paletteIndex = idx,
                                                onClick = { chooseSuggestion(cat) },
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                        items.isEmpty() && !loading && message.isBlank() -> {
                            OpenfyEmptyState(
                                icon = Icons.Rounded.Search,
                                title = "No results for \"$query\"",
                                subtitle = "Check the spelling or try different keywords.",
                                modifier = Modifier.padding(bottom = bottomPadding)
                            )
                        }
                        visibleItems.isEmpty() && !loading && items.isNotEmpty() -> {
                            OpenfyEmptyState(
                                icon = Icons.Rounded.Tune,
                                title = "Nothing matches these filters",
                                subtitle = "Clear your active filters to see all ${UiTextPolicy.countNoun(items.size, "result")}.",
                                actionLabel = "Reset filters",
                                onAction = {
                                    kindFilter = null
                                    minUploadYears = null
                                },
                                modifier = Modifier.padding(bottom = bottomPadding)
                            )
                        }
                        else -> {
                            val listState = rememberLazyListState()
                            val selectionActive = selected.isNotEmpty()
                            LaunchedEffect(listState.isScrollInProgress) {
                                if (listState.isScrollInProgress && (visibleRecent.isNotEmpty() || visibleRecommended.isNotEmpty())) {
                                    searchFocused = false
                                    focusManager.clearFocus()
                                }
                            }
                            LazyColumn(
                                state = listState,
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(bottom = bottomPadding)
                            ) {
                                for (kind in SearchItemKind.values()) {
                                    val section = visibleItems.filter { it.kind == kind }
                                    if (section.isEmpty()) continue
                                    item(key = "header-${kind.name}") {
                                        SectionHeading(
                                            title = kind.pluralLabel(),
                                            action = {
                                                Text(
                                                    text = countLabel(kind, section.size),
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = OpenfyColors.TextTertiary
                                                )
                                            }
                                        )
                                    }
                                    if (kind == SearchItemKind.SONG) {
                                        items(section, key = { it.key }) { item ->
                                            val trackId = item.track?.id ?: item.id
                                            SongRow(
                                                item = item,
                                                selectionActive = selectionActive,
                                                checked = item.key in selected,
                                                isCurrent = currentTrack?.id == trackId,
                                                isPlaying = isPlaying,
                                                isDownloaded = trackId in downloadedTrackIds,
                                                isDownloading = trackId in downloadingTrackIds,
                                                vm = vm,
                                                onOpenOptions = { optionsTarget = item }
                                            )
                                        }
                                    } else {
                                        item(key = "row-${kind.name}") {
                                            LazyRow(
                                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                                contentPadding = PaddingValues(horizontal = 16.dp)
                                            ) {
                                                items(section, key = { it.key }) { item ->
                                                    CollectionCard(
                                                        item = item,
                                                        onOpen = {
                                                            if (item.kind == SearchItemKind.ARTIST) {
                                                                if (item.title.isNotBlank()) {
                                                                    nav.navigate("artist/${Uri.encode(item.title)}")
                                                                }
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
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Floating live suggestions overlay when search bar is focused
                androidx.compose.animation.AnimatedVisibility(
                    visible = visibleRecent.isNotEmpty() || visibleRecommended.isNotEmpty(),
                    enter = fadeIn(tween(140)) + expandVertically(tween(170)),
                    exit = fadeOut(tween(110)) + shrinkVertically(tween(130)),
                    modifier = Modifier
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .zIndex(8f)
                ) {
                    val shape = RoundedCornerShape(18.dp)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp)
                            .shadow(20.dp, shape)
                            .clip(shape)
                            .background(OpenfyColors.SheetSurface)
                            .border(0.75.dp, Color.White.copy(alpha = 0.08f), shape)
                    ) {
                        LazyColumn(contentPadding = PaddingValues(vertical = 8.dp)) {
                            if (visibleRecent.isNotEmpty()) {
                                item(key = "sug-recent-hdr") {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = if (query.isBlank()) "RECENT" else "MATCHING",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = OpenfyColors.TextTertiary,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (query.isBlank()) {
                                            TextButton(onClick = vm::clearHistory) {
                                                Text("Clear", style = MaterialTheme.typography.labelMedium, color = OpenfyColors.TextSecondary)
                                            }
                                        }
                                    }
                                }
                                items(visibleRecent, key = { "recent-$it" }) { value ->
                                    SuggestionRow(value, recent = true) { chooseSuggestion(value) }
                                }
                            }
                            if (visibleRecommended.isNotEmpty()) {
                                item(key = "sug-rec-hdr") {
                                    Text(
                                        text = "POPULAR",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = OpenfyColors.TextTertiary,
                                        modifier = Modifier.padding(start = 16.dp, top = 10.dp, bottom = 4.dp)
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
        var yearsText by remember { mutableStateOf((minUploadYears ?: 0).takeIf { it > 0 }?.toString().orEmpty()) }
        OpenfyModalSheet(onDismissRequest = { showUploadFilter = false }) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                Spacer(Modifier.height(6.dp))
                Text("Upload date filter", style = MaterialTheme.typography.headlineSmall, color = OpenfyColors.TextPrimary)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Show songs older than a chosen number of years to skip very recent uploads.",
                    style = MaterialTheme.typography.bodySmall,
                    color = OpenfyColors.TextSecondary
                )
                Spacer(Modifier.height(14.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OpenfyPillChip(
                        label = "Any time",
                        selected = yearsText.isBlank(),
                        onClick = { yearsText = "" }
                    )
                    listOf(1, 3, 5, 10).forEach { yr ->
                        OpenfyPillChip(
                            label = "Older than ${yr}y",
                            selected = yearsText == yr.toString(),
                            onClick = { yearsText = yr.toString() }
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
                OpenfyTextField(
                    value = yearsText,
                    onValueChange = { yearsText = it.filter { c -> c.isDigit() }.take(2) },
                    label = "Custom minimum age (years)",
                    placeholder = "e.g. 2",
                    keyboardType = KeyboardType.Number
                )
                Spacer(Modifier.height(18.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OpenfyTonalPillButton(
                        text = "Reset",
                        onClick = {
                            minUploadYears = null
                            showUploadFilter = false
                        },
                        modifier = Modifier.weight(1f)
                    )
                    OpenfyPrimaryPillButton(
                        text = "Apply",
                        onClick = {
                            val v = yearsText.toIntOrNull()?.coerceIn(0, 50)
                            minUploadYears = if (v == null || v <= 0) null else v
                            showUploadFilter = false
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(14.dp))
            }
        }
    }

    val collection = openCollection
    if (collection != null) {
        CollectionPreviewSheet(
            title = collection.title,
            kindLabel = collection.kind.label,
            artworkUrl = collection.thumbnailUrl,
            tracks = collectionTracks,
            loading = collectionLoading,
            downloadedTrackIds = downloadedTrackIds,
            downloadingTrackIds = downloadingTrackIds,
            onPlayAll = {
                vm.playCollection(collection)
                vm.closeCollection()
            },
            onDownloadAll = { vm.downloadCollection(collection) },
            onPlayTrack = { track -> vm.play(track, collectionTracks) },
            onDownloadTrack = { track -> vm.downloadOnlineAlbumTrack(track) },
            onPreloadTrack = { },
            onDismiss = vm::closeCollection
        )
    }

    val activeOption = optionsTarget
    if (activeOption != null && activeOption.track != null) {
        val track = activeOption.track
        val isDownloaded = track.id in downloadedTrackIds
        val isDownloading = track.id in downloadingTrackIds
        TrackOptionsSheet(
            title = track.displayTitle,
            subtitle = track.displayArtist,
            artworkUrl = activeOption.thumbnailUrl,
            actions = buildList {
                add(SheetAction("Play now", Icons.Rounded.PlayArrow) { vm.play(track) })
                add(SheetAction("Play next", Icons.AutoMirrored.Rounded.QueueMusic) { vm.playNextInQueue(track) })
                add(SheetAction("Add to queue", Icons.AutoMirrored.Rounded.PlaylistPlay) { vm.enqueueTrack(track) })
                add(SheetAction("Add to playlist", Icons.AutoMirrored.Rounded.PlaylistAdd) { playlistTarget = track })
                if (!isDownloaded && !isDownloading) {
                    add(SheetAction("Download", Icons.Rounded.Download) { vm.downloadTrack(track) })
                }
                add(
                    SheetAction(
                        if (activeOption.key in selected) "Deselect" else "Select multiple",
                        Icons.Rounded.Check
                    ) { vm.toggleSelected(activeOption.key) }
                )
            },
            onDismiss = { optionsTarget = null }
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
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(OpenfyColors.SubtleGlass),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (recent) Icons.Rounded.History else Icons.Rounded.Search,
                contentDescription = null,
                tint = OpenfyColors.TextSecondary,
                modifier = Modifier.size(16.dp)
            )
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = OpenfyColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SongRow(
    item: SearchItem,
    selectionActive: Boolean,
    checked: Boolean,
    isCurrent: Boolean,
    isPlaying: Boolean,
    isDownloaded: Boolean,
    isDownloading: Boolean,
    vm: AppViewModel,
    onOpenOptions: () -> Unit
) {
    val track = item.track ?: return

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (checked) OpenfyColors.PrimaryAccent.copy(alpha = 0.12f) else Color.Transparent)
            .combinedClickable(
                onClick = {
                    if (selectionActive) vm.toggleSelected(item.key) else vm.play(track)
                },
                onLongClick = { vm.toggleSelected(item.key) }
            )
            .padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AnimatedVisibility(
            visible = selectionActive,
            enter = fadeIn(tween(140)) + expandHorizontally(tween(160)),
            exit = fadeOut(tween(120)) + shrinkHorizontally(tween(140))
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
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
                        Icon(
                            Icons.Rounded.Check,
                            contentDescription = "Selected",
                            tint = Color.Black,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
            }
        }

        TrackArtwork(url = item.thumbnailUrl, size = 50.dp, corner = 8.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isCurrent) {
                    PlayingIndicator(playing = isPlaying, modifier = Modifier.padding(end = 6.dp))
                }
                Text(
                    text = track.displayTitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.SemiBold,
                    color = if (isCurrent) OpenfyColors.BrightHighlight else OpenfyColors.TextPrimary
                )
            }
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isDownloaded) {
                    DownloadedMiniBadge(modifier = Modifier.padding(end = 6.dp))
                } else if (isDownloading) {
                    CircularProgressIndicator(
                        modifier = Modifier.padding(end = 6.dp).size(12.dp),
                        strokeWidth = 1.6.dp,
                        color = OpenfyColors.BrightHighlight
                    )
                }
                val dur = track.durationText.takeIf { track.durationSeconds > 0 && it.isNotBlank() }
                val base = item.subtitle.ifBlank { track.displayArtist }
                val meta = listOfNotNull(base, dur, item.publishedTime?.takeIf { it.isNotBlank() })
                    .joinToString(" · ")
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = OpenfyColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        IconButton(onClick = onOpenOptions, modifier = Modifier.size(40.dp)) {
            Icon(
                imageVector = Icons.Rounded.MoreVert,
                contentDescription = "More options",
                tint = OpenfyColors.TextSecondary,
                modifier = Modifier.size(20.dp)
            )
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
    val artShape = if (isArtist) CircleShape else RoundedCornerShape(10.dp)
    Column(
        modifier = modifier
            .width(142.dp)
            .pressableScale(0.97f, onClick = onOpen),
        horizontalAlignment = if (isArtist) Alignment.CenterHorizontally else Alignment.Start
    ) {
        Box(modifier = Modifier.size(142.dp)) {
            if (!item.thumbnailUrl.isNullOrBlank()) {
                TrackArtwork(
                    url = item.thumbnailUrl,
                    size = 142.dp,
                    shape = artShape,
                    modifier = Modifier.shadow(10.dp, artShape)
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(142.dp)
                        .clip(artShape)
                        .background(OpenfyColors.CardSurface),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = when (item.kind) {
                            SearchItemKind.ALBUM -> Icons.Rounded.Album
                            SearchItemKind.ARTIST -> Icons.Rounded.Person
                            SearchItemKind.PLAYLIST -> Icons.AutoMirrored.Rounded.PlaylistPlay
                            SearchItemKind.SONG -> Icons.Rounded.MusicNote
                        },
                        contentDescription = null,
                        modifier = Modifier.size(44.dp),
                        tint = OpenfyColors.TextTertiary
                    )
                }
            }
            if (!isArtist && item.collection != null) {
                OpenfyCircleIconButton(
                    icon = Icons.Rounded.Download,
                    contentDescription = "Download ${item.kind.label} ${item.title}",
                    onClick = onDownload,
                    size = 34.dp,
                    iconSize = 17.dp,
                    containerColor = Color.Black.copy(alpha = 0.65f),
                    contentColor = Color.White,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = item.title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = OpenfyColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = if (isArtist) TextAlign.Center else TextAlign.Start
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = UiTextPolicy.collectionSubtitle(item.kind.label, item.subtitle),
            style = MaterialTheme.typography.bodySmall,
            color = OpenfyColors.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = if (isArtist) TextAlign.Center else TextAlign.Start
        )
    }
}

private fun SearchItemKind.pluralLabel(): String = when (this) {
    SearchItemKind.SONG -> "Songs"
    SearchItemKind.ALBUM -> "Albums"
    SearchItemKind.ARTIST -> "Artists"
    SearchItemKind.PLAYLIST -> "Playlists"
}

private fun countLabel(kind: SearchItemKind, count: Int): String = when (kind) {
    SearchItemKind.SONG -> UiTextPolicy.songs(count)
    SearchItemKind.ALBUM -> UiTextPolicy.albums(count)
    SearchItemKind.ARTIST -> UiTextPolicy.artists(count)
    SearchItemKind.PLAYLIST -> UiTextPolicy.playlists(count)
}
