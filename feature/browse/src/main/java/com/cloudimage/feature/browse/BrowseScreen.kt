package com.cloudimage.feature.browse

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cloudimage.core.data.navigation.TabReselectionSignal
import com.cloudimage.core.designsystem.AdaptiveGridColumns
import com.cloudimage.core.designsystem.CategorySidebar
import com.cloudimage.core.designsystem.CategorySidebarEntry
import com.cloudimage.core.designsystem.CategorySidebarHandle
import com.cloudimage.core.designsystem.CloudimageErrorState
import com.cloudimage.core.designsystem.GridFooter
import com.cloudimage.core.designsystem.SharedElementViewport
import com.cloudimage.core.designsystem.WallpaperCard
import com.cloudimage.core.designsystem.WallpaperCardActions
import com.cloudimage.core.model.Wallpaper
import kotlinx.coroutines.flow.filter

/**
 * The home feed (v1.0.9): a stack of titled section carousels per CloudStream's
 * `mainPage` model, with the staggered grid for search, filters and See-all
 * drill-downs, a CloudStream-style source switcher and infinite scroll on
 * every list.
 *
 * The switcher mirrors CloudStream's home: an extended FAB pinned to the
 * bottom corner that names the active source and opens a bottom-sheet list
 * of every installed one. Both the section list and the grid drive the
 * FAB's shrink-on-scroll / extend-on-scroll-up behavior.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun BrowseScreen(
    onWallpaperClick: (wallpapers: List<Wallpaper>, index: Int) -> Unit,
    onOpenExtensions: () -> Unit,
    onOpenSite: (String) -> Unit,
    // UI-audit R15: a re-tap of the Browse tab scrolls the visible list
    // (grid, section tab or album page) back to its top.
    reselectSignal: TabReselectionSignal? = null,
    modifier: Modifier = Modifier,
    viewModel: BrowseViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // UI-audit R13: the card menu's share hands a plain text link to the
    // system — no file pipeline, no FileProvider, nothing to stage.
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    var showFilters by remember { mutableStateOf(false) }
    var showSourceSheet by remember { mutableStateOf(false) }
    var showClearHistoryDialog by remember { mutableStateOf(false) }

    // The album paradigm's sidebar (v1.1.0): survives configuration
    // changes, closes on outside tap, back gesture or a category pick.
    var sidebarOpen by rememberSaveable { mutableStateOf(false) }
    val albumMode = state.mode == BrowseMode.ALBUMS

    // UI-audit R04: the category panel is dark glass over the feed, so
    // while it is open the status-bar icons go light and return to the
    // system style when it closes. The rest of Browse keeps whatever
    // the platform picked — this screen's surfaces follow the theme.
    val sidebarView = LocalView.current
    DisposableEffect(sidebarView) {
        val controller =
            WindowCompat.getInsetsController((sidebarView.context as Activity).window, sidebarView)
        val previous = controller.isAppearanceLightStatusBars
        controller.isAppearanceLightStatusBars = !sidebarOpen
        onDispose { controller.isAppearanceLightStatusBars = previous }
    }
    LaunchedEffect(sidebarOpen) {
        val controller =
            WindowCompat.getInsetsController((sidebarView.context as Activity).window, sidebarView)
        controller.isAppearanceLightStatusBars = !sidebarOpen
    }

    // Hoisted so the source FAB can react to the feed's scroll direction —
    // whichever list is on screen.
    val gridState = rememberLazyStaggeredGridState()

    // The tabbed home (v1.0.10): each pager page owns its staggered-grid
    // state; the page on screen publishes it here so the FAB tracker below
    // can watch "the visible list" without caring which tab is active.
    val homeGridState = remember { mutableStateOf<LazyStaggeredGridState?>(null) }

    // Scrolling down the feed shrinks the FAB to its icon; scrolling back
    // up re-extends it — the CloudStream home behavior. The index/offset
    // sum stays monotonic across item swaps; the small threshold ignores
    // sub-pixel jitter. Switching modes restarts the tracker fresh.
    var fabExpanded by remember { mutableStateOf(true) }
    LaunchedEffect(state.mode) {
        var lastPosition = 0
        snapshotFlow {
            if (state.mode == BrowseMode.GRID) {
                gridState.firstVisibleItemIndex * 1_000_000 + gridState.firstVisibleItemScrollOffset
            } else {
                val home = homeGridState.value
                (home?.firstVisibleItemIndex ?: 0) * 1_000_000 + (home?.firstVisibleItemScrollOffset ?: 0)
            }
        }.collect { position ->
            val delta = position - lastPosition
            if (delta > 0) {
                fabExpanded = false
            } else if (delta < -5) {
                fabExpanded = true
            }
            lastPosition = position
        }
    }

    // A fresh feed (source switch, retry) starts with the FAB extended.
    LaunchedEffect(state.selectedSourceId) { fabExpanded = true }

    // UI-audit R15: a re-tap of the Browse tab scrolls the visible list
    // home — the grid, or whichever section/album page is showing (the
    // home grids publish their state through [homeGridState]).
    LaunchedEffect(reselectSignal, state.mode) {
        val signal = reselectSignal ?: return@LaunchedEffect
        signal.ticks
            .filter { it.isFor(BrowseDestination.route) }
            .collect {
                val target = if (state.mode == BrowseMode.GRID) gridState else homeGridState.value
                target?.animateScrollToItem(0)
            }
    }

    BoxWithConstraints(
        modifier =
            modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding(),
    ) {
        // UI-audit R14: the window width every grid on this screen uses to
        // size its columns — the user's setting is exact at the 360 dp
        // reference phone; wider windows add reference cells (capped at 8)
        // instead of stretching one card across the screen.
        val gridWidth = maxWidth
        // UI-audit R17: pull-to-refresh — "lists acknowledge refresh"
        // (§8.4). The indicator spins only for a PULL: isFirstLoading is
        // true for ordinary first loads too, so the spin rides a local
        // user-pull flag that the load's completion clears.
        var pullRequested by remember { mutableStateOf(false) }
        LaunchedEffect(state.isFirstLoading) {
            if (!state.isFirstLoading) pullRequested = false
        }
        androidx.compose.material3.pulltorefresh.PullToRefreshBox(
            isRefreshing = pullRequested && state.isFirstLoading,
            onRefresh = {
                pullRequested = true
                viewModel.onPullRefresh()
            },
            modifier = Modifier.fillMaxSize(),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                SearchBarRow(
                    searchText = state.searchText,
                    onSearchTextChange = viewModel::onSearchTextChange,
                    onSearchSubmit = viewModel::onSearchSubmit,
                    onSearchFocusChange = viewModel::onSearchFocusChange,
                    onOpenFilters = { showFilters = true },
                    filtersActive = state.filtersActive,
                    showFilters = !albumMode,
                )

                if (state.mode == BrowseMode.GRID && state.scopeTitle != null) {
                    val scopeTitle = state.scopeTitle
                    if (scopeTitle != null) {
                        ScopeChipRow(
                            title = scopeTitle,
                            onClose = viewModel::onBackToSections,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 4.dp),
                        )
                    }
                }

                if (state.showSourceFailureChip) {
                    SourceFailureChip(
                        failures = state.sourceFailures,
                        onRetry = viewModel::onRetrySearch,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 4.dp),
                    )
                }

                SharedElementViewport {
                    when {
                        state.isFirstLoading -> FullScreenLoading()
                        state.showApiKeyPrompt ->
                            ApiKeyPrompt(
                                onShowAllSources = { viewModel.onSourceSelected(null) },
                                onOpenExtensions = onOpenExtensions,
                            )

                        state.showNoSources ->
                            NoSources(
                                hasLoadFailures = state.loadFailures.isNotEmpty(),
                                onOpenExtensions = onOpenExtensions,
                            )

                        state.mode == BrowseMode.ALBUMS ->
                            AlbumsHome(
                                scope = state.albumScope,
                                content = state.albumContent,
                                gridColumns = state.gridColumns,
                                gridWidth = gridWidth,
                                onAlbumClick = viewModel::onAlbumSelected,
                                onWallpaperClick = onWallpaperClick,
                                onBack = { viewModel.onAlbumBack() },
                                onRetry = viewModel::onRetry,
                                onOpenSite = onOpenSite,
                                favoriteKeys = state.favoriteKeys,
                                downloadedKeys = state.downloadedKeys,
                                onToggleFavorite = viewModel::onToggleFavorite,
                                onShareLink = { wallpaper -> shareWallpaperLink(context, wallpaper) },
                            )

                        state.mode == BrowseMode.SECTIONS && state.sections.isNotEmpty() ->
                            SectionsHome(
                                sections = state.sections,
                                recentlyApplied = state.recentlyApplied,
                                tabs = state.homeTabs,
                                selectedTab = state.selectedHomeTab,
                                gridColumns = state.gridColumns,
                                gridWidth = gridWidth,
                                onTabSelected = viewModel::onHomeTabSelected,
                                activeGridState = homeGridState,
                                onWallpaperClick = onWallpaperClick,
                                onLoadMoreSection = viewModel::loadMoreSection,
                                onOpenSite = onOpenSite,
                                favoriteKeys = state.favoriteKeys,
                                downloadedKeys = state.downloadedKeys,
                                onToggleFavorite = viewModel::onToggleFavorite,
                                onShareLink = { wallpaper -> shareWallpaperLink(context, wallpaper) },
                            )

                        state.showFullscreenError ->
                            FullScreenError(
                                error = state.error!!,
                                challengeUrl = state.errorChallengeUrl,
                                onRetry = viewModel::onRetry,
                                onOpenSite = onOpenSite,
                            )

                        state.wallpapers.isEmpty() ->
                            EmptyResults(
                                onTryAllSources =
                                    if (state.showTryAllSourcesCta) {
                                        { viewModel.onSourceSelected(null) }
                                    } else {
                                        null
                                    },
                            )

                        else ->
                            BrowseGrid(
                                state = state,
                                gridState = gridState,
                                gridWidth = gridWidth,
                                onWallpaperClick = onWallpaperClick,
                                onLoadMore = viewModel::loadMore,
                                onOpenSite = onOpenSite,
                                onToggleFavorite = viewModel::onToggleFavorite,
                                onShareLink = { wallpaper -> shareWallpaperLink(context, wallpaper) },
                            )
                    }
                }
            }
        }

        // The search panel (v1.0.9), CloudStream's search fragment condensed
        // into a dropdown: tag chips while typing, history while empty. It
        // only renders when it has something to offer — a hollow panel is
        // noise, not guidance. Since v1.0.19 the chips also survive the
        // search-as-you-type commit: the session ends on submit or focus
        // loss, and a tap anywhere below the field dismisses both.
        val historyMatches =
            remember(state.history, state.searchText) {
                if (state.searchText.isBlank()) {
                    state.history
                } else {
                    state.history.filter { it.contains(state.searchText, ignoreCase = true) }
                }
            }
        AnimatedVisibility(
            visible =
                state.showSearchPanel &&
                    (state.suggestions.isNotEmpty() || state.suggestLoading || historyMatches.isNotEmpty()),
            enter = fadeIn(tween(150)) + slideInVertically(tween(200)) { -it / 4 },
            exit = fadeOut(tween(120)) + slideOutVertically(tween(160)) { -it / 4 },
            modifier = Modifier.align(Alignment.TopStart),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Tap-away dismissal: dropping the field focus closes the
                // panel and, with it, the keyboard. The scrim sits below
                // the search bar so refining the text stays possible.
                Box(
                    modifier =
                        Modifier
                            .padding(top = 72.dp)
                            .fillMaxSize()
                            .pointerInput(Unit) { detectTapGestures { focusManager.clearFocus() } },
                )
                SearchPanel(
                    suggestions = state.suggestions,
                    historyRows = historyMatches,
                    suggestLoading = state.suggestLoading,
                    onSuggestionSelected = viewModel::onSuggestionSelected,
                    onHistorySelected = viewModel::onHistorySelected,
                    onClearHistory = { showClearHistoryDialog = true },
                    modifier = Modifier.padding(top = 72.dp, start = 16.dp, end = 16.dp),
                )
            }
        }

        // The CloudStream home FAB: names the active source, opens the
        // switcher sheet. Appears as soon as one usable source exists.
        if (state.sourceBar.isNotEmpty()) {
            SourceFab(
                text =
                    state.sourceBar.firstOrNull { it.id == state.selectedSourceId }?.name
                        ?: stringResource(R.string.browse_source_all),
                expanded = fabExpanded,
                onClick = { showSourceSheet = true },
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
            )
        }

        // The album paradigm's category sidebar (v1.1.0): the edge handle
        // floats on the right whenever the album UI is showing, and the
        // Realme-style panel carries the source's own categories — icon
        // circles with their names underneath.
        if (albumMode && !state.showApiKeyPrompt) {
            CategorySidebarHandle(
                onClick = { sidebarOpen = true },
                modifier = Modifier.align(Alignment.CenterEnd),
            )
            CategorySidebar(
                expanded = sidebarOpen,
                entries =
                    state.categories.map { category ->
                        CategorySidebarEntry(
                            id = category.id,
                            label = category.name,
                            iconEmoji = category.iconEmoji,
                        )
                    },
                selectedCategoryId = (state.albumScope as? AlbumScope.Category)?.category?.id,
                onCategorySelected = { category ->
                    sidebarOpen = false
                    state.categories
                        .firstOrNull { it.id == category.id }
                        ?.let(viewModel::onCategorySelected)
                },
                onDismissRequest = { sidebarOpen = false },
            )
        }
    }

    if (showSourceSheet) {
        SourceSheet(
            sources = state.sourceBar,
            selectedSourceId = state.selectedSourceId,
            onSourceSelected = viewModel::onSourceSelected,
            onOpenExtensions = {
                showSourceSheet = false
                onOpenExtensions()
            },
            onDismiss = { showSourceSheet = false },
        )
    }

    // The album scope stack unwinds on the system back (v1.1.0): an
    // album returns to its category, a category or search to Home, and
    // Home itself lets the back leave the screen. The sidebar closes
    // first when it is open — registered after the scope handler so it
    // wins the gesture.
    BackHandler(enabled = albumMode && state.albumScope !is AlbumScope.Home) {
        viewModel.onAlbumBack()
    }
    BackHandler(enabled = albumMode && sidebarOpen) {
        sidebarOpen = false
    }

    if (showClearHistoryDialog) {
        AlertDialog(
            onDismissRequest = { showClearHistoryDialog = false },
            title = { Text(stringResource(R.string.browse_history_clear_title)) },
            text = { Text(stringResource(R.string.browse_history_clear_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearHistoryDialog = false
                        viewModel.onClearHistory()
                    },
                ) {
                    Text(stringResource(R.string.browse_history_clear_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearHistoryDialog = false }) {
                    Text(stringResource(R.string.browse_history_clear_dismiss))
                }
            },
        )
    }

    if (showFilters) {
        FilterSheet(
            query = state.query,
            sfwOnly = state.sfwOnly,
            onApply = viewModel::onQueryChange,
            onDismiss = { showFilters = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchBarRow(
    searchText: String,
    onSearchTextChange: (String) -> Unit,
    onSearchSubmit: () -> Unit,
    onSearchFocusChange: (Boolean) -> Unit,
    onOpenFilters: () -> Unit,
    filtersActive: Boolean,
    modifier: Modifier = Modifier,
    showFilters: Boolean = true,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        OutlinedTextField(
            value = searchText,
            onValueChange = onSearchTextChange,
            placeholder = { Text(stringResource(R.string.browse_search_hint)) },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = {
                if (searchText.isNotEmpty()) {
                    IconButton(onClick = { onSearchTextChange("") }) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.browse_clear_search),
                        )
                    }
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSearchSubmit() }),
            singleLine = true,
            shape = CircleShape,
            modifier =
                Modifier
                    .weight(1f)
                    .testTag("browse:search")
                    .onFocusChanged { onSearchFocusChange(it.isFocused) },
        )
        // The album paradigm has no host-vocabulary filters — its sources
        // organize through their own categories, so the sheet stays shut
        // and the Tune action hides (v1.1.0).
        if (showFilters) {
            BadgedBox(
                badge = {
                    if (filtersActive) {
                        Badge()
                    }
                },
            ) {
                IconButton(onClick = onOpenFilters) {
                    Icon(
                        Icons.Rounded.Tune,
                        contentDescription = stringResource(R.string.browse_open_filters),
                    )
                }
            }
        }
    }
}

/**
 * The See-all scope chip: names the section the grid is scoped to and is
 * the way back to the sectioned home.
 */
