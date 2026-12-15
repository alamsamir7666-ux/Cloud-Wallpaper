package com.cloudimage.feature.detail

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.cloudimage.core.data.repository.ApplyTarget
import com.cloudimage.core.model.ContentRating
import com.cloudimage.core.model.Wallpaper
import com.cloudimage.core.model.WallpaperDetails
import com.cloudimage.core.search.SearchSizeVariant
import com.cloudimage.core.search.SearchVariantName
import java.io.File
import java.util.Locale

/**
 * Fullscreen preview + apply screen (the swipe-through rework): a
 * gallery-style HorizontalPager over the list the viewer was opened
 * from — sideways swipes page through it natively, each page a
 * gallery-grade zoomable image that stays crisp at any zoom with a
 * blurred-thumbnail backdrop and byte-accurate loading progress while
 * the original downloads. A downward drag on a page dismisses the
 * screen (the image follows the finger at 1:1 and fades, with no
 * scaling at any point); an upward drag opens the details sheet, and
 * the bottom "swipe up for details" handle remains as its echo. The
 * same-provider "More like this" carousel steps aside while zoomed so
 * nothing competes with pixel inspection, and the chrome fades in step
 * with a dismiss drag. Favorite toggle, set-as-wallpaper (home / lock /
 * both), save-to-gallery and share ride as before; one-shot results
 * (snackbars, share intents) arrive through the event flow.
 */
