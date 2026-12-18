@file:OptIn(ExperimentalMaterial3Api::class)

package com.openspotify.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.openspotify.app.R

private data class NavDestination(
    val route: String,
    val labelRes: Int,
    val icon: ImageVector
)

private val bottomDestinations = listOf(
    NavDestination("home", R.string.nav_home, Icons.Default.Home),
    NavDestination("library", R.string.nav_library, Icons.Default.LibraryMusic),
    NavDestination("search", R.string.nav_search, Icons.Default.Search),
    NavDestination("favourites", R.string.nav_favourites, Icons.Default.Favorite)
)

@Composable
fun BottomNav(nav: NavController, current: String, onSearchReselect: () -> Unit = {}) {
    Column(modifier = Modifier.fillMaxWidth().background(OpenfyColors.BottomNavBar)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(OpenfyColors.HairlineDivider)
        )
        NavigationBar(
            containerColor = OpenfyColors.BottomNavBar,
            tonalElevation = 0.dp
        ) {
            bottomDestinations.forEach { dest ->
                val selected = current == dest.route
                val tint by animateColorAsState(
                    targetValue = if (selected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    animationSpec = tween(durationMillis = 180),
                    label = "nav-tint-${dest.route}"
                )
                val label = stringResource(dest.labelRes)
                NavigationBarItem(
                    selected = selected,
                    onClick = {
                        if (dest.route == "search" && current == "search") {
                            onSearchReselect()
                        } else {
                            nav.navigate(dest.route) { launchSingleTop = true }
                        }
                    },
                    icon = {
                        Icon(
                            imageVector = dest.icon,
                            contentDescription = label,
                            tint = tint
                        )
                    },
                    label = {
                        Text(
                            text = label,
                            color = tint,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                        )
                    },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.primary,
                        selectedTextColor = MaterialTheme.colorScheme.primary,
                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        indicatorColor = Color.Transparent
                    )
                )
            }
        }
    }
}
