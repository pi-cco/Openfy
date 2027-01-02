package com.openfy.app.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.openfy.app.data.download.DownloadQueueManager
import com.openfy.app.data.importer.LibraryMigrationDialogState
import com.openfy.app.data.update.AppUpdateInstaller
import com.openfy.app.player.PlayerController

class MainActivity : ComponentActivity() {
    private val requestPermissions = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        DownloadQueueManager.resumePendingIfAny(this)
        if (savedInstanceState == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                requestPermissions.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
            }
        }

        setContent {
            AppTheme {
                Surface(Modifier.fillMaxSize(), color = OpenfyColors.Background) {
                    AppShell(onExit = { finish() })
                }
            }
        }
    }

    override fun onDestroy() {
        if (isFinishing && !PlayerController.isPlaying.value) {
            PlayerController.release()
        }
        super.onDestroy()
    }
}

@Composable
private fun AppShell(onExit: () -> Unit) {
    val nav = rememberNavController()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val vm: AppViewModel = viewModel()
    LaunchedEffect(lifecycleOwner, vm) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            vm.runAutomaticMetadataRepair()
        }
    }
    val backStackEntry by nav.currentBackStackEntryAsState()
    val route = (backStackEntry?.destination?.route ?: "home").substringBefore("/")
    val section = backStackEntry.appSection()
    val tabResets = remember { mutableStateMapOf<AppSection, Int>() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val currentTrack by PlayerController.currentTrack.collectAsState()
    val showLegalNotice by vm.showLegalNotice.collectAsState()
    val showImportSheet by vm.showImportSheet.collectAsState()
    val importUiState by vm.importUiState.collectAsState()
    val showImportTip by vm.showImportTip.collectAsState()
    val showStarPrompt by vm.showStarPrompt.collectAsState()
    val offlineOnly by vm.offlineOnly.collectAsState()
    val migrationDialogState by vm.migrationDialogState.collectAsState()
    val updateState by vm.updateState.collectAsState()
    val showBottomChrome = route != "player"
    val navBarInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val imeInset = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
    val chromeLift by animateDpAsState(
        targetValue = HomeUiPolicy.bottomChromeLiftDp(
            imeBottomDp = imeInset.value,
            navigationBarBottomDp = navBarInset.value
        ).dp,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "bottom-chrome-lift"
    )
    val bottomOverlayPadding by animateDpAsState(
        targetValue = HomeUiPolicy.bottomOverlayPaddingDp(
            imeBottomDp = imeInset.value,
            navigationBarBottomDp = navBarInset.value,
            showBottomChrome = showBottomChrome,
            hasCurrentTrack = currentTrack != null
        ).dp,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "bottom-overlay-padding"
    )

    val unknownSourcesLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        vm.onReturnedFromUnknownSourcesSettings()
    }

    DisposableEffect(Unit) {
        PlayerController.connect(nav.context.applicationContext)
        onDispose { }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                PlayerController.connect(context.applicationContext)
                vm.onReturnedFromUnknownSourcesSettings()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Defer onboarding prompts and network checks until the legal notice is accepted.
    if (!showLegalNotice) {
        LaunchedEffect(Unit) {
            vm.checkFirstLaunchMigration()
            vm.checkForUpdatesOnStartup()
        }
    }

    CompositionLocalProvider(LocalBottomOverlayPadding provides bottomOverlayPadding) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(OpenfyColors.Background)
        ) {
            NavHost(
                navController = nav,
                startDestination = AppSection.HOME.route,
                modifier = Modifier.fillMaxSize(),
                enterTransition = {
                    fadeIn(tween(180)) + scaleIn(initialScale = 0.985f, animationSpec = tween(180))
                },
                exitTransition = { fadeOut(tween(140)) },
                popEnterTransition = { fadeIn(tween(180)) },
                popExitTransition = { fadeOut(tween(140)) }
            ) {
                composable(AppSection.HOME.route) {
                    key(tabResets[AppSection.HOME]) { HomeScreen(vm, nav) }
                }
                composable(
                    route = "artist/{section}/{artistName}",
                    enterTransition = {
                        slideInHorizontally(initialOffsetX = { it / 6 }, animationSpec = tween(240)) + fadeIn(tween(200))
                    },
                    popExitTransition = {
                        slideOutHorizontally(targetOffsetX = { it / 6 }, animationSpec = tween(220)) + fadeOut(tween(160))
                    }
                ) { entry ->
                    ArtistScreen(vm, nav, entry.arguments?.getString("artistName").orEmpty())
                }
                composable(AppSection.SEARCH.route) {
                    key(tabResets[AppSection.SEARCH]) { SearchScreen(vm, nav) }
                }
                composable(AppSection.LIBRARY.route) {
                    key(tabResets[AppSection.LIBRARY]) { LibraryScreen(vm, nav) }
                }
                composable(AppSection.FAVOURITES.route) {
                    key(tabResets[AppSection.FAVOURITES]) { FavouritesScreen(vm, nav) }
                }
                composable(
                    route = "playlist/{section}/{playlistId}",
                    enterTransition = {
                        slideInHorizontally(initialOffsetX = { it / 6 }, animationSpec = tween(240)) + fadeIn(tween(200))
                    },
                    popExitTransition = {
                        slideOutHorizontally(targetOffsetX = { it / 6 }, animationSpec = tween(220)) + fadeOut(tween(160))
                    }
                ) { entry ->
                    FavouritesScreen(vm, nav, entry.arguments?.getString("playlistId"))
                }
                composable(
                    route = "player",
                    enterTransition = {
                        slideInVertically(
                            initialOffsetY = { it },
                            animationSpec = tween(320, easing = FastOutSlowInEasing)
                        ) + fadeIn(tween(180))
                    },
                    exitTransition = {
                        slideOutVertically(
                            targetOffsetY = { it },
                            animationSpec = tween(260, easing = FastOutSlowInEasing)
                        ) + fadeOut(tween(180))
                    },
                    popEnterTransition = {
                        slideInVertically(
                            initialOffsetY = { it },
                            animationSpec = tween(320, easing = FastOutSlowInEasing)
                        ) + fadeIn(tween(180))
                    },
                    popExitTransition = {
                        slideOutVertically(
                            targetOffsetY = { it },
                            animationSpec = tween(260, easing = FastOutSlowInEasing)
                        ) + fadeOut(tween(180))
                    }
                ) { PlayerScreen(nav, vm) }
            }

            AnimatedVisibility(
                visible = showBottomChrome,
                enter = slideInVertically(initialOffsetY = { it / 2 }, animationSpec = tween(220)) + fadeIn(tween(180)),
                exit = slideOutVertically(targetOffsetY = { it / 2 }, animationSpec = tween(180)) + fadeOut(tween(140)),
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                colorStops = arrayOf(
                                    0.0f to Color.Transparent,
                                    0.32f to OpenfyColors.Background.copy(alpha = 0.82f),
                                    0.68f to OpenfyColors.Background.copy(alpha = 0.96f),
                                    1.0f to OpenfyColors.Background
                                )
                            )
                        )
                        .padding(bottom = chromeLift)
                ) {
                    Spacer(Modifier.height(14.dp))
                    AnimatedVisibility(
                        visible = currentTrack != null,
                        enter = slideInVertically(initialOffsetY = { it / 2 }, animationSpec = tween(240)) + fadeIn(tween(200)),
                        exit = slideOutVertically(targetOffsetY = { it / 2 }, animationSpec = tween(180)) + fadeOut(tween(140))
                    ) {
                        Column {
                            MiniPlayer(nav, vm)
                            Spacer(Modifier.height(4.dp))
                        }
                    }
                    BottomNav(section) { target ->
                        focusManager.clearFocus()
                        keyboard?.hide()
                        if (target == AppSection.SEARCH) {
                            vm.dismissCollection()
                            vm.setQuery("")
                        }
                        tabResets[target] = (tabResets[target] ?: 0) + 1
                        nav.openSectionRoot(target)
                    }
                }
            }
        }
    }

    if (showLegalNotice) {
        LegalNoticeDialog(
            onAccept = vm::acceptLegalNotice,
            onDecline = onExit
        )
    }
    DuplicateChoiceDialog(vm)
    SettingsDialog(vm)
    ImportPlaylistSheet(
        visible = showImportSheet,
        offlineOnly = offlineOnly,
        uiState = importUiState,
        onImportUrl = vm::importPlaylistUrl,
        onImportExportUris = vm::importLibraryExportUris,
        onOpenPlaylist = { playlistId ->
            vm.closeImportSheet()
            nav.openPlaylist(playlistId)
        },
        onClearState = vm::clearImportState,
        onDismiss = vm::closeImportSheet
    )
    LibraryMigrationDialog(
        state = migrationDialogState,
        onAcceptImport = vm::startLibraryMigration,
        onDeclineNotNow = vm::declineLibraryMigration,
        onResumeMigration = vm::startLibraryMigration,
        onDismissResume = vm::dismissPendingMigration,
        onCancelMigration = vm::cancelLibraryMigration,
        onDone = vm::clearMigrationDialog
    )
    if (showStarPrompt && !showImportTip && migrationDialogState is LibraryMigrationDialogState.Hidden && !showImportSheet) {
        OpenfyModalSheet(onDismissRequest = { vm.dismissStarPrompt() }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
            ) {
                Spacer(Modifier.height(6.dp))
                androidx.compose.material3.Text(
                    text = "Enjoying Openfy?",
                    style = androidx.compose.material3.MaterialTheme.typography.headlineSmall,
                    color = OpenfyColors.TextPrimary
                )
                Spacer(Modifier.height(10.dp))
                androidx.compose.material3.Text(
                    text = "Openfy is a free, independent project. If it's useful to you, starring the GitHub repo helps others find it.",
                    style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                    color = OpenfyColors.TextSecondary
                )
                Spacer(Modifier.height(18.dp))
                OpenfyPrimaryPillButton(
                    text = "Star on GitHub",
                    onClick = { vm.openGitHubRepo() },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OpenfyTonalPillButton(
                    text = "Not now",
                    onClick = { vm.dismissStarPrompt() },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    if (showImportTip && migrationDialogState is LibraryMigrationDialogState.Hidden && !showImportSheet) {
        OpenfyModalSheet(onDismissRequest = { vm.dismissImportFeatureTip() }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
            ) {
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(androidx.compose.foundation.shape.CircleShape)
                            .background(OpenfyColors.SoftAccentContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        androidx.compose.material3.Icon(
                            imageVector = androidx.compose.material.icons.Icons.AutoMirrored.Rounded.QueueMusic,
                            contentDescription = null,
                            tint = OpenfyColors.BrightHighlight,
                            modifier = Modifier.size(23.dp)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        androidx.compose.material3.Text(
                            text = "Import your playlists",
                            style = androidx.compose.material3.MaterialTheme.typography.headlineSmall,
                            color = OpenfyColors.TextPrimary
                        )
                        androidx.compose.material3.Text(
                            text = "New in Openfy",
                            style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                            color = OpenfyColors.BrightHighlight
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                androidx.compose.material3.Text(
                    text = "You can now bring your music into Openfy from Spotify, YouTube, or YouTube Music links. You can also import a Spotify data export file (playlists and liked songs).",
                    style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                    color = OpenfyColors.TextSecondary
                )
                Spacer(Modifier.height(10.dp))
                androidx.compose.material3.Text(
                    text = "Open Import from the Library screen or Settings anytime.",
                    style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                    color = OpenfyColors.TextTertiary
                )
                Spacer(Modifier.height(18.dp))
                OpenfyPrimaryPillButton(
                    text = "Import now",
                    icon = androidx.compose.material.icons.Icons.Rounded.Download,
                    onClick = { vm.dismissImportFeatureTip(openImportSheet = true) },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OpenfyTonalPillButton(
                    text = "Not now",
                    onClick = { vm.dismissImportFeatureTip() },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
            }
        }
    }
    UpdateDialog(
        state = updateState,
        installedVersion = vm.installedVersionName,
        onDownload = vm::startUpdateDownload,
        onCancelDownload = vm::cancelUpdateDownload,
        onInstall = vm::installReadyUpdate,
        onRequestInstallPermission = {
            runCatching {
                unknownSourcesLauncher.launch(AppUpdateInstaller.createUnknownSourcesSettingsIntent(context))
            }
        },
        onSnooze = vm::snoozeUpdate,
        onSkipVersion = vm::skipUpdateVersion,
        onRetryCheck = vm::checkForUpdatesManual,
        onOpenReleaseUrl = { url ->
            runCatching {
                context.startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        },
        onDismiss = vm::dismissUpdateSheet
    )
}