@Composable
private fun ScopeChipRow(
    title: String,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier) {
        InputChip(
            selected = true,
            onClick = onClose,
            label = {
                Text(
                    text = title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            trailingIcon = {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.browse_scope_close),
                    modifier = Modifier.size(18.dp),
                )
            },
            modifier = Modifier.testTag("browse:scope-chip"),
        )
    }
}

/**
 * The search panel (v1.0.9), CloudStream's search fragment condensed into
 * a dropdown: tag chips while typing (from TAGS-capable sources, never a
 * third-party suggest service) and the persisted history while the field
 * is empty, with clear-all behind a confirmation — history is data, not
 * decoration. While the tags are in flight (v1.0.19) a light progress row
 * holds the slot so the panel never flashes hollow. Rendered only when it
 * has something to offer.
 */
@Composable
private fun SearchPanel(
    suggestions: List<String>,
    historyRows: List<String>,
    suggestLoading: Boolean,
    onSuggestionSelected: (String) -> Unit,
    onHistorySelected: (String) -> Unit,
    onClearHistory: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        tonalElevation = 6.dp,
        shadowElevation = 6.dp,
        modifier = modifier.fillMaxWidth().testTag("browse:search-panel"),
    ) {
        Column(
            modifier =
                Modifier
                    .heightIn(max = 328.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 8.dp),
        ) {
            if (suggestions.isEmpty() && suggestLoading) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = stringResource(R.string.browse_suggestions_loading),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (suggestions.isNotEmpty()) {
                PanelHeader(text = stringResource(R.string.browse_suggestions_title))
                SuggestionChipRow(
                    suggestions = suggestions,
                    onSuggestionSelected = onSuggestionSelected,
                )
            }
            if (historyRows.isNotEmpty()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.browse_history_title),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onClearHistory) {
                        Text(stringResource(R.string.browse_history_clear))
                    }
                }
                historyRows.forEach { entry ->
                    HistoryRow(
                        query = entry,
                        onHistorySelected = onHistorySelected,
                    )
                }
            }
        }
    }
}

