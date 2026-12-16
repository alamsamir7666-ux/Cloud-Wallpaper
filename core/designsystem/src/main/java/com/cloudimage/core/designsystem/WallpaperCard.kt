package com.cloudimage.core.designsystem

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.cloudimage.core.model.Wallpaper

/**
 * One cell of a staggered grid: a Coil image that reserves space from the
 * wallpaper's real aspect ratio, so the grid never jumps when pixels land.
 *
 * Shared by the browse feed and the favorites grid so both masonry views
 * look and behave identically. Ratios are clamped to a sane band —
 * providers host 21:9 panoramas and 9:16 phone shots alike, and an
 * unclamped cell would dwarf the others.
 *
 * [providerLabel] (v1.0.9) overlays the source's name on the merged feed —
 * CloudStream's per-result `apiName` analog — so provenance stays visible
 * wherever rows from different sources interleave. Null (the default)
 * renders no overlay.
 *
 * [dimensionLabel] (v1.2.0) overlays the image's true pixel size at the
 * opposite corner — the global search's Google-Images-style "1920 × 1080".
 * Null (the default) renders nothing, exactly as before.
 *
 * UI-audit R13 — the card becomes honest about its state:
 *
 * - [isFavorite] and [isDownloaded] draw their small badges at the top
 *   corners (F24: no grid showed either). Both default off, so every
 *   existing call site compiles and behaves exactly as before until its
 *   ViewModel starts feeding key sets.
 * - The TalkBack description is built from the title and the source —
 *   a person can pick "Mountain sunrise, from Wallhaven" — never from
 *   the database id (F23), and it names the favourite/downloaded state
 *   when present.
 * - A long-press opens the card's own menu (favourite / download /
 *   share) through [cardActions]; when it is null the card has no
 *   long-press behaviour at all, so grids without actions (albums of
 *   untouched browse results) are unaffected.
 * - A failed thumbnail is its own picture now (F17): a distinct
 *   broken-image painter with a retry chip replaces the flat grey
 *   square that looked exactly like a loading one. The retry re-issues
 *   the same request with cache-busting memory — Coil keeps failed
 *   results cached, so a plain recomposition would show the error again.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun WallpaperCard(
    wallpaper: Wallpaper,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    providerLabel: String? = null,
    dimensionLabel: String? = null,
    isFavorite: Boolean = false,
    isDownloaded: Boolean = false,
    cardActions: WallpaperCardActions? = null,
) {
    var menuOpen by remember { mutableStateOf(false) }
    var retryAttempt by remember(wallpaper.id, wallpaper.providerId) { mutableStateOf(0) }
    var thumbFailed by remember(wallpaper.id, wallpaper.providerId) { mutableStateOf(false) }

    // UI-audit R13: the description a person can use — the title (or its
    // honest absence), the source, and the state — never the database id.
    val titleText =
        stringResource(
            if (wallpaper.title.isNullOrBlank()) {
                R.string.wallpaper_card_untitled
            } else {
                R.string.wallpaper_card_titled
            },
            wallpaper.title.orEmpty(),
        )

    val description =
        buildString {
            append(titleText)
            if (providerLabel != null) {
                append(stringResource(R.string.wallpaper_card_from_source, providerLabel))
            }
            if (isFavorite) append(stringResource(R.string.wallpaper_card_in_favorites))
            if (isDownloaded) append(stringResource(R.string.wallpaper_card_downloaded))
        }

    // UI-audit R17: the card's picture is one half of the shared-element
    // pair — when the shell has provided a SharedTransitionScope and this
    // card sits inside a navigating destination, the picture grows from
    // and shrinks into the viewer's page of the same wallpaper. No scope
    // (previews, tests) means no modifier at all — the card renders
    // exactly as before.
    val sharedElementModifier = Modifier.sharedElementIfPossible(SharedElementKeys.forWallpaper(wallpaper))

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        modifier =
            modifier
                .fillMaxWidth()
                .combinedClickable(
                    enabled = true,
                    // A failed thumbnail's tap retries it (F17) — the
                    // picture is the thing missing; opening the viewer
                    // would only fail its full-size load the same way.
                    onClick = { if (thumbFailed) retryAttempt++ else onClick() },
                    onLongClick =
                        if (cardActions != null) {
                            { menuOpen = true }
                        } else {
                            null
                        },
                ).semantics { contentDescription = description },
    ) {
        Box(
            modifier =
                sharedElementModifier
                    .fillMaxWidth()
                    .aspectRatio(
                        wallpaper.aspectRatio?.coerceIn(minimumValue = 0.5f, maximumValue = 2.4f)
                            ?: 1.4f,
                    ),
        ) {
            AsyncImage(
                model =
                    ImageRequest
                        .Builder(LocalContext.current)
                        .data(wallpaper.thumbUrl)
                        // The house retry pattern (WallpaperPreview.kt:410):
                        // the memoryCacheKey changes with the attempt so a
                        // failed result actually re-fetches instead of
                        // replaying the cached error.
                        .setParameter("retry", retryAttempt, memoryCacheKey = "retry-$retryAttempt")
                        .crossfade(durationMillis = 220)
                        .build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                placeholder = ColorPainter(MaterialTheme.colorScheme.surfaceVariant),
                error = ColorPainter(MaterialTheme.colorScheme.surfaceVariant),
                fallback = ColorPainter(MaterialTheme.colorScheme.surfaceVariant),
                onError = { thumbFailed = true },
                onSuccess = { thumbFailed = false },
                modifier = Modifier.fillMaxSize(),
            )
            // F17: a failed thumbnail is its own picture — a distinct
            // broken-image marker with a retry chip, never the flat grey
            // square a loading cell also paints. The card's own click
            // retries a failed thumbnail instead of opening the viewer
            // (see onClick below); the long-press menu stays available.
            if (thumbFailed) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.align(Alignment.Center).padding(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BrokenImage,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(24.dp),
                    )
                    Text(
                        text = stringResource(R.string.wallpaper_card_thumbnail_retry),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            if (isFavorite) {
                StateBadge(
                    icon = Icons.Rounded.Favorite,
                    description = stringResource(R.string.wallpaper_card_in_favorites),
                    tint = HeartRed,
                    modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
                )
            }
            if (isDownloaded) {
                StateBadge(
                    icon = Icons.Rounded.Check,
                    description = stringResource(R.string.wallpaper_card_downloaded),
                    tint = Color.White,
                    modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
                )
            }
            if (providerLabel != null) {
                Surface(
                    color = Color.Black.copy(alpha = 0.55f),
                    contentColor = Color.White,
                    shape = RoundedCornerShape(topEnd = 10.dp),
                    modifier = Modifier.align(Alignment.BottomStart),
                ) {
                    Text(
                        text = providerLabel,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 3.dp, bottom = 3.dp),
                    )
                }
            }
            if (dimensionLabel != null) {
                Surface(
                    color = Color.Black.copy(alpha = 0.55f),
                    contentColor = Color.White,
                    shape = RoundedCornerShape(topStart = 10.dp),
                    modifier = Modifier.align(Alignment.BottomEnd),
                ) {
                    Text(
                        text = dimensionLabel,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 3.dp, bottom = 3.dp),
                    )
                }
            }
            if (menuOpen && cardActions != null) {
                // Local copies so the null-checked actions stay smart-cast
                // inside the item lambdas.
                val actions = cardActions
                val onDownload = actions.onDownload
                val onShare = actions.onShare
                DropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                ) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                stringResource(
                                    if (isFavorite) {
                                        R.string.wallpaper_card_remove_favorite
                                    } else {
                                        R.string.wallpaper_card_add_favorite
                                    },
                                ),
                            )
                        },
                        leadingIcon = {
                            Icon(
                                if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                contentDescription = null,
                                tint = if (isFavorite) HeartRed else MaterialTheme.colorScheme.onSurface,
                            )
                        },
                        onClick = {
                            menuOpen = false
                            actions.onToggleFavorite()
                        },
                    )
                    if (!isDownloaded && onDownload != null) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.wallpaper_card_download)) },
                            leadingIcon = {
                                Icon(Icons.Rounded.Download, contentDescription = null)
                            },
                            onClick = {
                                menuOpen = false
                                onDownload()
                            },
                        )
                    }
                    if (onShare != null) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.wallpaper_card_share)) },
                            leadingIcon = {
                                Icon(Icons.Rounded.Share, contentDescription = null)
                            },
                            onClick = {
                                menuOpen = false
                                onShare()
                            },
                        )
                    }
                }
            }
        }
    }
}

/** The heart's own red — the one colour the card shares with the viewer's. */
private val HeartRed = Color(0xFFEF6C74)

/** The card's long-press actions; a null [onDownload] or [onShare] hides its menu row. */
class WallpaperCardActions(
    val onToggleFavorite: () -> Unit,
    val onDownload: (() -> Unit)? = null,
    val onShare: (() -> Unit)? = null,
)

/** A small circular badge carrying one state icon (favourite, downloaded). */
@Composable
private fun StateBadge(
    icon: ImageVector,
    description: String,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = CircleShape,
        color = Color.Black.copy(alpha = 0.55f),
        contentColor = tint,
        modifier = modifier.size(24.dp),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            Icon(imageVector = icon, contentDescription = description, modifier = Modifier.size(14.dp))
        }
    }
}
