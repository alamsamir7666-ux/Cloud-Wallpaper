package com.cloudimage.feature.browse

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cloudimage.core.data.repository.SourceAlbum
import com.cloudimage.core.designsystem.AdaptiveGridColumns
import com.cloudimage.core.designsystem.AlbumCard
import com.cloudimage.core.designsystem.CloudimageLoadingPlaceholder
import com.cloudimage.core.designsystem.GridFooter
import com.cloudimage.core.designsystem.SharedElementViewport
import com.cloudimage.core.designsystem.WallpaperCard
import com.cloudimage.core.designsystem.WallpaperCardActions
import com.cloudimage.core.model.Wallpaper

/**
 * The album paradigm's home (v1.1.0) — what the browse screen becomes when
 * the feed is pinned to a source that declares
 * [com.cloudimage.core.data.repository.SourceCapability.ALBUMS].
 *
 * There are no swipeable tabs: a single "Home" header (the source's own
 * homepage albums) is the root of a drill-in stack the Realme-style
 * category sidebar navigates — sidebar → category → album → the ordinary
 * fullscreen viewer. Every level is one complete grid, because
 * album-style sites serve their pages whole; the scope chip above the
 * grid is the way back one level (the system back does the same).
 *
 * Since v1.1.1 each scope level's grid lives in its own saveable slot:
 * drilling into an album swaps the branch below, which would otherwise
 * discard the shelf's LazyGridState — and back would land the user at
 * the top of a list they had scrolled through. Keyed per level, every
 * grid finds its saved scroll position waiting for it, and the viewer
 * round-trip keeps working exactly as before.
 */
@Composable
internal fun AlbumsHome(
    scope: AlbumScope,
    content: AlbumContentState,
    gridColumns: Int,
    // UI-audit R14: the window width — both album grids size their columns
    // adaptively from the setting now, like every other grid in the app.
    gridWidth: Dp,
    onAlbumClick: (SourceAlbum) -> Unit,
    onWallpaperClick: (wallpapers: List<Wallpaper>, index: Int) -> Unit,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onOpenSite: (String) -> Unit,
    // UI-audit R13: the card badges' and menu's wiring.
    favoriteKeys: Set<String>,
    downloadedKeys: Set<String>,
    onToggleFavorite: (Wallpaper) -> Unit,
    onShareLink: (Wallpaper) -> Unit,
    modifier: Modifier = Modifier,
) {
    val stateHolder = rememberSaveableStateHolder()
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .testTag("browse:albums"),
    ) {
        when (scope) {
            is AlbumScope.Home -> AlbumHomeHeader()
            is AlbumScope.Category -> AlbumScopeBar(title = scope.category.name, onBack = onBack)
            is AlbumScope.Album -> AlbumScopeBar(title = scope.album.title, onBack = onBack)
            is AlbumScope.Search ->
                AlbumScopeBar(
                    title = stringResource(R.string.browse_album_search_results, scope.query),
                    onBack = onBack,
                )
        }

        if (scope is AlbumScope.Album) {
            stateHolder.SaveableStateProvider(key = albumScopeStateKey(scope)) {
                SharedElementViewport {
                    AlbumWallpaperGrid(
                        content = content,
                        gridColumns = gridColumns,
                        gridWidth = gridWidth,
                        onWallpaperClick = onWallpaperClick,
                        onRetry = onRetry,
                        onOpenSite = onOpenSite,
                        favoriteKeys = favoriteKeys,
                        downloadedKeys = downloadedKeys,
                        onToggleFavorite = onToggleFavorite,
                        onShareLink = onShareLink,
                    )
                }
            }
        } else {
            stateHolder.SaveableStateProvider(key = albumScopeStateKey(scope)) {
                AlbumGrid(
                    content = content,
                    gridColumns = gridColumns,
                    gridWidth = gridWidth,
                    onAlbumClick = onAlbumClick,
                    onRetry = onRetry,
                    onOpenSite = onOpenSite,
                )
            }
        }
    }
}

/**
 * The saveable slot key of one scope level's grid (v1.1.1): shelves key
 * by what makes them distinct — Home once, each category, each query —
 * and one album's wallpaper grid by the album itself.
 */
private fun albumScopeStateKey(scope: AlbumScope): String =
    when (scope) {
        is AlbumScope.Home -> "albums:home"
        is AlbumScope.Category -> "albums:category:${scope.category.id}"
        is AlbumScope.Search -> "albums:search:${scope.query}"
        is AlbumScope.Album -> "albums:album:${scope.album.sourceId}:${scope.album.id}"
    }

/**
 * The single "Home" tab (v1.1.0) — album-style sources have no swipeable
 * tabs, so this is a label, not a switch: the same pill geometry the tab
 * bar uses, minus the bar.
 */
@Composable
private fun AlbumHomeHeader(modifier: Modifier = Modifier) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp)
                .testTag("browse:album-home-tab"),
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ) {
            Text(
                text = stringResource(R.string.browse_album_home),
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
            )
        }
    }
}

/**
 * The drill-in scope bar (v1.1.0): a chip naming the category, album or
 * search the grid is scoped to, with a back arrow — the album paradigm's
 * equivalent of the flat grid's See-all chip.
 */
@Composable
private fun AlbumScopeBar(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            modifier
                .fillMaxWidth()
                .padding(start = 8.dp, end = 16.dp, top = 4.dp, bottom = 4.dp),
    ) {
        IconButton(onClick = onBack) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = stringResource(R.string.browse_album_scope_close),
            )
        }
        InputChip(
            selected = true,
            onClick = onBack,
            label = {
                Text(
                    text = title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            modifier = Modifier.testTag("browse:album-scope-chip"),
        )
    }
}

