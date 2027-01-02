package com.openfy.app.ui

import android.net.Uri
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavGraph.Companion.findStartDestination

internal enum class AppSection(val route: String) {
    HOME("home"),
    SEARCH("search"),
    LIBRARY("library"),
    FAVOURITES("favourites");

    companion object {
        fun forDestination(route: String?, sectionArgument: String? = null): AppSection? =
            when (route?.substringBefore('/')) {
                "artist", "playlist" -> entries.firstOrNull { it.route == sectionArgument }
                else -> entries.firstOrNull { it.route == route }
            }
    }
}

internal fun NavBackStackEntry?.appSection(): AppSection? =
    AppSection.forDestination(this?.destination?.route, this?.arguments?.getString("section"))

private fun NavController.activeSection(): AppSection? =
    currentBackStackEntry.appSection() ?: previousBackStackEntry.appSection()

internal fun NavController.openArtist(name: String) {
    if (name.isBlank()) return
    val section = activeSection() ?: AppSection.HOME
    navigate("artist/${section.route}/${Uri.encode(name)}") { launchSingleTop = true }
}

internal fun NavController.openPlaylist(playlistId: String) {
    if (playlistId.isBlank()) return
    val section = activeSection() ?: AppSection.FAVOURITES
    navigate("playlist/${section.route}/${Uri.encode(playlistId)}") { launchSingleTop = true }
}

internal enum class SectionRootAction {
    RESET,
    POP_TO_ROOT,
    NAVIGATE_TO_ROOT
}

internal fun sectionRootAction(
    destinationRoute: String?,
    currentSection: AppSection?,
    target: AppSection
): SectionRootAction = when {
    destinationRoute == target.route -> SectionRootAction.RESET
    currentSection == target -> SectionRootAction.POP_TO_ROOT
    else -> SectionRootAction.NAVIGATE_TO_ROOT
}

internal fun NavController.openSectionRoot(section: AppSection) {
    val entry = currentBackStackEntry
    when (sectionRootAction(entry?.destination?.route, entry.appSection(), section)) {
        SectionRootAction.RESET -> return
        SectionRootAction.POP_TO_ROOT -> if (popBackStack(section.route, inclusive = false)) return
        SectionRootAction.NAVIGATE_TO_ROOT -> Unit
    }
    navigate(section.route) {
        popUpTo(graph.findStartDestination().id)
        launchSingleTop = true
    }
}
