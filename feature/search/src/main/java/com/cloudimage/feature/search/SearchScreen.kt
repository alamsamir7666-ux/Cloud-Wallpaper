package com.cloudimage.feature.search

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.ImageNotSupported
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cloudimage.core.data.navigation.TabReselectionSignal
import com.cloudimage.core.designsystem.AdaptiveGridColumns
import com.cloudimage.core.designsystem.CloudimageErrorState
import com.cloudimage.core.designsystem.GridFooter
import com.cloudimage.core.designsystem.SharedElementViewport
import com.cloudimage.core.designsystem.WallpaperCard
import com.cloudimage.core.model.Wallpaper
import com.cloudimage.core.search.ImageSearchError
import com.cloudimage.core.search.SearchAspect
import com.cloudimage.core.search.SearchSizeTier
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter

/**
 * UI-audit R16 — one search, two engines behind it.
 *
 * A field with a scope switch (WEB / SOURCES), the aspect chip row
 * beside the size tiers, history per scope, and results that stay: a
 * new run of the same scope keeps the old grid on screen under a
 * "reloading" flag instead of the blank spinner F28 measured. Tapping a
 * result hands the whole result list to the fullscreen viewer, so
 * preview, download, apply and share behave exactly like every other
 * wallpaper in the app.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    onWallpaperClick: (wallpapers: List<Wallpaper>, index: Int) -> Unit,
    // UI-audit R08: a tag tapped in the viewer's info sheet lands here
    // as an already-committed search.
    initialQuery: String? = null,
    // UI-audit R15: a re-tap of the Search tab scrolls the results (or
    // the history list) back to its top.
    reselectSignal: TabReselectionSignal? = null,
    modifier: Modifier = Modifier,
    viewModel: SearchViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val focusManager = LocalFocusManager.current
    var showClearHistoryDialog by remember { mutableStateOf(false) }
    val gridState = rememberLazyStaggeredGridState()
    val historyState = rememberLazyListState()

    // A re-tap of the Search tab: whichever list is showing goes home. The
    // isIdle flag rides the key so the effect restarts when the screen
    // flips between the history list and the results grid.
    LaunchedEffect(reselectSignal, state.isIdle) {
        val signal = reselectSignal ?: return@LaunchedEffect
        signal.ticks
            .filter { it.isFor(SearchDestination.route) }
            .collect {
                if (state.isIdle) {
                    historyState.animateScrollToItem(0)
                } else {
                    gridState.animateScrollToItem(0)
                }
            }
    }

    // A deep-linked query (info-sheet tag) runs the moment the screen
    // composes, once — arriving with results beats arriving with a
    // filled field the user still has to submit.
    LaunchedEffect(initialQuery) {
        if (!initialQuery.isNullOrBlank()) viewModel.onSuggestionSelected(initialQuery)
    }

    BoxWithConstraints(
        modifier =
            modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding(),
    ) {
        // UI-audit R14: the window width the results grid sizes its columns
        // by — the setting is exact on a phone, and wider windows add
        // reference cells instead of stretching the cards.
        val gridWidth = maxWidth
        Column(modifier = Modifier.fillMaxSize()) {
            SearchFieldRow(
                text = state.query,
                hint =
                    stringResource(
                        if (state.scope == SearchViewModel.SearchScope.WEB) {
                            R.string.search_hint
                        } else {
                            R.string.search_hint_sources
                        },
                    ),
                onTextChange = viewModel::onQueryChange,
                onSubmit = {
                    viewModel.onSearchSubmit()
                    focusManager.clearFocus()
                },
            )

            // UI-audit R16: the scope switch — the same field, pointed at
            // the web or at the installed sources.
            ScopeSwitchRow(
                selected = state.scope,
                onSelect = viewModel::onScopeSelected,
            )

            // R16: the aspect chips — both scopes verify the shape. The
            // size tiers stay WEB-only: the sources' hosts have no such
            // vocabulary, and a chip that lied would break the one model
            // the audit unified.
            AspectTierRow(
                selected = state.aspect,
                onSelect = viewModel::onAspectSelected,
            )

            if (state.scope == SearchViewModel.SearchScope.WEB) {
                SizeTierRow(
                    selected = state.sizeTier,
                    onSelect = viewModel::onSizeTierSelected,
                )
            }

            // UI-audit R17: pull-to-refresh — a pull on the results re-runs
            // the active query (R16's keep-results discipline means the
            // old grid stays on screen while the new one flies). The
            // spin rides a local pull flag: isFirstLoading alone would
            // spin the indicator on every fresh search too.
            var pullRequested by remember { mutableStateOf(false) }
            LaunchedEffect(state.isFirstLoading) {
                if (!state.isFirstLoading) pullRequested = false
            }
            SharedElementViewport {
                androidx.compose.material3.pulltorefresh.PullToRefreshBox(
                    isRefreshing = pullRequested && state.isFirstLoading,
                    onRefresh = {
                        if (state.activeQuery != null) {
                            pullRequested = true
                            viewModel.onRetry()
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                ) {
                    when {
                        state.isFirstLoading && state.results.isEmpty() -> FullScreenLoading(scope = state.scope)

                        state.isIdle ->
                            IdleScreen(
                                scope = state.scope,
                                history = state.history,
                                historyState = historyState,
                                onHistorySelected = viewModel::onSuggestionSelected,
                                onClearHistory = { showClearHistoryDialog = true },
                            )

                        state.error != null && state.results.isEmpty() ->
                            FullScreenError(
                                error = state.error!!,
                                onRetry = viewModel::onRetry,
                            )

                        state.showEmptyState -> EmptyResults()

                        else ->
                            ResultsGrid(
                                state = state,
                                gridState = gridState,
                                gridWidth = gridWidth,
                                onWallpaperClick = onWallpaperClick,
                                onLoadMore = viewModel::loadMore,
                            )
                    }
                }
            }
        }

        if (showClearHistoryDialog) {
            ClearHistoryDialog(
                onConfirm = {
                    viewModel.onClearHistory()
                    showClearHistoryDialog = false
                },
                onDismiss = { showClearHistoryDialog = false },
            )
        }
    }
}

@Composable
private fun SearchFieldRow(
    text: String,
    hint: String,
    onTextChange: (String) -> Unit,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value = text,
        onValueChange = onTextChange,
        placeholder = { Text(hint) },
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
        trailingIcon = {
            if (text.isNotEmpty()) {
                IconButton(onClick = { onTextChange("") }) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.search_clear_query),
                    )
                }
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
        singleLine = true,
        shape = CircleShape,
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .testTag("search:field"),
    )
}

/**
 * UI-audit R16: the scope switch. Two full-width slots (48 dp minimum
 * height each, the house touch size), never a dropdown — a switch the
 * user can see both states of is a model they can hold in one glance.
 */