@Composable
fun DetailScreen(
    onBack: () -> Unit,
    onOpenWallpaper: (wallpapers: List<Wallpaper>, index: Int) -> Unit,
    // UI-audit R08: a tag tapped in the info sheet runs as a search.
    onSearchTag: (String) -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: DetailViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var showTargetSheet by remember { mutableStateOf(false) }
    var showInfoSheet by remember { mutableStateOf(false) }
    var showSizeSheet by remember { mutableStateOf(false) }
    val wallpaper = state.wallpaper

    // UI-audit R04: the viewer is the one screen that owns a dark
    // surface edge-to-edge, so its status-bar icons go light while it
    // shows and return to whatever they were when it leaves. The
    // activity is edge-to-edge from the splash screen onward; without
    // this call the bar's icons keep the system style the rest of the
    // app chose, which washes out over dark wallpapers.
    val view = LocalView.current
    DisposableEffect(view) {
        val window = (view.context as Activity).window
        val controller = WindowCompat.getInsetsController(window, view)
        val previous = controller.isAppearanceLightStatusBars
        controller.isAppearanceLightStatusBars = false
        onDispose { controller.isAppearanceLightStatusBars = previous }
    }

    // The browsing list: the grid this viewer was opened from (parked in
    // the ViewerSession), grown by the lookalike fallback when nothing
    // was parked. Always at least the wallpaper itself.
    val viewerList = state.viewerList

    // Per-page registries: each page reports its zoom (so the pager can
    // hand horizontal scrolling to the image while zoomed) and its live
    // motion (so the chrome can fade with the page being dragged). Only
    // composed pages have entries; neighbors default to unzoomed/at
    // rest, which is exactly what a swipe past them should read as.
    val pageZoomed = remember { mutableStateMapOf<Int, Boolean>() }
    val pageMotions = remember { mutableStateMapOf<Int, ViewerMotionState>() }

    val pagerState =
        rememberPagerState(
            initialPage = state.viewerIndex.coerceIn(0, viewerList.lastIndex.coerceAtLeast(0)),
            pageCount = { viewerList.size },
        )

    // A page that settles is a selection: the ViewModel rebinds history,
    // recommendations, details and the favorite/downloaded observers to
    // the image that landed.
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.collect { page -> viewModel.onPageSettled(page) }
    }

    val currentZoomed = pageZoomed[pagerState.currentPage] == true
    val currentMotion = pageMotions[pagerState.currentPage]
    val chromeAlpha = 1f - (currentMotion?.dismissProgress ?: 0f)

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                DetailEvent.WallpaperApplied ->
                    snackbarHostState.showSnackbar(context.getString(R.string.detail_applied))
                DetailEvent.WallpaperSaved ->
                    snackbarHostState.showSnackbar(context.getString(R.string.detail_saved))
                is DetailEvent.ShareReady -> shareWallpaper(context, event.filePath, event.mimeType)
                is DetailEvent.ActionFailed -> {
                    val reason = context.getString(event.error.reason())
                    val action = context.getString(event.action.label())
                    snackbarHostState.showSnackbar(context.getString(R.string.detail_error_snackbar, action, reason))
                }
            }
        }
    }

    Box(
        // The viewer draws — and fades — its own scrim; solid black stays
        // only behind the invalid-destination dead end so its light text
        // keeps a home.
        modifier =
            modifier
                .fillMaxSize()
                .background(if (wallpaper == null) Color.Black else Color.Transparent),
    ) {
        if (wallpaper == null) {
            InvalidDestination(onBack = onBack)
        } else {
            HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = 1,
                // Zoomed in, the image's pan owns the finger: horizontal
                // scrolling stands down until the page returns to rest.
                userScrollEnabled = !currentZoomed,
                modifier = Modifier.fillMaxSize(),
            ) { page ->
                val pageWallpaper = viewerList.getOrNull(page) ?: return@HorizontalPager
                val pageScope = rememberCoroutineScope()
                val motion = remember(pageScope) { ViewerMotionState(pageScope) }
                DisposableEffect(page) {
                    pageMotions[page] = motion
                    onDispose { pageMotions.remove(page) }
                }
                WallpaperViewerPage(
                    wallpaper = pageWallpaper,
                    motion = motion,
                    isActivePage = pagerState.settledPage == page,
                    onDismiss = onBack,
                    onOpenInfo = { showInfoSheet = true },
                    onZoomedChange = { pageZoomed[page] = it },
                    // The blank-URL resolution state belongs to the screen's
                    // CURRENT wallpaper only — a neighbouring page a swipe
                    // away never inherits another item's retry surface.
                    resolutionFailed =
                        state.resolutionFailed &&
                            pageWallpaper.fullUrl.isBlank() &&
                            pageWallpaper.id == state.wallpaper?.id &&
                            pageWallpaper.providerId == state.wallpaper?.providerId,
                    onRetryResolution = viewModel::retryDetails,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            DetailTopBar(
                isFavorite = state.isFavorite,
                onBack = onBack,
                onToggleFavorite = viewModel::onToggleFavorite,
                modifier =
                    Modifier
                        .align(Alignment.TopCenter)
                        .graphicsLayer { alpha = chromeAlpha },
            )
            DetailBottomActions(
                zoomed = currentZoomed,
                applyBusy = state.applyOp is OperationState.Running,
                saveBusy = state.saveOp is OperationState.Running,
                shareBusy = state.shareOp is OperationState.Running,
                saveSucceeded = state.saveOp is OperationState.Succeeded,
                downloadProgress = state.downloadProgress,
                isDownloaded = state.isDownloaded,
                moreLikeThis = state.moreLikeThis,
                // UI-audit R09: a remembered target applies directly; the
                // chevron beside the button keeps the sheet one tap away.
                lastApplyTarget = state.lastApplyTarget,
                onOpenWallpaper = { wallpapers, index ->
                    // Browsing onward from a lookalike tap: prepend the
                    // wallpaper on screen so "previous" from the first
                    // lookalike steps back to it.
                    onOpenWallpaper(listOf(wallpaper) + wallpapers, index + 1)
                },
                onOpenInfo = { showInfoSheet = true },
                onSetWallpaper = {
                    // UI-audit R09: first use opens the sheet so a target
                    // gets chosen; afterwards the button applies to the
                    // remembered one without the detour.
                    val target = state.lastApplyTarget
                    if (target == null) showTargetSheet = true else viewModel.onApply(target)
                },
                onOpenTargetSheet = { showTargetSheet = true },
                // A search result with honest smaller sizes to offer opens
                // the size picker instead of saving outright; everything
                // else — every other wallpaper, an unverifiable size —
                // downloads exactly as it always did.
                onSave = {
                    if (state.sizeVariants.size > 1) showSizeSheet = true else viewModel.onSave()
                },
                onShare = viewModel::onShare,
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .graphicsLayer { alpha = chromeAlpha },
            )
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .graphicsLayer { alpha = chromeAlpha }
                    .navigationBarsPadding()
                    .padding(bottom = 128.dp),
        )
    }

    if (showTargetSheet && wallpaper != null) {
        TargetSheet(
            onPick = { target ->
                showTargetSheet = false
                viewModel.onApply(target)
            },
            onDismiss = { showTargetSheet = false },
        )
    }
    if (showInfoSheet && wallpaper != null) {
        InfoSheet(
            wallpaper = wallpaper,
            details = state.details,
            sourceNames = state.sourceNames,
            onSearchTag = onSearchTag,
            onDismiss = { showInfoSheet = false },
        )
    }
    if (showSizeSheet && wallpaper != null) {
        SizePickerSheet(
            variants = state.sizeVariants,
            onPick = { variant ->
                showSizeSheet = false
                viewModel.onSaveVariant(variant)
            },
            onDismiss = { showSizeSheet = false },
        )
    }
}

