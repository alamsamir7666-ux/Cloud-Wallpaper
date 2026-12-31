package com.cloudimage.feature.browse

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridScope
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cloudimage.core.designsystem.AdaptiveGridColumns
import com.cloudimage.core.designsystem.CloudimageLoadingPlaceholder
import com.cloudimage.core.designsystem.GridFooter
import com.cloudimage.core.designsystem.PillTabRow
import com.cloudimage.core.designsystem.SharedElementViewport
import com.cloudimage.core.designsystem.WallpaperCard
import com.cloudimage.core.designsystem.WallpaperCardActions
import com.cloudimage.core.model.Wallpaper

/**
 * The tabbed home (v1.0.10) — CloudStream's `mainPage` model, one tab per
 * feed instead of one row per feed: the personal "Recently applied" tab
 * leads the bar whenever it exists, followed by the provider's declared
 * sections. The bar is a scrollable pill tab row whose single pill is
 * swipe-synced (v1.0.18): it slides and resizes between tabs in real time
 * with the pager's drag instead of waiting for the settle. The pages swipe
 * through a HorizontalPager, and every section page is a staggered grid
 * fed by the section's own pagination — one feed at a time, nothing
 * stacked. Every card hands its whole list (and the tapped index) up
 * with the click, so the fullscreen viewer can page through the feed
 * with sideways swipes.
 *
 * Tab selection lives in the ViewModel ([BrowseUiState.selectedHomeTab]):
 * taps and settled swipes both land in [onTabSelected], so the bar and the
 * pager can never disagree about which feed is active.
 */
@Composable
internal fun SectionsHome(
    sections: List<BrowseSectionState>,
    recentlyApplied: List<Wallpaper>,
    tabs: List<HomeTab>,
    selectedTab: HomeTab?,
    // UI-audit R14: the density setting reaches the home grids at last —
    // the pages kept a hardcoded two columns regardless of the preference.
    gridColumns: Int,
    gridWidth: Dp,
    onTabSelected: (String) -> Unit,
    activeGridState: MutableState<LazyStaggeredGridState?>,
    onWallpaperClick: (wallpapers: List<Wallpaper>, index: Int) -> Unit,
    onLoadMoreSection: (String) -> Unit,
    onOpenSite: (String) -> Unit,
    // UI-audit R13: the card badges' and menu's wiring.
    favoriteKeys: Set<String>,
    downloadedKeys: Set<String>,
    onToggleFavorite: (Wallpaper) -> Unit,
    onShareLink: (Wallpaper) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (tabs.isEmpty()) return
    val selectedIndex = tabs.indexOf(selectedTab).takeIf { it >= 0 } ?: 0
    val pagerState =
        rememberPagerState(initialPage = selectedIndex, pageCount = { tabs.size })

    // A tap on the bar moves the pager (animated); the state only ever
    // names a tab that exists, so the index is always in bounds.
    LaunchedEffect(selectedIndex, tabs.size) {
        if (pagerState.settledPage != selectedIndex) {
            pagerState.animateScrollToPage(selectedIndex)
        }
    }
    // A swipe that settles on a page is a selection like any tap.
    LaunchedEffect(pagerState.settledPage, tabs.size) {
        val page = pagerState.settledPage
        if (page in tabs.indices && page != selectedIndex) {
            onTabSelected(tabs[page].key)
        }
    }

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .testTag("browse:sections"),
    ) {
        // One feed alone needs no bar — the tab would be a label, not a
        // switch; the pager still renders the single page.
        if (tabs.size > 1) {
            PillTabRow(
                tabs = tabs.map { it.title ?: stringResource(R.string.browse_recently_applied) },
                selectedIndex = selectedIndex,
                pageFraction = { pagerState.currentPage + pagerState.currentPageOffsetFraction },
                onSelect = { index -> onTabSelected(tabs[index].key) },
                tabTestTag = { index -> "browse:home-tab:${tabs[index].key}" },
                modifier = Modifier.fillMaxWidth().testTag("browse:home-tabs"),
            )
        }
        SharedElementViewport {
            HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = 1,
                modifier = Modifier.fillMaxSize(),
            ) { page ->
                val tab = tabs[page]
                val isCurrentPage = pagerState.settledPage == page
                if (tab.key == RECENTLY_APPLIED_TAB_KEY) {
                    RecentlyAppliedGrid(
                        wallpapers = recentlyApplied,
                        gridColumns = gridColumns,
                        gridWidth = gridWidth,
                        isCurrentPage = isCurrentPage,
                        activeGridState = activeGridState,
                        onWallpaperClick = onWallpaperClick,
                        favoriteKeys = favoriteKeys,
                        downloadedKeys = downloadedKeys,
                        onToggleFavorite = onToggleFavorite,
                        onShareLink = onShareLink,
                    )
                } else {
                    val section = sections.firstOrNull { it.key == tab.key } ?: return@HorizontalPager
                    SectionTabGrid(
                        section = section,
                        gridColumns = gridColumns,
                        gridWidth = gridWidth,
                        isCurrentPage = isCurrentPage,
                        activeGridState = activeGridState,
                        onWallpaperClick = onWallpaperClick,
                        onLoadMore = { onLoadMoreSection(section.key) },
                        onOpenSite = onOpenSite,
                        favoriteKeys = favoriteKeys,
                        downloadedKeys = downloadedKeys,
                        onToggleFavorite = onToggleFavorite,
                        onShareLink = onShareLink,
                    )
                }
            }
        }
    }
}

