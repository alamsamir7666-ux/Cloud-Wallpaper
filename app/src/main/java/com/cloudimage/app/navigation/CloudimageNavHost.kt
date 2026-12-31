package com.cloudimage.app.navigation

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.cloudimage.core.data.navigation.TabReselectionSignal
import com.cloudimage.core.data.viewer.ViewerSession
import com.cloudimage.core.designsystem.LocalNavAnimatedVisibilityScope
import com.cloudimage.core.model.Wallpaper
import com.cloudimage.feature.browse.BrowseScreen
import com.cloudimage.feature.browser.BrowserDestination
import com.cloudimage.feature.browser.BrowserScreen
import com.cloudimage.feature.detail.DetailDestination
import com.cloudimage.feature.detail.DetailScreen
import com.cloudimage.feature.extensions.BundleDetailScreen
import com.cloudimage.feature.extensions.ExtensionsDestination
import com.cloudimage.feature.extensions.ExtensionsScreen
import com.cloudimage.feature.extensions.InstalledExtensionsScreen
import com.cloudimage.feature.extensions.RepoDetailScreen
import com.cloudimage.feature.library.LibraryDestination
import com.cloudimage.feature.library.LibraryScreen
import com.cloudimage.feature.library.LibraryTab
import com.cloudimage.feature.search.SearchDestination
import com.cloudimage.feature.search.SearchScreen
import com.cloudimage.feature.settings.SettingsScreen

/**
 * The app's navigation graph. Every grid that opens the viewer parks its
 * list and the tapped index in the [ViewerSession] (v1.0.23) right before
 * navigating, so the fullscreen viewer can page through it with sideways
 * swipes.
 *
 * UI-audit R15: the shell also hands the graph the
 * [TabReselectionSignal], and each of the four bar destinations observes
 * the ticks that name its own route — a re-tap on the bar scrolls the
 * screen it is already showing back to its top.
 */