@Composable
private fun DetailTopBar(
    isFavorite: Boolean,
    onBack: () -> Unit,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 8.dp, vertical = 8.dp),
    ) {
        ScrimIconButton(
            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
            contentDescription = stringResource(R.string.detail_back),
            onClick = onBack,
        )
        ScrimIconButton(
            imageVector = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
            contentDescription =
                stringResource(
                    if (isFavorite) R.string.detail_remove_favorite else R.string.detail_add_favorite,
                ),
            tint = if (isFavorite) HeartRed else Color.White,
            onClick = onToggleFavorite,
        )
    }
}

@Composable
private fun ScrimIconButton(
    imageVector: ImageVector,
    contentDescription: String,
    tint: Color = Color.White,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick) {
        Icon(
            imageVector = imageVector,
            contentDescription = contentDescription,
            // UI-audit R01: 0.35f black gave 2.43:1 over a white
            // wallpaper; 0.50f reaches 3.95:1, past the 3:1 minimum for
            // controls.
            tint = tint,
            modifier =
                Modifier
                    .background(Color.Black.copy(alpha = 0.50f), CircleShape)
                    .padding(4.dp)
                    .size(24.dp),
        )
    }
}

/**
 * The viewer's bottom furniture, stacked bottom-up: the action bar, the
 * swipe-up affordance for the info sheet, and the same-provider carousel —
 * which steps aside while the image is zoomed so nothing competes with
 * pixel inspection (v1.0.17).
 *
 * UI-audit R01: one vertical gradient carries every piece of white
 * text drawn over the user's wallpaper — transparent at the carousel's
 * top to 55% black at the screen's foot. The user's image stays the
 * hero; the furniture on top of it stays readable on a white
 * wallpaper (4.74:1 for text, 3.95:1 for the icon circles at 50%).
 */
@Composable
private fun DetailBottomActions(
    zoomed: Boolean,
    applyBusy: Boolean,
    saveBusy: Boolean,
    shareBusy: Boolean,
    saveSucceeded: Boolean,
    downloadProgress: DownloadProgress?,
    isDownloaded: Boolean,
    moreLikeThis: List<Wallpaper>,
    lastApplyTarget: ApplyTarget?,
    onOpenWallpaper: (wallpapers: List<Wallpaper>, index: Int) -> Unit,
    onOpenInfo: () -> Unit,
    onSetWallpaper: () -> Unit,
    onOpenTargetSheet: () -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxWidth()) {
        // The scrim: deepest at the nav bar, fading to nothing by the
        // top of the carousel so the picture reads through. It sits
        // behind the furniture only — never between the user and the
        // image above it.
        Box(
            modifier =
                Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.45f to Color.Black.copy(alpha = 0.35f),
                            1f to Color.Black.copy(alpha = 0.55f),
                        ),
                    ),
        )
        Column(
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding(),
        ) {
            AnimatedVisibility(
                visible = moreLikeThis.isNotEmpty() && !zoomed,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                MoreLikeThisRow(
                    wallpapers = moreLikeThis,
                    onOpenWallpaper = onOpenWallpaper,
                )
            }
            InfoHandleRow(onOpenInfo = onOpenInfo)
            DetailBottomBar(
                applyBusy = applyBusy,
                saveBusy = saveBusy,
                shareBusy = shareBusy,
                saveSucceeded = saveSucceeded,
                downloadProgress = downloadProgress,
                isDownloaded = isDownloaded,
                lastApplyTarget = lastApplyTarget,
                onSetWallpaper = onSetWallpaper,
                onOpenTargetSheet = onOpenTargetSheet,
                onSave = onSave,
                onShare = onShare,
            )
        }
    }
}

