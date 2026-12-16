package com.cloudimage.app.ui

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.cloudimage.app.navigation.CloudimageNavHost
import com.cloudimage.app.navigation.TopLevelDestination
import com.cloudimage.core.designsystem.LocalSharedTransitionScope

/**
 * The app shell. UI-audit R15: the bar carries the four everyday
 * destinations (Browse, Search, Library, Settings) and a re-tap of the
 * one already on screen scrolls that screen's list back to its top —
 * the gesture every list app has. Extensions left the bar for Settings
 * and Browse's own links; its route survives as a pushed destination.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun CloudimageApp(modifier: Modifier = Modifier) {
    val viewModel: AppViewModel = hiltViewModel()
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    // The bar's own routes — Extensions is a pushed screen now, so it is
    // not part of this set and never shows the bar.
    val topLevelRoutes = TopLevelDestination.barEntries.map { it.route }

    // UI-audit R17: the one SharedTransitionScope the whole app shares —
    // the card and the viewer page that animate into each other both
    // resolve it through the CompositionLocal the designsystem owns.
    // v1.7.1: the bare SharedTransitionScope composable was the crash on
    // every image open — it hands content a root modifier that anchors
    // the whole transition (root coordinates + the overlay layer), and
    // this shell never placed it on any layout, so the scope's root
    // stayed null until the first key match (a card tap) made the
    // runtime resolve bounds through it and requireNotNull threw
    // "Uninitialized LayoutCoordinates". SharedTransitionLayout places
    // that root modifier on the Box it creates itself — the documented
    // contract for exactly this shape — and fillMaxSize keeps the
    // shell's full-bleed geometry.
    SharedTransitionLayout(modifier = Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalSharedTransitionScope provides this) {
            CloudimageAppScaffold(
                navController = navController,
                viewModel = viewModel,
                currentDestination = currentDestination,
                topLevelRoutes = topLevelRoutes,
                modifier = modifier,
            )
        }
    }
}

@Composable
private fun CloudimageAppScaffold(
    navController: androidx.navigation.NavHostController,
    viewModel: AppViewModel,
    currentDestination: androidx.navigation.NavDestination?,
    topLevelRoutes: List<String>,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        bottomBar = {
            if (currentDestination?.hierarchy?.any { it.route in topLevelRoutes } == true) {
                NavigationBar {
                    TopLevelDestination.barEntries.forEach { destination ->
                        val selected = currentDestination.hierarchy.any { it.route == destination.route }
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                // UI-audit R15: a tap on the destination that
                                // is already showing is the scroll-to-top
                                // gesture — the shell fires the tick and the
                                // screen owns its own "top".
                                if (selected) {
                                    viewModel.tabReselectionSignal.fire(destination.route)
                                }
                                navController.navigate(destination.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = {
                                Icon(
                                    imageVector = destination.icon,
                                    contentDescription = null,
                                )
                            },
                            label = { Text(stringResource(destination.labelRes)) },
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        // UI-audit R19: onboarding's "Add a source" parks its route in the
        // shell's ViewModel because the flow composes before any NavHost
        // exists — the scaffold consumes it on its first composition and
        // the user lands on Extensions, not on an empty Browse.
        LaunchedEffect(Unit) {
            viewModel.takePendingRoute()?.let { route ->
                navController.navigate(route)
            }
        }
        CloudimageNavHost(
            navController = navController,
            viewerSession = viewModel.viewerSession,
            reselectionSignal = viewModel.tabReselectionSignal,
            modifier = Modifier.padding(innerPadding),
        )
    }
}
