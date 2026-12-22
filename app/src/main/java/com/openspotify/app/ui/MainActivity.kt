package com.openspotify.app.ui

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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.openspotify.app.data.download.DownloadQueueManager
import com.openspotify.app.data.update.AppUpdateInstaller
import com.openspotify.app.player.PlayerController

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
                    AppShell()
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
private fun AppShell() {
    val nav = rememberNavController()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val vm: AppViewModel = viewModel()
    val backStackEntry by nav.currentBackStackEntryAsState()
    val route = (backStackEntry?.destination?.route ?: "home").substringBefore("/")
    val currentTrack by PlayerController.currentTrack.collectAsState()
    val showImportSheet by vm.showImportSheet.collectAsState()
    val importUiState by vm.importUiState.collectAsState()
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

    LaunchedEffect(Unit) {
        vm.checkFirstLaunchMigration()
        vm.checkForUpdatesOnStartup()
    }

    CompositionLocalProvider(LocalBottomOverlayPadding provides bottomOverlayPadding) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(OpenfyColors.Background)
        ) {
            NavHost(
                navController = nav,
                startDestination = "home",
                modifier = Modifier.fillMaxSize(),
                enterTransition = {
                    fadeIn(tween(180)) + scaleIn(initialScale = 0.985f, animationSpec = tween(180))
                },
                exitTransition = { fadeOut(tween(140)) },
                popEnterTransition = { fadeIn(tween(180)) },
                popExitTransition = { fadeOut(tween(140)) }
            ) {
                composable("home") { HomeScreen(vm, nav) }
                composable(
                    route = "artist/{artistName}",
                    enterTransition = {
                        slideInHorizontally(initialOffsetX = { it / 6 }, animationSpec = tween(240)) + fadeIn(tween(200))
                    },
                    popExitTransition = {
                        slideOutHorizontally(targetOffsetX = { it / 6 }, animationSpec = tween(220)) + fadeOut(tween(160))
                    }
                ) { entry ->
                    ArtistScreen(vm, nav, entry.arguments?.getString("artistName").orEmpty())
                }
                composable("search") { SearchScreen(vm, nav) }
                composable("library") { LibraryScreen(vm, nav) }
                composable("favourites") { FavouritesScreen(vm, nav, null) }
                composable(
                    route = "favourites/{playlistId}",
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
                    BottomNav(nav, route, onSearchReselect = { vm.requestSearchFocus() })
                }
            }
        }
    }

    DuplicateChoiceDialog(vm)
    SettingsDialog(vm)
    ImportPlaylistSheet(
        visible = showImportSheet,
        offlineOnly = offlineOnly,
        uiState = importUiState,
        onImportUrl = vm::importPlaylistUrl,
        onImportExportUris = vm::importSpotifyExportUris,
        onOpenPlaylist = { playlistId ->
            vm.closeImportSheet()
            nav.navigate("favourites/$playlistId")
        },
        onClearState = vm::clearImportState,
        onDismiss = vm::closeImportSheet
    )
    SpotifyMigrationDialog(
        state = migrationDialogState,
        onAcceptImport = vm::startSpotifyMigration,
        onDeclineNotNow = vm::declineSpotifyMigration,
        onResumeMigration = vm::startSpotifyMigration,
        onDismissResume = vm::dismissPendingMigration,
        onCancelMigration = vm::cancelSpotifyMigration,
        onDone = vm::clearMigrationDialog
    )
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