@Composable
private fun ScopeSwitchRow(
    selected: SearchViewModel.SearchScope,
    onSelect: (SearchViewModel.SearchScope) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        ScopeChip(
            selected = selected == SearchViewModel.SearchScope.WEB,
            label = stringResource(R.string.search_scope_web),
            description = stringResource(R.string.search_scope_web_description),
            icon = Icons.Rounded.Language,
            onClick = { onSelect(SearchViewModel.SearchScope.WEB) },
            modifier = Modifier.weight(1f).testTag("search:scope-web"),
        )
        ScopeChip(
            selected = selected == SearchViewModel.SearchScope.SOURCES,
            label = stringResource(R.string.search_scope_sources),
            description = stringResource(R.string.search_scope_sources_description),
            icon = Icons.Rounded.Search,
            onClick = { onSelect(SearchViewModel.SearchScope.SOURCES) },
            modifier = Modifier.weight(1f).testTag("search:scope-sources"),
        )
    }
}

@Composable
private fun ScopeChip(
    selected: Boolean,
    label: String,
    description: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp)) },
        label = { Text(label) },
        modifier =
            modifier
                .heightIn(min = 48.dp)
                .semantics { contentDescription = description },
    )
}

/**
 * UI-audit R16: the aspect chip row — the shape filter the audit put
 * beside the size tiers ("results that match the shape of the screen").
 */
@Composable
private fun AspectTierRow(
    selected: SearchAspect,
    onSelect: (SearchAspect) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier =
            modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        SearchAspect.entries.forEach { aspect ->
            FilterChip(
                selected = aspect == selected,
                onClick = { onSelect(aspect) },
                label = { Text(stringResource(aspect.labelRes())) },
            )
        }
    }
}

/**
 * The size-tier chip row — the web engine's own filter. Picking a tier
 * re-runs the active search immediately.
 */