/**
 * "Swipe up for details" (v1.0.17): the pill follows an upward drag at
 * half speed and springs back on release; crossing the threshold or
 * flinging up opens the info sheet with a light haptic tick. A plain tap
 * works too — the gesture is a bonus, never the only way in.
 */
@Composable
private fun InfoHandleRow(
    onOpenInfo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    var dragPx by remember { mutableFloatStateOf(0f) }
    val nudgePx by animateFloatAsState(
        targetValue = dragPx,
        animationSpec =
            spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMediumLow,
            ),
        label = "info-handle-nudge",
    )
    val openThresholdPx = with(density) { INFO_OPEN_THRESHOLD.toPx() }
    val maxDragPx = with(density) { INFO_HANDLE_MAX_DRAG.toPx() }
    val flingVelocityPx = with(density) { INFO_FLING_VELOCITY.toPx() }

    Box(
        contentAlignment = Alignment.Center,
        modifier =
            modifier
                .fillMaxWidth()
                .height(INFO_HANDLE_HEIGHT)
                .draggable(
                    state =
                        rememberDraggableState { delta ->
                            // Upward movement (negative delta) accumulates distance.
                            dragPx = (dragPx - delta).coerceIn(0f, maxDragPx)
                        },
                    orientation = Orientation.Vertical,
                    onDragStarted = { },
                    onDragStopped = { velocity ->
                        if (dragPx >= openThresholdPx || velocity <= -flingVelocityPx) {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onOpenInfo()
                        }
                        dragPx = 0f
                    },
                ).clickable(onClick = onOpenInfo),
    ) {
        Surface(
            // UI-audit R01: a 12% white pill measured 1.0:1 over a white
            // wallpaper; a 60% black pill reaches 5.74:1 behind the
            // label at full opacity.
            color = Color.Black.copy(alpha = 0.60f),
            shape = RoundedCornerShape(50),
            modifier =
                Modifier.graphicsLayer {
                    translationY = -nudgePx / INFO_HANDLE_FOLLOW_FACTOR
                },
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowUp,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = stringResource(R.string.detail_info_hint),
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(start = 4.dp),
                )
            }
        }
    }
}

/**
 * The viewer's action row (v1.0.22): "Set wallpaper" on the left, download
 * and share as circular icon buttons on the right with a deliberate gap —
 * twice the row's rhythm — so the two read as distinct actions, not one
 * clustered control.
 *
 * UI-audit R09: once a target has been picked the main button names it —
 * "Set wallpaper · Home screen" — and applies directly; the small chevron
 * glued to its end reopens the target sheet for the exceptions.
 */
@Composable
private fun DetailBottomBar(
    applyBusy: Boolean,
    saveBusy: Boolean,
    shareBusy: Boolean,
    saveSucceeded: Boolean,
    downloadProgress: DownloadProgress?,
    isDownloaded: Boolean,
    lastApplyTarget: ApplyTarget?,
    onSetWallpaper: () -> Unit,
    onOpenTargetSheet: () -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val targetLabel =
        when (lastApplyTarget) {
            ApplyTarget.HOME -> stringResource(R.string.detail_target_home)
            ApplyTarget.LOCK -> stringResource(R.string.detail_target_lock)
            ApplyTarget.BOTH -> stringResource(R.string.detail_target_both)
            null -> ""
        }
    val changeTargetDescription = stringResource(R.string.detail_change_target)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
    ) {
        Button(onClick = onSetWallpaper, enabled = !applyBusy) {
            if (applyBusy) {
                CircularProgressIndicator(
                    color = MaterialTheme.colorScheme.onPrimary,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(18.dp),
                )
            } else {
                Icon(Icons.Rounded.Wallpaper, contentDescription = null, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.detail_set_wallpaper))
            if (lastApplyTarget != null) {
                // The remembered target rides the button as a suffix, so
                // the one-tap apply never feels like a guess.
                Text(
                    text = " · $targetLabel",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (lastApplyTarget != null) {
            IconButton(onClick = onOpenTargetSheet) {
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowUp,
                    contentDescription = changeTargetDescription,
                    tint = Color.White,
                    modifier =
                        Modifier
                            .background(Color.Black.copy(alpha = 0.50f), CircleShape)
                            .size(24.dp),
                )
            }
        }
        Spacer(Modifier.weight(1f))
        DownloadButton(
            busy = saveBusy,
            succeeded = saveSucceeded,
            downloaded = isDownloaded,
            progress = downloadProgress,
            onClick = onSave,
        )
        Spacer(Modifier.width(12.dp))
        CircleActionButton(
            icon = Icons.Rounded.Share,
            contentDescription = stringResource(R.string.detail_share),
            enabled = !shareBusy,
            onClick = onShare,
        )
    }
}

/**
 * A 40 dp circular action button on the FilledTonal palette — the share
 * action's own shape, and the idle shape of the download button.
 */
@Composable
private fun CircleActionButton(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier.size(40.dp),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            Icon(icon, contentDescription = contentDescription, modifier = Modifier.size(18.dp))
        }
    }
}

