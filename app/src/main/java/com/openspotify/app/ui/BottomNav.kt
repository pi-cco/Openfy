@file:OptIn(ExperimentalMaterial3Api::class)

package com.openspotify.app.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.WindowInsets
import androidx.navigation.NavController

@Composable
fun BottomNav(nav: NavController, current: String, onSearchReselect: () -> Unit = {}) {
    val itemColors = NavigationBarItemDefaults.colors(
        selectedIconColor = MaterialTheme.colorScheme.primary,
        selectedTextColor = MaterialTheme.colorScheme.primary,
        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
        indicatorColor = Color.Transparent
    )
    NavigationBar(
        containerColor = Color(0xFF0A0A0A),
        tonalElevation = 0.dp
    ) {
        NavigationBarItem(
            selected = current == "home",
            onClick = { nav.navigate("home") { launchSingleTop = true } },
            icon = { Icon(Icons.Default.Home, null) },
            label = { Text("Home") },
            colors = itemColors
        )
        NavigationBarItem(
            selected = current == "library",
            onClick = { nav.navigate("library") { launchSingleTop = true } },
            icon = { Icon(Icons.Default.LibraryMusic, null) },
            label = { Text("Library") },
            colors = itemColors
        )
        NavigationBarItem(
            selected = current == "search",
            onClick = {
                if (current == "search") onSearchReselect()
                else nav.navigate("search") { launchSingleTop = true }
            },
            icon = { Icon(Icons.Default.Search, null) },
            label = { Text("Search online") },
            colors = itemColors
        )
        NavigationBarItem(
            selected = current == "favourites",
            onClick = { nav.navigate("favourites") { launchSingleTop = true } },
            icon = { Icon(Icons.Default.Favorite, null) },
            label = { Text("Favourites") },
            colors = itemColors
        )
    }
}
