package com.cloudimage.app.navigation

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.ui.graphics.vector.ImageVector
import com.cloudimage.app.R
import com.cloudimage.feature.browse.BrowseDestination
import com.cloudimage.feature.extensions.ExtensionsDestination
import com.cloudimage.feature.library.LibraryDestination
import com.cloudimage.feature.search.SearchDestination
import com.cloudimage.feature.settings.SettingsDestination

/**
 * UI-audit R15: the bar carries the four everyday destinations — Browse,
 * Search, Library, Settings. Extensions left the bar (it was the fifth
 * wheel: a power-user screen that also lives behind Settings and Browse's
 * own links) and its route stays a plain pushed destination, so every
 * deep link and Browse's "Open Extensions" CTAs keep working unchanged.
 *
 * [entries] is what the bar renders; [EXTENSIONS] remains addressable by
 * route for the shell's navigation and the scroll-to-top signal.
 */
enum class TopLevelDestination(
    val route: String,
    @StringRes val labelRes: Int,
    val icon: ImageVector,
) {
    BROWSE(
        route = BrowseDestination.route,
        labelRes = R.string.tab_browse,
        icon = Icons.Rounded.Wallpaper,
    ),
    SEARCH(
        route = SearchDestination.route,
        labelRes = R.string.tab_search,
        icon = Icons.Rounded.Search,
    ),
    LIBRARY(
        route = LibraryDestination.route,
        labelRes = R.string.tab_library,
        icon = Icons.Rounded.PhotoLibrary,
    ),
    SETTINGS(
        route = SettingsDestination.route,
        labelRes = R.string.tab_settings,
        icon = Icons.Rounded.Settings,
    ),
    EXTENSIONS(
        route = ExtensionsDestination.route,
        labelRes = R.string.tab_extensions,
        icon = Icons.Rounded.Extension,
    ),
    ;

    /** The bar's own destinations, in order — Extensions excluded. */
    companion object {
        val barEntries: List<TopLevelDestination> =
            listOf(BROWSE, SEARCH, LIBRARY, SETTINGS)
    }
}