@Composable
private fun PanelHeader(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(start = 16.dp, top = 8.dp, end = 16.dp),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SuggestionChipRow(
    suggestions: List<String>,
    onSuggestionSelected: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        suggestions.forEach { tag ->
            AssistChip(
                onClick = { onSuggestionSelected(tag) },
                label = { Text(tag) },
                modifier = Modifier.testTag("browse:suggestion"),
            )
        }
    }
}

@Composable
private fun HistoryRow(
    query: String,
    onHistorySelected: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            modifier
                .fillMaxWidth()
                .clickable { onHistorySelected(query) }
                .heightIn(min = 44.dp)
                .padding(horizontal = 16.dp, vertical = 2.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.History,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = query,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 12.dp),
        )
    }
}

/**
 * The merged-search failure summary (v1.0.9): some sources failed while
 * the survivors still show. One line that names the damage and offers
 * the retry — honest taxonomy instead of a silent skip.
 */
@Composable
private fun SourceFailureChip(
    failures: List<FailedSource>,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = modifier.testTag("browse:source-failures"),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = pluralStringResource(R.plurals.browse_source_failures, failures.size, failures.size),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
            TextButton(onClick = onRetry) {
                Text(stringResource(R.string.browse_retry))
            }
        }
    }
}

/**
 * The CloudStream home "Source" button: an extended FAB pinned to the
 * feed's bottom corner that names the active source and opens the source
 * sheet. Scrolling down the feed shrinks it to its icon; scrolling up
 * extends it again.
 */