/**
 * The personal page: the wallpapers the user actually applied, newest
 * first — a flat staggered grid, no pagination (Library's history tab is
 * the full trail; this page is the shortcut).
 */
@Composable
private fun RecentlyAppliedGrid(
    wallpapers: List<Wallpaper>,
    gridColumns: Int,
    gridWidth: Dp,
    isCurrentPage: Boolean,
    activeGridState: MutableState<LazyStaggeredGridState?>,
    onWallpaperClick: (wallpapers: List<Wallpaper>, index: Int) -> Unit,
    favoriteKeys: Set<String>,
    downloadedKeys: Set<String>,
    onToggleFavorite: (Wallpaper) -> Unit,
    onShareLink: (Wallpaper) -> Unit,
) {
    val gridState = rememberSaveable(saver = LazyStaggeredGridState.Saver) { LazyStaggeredGridState() }
    LaunchedEffect(isCurrentPage) {
        if (isCurrentPage) activeGridState.value = gridState
    }

    HomeStaggeredGrid(
        state = gridState,
        gridColumns = gridColumns,
        gridWidth = gridWidth,
        modifier = Modifier.testTag("browse:recently-applied"),
    ) {
        wallpaperItems(
            wallpapers = wallpapers,
            onWallpaperClick = onWallpaperClick,
            favoriteKeys = favoriteKeys,
            downloadedKeys = downloadedKeys,
            onToggleFavorite = onToggleFavorite,
            onShareLink = onShareLink,
        )
    }
}

/**
 * One section page: the feed's own staggered grid with the same prefetch
 * pagination the carousels had — the grid asks for the next page while
 * the user is still a screen away from the end.
 */