/**
 * The download action, in its four faces (v1.0.22):
 *
 * - **idle** — the download icon, tappable;
 * - **running** — the icon is replaced by a progress ring tracing the
 *   button's edge clockwise as the bytes land, with a small
 *   "1.2 MB / 4.5 MB" label directly below the button (the label, not the
 *   button, carries the numbers — the button is small and circular). An
 *   unknown Content-Length degrades the ring to indeterminate and the label
 *   to the running count alone;
 * - **complete** — a static checkmark, not tappable: once downloaded the
 *   button stays a checkmark (the user's chosen end state) and re-saving
 *   is simply not offered;
 * - **failed** — back to the idle face; the retry is a fresh tap.
 *
 * The button's right edge never moves: the column is end-aligned, so the
 * size label grows leftward into the space the row's weight spacer already
 * reserves.
 */
@Composable
private fun DownloadButton(
    busy: Boolean,
    succeeded: Boolean,
    downloaded: Boolean,
    progress: DownloadProgress?,
    onClick: () -> Unit,
) {
    val complete = succeeded || downloaded
    val running = busy && !complete
    Column(horizontalAlignment = Alignment.End, modifier = Modifier.testTag("detail:download")) {
        Box(contentAlignment = Alignment.Center) {
            Surface(
                onClick = onClick,
                enabled = !busy && !complete,
                shape = CircleShape,
                color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(40.dp),
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    when {
                        complete ->
                            Icon(
                                Icons.Rounded.Check,
                                contentDescription = stringResource(R.string.detail_downloaded),
                                modifier = Modifier.size(18.dp),
                            )
                        // The icon gives way to the ring while the bytes land.
                        running -> Unit
                        else ->
                            Icon(
                                Icons.Rounded.Download,
                                contentDescription = stringResource(R.string.detail_save),
                                modifier = Modifier.size(18.dp),
                            )
                    }
                }
            }
            if (running) {
                val fraction = progress?.fraction
                if (fraction != null) {
                    CircularProgressIndicator(
                        progress = { fraction },
                        strokeWidth = 3.dp,
                        strokeCap = StrokeCap.Round,
                        trackColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.35f),
                        modifier = Modifier.matchParentSize(),
                    )
                } else {
                    CircularProgressIndicator(
                        strokeWidth = 3.dp,
                        trackColor = Color.Transparent,
                        modifier = Modifier.matchParentSize(),
                    )
                }
            }
        }
        AnimatedVisibility(
            visible = running && progress != null,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            val label =
                when (val current = progress) {
                    null -> ""
                    else ->
                        if (current.totalBytes != null && current.totalBytes > 0) {
                            "${formatFileSize(current.bytesRead)} / ${formatFileSize(current.totalBytes)}"
                        } else {
                            formatFileSize(current.bytesRead)
                        }
                }
            Surface(
                // UI-audit R01: same cure as the info-handle pill — a
                // 60% black chip instead of 12% white, so the byte
                // count stays readable on any wallpaper.
                color = Color.Black.copy(alpha = 0.60f),
                shape = RoundedCornerShape(50),
                modifier = Modifier.padding(top = 4.dp),
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                )
            }
        }
    }
}

