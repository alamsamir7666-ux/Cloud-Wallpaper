package com.cloudimage.feature.detail

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.List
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
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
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
import com.cloudimage.core.designsystem.PillTabRow
import com.cloudimage.core.model.ContentRating
import com.cloudimage.core.model.CropRect
import com.cloudimage.core.model.CropRegionMath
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
    // UI-audit R18: the crop preview sheet, and the position the user
    // chose in it — handed to the apply when the target is picked so
    // the crop survives the sheet-to-sheet handoff.
    var showCropSheet by remember { mutableStateOf(false) }
    var pendingCrop by remember { mutableStateOf<CropRect?>(null) }
    val wallpaper = state.wallpaper

    // UI-audit R10: the chrome is the guest, the picture the host. A tap
    // on the picture shows and hides the bars (audit §6.3: "a user who
    // wants to judge a wallpaper unobstructed has no way to clear the
    // controls"). The state lives at the screen so it survives paging —
    // browsing a gallery unobstructed is a mode, not a one-off — and it
    // is a pure toggle: the chrome comes back on the next tap, never on
    // its own.
    var chromeVisible by remember { mutableStateOf(true) }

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
    // R10: the fade multiplies two factors — the dismiss drag's (the
    // chrome already dissolved toward the window behind) and the tap
    // toggle's (the bars hide in place, the picture keeps its own fade).
    val dismissAlpha = 1f - (currentMotion?.dismissProgress ?: 0f)
    val toggleAlpha by
        animateFloatAsState(
            targetValue = if (chromeVisible) 1f else 0f,
            animationSpec = tween(durationMillis = CHROME_TOGGLE_MS),
            label = "chrome-toggle-alpha",
        )
    val chromeAlpha = dismissAlpha * toggleAlpha

    // R10: the floating bar reports its measured height so the snackbar
    // can anchor above it (F32: the fixed 128 dp offset died with the
    // carousel). Zero while the bar is not shown — AnimatedVisibility
    // removes it from the layout, and the snackbar then rides the nav
    // inset plus the bar's 12 dp gap alone.
    val density = LocalDensity.current
    var barHeightPx by remember { mutableIntStateOf(0) }
    val barShown = !currentZoomed && chromeVisible
    val snackbarClearance =
        BAR_BOTTOM_GAP + (if (barShown && barHeightPx > 0) with(density) { barHeightPx.toDp() } else 0.dp)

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
                    // R10: the lone-tap chrome toggle rides the same page
                    // wrapper as the dismiss gesture.
                    onChromeToggle = { chromeVisible = !chromeVisible },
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
            // R10: the one floating bar — all three actions plus the info
            // entry point, no full-width furniture beneath the picture.
            // It hides while zoomed (pixel inspection stays unobstructed,
            // as the carousel always did) and with the tap toggle.
            AnimatedVisibility(
                visible = barShown,
                enter =
                    fadeIn(tween(CHROME_TOGGLE_MS)) +
                        slideInVertically(tween(CHROME_TOGGLE_MS)) { it / 2 },
                exit =
                    fadeOut(tween(CHROME_TOGGLE_MS)) +
                        slideOutVertically(tween(CHROME_TOGGLE_MS)) { it / 2 },
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .graphicsLayer { alpha = dismissAlpha },
            ) {
                FloatingActionBar(
                    applyBusy = state.applyOp is OperationState.Running,
                    saveBusy = state.saveOp is OperationState.Running,
                    shareBusy = state.shareOp is OperationState.Running,
                    saveSucceeded = state.saveOp is OperationState.Succeeded,
                    downloadProgress = state.downloadProgress,
                    isDownloaded = state.isDownloaded,
                    similarCount = state.moreLikeThis.size,
                    lastApplyTarget = state.lastApplyTarget,
                    onOpenInfo = { showInfoSheet = true },
                    onSetWallpaper = {
                        // UI-audit R18: Set previews the crop first — the
                        // user positions the picture in a frame shaped like
                        // the screen, and the chosen region becomes the
                        // visibleCropHint. R09's remembered target lives on:
                        // the sheet's primary button applies to it directly,
                        // first use included (the sheet opens the target
                        // sheet when no target is remembered).
                        showCropSheet = true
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
                    onBarHeightChanged = { barHeightPx = it },
                )
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .graphicsLayer { alpha = chromeAlpha }
                    .navigationBarsPadding()
                    // R10: anchored to the floating bar's measured height —
                    // the fixed 128 dp carousel offset (F32) died with the
                    // carousel; while the bar is hidden the snackbar rides
                    // the nav inset plus the bar's own gap.
                    .padding(bottom = snackbarClearance),
        )
    }

    if (showCropSheet && wallpaper != null) {
        CropPreviewSheet(
            wallpaper = wallpaper,
            lastApplyTarget = state.lastApplyTarget,
            onApply = { target, crop ->
                showCropSheet = false
                pendingCrop = null
                viewModel.onApply(target, crop)
            },
            onOpenTargetSheet = { crop ->
                // The positioned crop rides along: the target sheet's
                // pick applies with it, so choosing a target from inside
                // the preview keeps the position the user just made.
                pendingCrop = crop
                showTargetSheet = true
            },
            onDismiss = { showCropSheet = false },
        )
    }
    if (showTargetSheet && wallpaper != null) {
        TargetSheet(
            onPick = { target ->
                showTargetSheet = false
                if (showCropSheet) {
                    // The crop preview is still open underneath — its
                    // positioned region is the crop this apply uses.
                    showCropSheet = false
                    viewModel.onApply(target, pendingCrop)
                } else {
                    viewModel.onApply(target)
                }
            },
            onDismiss = { showTargetSheet = false },
        )
    }
    if (showInfoSheet && wallpaper != null) {
        InfoSheet(
            wallpaper = wallpaper,
            details = state.details,
            sourceNames = state.sourceNames,
            similarWallpapers = state.moreLikeThis,
            onOpenWallpaper = { wallpapers, index ->
                // Browsing onward from a lookalike tap: prepend the
                // wallpaper on screen so "previous" from the first
                // lookalike steps back to it.
                onOpenWallpaper(listOf(wallpaper) + wallpapers, index + 1)
            },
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
 * UI-audit R10: the viewer's one floating bar — the pattern of image
 * viewers that put the picture first. Where the old bottom stack pinned
 * the carousel, the "swipe up" handle and a full-width action bar
 * beneath the picture (328 dp of furniture on the 360 × 640 phone, the
 * picture surviving on 48.8% of the height), the bar is a 56 dp pill
 * floating 12 dp above the navigation inset: the picture fills the
 * screen (the model: 81.9% still visible around it), and everything
 * else moved into on-demand sheets.
 *
 * The bar is width-honest on the audit's own 360 dp model: the Set
 * button is the only flexible piece (weight + fill=false), so when the
 * remembered-target suffix (R09) runs out of room it elides first — the
 * primary "Set wallpaper" label yields last. The four trailing actions
 * are 40 dp circles, the size the audit's Table 8 itself gives the
 * download and share buttons; the info circle carries the similar-count
 * badge (§8.5's "small label on the bar"), and the download's byte
 * label rides INSIDE the bar so its height never changes mid-download.
 *
 * The 60% black surface is the R01 contrast decision carried over: the
 * content at full opacity reads 5.74:1 over a white wallpaper, and the
 * bar needs no gradient beneath it anymore.
 */
@Composable
private fun FloatingActionBar(
    applyBusy: Boolean,
    saveBusy: Boolean,
    shareBusy: Boolean,
    saveSucceeded: Boolean,
    downloadProgress: DownloadProgress?,
    isDownloaded: Boolean,
    similarCount: Int,
    lastApplyTarget: ApplyTarget?,
    onOpenInfo: () -> Unit,
    onSetWallpaper: () -> Unit,
    onOpenTargetSheet: () -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit,
    onBarHeightChanged: (Int) -> Unit,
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
    val openInfoDescription =
        if (similarCount > 0) {
            pluralStringResource(R.plurals.detail_open_info_with_similar, similarCount, similarCount)
        } else {
            stringResource(R.string.detail_open_info)
        }
    Surface(
        shape = RoundedCornerShape(50),
        // R01's contrast decision, now the bar's own: 60% black behind
        // full-opacity content (5.74:1 on a white wallpaper).
        color = Color.Black.copy(alpha = 0.60f),
        contentColor = Color.White,
        modifier =
            modifier
                .testTag("detail:action-bar")
                .navigationBarsPadding()
                .padding(bottom = BAR_BOTTOM_GAP)
                .onSizeChanged { onBarHeightChanged(it.height) }
                .heightIn(min = BAR_HEIGHT)
                .padding(horizontal = 8.dp, vertical = 8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Button(
                onClick = onSetWallpaper,
                enabled = !applyBusy,
                // The one flexible piece: keeps its intrinsic width while
                // the bar has room and yields to the fixed circles when it
                // hasn't. The label and the target suffix are ONE text, so
                // the row's squeeze erodes the suffix tail (" · Home screen")
                // before the primary label ever clips.
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp),
                modifier = Modifier.weight(1f, fill = false),
            ) {
                if (applyBusy) {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp),
                    )
                } else {
                    Icon(Icons.Rounded.Wallpaper, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(6.dp))
                Text(
                    text =
                        if (lastApplyTarget != null) {
                            // The remembered target rides the button as a
                            // suffix, so the one-tap apply never feels like a
                            // guess — and it is the first thing to give way
                            // when the bar is tight.
                            stringResource(R.string.detail_set_wallpaper) + " · $targetLabel"
                        } else {
                            stringResource(R.string.detail_set_wallpaper)
                        },
                    color = MaterialTheme.colorScheme.onPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (lastApplyTarget != null) {
                CircleActionButton(
                    icon = Icons.Rounded.KeyboardArrowUp,
                    contentDescription = changeTargetDescription,
                    enabled = true,
                    onClick = onOpenTargetSheet,
                )
            }
            // The info entry point doubles as the drag-up gesture's visible
            // echo: the badge counts the similar wallpapers waiting in the
            // sheet's second page, so the affordance survives the move off
            // the permanent carousel (§8.5's "small label on the bar").
            BadgedBox(
                badge = {
                    if (similarCount > 0) {
                        Badge { Text(similarCount.toString()) }
                    }
                },
            ) {
                CircleActionButton(
                    icon = Icons.AutoMirrored.Rounded.List,
                    contentDescription = openInfoDescription,
                    enabled = true,
                    onClick = onOpenInfo,
                )
            }
            DownloadButton(
                busy = saveBusy,
                succeeded = saveSucceeded,
                downloaded = isDownloaded,
                progress = downloadProgress,
                onClick = onSave,
            )
            CircleActionButton(
                icon = Icons.Rounded.Share,
                contentDescription = stringResource(R.string.detail_share),
                enabled = !shareBusy,
                onClick = onShare,
            )
        }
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
 *   "1.2 MB / 4.5 MB" label directly left of the button (R10: inside
 *   the bar, so the bar's height never changes while a download runs).
 *   An unknown Content-Length degrades the ring to indeterminate and the
 *   label to the running count alone;
 * - **complete** — a static checkmark, not tappable: once downloaded the
 *   button stays a checkmark (the user's chosen end state) and re-saving
 *   is simply not offered;
 * - **failed** — back to the idle face; the retry is a fresh tap.
 *
 * The button's right edge never moves: the label is drawn before it in
 * the bar's row, growing leftward into the space the row's weight
 * spacer already reserves.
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
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.testTag("detail:download"),
    ) {
        AnimatedVisibility(
            visible = running && progress != null,
            enter = expandHorizontally() + fadeIn(),
            exit = shrinkHorizontally() + fadeOut(),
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
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                // R01's contrast decision: full-opacity text on the bar's
                // own 60% black (5.74:1 over a white wallpaper).
                color = Color.White,
                maxLines = 1,
                modifier = Modifier.padding(end = 8.dp),
            )
        }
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
    }
}

/**
 * UI-audit R10: the info sheet grows a second page. The drag-up gesture
 * that always opened the details (v1.0.17) is unchanged — it now lands
 * on a two-page sheet: page one is the details exactly as they were
 * (R08's display names, rating words, copyable id, tappable tags), page
 * two is the "More like this" carousel re-homed from beneath the
 * picture, as a wrap-grid of the same 128 dp cards. The tabs are the
 * house [PillTabRow] the Library and Browse screens use; the similar
 * page hides itself when the ViewModel found nothing (the carousel's
 * old rule), and the bar's badge carries the count until then.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun InfoSheet(
    wallpaper: Wallpaper,
    details: WallpaperDetails?,
    sourceNames: Map<String, String>,
    similarWallpapers: List<Wallpaper>,
    onOpenWallpaper: (wallpapers: List<Wallpaper>, index: Int) -> Unit,
    onSearchTag: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val hasSimilar = similarWallpapers.isNotEmpty()
    val tabs =
        if (hasSimilar) {
            listOf(
                stringResource(R.string.detail_info_tab_details),
                stringResource(R.string.detail_info_tab_similar),
            )
        } else {
            listOf(stringResource(R.string.detail_info_tab_details))
        }
    val pagerState = rememberPagerState(pageCount = { tabs.size })
    var selectedTab by remember(pagerState) { mutableIntStateOf(pagerState.currentPage) }

    // The house tab-to-pager sync (Library's own pattern), both ways: the
    // tab sets the selection and the effect animates the pager to it; a
    // pager swipe settles and writes the selection back so the pill
    // follows the finger home.
    LaunchedEffect(selectedTab) {
        if (pagerState.currentPage != selectedTab) pagerState.animateScrollToPage(selectedTab)
    }
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.collect { page ->
            if (page != selectedTab) selectedTab = page
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        if (hasSimilar) {
            PillTabRow(
                tabs = tabs,
                selectedIndex = pagerState.currentPage,
                pageFraction = { pagerState.currentPage + pagerState.currentPageOffsetFraction },
                onSelect = { selectedTab = it },
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
            )
        }
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = true,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = SHEET_MIN_HEIGHT, max = SHEET_MAX_HEIGHT),
        ) { page ->
            if (!hasSimilar || page == 0) {
                InfoSheetDetails(
                    wallpaper = wallpaper,
                    details = details,
                    sourceNames = sourceNames,
                    onSearchTag = onSearchTag,
                )
            } else {
                SimilarPage(
                    wallpapers = similarWallpapers,
                    onOpenWallpaper = onOpenWallpaper,
                )
            }
        }
    }
}

/** The details page — the info sheet's content exactly as R08 left it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InfoSheetDetails(
    wallpaper: Wallpaper,
    details: WallpaperDetails?,
    sourceNames: Map<String, String>,
    onSearchTag: (String) -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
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
        // The scroll's own end; the sheet's bottom padding is the
        // navigation inset the ModalBottomSheet already applies.
    }
}

/**
 * The similar page — the carousel's cards at their exact old metrics
 * (128 dp, aspect-ratio sized, 12 dp corners), laid out as a
 * two-column grid so the sheet reads as a browsing surface rather than
 * a strip. Each card still hands its whole list and the tapped index up
 * with the click, so the viewer it opens pages through the row with
 * swipes — the carousel's behavior, unchanged.
 */
@Composable
private fun SimilarPage(
    wallpapers: List<Wallpaper>,
    onOpenWallpaper: (wallpapers: List<Wallpaper>, index: Int) -> Unit,
) {
    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
        Text(
            text = stringResource(R.string.detail_more_like_this),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .testTag("detail:more-like-this"),
        ) {
            wallpapers.forEachIndexed { index, similar ->
                LookalikeCard(
                    wallpaper = similar,
                    onClick = { onOpenWallpaper(wallpapers, index) },
                    modifier = Modifier.fillMaxWidth(0.48f),
                )
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

/**
 * One lookalike card in the sheet's grid — a uniform cell (the column
 * width the grid hands it, 128 dp tall) with the carousel's own 12 dp
 * corners and crop, so the sheet reads as a browsing surface rather
 * than a strip.
 */
@Composable
private fun LookalikeCard(
    wallpaper: Wallpaper,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        modifier =
            modifier
                .height(LOOKALIKE_HEIGHT)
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

/** Height of one lookalike card (the carousel's own, unchanged). */
private val LOOKALIKE_HEIGHT = 128.dp

/**
 * R10: the floating bar's design target — 56 dp tall, 12 dp above the
 * navigation inset (the audit's §8.5 model).
 */
private val BAR_HEIGHT = 56.dp
private val BAR_BOTTOM_GAP = 12.dp

/** R10: the chrome toggle's fade-and-slide duration. */
private const val CHROME_TOGGLE_MS = 220

/**
 * R10: the two-page sheet's height envelope. The details page fits a
 * phone unhurried; the similar page scrolls inside the same envelope
 * once its grid outgrows it.
 */
private val SHEET_MIN_HEIGHT = 320.dp
private val SHEET_MAX_HEIGHT = 560.dp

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

/**
 * UI-audit R18: the crop preview before applying — the user positions the
 * picture in a frame shaped like the phone's screen, and the visible
 * region becomes the crop hint handed to the system. The geometry is the
 * standard cropper contract (a fixed cover scale, drags clamped to the
 * covering range — [CropRegionMath]), so what the frame shows is exactly
 * what the home screen will show.
 *
 * The apply buttons re-use the remembered-target contract (R09): the
 * primary button applies to the remembered target (or opens the target
 * sheet when none exists yet), and the outlined one opens the sheet for
 * an explicit pick.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CropPreviewSheet(
    wallpaper: Wallpaper,
    lastApplyTarget: ApplyTarget?,
    onApply: (ApplyTarget, CropRect?) -> Unit,
    onOpenTargetSheet: (CropRect?) -> Unit,
    onDismiss: () -> Unit,
) {
    // The frame mirrors the physical screen's aspect — the shape the
    // applied crop must fit.
    val context = LocalContext.current
    val frameAspect =
        with(context.resources.displayMetrics) { widthPixels.toFloat() / heightPixels.toFloat() }
    val imageAspect = (wallpaper.aspectRatio ?: 1.4f).coerceIn(0.4f, 3f)

    var offsetX by remember { mutableStateOf(0f) }
    var offsetY by remember { mutableStateOf(0f) }

    val scale = CropRegionMath.coverScale(frameAspect, imageAspect)
    val imageWidth = imageAspect * scale
    val imageHeight = scale

    // The crop the current position corresponds to — recomputed from the
    // same clamped numbers the apply button reads, never a second source
    // of truth.
    val crop = CropRegionMath.toCropRect(frameAspect, imageAspect, offsetX, offsetY)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Text(
            text = stringResource(R.string.detail_crop_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp).testTag("detail:crop:title"),
        )
        Text(
            text = stringResource(R.string.detail_crop_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
        )
        Spacer(Modifier.height(12.dp))
        // The frame is as tall as the whole screen is shaped, so it takes
        // only the height the title and buttons leave: sized by width, it
        // pushed the buttons off the bottom of the sheet.
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
        ) {
            BoxWithConstraints(
                modifier =
                    Modifier
                        .aspectRatio(frameAspect, matchHeightConstraintsFirst = true)
                        .clip(RoundedCornerShape(20.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        // The frame owns the gesture: the image inside only
                        // renders, and clamping happens in frame fractions.
                        .pointerInput(frameAspect, imageAspect) {
                            val frameWidth = size.width.toFloat()
                            val frameHeight = size.height.toFloat()
                            detectDragGestures(
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    val fx = dragAmount.x / frameWidth
                                    val fy = dragAmount.y / frameHeight
                                    // The picture follows the finger; the clamp
                                    // pins it at the covering edge.
                                    offsetX = CropRegionMath.clampOffsetX(frameAspect, imageWidth, offsetX + fx)
                                    offsetY = CropRegionMath.clampOffsetY(imageHeight, offsetY + fy)
                                },
                            )
                        }.testTag("detail:crop:frame"),
            ) {
                // The image, sized to exactly the cover dimensions and
                // translated by the clamped offsets (fractions of the
                // frame's own pixel size). requiredWidth/requiredHeight
                // bypass the frame's constraints on purpose — a wide image
                // must overflow so its middle can slide into view.
                val frameWidthPx = constraints.maxWidth.toFloat()
                val frameHeightPx = constraints.maxHeight.toFloat()
                AsyncImage(
                    model = wallpaper.fullUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier =
                        Modifier
                            .align(Alignment.Center)
                            .requiredWidth(maxWidth * (imageWidth / frameAspect))
                            .requiredHeight(maxHeight * imageHeight)
                            .graphicsLayer {
                                translationX = offsetX * frameWidthPx
                                translationY = offsetY * frameHeightPx
                            },
                )
            }
        }
        Text(
            text =
                if (crop.isFullImage) {
                    stringResource(R.string.detail_crop_full_image)
                } else {
                    "L ${(crop.left * 100).toInt()}%  T ${(crop.top * 100).toInt()}%  " +
                        "R ${(100 - crop.right * 100).toInt()}%  B ${(100 - crop.bottom * 100).toInt()}%"
                },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
        ) {
            Button(
                onClick = {
                    val target = lastApplyTarget
                    if (target == null) {
                        onOpenTargetSheet(crop)
                    } else {
                        onApply(target, crop)
                    }
                },
                // UI-audit R05: the sheet's main CTA never clips its label.
                modifier = Modifier.weight(1f).heightIn(min = 52.dp).testTag("detail:crop:apply"),
            ) {
                Text(stringResource(R.string.detail_crop_apply))
            }
            OutlinedButton(
                onClick = { onOpenTargetSheet(crop) },
                modifier = Modifier.heightIn(min = 52.dp).testTag("detail:crop:targets"),
            ) {
                Icon(Icons.Rounded.Apps, contentDescription = null)
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}