@Composable
private fun SizeTierRow(
    selected: SearchSizeTier,
    onSelect: (SearchSizeTier) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier =
            modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        val tiers = SearchSizeTier.entries
        tiers.forEach { tier ->
            FilterChip(
                selected = tier == selected,
                onClick = { onSelect(tier) },
                label = { Text(stringResource(tier.labelRes())) },
            )
        }
    }
}

/** The idle screen: history when there is any, an invitation when there is none. */
@Composable
private fun IdleScreen(
    scope: SearchViewModel.SearchScope,
    history: List<String>,
    historyState: LazyListState,
    onHistorySelected: (String) -> Unit,
    onClearHistory: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (history.isEmpty()) {
        MessagePane(
            icon = if (scope == SearchViewModel.SearchScope.WEB) Icons.Rounded.Language else Icons.Rounded.Search,
            title =
                stringResource(
                    if (scope == SearchViewModel.SearchScope.WEB) {
                        R.string.search_idle_title
                    } else {
                        R.string.search_idle_sources_title
                    },
                ),
            message =
                stringResource(
                    if (scope == SearchViewModel.SearchScope.WEB) {
                        R.string.search_idle_message
                    } else {
                        R.string.search_idle_sources_message
                    },
                ),
            modifier = modifier,
        )
        return
    }

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Text(
                text = stringResource(R.string.search_history_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onClearHistory) {
                Icon(
                    Icons.Rounded.Delete,
                    contentDescription = stringResource(R.string.search_history_clear),
                )
            }
        }
        LazyColumn(
            state = historyState,
            contentPadding = PaddingValues(bottom = 24.dp),
            modifier =
                Modifier
                    .fillMaxSize()
                    .testTag("search:history"),
        ) {
            items(history) { entry ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .clickable { onHistorySelected(entry) }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    Icon(
                        Icons.Rounded.History,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = entry,
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun ResultsGrid(
    state: SearchViewModel.SearchUiState,
    gridState: androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState,
    gridWidth: Dp,
    onWallpaperClick: (wallpapers: List<Wallpaper>, index: Int) -> Unit,
    onLoadMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // True once the user scrolls within eight items of the end — the same
    // prefetch contract as the browse feed.
    val closeToTheEnd by remember {
        derivedStateOf {
            val info = gridState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            info.totalItemsCount > 0 && lastVisible >= info.totalItemsCount - PREFETCH_BUFFER
        }
    }
    LaunchedEffect(closeToTheEnd) {
        if (closeToTheEnd) onLoadMore()
    }
    LaunchedEffect(state.results.size) {
        if (closeToTheEnd) onLoadMore()
    }

    Box(modifier = modifier.fillMaxSize()) {
        LazyVerticalStaggeredGrid(
            // UI-audit R14: adaptive — the density setting, exact at the 360 dp
            // phone, gaining columns on wider windows.
            columns = StaggeredGridCells.Fixed(AdaptiveGridColumns.columnsFor(gridWidth, state.gridColumns)),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalItemSpacing = 12.dp,
            state = gridState,
            modifier =
                Modifier
                    .fillMaxSize()
                    .testTag("search:grid"),
        ) {
            items(
                count = state.results.size,
                key = { index -> "${state.results[index].providerId}:${state.results[index].id}" },
            ) { index ->
                val wallpaper = state.results[index]
                // UI-audit R17: items glide to their place — new results
                // land with a fade instead of popping the grid.
                WallpaperCard(
                    modifier = Modifier.animateItem(),
                    wallpaper = wallpaper,
                    onClick = { onWallpaperClick(state.results, index) },
                    // Google-Images-style provenance: every card names the site it
                    // came from, so the grid reads as the web, not as one source.
                    providerLabel = wallpaper.title,
                    // Google-Images-style dimensions: the true pixel size a card
                    // could state — unknown sizes stay silent rather than guess.
                    dimensionLabel = wallpaper.dimensionsLabel(),
                )
            }

            if (state.isLoadingMore || (state.error != null && state.results.isNotEmpty())) {
                item(span = StaggeredGridItemSpan.FullLine, key = "footer") {
                    SearchGridFooter(
                        isLoadingMore = state.isLoadingMore,
                        error = state.error,
                        onRetry = onLoadMore,
                    )
                }
            }
        }

        // R16 "results that stay" (F28): while a new query replaces the
        // kept grid, a small centered flag says so — never the blank
        // full-screen spinner the audit measured between runs.
        if (state.isReloadingWithResults) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceVariant,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                shadowElevation = 4.dp,
                modifier = Modifier.align(Alignment.Center),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text(
                        text = stringResource(R.string.search_reloading_message),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        }
    }
}

/**
 * UI-audit R12: the results grid's footer is the shared
 * [GridFooter] in this module's words; the raw error detail is
 * gone from the UI (F21). Search has no end-of-list line — its pages
 * stop when results run out mid-query — so [endReached] is always
 * false and that branch never renders.
 */
@Composable
private fun SearchGridFooter(
    isLoadingMore: Boolean,
    error: ImageSearchError?,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    GridFooter(
        endReached = false,
        loadingMore = isLoadingMore,
        error = error != null,
        retryLabel = stringResource(R.string.search_retry),
        endReachedText = "",
        errorLabel = error?.message(),
        onRetry = onRetry,
        modifier = modifier,
    )
}

@Composable
private fun FullScreenLoading(
    scope: SearchViewModel.SearchScope,
    modifier: Modifier = Modifier,
) {
    // The backend's real searches routinely take tens of seconds, and a
    // silent spinner reads as broken long before then. After eight
    // seconds, say so — the reference app's lesson, kept. The sources
    // scope gets its own sentence: its engines are local and fast, and
    // "10–30 seconds" would be a lie about them.
    var showSlowHint by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(SLOW_HINT_DELAY_MS)
        showSlowHint = true
    }
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(modifier = Modifier.size(48.dp))
            if (showSlowHint) {
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text =
                        stringResource(
                            if (scope == SearchViewModel.SearchScope.WEB) {
                                R.string.search_slow_hint
                            } else {
                                R.string.search_slow_hint_sources
                            },
                        ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 32.dp),
                )
            }
        }
    }
}