/**
 * The "More like this" carousel (v1.0.9): compact same-provider lookalikes
 * mirroring the home carousels' card metrics at a smaller scale so the
 * fullscreen image stays the hero. It only exists when the ViewModel
 * found something — empty means hidden — and it slides away while zoomed.
 * Each card hands its whole list (and the tapped index) up with the
 * click, so the viewer it opens pages through the row with swipes.
 */
@Composable
private fun MoreLikeThisRow(
    wallpapers: List<Wallpaper>,
    onOpenWallpaper: (wallpapers: List<Wallpaper>, index: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier =
            modifier
                .fillMaxWidth()
                .testTag("detail:more-like-this"),
    ) {
        Text(
            text = stringResource(R.string.detail_more_like_this),
            style = MaterialTheme.typography.titleSmall,
            // UI-audit R01: full opacity — the scrim gradient behind the
            // bottom stack (see DetailBottomActions) now carries the
            // contrast instead of the text's translucency standing in
            // for style.
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 20.dp),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.heightIn(min = LOOKALIKE_HEIGHT + 4.dp),
        ) {
            itemsIndexed(wallpapers, key = { _, it -> "${it.providerId}:${it.id}" }) { index, wallpaper ->
                LookalikeCard(
                    wallpaper = wallpaper,
                    onClick = { onOpenWallpaper(wallpapers, index) },
                )
            }
        }
    }
}