@Composable
private fun SectionTabGrid(
    section: BrowseSectionState,
    gridColumns: Int,
    gridWidth: Dp,
    isCurrentPage: Boolean,
    activeGridState: MutableState<LazyStaggeredGridState?>,
    onWallpaperClick: (wallpapers: List<Wallpaper>, index: Int) -> Unit,
    onLoadMore: () -> Unit,
    onOpenSite: (String) -> Unit,
    favoriteKeys: Set<String>,
    downloadedKeys: Set<String>,
    onToggleFavorite: (Wallpaper) -> Unit,
    onShareLink: (Wallpaper) -> Unit,
) {
    val gridState = rememberSaveable(saver = LazyStaggeredGridState.Saver) { LazyStaggeredGridState() }
    LaunchedEffect(isCurrentPage) {
        if (isCurrentPage) activeGridState.value = gridState
    }

    // True once the grid scrolls within eight cards of its end.
    val closeToTheEnd by remember {
        derivedStateOf {
            val info = gridState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            info.totalItemsCount > 0 && lastVisible >= info.totalItemsCount - GRID_PREFETCH_BUFFER
        }
    }

    // Re-check after every successful append too: a short first page may
    // already sit inside the prefetch window without further scrolling.
    LaunchedEffect(closeToTheEnd) {
        if (closeToTheEnd) onLoadMore()
    }
    LaunchedEffect(section.wallpapers.size) {
        if (closeToTheEnd) onLoadMore()
    }

    HomeStaggeredGrid(
        state = gridState,
        gridColumns = gridColumns,
        gridWidth = gridWidth,
        modifier = Modifier.testTag("browse:section-grid:${section.key}"),
    ) {
        if (section.isFirstLoading && section.wallpapers.isEmpty()) {
            items(count = PLACEHOLDER_COUNT, key = { "placeholder:$it" }) { index ->
                GridCardPlaceholder(tall = index % 3 == 0)
            }
        } else {
            wallpaperItems(
                wallpapers = section.wallpapers,
                onWallpaperClick = onWallpaperClick,
                favoriteKeys = favoriteKeys,
                downloadedKeys = downloadedKeys,
                onToggleFavorite = onToggleFavorite,
                onShareLink = onShareLink,
            )

            if (section.isLoadingMore || (section.error != null && !section.endReached)) {
                item(span = StaggeredGridItemSpan.FullLine, key = "footer") {
                    SectionGridFooter(
                        endReached = section.endReached,
                        isLoadingMore = section.isLoadingMore,
                        error = section.error,
                        challengeUrl = section.errorChallengeUrl,
                        onRetry = onLoadMore,
                        onOpenSite = onOpenSite,
                    )
                }
            }

            // UI-audit R12: the closing line — a grid never simply stops
            // (F22: browse_end_reached was declared and never used).
            if (section.endReached && section.wallpapers.isNotEmpty()) {
                item(span = StaggeredGridItemSpan.FullLine, key = "end-line") {
                    Text(
                        text = stringResource(R.string.browse_end_reached),
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                    )
                }
            }

            if (section.endReached && section.wallpapers.isEmpty()) {
                item(span = StaggeredGridItemSpan.FullLine, key = "empty") {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(top = 48.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.browse_section_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

/**
 * The staggered grid both tab pages share. UI-audit R14: the columns are
 * the user's setting made adaptive — the phone shows exactly what
 * Settings chose, and a wider window adds cells of the same size.
 */
@Composable
private fun HomeStaggeredGrid(
    state: LazyStaggeredGridState,
    gridColumns: Int,
    gridWidth: Dp,
    modifier: Modifier = Modifier,
    content: LazyStaggeredGridScope.() -> Unit,
) {
    LazyVerticalStaggeredGrid(
        columns = StaggeredGridCells.Fixed(AdaptiveGridColumns.columnsFor(gridWidth, gridColumns)),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalItemSpacing = 12.dp,
        state = state,
        modifier = modifier.fillMaxSize(),
        content = content,
    )
}

/** The feed cards — one per wallpaper, keyed by provider and id. */
private fun LazyStaggeredGridScope.wallpaperItems(
    wallpapers: List<Wallpaper>,
    onWallpaperClick: (wallpapers: List<Wallpaper>, index: Int) -> Unit,
    // UI-audit R13: the badges and the long-press menu ride the grid's
    // cells; keys come from the screen's two state sets.
    favoriteKeys: Set<String>,
    downloadedKeys: Set<String>,
    onToggleFavorite: (Wallpaper) -> Unit,
    onShareLink: (Wallpaper) -> Unit,
) {
    items(
        count = wallpapers.size,
        key = { index -> "${wallpapers[index].providerId}:${wallpapers[index].id}" },
    ) { index ->
        val wallpaper = wallpapers[index]
        // UI-audit R17: items glide to their place — appended pages land
        // with a fade instead of popping the row.
        WallpaperCard(
            modifier = Modifier.animateItem(),
            wallpaper = wallpaper,
            onClick = { onWallpaperClick(wallpapers, index) },
            isFavorite = "${wallpaper.providerId}:${wallpaper.id}" in favoriteKeys,
            isDownloaded = "${wallpaper.providerId}:${wallpaper.id}" in downloadedKeys,
            cardActions =
                WallpaperCardActions(
                    onToggleFavorite = { onToggleFavorite(wallpaper) },
                    onShare = { onShareLink(wallpaper) },
                ),
        )
    }
}

/** Skeleton cell while a tab's first page loads — the shared animated one. */
@Composable
private fun GridCardPlaceholder(tall: Boolean) {
    CloudimageLoadingPlaceholder(tall = tall)
}

/**
 * UI-audit R12: the section footer is now the shared [GridFooter] —
 * one place for the spinner, the retry and the closing line — wearing
 * this module's words. The raw error detail is gone from the UI (F21:
 * the mapped sentence is what tells a user what to do); the challenge
 * URL keeps its exit.
 */
@Composable
private fun SectionGridFooter(
    endReached: Boolean,
    isLoadingMore: Boolean,
    error: BrowseError?,
    challengeUrl: String?,
    onRetry: () -> Unit,
    onOpenSite: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    GridFooter(
        endReached = endReached,
        loadingMore = isLoadingMore,
        error = error != null,
        retryLabel = stringResource(R.string.browse_retry),
        endReachedText = stringResource(R.string.browse_end_reached),
        errorLabel = error?.message(),
        openSiteLabel = if (challengeUrl != null) stringResource(R.string.browse_error_open_site) else null,
        onOpenSite = if (challengeUrl != null) ({ onOpenSite(challengeUrl) }) else null,
        onRetry = onRetry,
        modifier = modifier,
    )
}

private const val GRID_PREFETCH_BUFFER = 8
private const val PLACEHOLDER_COUNT = 8