@Composable
private fun SourceFab(
    text: String,
    expanded: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ExtendedFloatingActionButton(
        text = {
            Text(
                text = text,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        icon = {
            Icon(imageVector = Icons.Rounded.FilterList, contentDescription = null)
        },
        onClick = onClick,
        expanded = expanded,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = modifier.testTag("browse:source-fab"),
    )
}

/**
 * The source switcher sheet, modeled on CloudStream's provider picker: a
 * single-choice list — "All sources", then every installed source sorted
 * alphabetically — where tapping an entry applies it immediately and
 * dismisses the sheet. The active entry carries a check mark and the
 * source color; sources still missing their API key show a key hint.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SourceSheet(
    sources: List<BrowseSource>,
    selectedSourceId: String?,
    onSourceSelected: (String?) -> Unit,
    onOpenExtensions: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        modifier = modifier.testTag("browse:source-sheet"),
    ) {
        // CloudStream sorts its provider list alphabetically in the sheet.
        val sorted = remember(sources) { sources.sortedBy { it.name.lowercase() } }

        Column(
            modifier =
                Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp),
        ) {
            SourceSheetRow(
                label = stringResource(R.string.browse_source_all),
                selected = selectedSourceId == null,
                onClick = {
                    onSourceSelected(null)
                    onDismiss()
                },
                modifier = Modifier.testTag("browse:source:all"),
            )
            sorted.forEach { source ->
                SourceSheetRow(
                    label = source.name,
                    selected = selectedSourceId == source.id,
                    needsApiKey = source.needsApiKey,
                    onClick = {
                        onSourceSelected(source.id)
                        onDismiss()
                    },
                    modifier = Modifier.testTag("browse:source:${source.id}"),
                )
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            // CloudStream ends its picker with per-provider actions; the
            // Cloudimage equivalent is the jump to extension management.
            SourceSheetRow(
                label = stringResource(R.string.browse_source_manage),
                selected = false,
                leadingIcon = Icons.Rounded.Extension,
                onClick = onOpenExtensions,
                modifier = Modifier.testTag("browse:source:manage"),
            )
        }
    }
}

/** One sheet entry: a bold label, a check mark when active, a key hint. */
@Composable
private fun SourceSheetRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    needsApiKey: Boolean = false,
    leadingIcon: ImageVector? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .heightIn(min = 52.dp)
                .padding(horizontal = 24.dp, vertical = 6.dp),
    ) {
        // The leading slot keeps every label aligned whether or not the
        // row is checked or iconed.
        Box(modifier = Modifier.size(28.dp), contentAlignment = Alignment.Center) {
            when {
                selected ->
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )

                leadingIcon != null ->
                    Icon(
                        imageVector = leadingIcon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Bold,
            color =
                if (selected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (needsApiKey) {
            Icon(
                imageVector = Icons.Rounded.Key,
                contentDescription = stringResource(R.string.browse_source_needs_key),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun BrowseGrid(
    state: BrowseUiState,
    gridState: LazyStaggeredGridState,
    gridWidth: Dp,
    onWallpaperClick: (wallpapers: List<Wallpaper>, index: Int) -> Unit,
    onLoadMore: () -> Unit,
    onOpenSite: (String) -> Unit,
    // UI-audit R13: the card badges' and menu's wiring.
    onToggleFavorite: (Wallpaper) -> Unit,
    onShareLink: (Wallpaper) -> Unit,
    modifier: Modifier = Modifier,
) {
    // True once the user scrolls within eight items of the end. Reading
    // layoutInfo through derivedStateOf keeps recompositions cheap.
    val closeToTheEnd by remember {
        derivedStateOf {
            val info = gridState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            info.totalItemsCount > 0 && lastVisible >= info.totalItemsCount - PREFETCH_BUFFER
        }
    }

    // Re-check after every successful append too: a short first page may
    // already sit inside the prefetch window without further scrolling.
    LaunchedEffect(closeToTheEnd) {
        if (closeToTheEnd) onLoadMore()
    }
    LaunchedEffect(state.wallpapers.size) {
        if (closeToTheEnd) onLoadMore()
    }

    // In the merged feed every card carries its provider's name —
    // CloudStream's per-result apiName analog — so provenance stays
    // visible wherever the rows interleave. Pinned and scoped grids
    // name their source at the top instead.
    val providerNames =
        remember(state.sources) {
            state.sources.orEmpty().associate { it.id to it.name }
        }
    val showProviderLabels = state.scopeSourceId == null && state.selectedSourceId == null

    LazyVerticalStaggeredGrid(
        // UI-audit R14: the density setting, adaptive — the phone count is
        // the user's choice; a tablet or foldable adds columns at the same
        // cell size instead of stretching the phone's two.
        columns = StaggeredGridCells.Fixed(AdaptiveGridColumns.columnsFor(gridWidth, state.gridColumns)),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalItemSpacing = 12.dp,
        state = gridState,
        modifier = modifier.fillMaxSize().testTag("browse:grid"),
    ) {
        items(
            count = state.wallpapers.size,
            key = { index -> "${state.wallpapers[index].providerId}:${state.wallpapers[index].id}" },
        ) { index ->
            val wallpaper = state.wallpapers[index]
            // UI-audit R13: the card shows its own state (favourite heart,
            // downloaded check) and a long-press menu with the two actions
            // that never needed the viewer: favourite and share-the-link.
            // UI-audit R17: items glide to their place — new results land
            // with a fade instead of popping the grid.
            WallpaperCard(
                modifier = Modifier.animateItem(),
                wallpaper = wallpaper,
                onClick = { onWallpaperClick(state.wallpapers, index) },
                providerLabel =
                    if (showProviderLabels) {
                        providerNames[wallpaper.providerId] ?: wallpaper.providerId.substringAfterLast('.')
                    } else {
                        null
                    },
                isFavorite = "${wallpaper.providerId}:${wallpaper.id}" in state.favoriteKeys,
                isDownloaded = "${wallpaper.providerId}:${wallpaper.id}" in state.downloadedKeys,
                cardActions =
                    WallpaperCardActions(
                        onToggleFavorite = { onToggleFavorite(wallpaper) },
                        onShare = { onShareLink(wallpaper) },
                    ),
            )
        }

        if (state.isLoadingMore || state.error != null) {
            item(span = StaggeredGridItemSpan.FullLine, key = "footer") {
                BrowseGridFooter(
                    isLoadingMore = state.isLoadingMore,
                    endReached = state.endReached,
                    error = state.error,
                    challengeUrl = state.errorChallengeUrl,
                    onRetry = onLoadMore,
                    onOpenSite = onOpenSite,
                )
            }
        }
    }
}

/**
 * UI-audit R12: the merged feed's footer is the shared [GridFooter] in
 * this module's words, now with the closing line (F22); the raw error
 * detail is gone from the UI (F21).
 */
@Composable
private fun BrowseGridFooter(
    isLoadingMore: Boolean,
    endReached: Boolean,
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

@Composable
private fun FullScreenLoading(modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(modifier = Modifier.size(48.dp))
    }
}

/**
 * UI-audit R12: the full-screen error is the shared
 * [CloudimageErrorState] — CloudOff instead of the raw "!" glyph
 * (F20), the mapped sentence instead of the raw detail (F21), and the
 * Cloudflare dead end's exit (v1.2.19) kept.
 */
@Composable
private fun FullScreenError(
    error: BrowseError,
    challengeUrl: String?,
    onRetry: () -> Unit,
    onOpenSite: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    CloudimageErrorState(
        title = stringResource(R.string.browse_error_title),
        message = error.message(),
        retryLabel = stringResource(R.string.browse_retry),
        openSiteLabel = if (challengeUrl != null) stringResource(R.string.browse_error_open_site) else null,
        onOpenSite = if (challengeUrl != null) ({ onOpenSite(challengeUrl) }) else null,
        onRetry = onRetry,
        modifier = modifier,
    )
}

@Composable
private fun EmptyResults(
    onTryAllSources: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.fillMaxSize().padding(32.dp).testTag("browse:empty"),
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(56.dp),
        )
        Text(
            text = stringResource(R.string.browse_empty_results_title),
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            text = stringResource(R.string.browse_empty_results_body),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        // A pinned search with nothing to show offers the merged feed as
        // the next move (v1.0.9) — maybe the other sources have it.
        if (onTryAllSources != null) {
            FilledTonalButton(
                onClick = onTryAllSources,
                modifier = Modifier.padding(top = 8.dp).testTag("browse:try-all-sources"),
            ) {
                Text(stringResource(R.string.browse_try_all_sources))
            }
        }
    }
}

@Composable
private fun NoSources(
    hasLoadFailures: Boolean,
    onOpenExtensions: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.fillMaxSize().padding(32.dp).testTag("browse:no-sources"),
    ) {
        Icon(
            imageVector = Icons.Rounded.Extension,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(56.dp),
        )
        if (hasLoadFailures) {
            // v1.2.15: extensions ARE installed but none could be loaded on
            // this device — the honest message points at the per-source
            // reasons instead of advising an install that already happened.
            Text(
                text = stringResource(R.string.browse_no_sources_failed_title),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = stringResource(R.string.browse_no_sources_failed_body),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FilledTonalButton(onClick = onOpenExtensions) {
                Text(stringResource(R.string.browse_no_sources_open_extensions))
            }
        } else {
            Text(
                text = stringResource(R.string.browse_no_sources_title),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = stringResource(R.string.browse_no_sources_body),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            // UI-audit R03: the failure branch above already had its way
            // out; the plain first-run branch gets the same one — an
            // empty screen is never a dead end.
            FilledTonalButton(onClick = onOpenExtensions) {
                Text(stringResource(R.string.browse_no_sources_open_extensions))
            }
        }
    }
}

@Composable
private fun ApiKeyPrompt(
    onShowAllSources: () -> Unit,
    onOpenExtensions: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.fillMaxSize().padding(32.dp).testTag("browse:api-key-prompt"),
    ) {
        Icon(
            imageVector = Icons.Rounded.Key,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(56.dp),
        )
        Text(
            text = stringResource(R.string.browse_api_key_title),
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            text = stringResource(R.string.browse_api_key_body),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(top = 8.dp),
        ) {
            FilledTonalButton(onClick = onOpenExtensions) {
                Text(stringResource(R.string.browse_api_key_open_extensions))
            }
            TextButton(onClick = onShowAllSources) {
                Text(stringResource(R.string.browse_api_key_show_all))
            }
        }
    }
}

/**
 * UI-audit R13: the card menu's share — a plain text link, the system's
 * own chooser, no file to stage (the viewer's share keeps the
 * full-resolution file pipeline; a grid card has nothing better than
 * the URL it came from).
 */
private fun shareWallpaperLink(
    context: android.content.Context,
    wallpaper: Wallpaper,
) {
    val url = wallpaper.fullUrl.ifBlank { wallpaper.thumbUrl }
    if (url.isBlank()) return
    val intent =
        Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, url)
        }
    context.startActivity(Intent.createChooser(intent, null))
}

private const val PREFETCH_BUFFER = 8