/** One compact carousel card — a thumbnail sized by its real aspect ratio. */
@Composable
private fun LookalikeCard(
    wallpaper: Wallpaper,
    onClick: () -> Unit,
) {
    val ratio =
        wallpaper.aspectRatio?.coerceIn(minimumValue = 0.5f, maximumValue = 2.4f) ?: 1.4f
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        modifier =
            Modifier
                .height(LOOKALIKE_HEIGHT)
                .aspectRatio(ratio)
                .testTag("detail:more-like-this:${wallpaper.providerId}:${wallpaper.id}"),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            AsyncImage(
                model =
                    ImageRequest
                        .Builder(LocalContext.current)
                        .data(wallpaper.thumbUrl)
                        .crossfade(durationMillis = 220)
                        .build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                placeholder = ColorPainter(Color.White.copy(alpha = 0.08f)),
                error = ColorPainter(Color.White.copy(alpha = 0.08f)),
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TargetSheet(
    onPick: (ApplyTarget) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Text(
            text = stringResource(R.string.detail_apply_target_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
        )
        ListItem(
            headlineContent = { Text(stringResource(R.string.detail_target_home)) },
            supportingContent = { Text(stringResource(R.string.detail_target_home_hint)) },
            leadingContent = { Icon(Icons.Rounded.Home, contentDescription = null) },
            modifier = Modifier.clickable { onPick(ApplyTarget.HOME) },
        )
        ListItem(
            headlineContent = { Text(stringResource(R.string.detail_target_lock)) },
            supportingContent = { Text(stringResource(R.string.detail_target_lock_hint)) },
            leadingContent = { Icon(Icons.Rounded.Lock, contentDescription = null) },
            modifier = Modifier.clickable { onPick(ApplyTarget.LOCK) },
        )
        ListItem(
            headlineContent = { Text(stringResource(R.string.detail_target_both)) },
            supportingContent = { Text(stringResource(R.string.detail_target_both_hint)) },
            leadingContent = { Icon(Icons.Rounded.Apps, contentDescription = null) },
            modifier = Modifier.clickable { onPick(ApplyTarget.BOTH) },
        )
        Spacer(Modifier.height(24.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SizePickerSheet(
    variants: List<SearchSizeVariant>,
    onPick: (SearchSizeVariant) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Text(
            text = stringResource(R.string.detail_size_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
        )
        // Every row IS the download: the user tapped the download button to
        // get here, so picking a size starts it — one tap, no confirm step.
        variants.forEach { variant ->
            ListItem(
                headlineContent = { Text(variant.name.label()) },
                supportingContent = { Text(variant.subtitle()) },
                trailingContent = {
                    Icon(Icons.Rounded.Download, contentDescription = null)
                },
                modifier =
                    Modifier
                        .clickable { onPick(variant) }
                        .testTag("detail:size:${variant.name}"),
            )
        }
        Spacer(Modifier.height(24.dp))
    }
}

/** The user-facing name of a download size. */
@Composable
private fun SearchVariantName.label(): String =
    stringResource(
        when (this) {
            SearchVariantName.SMALL -> R.string.detail_size_small
            SearchVariantName.MEDIUM -> R.string.detail_size_medium
            SearchVariantName.LARGE -> R.string.detail_size_large
            SearchVariantName.HD -> R.string.detail_size_hd
            SearchVariantName.ORIGINAL -> R.string.detail_size_original
        },
    )

/**
 * "1024 × 640 · ~320 KB · Server-resized JPEG" — the size, the size claim
 * the app can honestly make, and where those pixels come from.
 *
 * The Original's claim is the file's OWN Content-Length once a HEAD has
 * confirmed it (v1.2.10 — "86 KB", no tilde: the download's progress
 * label states this exact figure); until then it is the same honest
 * estimate the scaled tiers always carry ("~320 KB"), dropped when
 * unknowable.
 */
@Composable
private fun SearchSizeVariant.subtitle(): String {
    // A local binding: smart casts cannot cross module boundaries onto the
    // public val, and the claim must render from one stable value.
    val exact = exactBytes
    val sizeClaim =
        when {
            exact != null -> formatFileSize(exact)
            estKb > 0 -> stringResource(R.string.detail_size_estimate, formatEstimateKb(estKb))
            else -> null
        }
    val parts =
        buildList {
            add("$width × $height")
            if (sizeClaim != null) add(sizeClaim)
            add(
                stringResource(
                    if (isOriginal) R.string.detail_size_original_hint else R.string.detail_size_scaled_hint,
                ),
            )
        }
    return parts.joinToString(" · ")
}

/** An estimate the way estimates read: "~320 KB", "~1.9 MB" — never false precision. */
private fun formatEstimateKb(kb: Int): String =
    if (kb >= 1024) {
        String.format(Locale.US, "%.1f MB", kb / 1024.0)
    } else {
        "$kb KB"
    }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun InfoSheet(
    wallpaper: Wallpaper,
    details: WallpaperDetails?,
    sourceNames: Map<String, String>,
    onSearchTag: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Text(
            text = wallpaper.title ?: stringResource(R.string.detail_info_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
        )
        InfoRow(
            label = stringResource(R.string.detail_info_resolution),
            // The listing's dimensions when it published true ones; the
            // source's definitive record fills what the listing could not
            // state (HDQWalls's grid carries only its card crop) — never a
            // wrong number over a missing one.
            value = (wallpaper.resolution() ?: details?.resolution).orDash(),
        )
        InfoRow(
            label = stringResource(R.string.detail_info_file_size),
            value = details?.fileSizeBytes?.let(::formatFileSize).orDash(),
        )
        // UI-audit R08: the display name the sources pipeline already
        // holds, with the raw id as the honest fallback.
        InfoRow(
            label = stringResource(R.string.detail_info_provider),
            value = sourceNames[wallpaper.providerId] ?: wallpaper.providerId,
        )
        // UI-audit R08: words from string resources, not a lowercased
        // enum constant only an English speaker would parse.
        InfoRow(
            label = stringResource(R.string.detail_info_rating),
            value =
                stringResource(
                    when (wallpaper.contentRating) {
                        ContentRating.SFW -> R.string.detail_rating_sfw
                        ContentRating.SKETCHY -> R.string.detail_rating_sketchy
                        ContentRating.NSFW -> R.string.detail_rating_nsfw
                    },
                ),
        )
        // UI-audit R08: the database id stops being furniture — a copy
        // icon holds it, ready for a bug report or a shared link.
        ListItem(
            headlineContent = { Text(stringResource(R.string.detail_info_id)) },
            supportingContent = { Text(wallpaper.id) },
            trailingContent = {
                IconButton(
                    onClick = { clipboard.setText(AnnotatedString(wallpaper.id)) },
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = stringResource(R.string.detail_copy_id),
                    )
                }
            },
        )
        if (wallpaper.tags.isNotEmpty()) {
            Text(
                text = stringResource(R.string.detail_info_tags),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(horizontal = 24.dp),
            ) {
                wallpaper.tags.take(MAX_INFO_TAG_CHIPS).forEach { tag ->
                    // UI-audit R08: a tag is a way to keep browsing — one
                    // tap runs it as a search in the Search tab.
                    val tagDescription = stringResource(R.string.detail_search_tag_action)
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier =
                            Modifier.clickable(onClick = { onSearchTag(tag) }).semantics {
                                contentDescription = tagDescription
                            },
                    ) {
                        Text(
                            text = tag,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier =
                                Modifier
                                    .widthIn(max = 220.dp)
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }
        if (wallpaper.sourceUrl != null) {
            ListItem(
                headlineContent = { Text(stringResource(R.string.detail_info_source)) },
                supportingContent = { Text(wallpaper.sourceUrl.orEmpty()) },
                leadingContent = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null) },
                modifier =
                    Modifier.clickable {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(wallpaper.sourceUrl)))
                        }
                    },
            )
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun InfoRow(
    label: String,
    value: String,
) {
    ListItem(
        headlineContent = { Text(label) },
        supportingContent = { Text(value) },
    )
}

@Composable
private fun InvalidDestination(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(32.dp),
    ) {
        Spacer(Modifier.height(48.dp))
        Icon(
            imageVector = Icons.Rounded.Wallpaper,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.7f),
            modifier = Modifier.size(56.dp),
        )
        Text(
            text = stringResource(R.string.detail_invalid_title),
            style = MaterialTheme.typography.titleMedium,
            color = Color.White,
        )
        Text(
            text = stringResource(R.string.detail_invalid_body),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = Color.White.copy(alpha = 0.7f),
        )
        Button(onClick = onBack) { Text(stringResource(R.string.detail_back_to_browse)) }
    }
}

/** Resource id for the user-facing reason behind each error. */
private fun DetailError.reason(): Int =
    when (this) {
        DetailError.OFFLINE -> R.string.detail_error_offline
        DetailError.TIMEOUT -> R.string.detail_error_timeout
        DetailError.HTTP -> R.string.detail_error_http
        DetailError.BAD_IMAGE -> R.string.detail_error_bad_image
        DetailError.UNSUPPORTED -> R.string.detail_error_unsupported
        DetailError.STORAGE -> R.string.detail_error_storage
    }

/** Resource id naming the operation that failed. */
private fun DetailAction.label(): Int =
    when (this) {
        DetailAction.APPLY -> R.string.detail_error_action_apply
        DetailAction.SAVE -> R.string.detail_error_action_save
        DetailAction.SHARE -> R.string.detail_error_action_share
    }

private fun Wallpaper.resolution(): String? = if (width != null && height != null) "${width}x$height" else null

/**
 * File size the way the sites label their own downloads: KB/MB/GB with
 * two decimals, never a bare byte count (3,627,606 B is "3.46 MB" — the
 * same figure hdqwalls prints next to its Download Original button).
 */
private fun formatFileSize(bytes: Long): String {
    val gigabytes = bytes / (1024.0 * 1024 * 1024)
    val megabytes = bytes / (1024.0 * 1024)
    val kilobytes = bytes / 1024.0
    return when {
        gigabytes >= 1 -> String.format(Locale.US, "%.2f GB", gigabytes)
        megabytes >= 1 -> String.format(Locale.US, "%.2f MB", megabytes)
        else -> String.format(Locale.US, "%.0f KB", kilobytes)
    }
}

private fun String?.orDash(): String = this ?: "—"

private val HeartRed = Color(0xFFEF6C74)

/** Height of one "More like this" card. */
private val LOOKALIKE_HEIGHT = 128.dp

/** The swipe-up handle: row height, drag gating, and feedback tuning. */
private val INFO_HANDLE_HEIGHT = 48.dp
private val INFO_OPEN_THRESHOLD = 48.dp
private val INFO_HANDLE_MAX_DRAG = 120.dp
private val INFO_FLING_VELOCITY = 800.dp
private const val INFO_HANDLE_FOLLOW_FACTOR = 2f

/** Tags shown in the info sheet before the list is cut. */
private const val MAX_INFO_TAG_CHIPS = 12

/** Fires the system share sheet with a FileProvider-backed image uri. */
private fun shareWallpaper(
    context: Context,
    filePath: String,
    mimeType: String,
) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", File(filePath))
    val intent =
        Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri("", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    context.startActivity(Intent.createChooser(intent, context.getString(R.string.detail_share_title)))
}
