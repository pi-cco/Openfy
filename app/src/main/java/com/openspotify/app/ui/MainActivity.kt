package com.openspotify.app.ui

import android.Manifest
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.core.view.WindowCompat
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.openspotify.app.player.PlayerController
import com.openspotify.app.data.download.DownloadQueueManager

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
        val permissions = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (permissions.isNotEmpty()) requestPermissions.launch(permissions.toTypedArray())

        setContent {
            AppTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    AppShell()
                }
            }
        }
    }

    override fun onDestroy() {
        if (isFinishing) {
            PlayerController.release()
        }
        super.onDestroy()
    }
}

@Composable
private fun AppShell() {
    val nav = rememberNavController()
    val vm: AppViewModel = viewModel()
    val backStackEntry by nav.currentBackStackEntryAsState()
    val route = (backStackEntry?.destination?.route ?: "home").substringBefore("/")

    DisposableEffect(Unit) {
        PlayerController.connect(nav.context.applicationContext)
        onDispose { }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            Column {
                MiniPlayer(nav, vm)
                BottomNav(nav, route, onSearchReselect = { vm.requestSearchFocus() })
            }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            NavHost(
                navController = nav,
                startDestination = "home",
                modifier = Modifier.fillMaxSize(),
                enterTransition = { fadeIn(animationSpec = tween(180)) },
                exitTransition = { fadeOut(animationSpec = tween(180)) },
                popEnterTransition = { fadeIn(animationSpec = tween(180)) },
                popExitTransition = { fadeOut(animationSpec = tween(180)) }
            ) {
                composable("home") { HomeScreen(vm, nav) }
                composable("artist/{artistName}") { entry ->
                    ArtistScreen(vm, nav, Uri.decode(entry.arguments?.getString("artistName").orEmpty()))
                }
                composable("search") { SearchScreen(vm, nav) }
                composable("library") { LibraryScreen(vm, nav) }
                composable("favourites") { FavouritesScreen(vm, null) }
                composable("favourites/{playlistId}") { entry ->
                    FavouritesScreen(vm, entry.arguments?.getString("playlistId"))
                }
                composable("player") { PlayerScreen(nav, vm) }
            }
        }
    }
    DuplicateChoiceDialog(vm)
    SettingsDialog(vm)
}