/** The album shelf: a uniform grid of album covers, placeholders and all. */
@Composable
private fun AlbumGrid(
    content: AlbumContentState,
    gridColumns: Int,
    gridWidth: Dp,
    onAlbumClick: (SourceAlbum) -> Unit,
    onRetry: () -> Unit,
    onOpenSite: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyVerticalGrid(
        // UI-audit R14: the covers' grid goes adaptive — same rule, same
        // cell size, as the wallpaper grids.
        columns = GridCells.Fixed(AdaptiveGridColumns.columnsFor(gridWidth, gridColumns)),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier =
            modifier
                .fillMaxSize()
                .testTag("browse:album-grid"),
    ) {
        if (content.isLoading && content.albums.isEmpty()) {
            items(count = ALBUM_PLACEHOLDER_COUNT, key = { "placeholder:$it" }) {
                AlbumCardPlaceholder()
            }
        } else {
            items(content.albums, key = { it.sourceId + ":" + it.id }) { album ->
                AlbumCard(
                    title = album.title,
                    coverUrl = album.coverUrl,
                    wallpaperCount = album.wallpaperCount,
                    onClick = { onAlbumClick(album) },
                )
            }

            if (content.error != null) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "error") {
                    AlbumGridFooter(
                        error = content.error,
                        challengeUrl = content.errorChallengeUrl,
                        onRetry = onRetry,
                        onOpenSite = onOpenSite,
                    )
                }
            }

            if (!content.isLoading && content.albums.isEmpty() && content.error == null) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "empty") {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(top = 48.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.browse_album_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

/** One album's wallpapers: the feed's own staggered grid, complete list. */
@Composable
private fun AlbumWallpaperGrid(
    content: AlbumContentState,
    gridColumns: Int,
    gridWidth: Dp,
    onWallpaperClick: (wallpapers: List<Wallpaper>, index: Int) -> Unit,
    onRetry: () -> Unit,
    onOpenSite: (String) -> Unit,
    // UI-audit R13: the card badges' and menu's wiring.
    favoriteKeys: Set<String>,
    downloadedKeys: Set<String>,
    onToggleFavorite: (Wallpaper) -> Unit,
    onShareLink: (Wallpaper) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyVerticalStaggeredGrid(
        // UI-audit R14: the album's wallpaper grid kept a hardcoded two
        // columns while every other grid followed the setting — the same
        // adaptive rule fixes it.
        columns = StaggeredGridCells.Fixed(AdaptiveGridColumns.columnsFor(gridWidth, gridColumns)),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalItemSpacing = 12.dp,
        modifier =
            modifier
                .fillMaxSize()
                .testTag("browse:album-wallpapers"),
    ) {
        if (content.isLoading && content.wallpapers.isEmpty()) {
            items(count = ALBUM_PLACEHOLDER_COUNT, key = { "placeholder:$it" }) { index ->
                WallpaperCardPlaceholder(tall = index % 3 == 0)
            }
        } else {
            items(
                count = content.wallpapers.size,
                key = { index ->
                    "${content.wallpapers[index].providerId}:${content.wallpapers[index].id}"
                },
            ) { index ->
                val wallpaper = content.wallpapers[index]
                // UI-audit R17: items glide to their place — appended pages
                // land with a fade instead of popping the grid.
                WallpaperCard(
                    modifier = Modifier.animateItem(),
                    wallpaper = wallpaper,
                    onClick = { onWallpaperClick(content.wallpapers, index) },
                    isFavorite = "${wallpaper.providerId}:${wallpaper.id}" in favoriteKeys,
                    isDownloaded = "${wallpaper.providerId}:${wallpaper.id}" in downloadedKeys,
                    cardActions =
                        WallpaperCardActions(
                            onToggleFavorite = { onToggleFavorite(wallpaper) },
                            onShare = { onShareLink(wallpaper) },
                        ),
                )
            }

            if (content.error != null) {
                item(span = StaggeredGridItemSpan.FullLine, key = "error") {
                    AlbumGridFooter(
                        error = content.error,
                        challengeUrl = content.errorChallengeUrl,
                        onRetry = onRetry,
                        onOpenSite = onOpenSite,
                    )
                }
            }

            if (!content.isLoading && content.wallpapers.isEmpty() && content.error == null) {
                item(span = StaggeredGridItemSpan.FullLine, key = "empty") {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(top = 48.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.browse_album_empty),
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
 * UI-audit R12: the album grid's footer is the shared [GridFooter]
 * wearing this module's words; the raw error detail is gone from the
 * UI (F21) and the challenge URL keeps its exit.
 */
@Composable
private fun AlbumGridFooter(
    error: BrowseError,
    challengeUrl: String?,
    onRetry: () -> Unit,
    onOpenSite: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    GridFooter(
        endReached = false,
        loadingMore = false,
        error = true,
        retryLabel = stringResource(R.string.browse_retry),
        endReachedText = "",
        errorLabel = error.message(),
        openSiteLabel = if (challengeUrl != null) stringResource(R.string.browse_error_open_site) else null,
        onOpenSite = if (challengeUrl != null) ({ onOpenSite(challengeUrl) }) else null,
        onRetry = onRetry,
        modifier = modifier,
    )
}

/** Skeleton album cover shown while the shelf's first load is in flight. */
@Composable
private fun AlbumCardPlaceholder(modifier: Modifier = Modifier) {
    CloudimageLoadingPlaceholder(tall = false, modifier = modifier)
}

/** Skeleton wallpaper card — the shared animated one. */
@Composable
private fun WallpaperCardPlaceholder(tall: Boolean) {
    CloudimageLoadingPlaceholder(tall = tall)
}

private const val ALBUM_PLACEHOLDER_COUNT = 8