/**
 * UI-audit R12: the shared [CloudimageErrorState]; the raw error detail
 * is gone from the UI (F21) and the slow-search hint stays where it
 * was (in the loading state above).
 */
@Composable
private fun FullScreenError(
    error: ImageSearchError,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    CloudimageErrorState(
        title = stringResource(R.string.search_error_title),
        message = error.message(),
        retryLabel = stringResource(R.string.search_retry),
        onRetry = onRetry,
        modifier = modifier,
    )
}

@Composable
private fun EmptyResults(modifier: Modifier = Modifier) {
    MessagePane(
        icon = Icons.Rounded.ImageNotSupported,
        title = stringResource(R.string.search_empty_title),
        message = stringResource(R.string.search_empty_message),
        modifier = modifier,
    )
}

@Composable
private fun MessagePane(
    icon: ImageVector,
    title: String,
    message: String,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(48.dp),
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun ClearHistoryDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.search_history_clear_title)) },
        text = { Text(stringResource(R.string.search_history_clear_text)) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.search_history_clear_action))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.search_history_clear_dismiss))
            }
        },
    )
}

@Composable
private fun ImageSearchError.message(): String =
    when (this) {
        ImageSearchError.RATE_LIMITED -> stringResource(R.string.search_error_rate_limited)
        ImageSearchError.NETWORK -> stringResource(R.string.search_error_network)
        ImageSearchError.TIMEOUT -> stringResource(R.string.search_error_timeout)
        ImageSearchError.SERVER -> stringResource(R.string.search_error_server)
        ImageSearchError.BAD_RESPONSE -> stringResource(R.string.search_error_bad_response)
    }

@Composable
private fun SearchSizeTier.labelRes(): Int =
    when (this) {
        SearchSizeTier.ANY -> R.string.search_size_any
        SearchSizeTier.HD -> R.string.search_size_hd
        SearchSizeTier.FHD -> R.string.search_size_fhd
        SearchSizeTier.QHD -> R.string.search_size_qhd
        SearchSizeTier.UHD -> R.string.search_size_uhd
    }

@Composable
private fun SearchAspect.labelRes(): Int =
    when (this) {
        SearchAspect.ANY -> R.string.search_aspect_any
        SearchAspect.PORTRAIT -> R.string.search_aspect_portrait
        SearchAspect.SQUARE -> R.string.search_aspect_square
        SearchAspect.LANDSCAPE -> R.string.search_aspect_landscape
    }

private const val PREFETCH_BUFFER = 8
private const val SLOW_HINT_DELAY_MS = 8_000L

/** "1920 × 1080" when the engine could verify the size; null when it could not. */
private fun Wallpaper.dimensionsLabel(): String? {
    val w = width
    val h = height
    return if (w != null && h != null && w > 0 && h > 0) "$w × $h" else null
}