@Composable
fun CloudimageNavHost(
    navController: NavHostController,
    viewerSession: ViewerSession,
    reselectionSignal: TabReselectionSignal,
    modifier: Modifier = Modifier,
    // The shell's insets, applied to every screen except the viewer.
    screenPadding: PaddingValues = PaddingValues(),
) {
    val context = LocalContext.current

    fun openWallpaper(
        wallpapers: List<Wallpaper>,
        index: Int,
    ) {
        viewerSession.open(wallpapers, index)
        navController.navigate(DetailDestination.createRoute(wallpapers[index]))
    }

    CompositionLocalProvider(LocalScreenPadding provides screenPadding) {
        NavHost(
            navController = navController,
            startDestination = TopLevelDestination.BROWSE.route,
            modifier = modifier,
        ) {
            cloudimageComposable(TopLevelDestination.BROWSE.route) {
                BrowseScreen(
                    onWallpaperClick = { wallpapers: List<Wallpaper>, index: Int ->
                        openWallpaper(wallpapers, index)
                    },
                    // UI-audit R15: the bar's re-tap lands here; Browse owns
                    // what "top" means for whichever grid or section tab is
                    // showing.
                    reselectSignal = reselectionSignal,
                    onOpenExtensions = {
                        // Same navigation contract the shell's other pushes use:
                        // a plain navigate, so the browse tab's state survives
                        // the round trip through the back stack.
                        navController.navigate(TopLevelDestination.EXTENSIONS.route)
                    },
                    // The escape hatch's destination: a failed source's
                    // Cloudflare story carries the site URL (v1.2.19), and
                    // the in-app browser is where the user clears it by hand.
                    onOpenSite = { url ->
                        navController.navigate(BrowserDestination.createRoute(url))
                    },
                )
            }
            cloudimageComposable(TopLevelDestination.LIBRARY.route) {
                LibraryScreen(
                    onWallpaperClick = { wallpapers: List<Wallpaper>, index: Int ->
                        openWallpaper(wallpapers, index)
                    },
                    reselectSignal = reselectionSignal,
                    // UI-audit R03: an empty library hands the user back to
                    // the feed — the start destination, so the stack unwinds
                    // to it instead of stacking a second copy.
                    onBrowseWallpapers = {
                        navController.navigate(TopLevelDestination.BROWSE.route) {
                            popUpTo(TopLevelDestination.BROWSE.route) { inclusive = false }
                            launchSingleTop = true
                        }
                    },
                )
            }
            // UI-audit R06: Settings' data rows open the Library tab they
            // count. A separate route from the top-level entry so the tab
            // argument never collides with the tab bar's own navigation.
            cloudimageComposable(
                route = "${LibraryDestination.route}?tab={tab}",
                arguments =
                    listOf(
                        navArgument("tab") {
                            type = NavType.StringType
                            defaultValue = LibraryTab.FAVORITES.name
                        },
                    ),
            ) { entry ->
                val tab =
                    entry.arguments
                        ?.getString("tab")
                        ?.let { stored -> runCatching { LibraryTab.valueOf(stored) }.getOrNull() }
                        ?: LibraryTab.FAVORITES
                LibraryScreen(
                    onWallpaperClick = { wallpapers: List<Wallpaper>, index: Int ->
                        openWallpaper(wallpapers, index)
                    },
                    reselectSignal = reselectionSignal,
                    initialTab = tab,
                )
            }
            cloudimageComposable(TopLevelDestination.SEARCH.route) {
                SearchScreen(
                    onWallpaperClick = { wallpapers: List<Wallpaper>, index: Int ->
                        openWallpaper(wallpapers, index)
                    },
                    reselectSignal = reselectionSignal,
                )
            }
            // UI-audit R08: a tag tapped in the viewer's info sheet lands
            // here as an already-committed search.
            cloudimageComposable(
                route = "${SearchDestination.route}?query={query}",
                arguments =
                    listOf(
                        navArgument("query") {
                            type = NavType.StringType
                            defaultValue = ""
                        },
                    ),
            ) { entry ->
                SearchScreen(
                    onWallpaperClick = { wallpapers: List<Wallpaper>, index: Int ->
                        openWallpaper(wallpapers, index)
                    },
                    initialQuery = entry.arguments?.getString("query").orEmpty(),
                )
            }
            cloudimageComposable(TopLevelDestination.EXTENSIONS.route) {
                ExtensionsScreen(
                    // UI-audit R15: Extensions is a pushed screen now — the
                    // system back and the toolbar's arrow both pop.
                    onBack = { navController.popBackStack() },
                    onOpenRepo = { repo ->
                        navController.navigate(ExtensionsDestination.createRepoRoute(repo.id))
                    },
                    onOpenInstalled = {
                        navController.navigate(ExtensionsDestination.installedRoute)
                    },
                )
            }
            cloudimageComposable(
                route = ExtensionsDestination.repoRoute,
                arguments =
                    listOf(
                        navArgument(ExtensionsDestination.repoArg) { type = NavType.StringType },
                    ),
            ) { backStackEntry ->
                val repoId =
                    ExtensionsDestination.decodeRepoId(
                        backStackEntry.arguments?.getString(ExtensionsDestination.repoArg).orEmpty(),
                    )
                RepoDetailScreen(
                    onBack = { navController.popBackStack() },
                    onOpenBundle = { bundle ->
                        navController.navigate(ExtensionsDestination.createBundleRoute(repoId, bundle.id))
                    },
                )
            }
            cloudimageComposable(
                route = ExtensionsDestination.bundleRoute,
                arguments =
                    listOf(
                        navArgument(ExtensionsDestination.repoArg) { type = NavType.StringType },
                        navArgument(ExtensionsDestination.bundleArg) { type = NavType.StringType },
                    ),
            ) {
                BundleDetailScreen(onBack = { navController.popBackStack() })
            }
            cloudimageComposable(ExtensionsDestination.installedRoute) {
                InstalledExtensionsScreen(onBack = { navController.popBackStack() })
            }
            cloudimageComposable(
                route = BrowserDestination.route,
                arguments =
                    listOf(
                        navArgument(BrowserDestination.urlArg) { type = NavType.StringType },
                    ),
            ) { backStackEntry ->
                val url =
                    BrowserDestination.decodeUrl(
                        backStackEntry.arguments?.getString(BrowserDestination.urlArg).orEmpty(),
                    )
                // Pop-only exit: the browser's ViewModel teardown is what
                // forgives the ladder's cooldowns and warm-read latch, so every
                // exit path (X, system back, process death) funnels through it.
                BrowserScreen(
                    url = url,
                    onClosed = { navController.popBackStack() },
                )
            }
            cloudimageComposable(TopLevelDestination.SETTINGS.route) {
                SettingsScreen(
                    onOpenUrl = { url ->
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        }
                    },
                    // UI-audit R15: Extensions' new front door — the bar's fifth
                    // slot became a Settings row, one push deep.
                    onOpenExtensions = {
                        navController.navigate(TopLevelDestination.EXTENSIONS.route)
                    },
                    // UI-audit R06: the Favorites and History rows open the
                    // Library tab they count.
                    onOpenFavorites = {
                        navController.navigate("${LibraryDestination.route}?tab=FAVORITES")
                    },
                    onOpenHistory = {
                        navController.navigate("${LibraryDestination.route}?tab=HISTORY")
                    },
                    reselectSignal = reselectionSignal,
                )
            }
            cloudimageComposable(
                route = DetailDestination.route,
                arguments =
                    listOf(
                        navArgument(DetailDestination.arg) { type = NavType.StringType },
                    ),
            ) { backStackEntry ->
                DetailScreen(
                    onBack = { navController.popBackStack() },
                    onOpenWallpaper = { wallpapers: List<Wallpaper>, index: Int ->
                        openWallpaper(wallpapers, index)
                    },
                    // UI-audit R08: a tag tapped in the info sheet runs as a
                    // committed search on the Search tab.
                    onSearchTag = { tag ->
                        navController.navigate("${SearchDestination.route}?query=${Uri.encode(tag)}")
                    },
                )
            }
        }
    }
}

/** The padding [cloudimageComposable] puts around a screen. */
private val LocalScreenPadding = compositionLocalOf { PaddingValues() }

/**
 * UI-audit R17: a NavHost destination that bridges the
 * AnimatedVisibilityScope navigation-compose already provides inside
 * every destination into the designsystem's
 * [LocalNavAnimatedVisibilityScope] — the scope a card's shared element
 * pairs with. Every destination in this graph routes through here so
 * the bridge is one function, not twelve copies.
 */
fun androidx.navigation.NavGraphBuilder.cloudimageComposable(
    route: String,
    arguments: List<androidx.navigation.NamedNavArgument> = emptyList(),
    content: @Composable (androidx.navigation.NavBackStackEntry) -> Unit,
) {
    composable(
        route = route,
        arguments = arguments,
    ) { entry ->
        // The destination's own content receiver (AnimatedContentScope)
        // IS an AnimatedVisibilityScope — the scope a shared element
        // pairs with, bridged into the designsystem's local so cards and
        // the viewer find each other without parameters.
        CompositionLocalProvider(
            LocalNavAnimatedVisibilityScope provides this,
        ) {
            // The viewer is fullscreen and handles the system bars itself.
            val insets =
                if (route == DetailDestination.route) {
                    Modifier
                } else {
                    Modifier.padding(LocalScreenPadding.current)
                }
            Box(modifier = Modifier.fillMaxSize().then(insets)) {
                content(entry)
            }
        }
    }
}
