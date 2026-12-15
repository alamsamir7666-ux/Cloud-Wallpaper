package com.cloudimage.core.designsystem

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

// UI-audit R12: the shared vocabulary for the moments between content —
// empty, failed, loading — plus the one footer every grid shares.
//
// Every screen used to roll these by hand (audit Section 5.2): Browse's
// full-screen error was a 72 dp circle with a raw "!" glyph, Search's
// printed the raw error detail under the message, the placeholders were
// static grey boxes, and a card whose thumbnail failed looked exactly
// like one still loading. These components centralise the decisions so
// they change in one place.

/**
 * One empty state for every screen (the audit's C.3 sketch): icon,
 * title, body, and — the part almost every hand-rolled version lacked —
 * an optional action, because an empty screen is never a dead end
 * (R03's rule, now structural).
 *
 * The icon is decorative (the title carries the meaning), sized to the
 * 56 dp the Library and Browse variants already agreed on.
 */
@Composable
fun CloudimageEmptyState(
    icon: ImageVector,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.fillMaxSize().padding(32.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(56.dp),
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (actionLabel != null && onAction != null) {
            FilledTonalButton(onClick = onAction) {
                Text(actionLabel)
            }
        }
    }
}

/**
 * The full-screen error state: CloudOff (not the "!" glyph the audit
 * flagged, which read as a warning sign rather than a recoverable
 * problem — and the same vocabulary Search's error screen already
 * used), the sentence, and Retry.
 *
 * The raw error detail is deliberately NOT shown — the audit's F21:
 * "server error" tells a user what to do; "HTTP 530" does not. The
 * plumbing that produces the detail keeps it for logs; the UI shows
 * the mapped sentence.
 *
 * [onOpenSite] renders the Cloudflare dead end's exit (v1.2.19) when
 * the failure was a browser-verifiable challenge.
 */
@Composable
fun CloudimageErrorState(
    title: String,
    message: String,
    retryLabel: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    openSiteLabel: String? = null,
    onOpenSite: (() -> Unit)? = null,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier.fillMaxSize().padding(32.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.CloudOff,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.size(56.dp),
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (openSiteLabel != null && onOpenSite != null) {
            FilledTonalButton(onClick = onOpenSite) {
                Text(openSiteLabel)
            }
        }
        TextButton(onClick = onRetry) {
            Text(retryLabel)
        }
    }
}

/**
 * The animated skeleton a grid paints while its first page flies
 * (F18: the placeholders were static grey boxes; a moving one tells
 * the user the screen is working, not frozen). A soft diagonal sheen in
 * the surface colour sweeps across the surfaceVariant fill; [tall]
 * alternates heights exactly as the staggered placeholders always did,
 * so the incoming grid's geometry is already reserved.
 */
@Composable
fun CloudimageLoadingPlaceholder(
    tall: Boolean,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "placeholder-shimmer")
    val sweep by
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec =
                infiniteRepeatable(
                    animation = tween(durationMillis = 1200),
                    repeatMode = RepeatMode.Restart,
                ),
            label = "placeholder-sweep",
        )
    val base = MaterialTheme.colorScheme.surfaceVariant
    val sheen = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f)
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .height(if (tall) 240.dp else 180.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(
                    Brush.linearGradient(
                        colors = listOf(Color.Transparent, sheen, Color.Transparent),
                        // The band travels the full diagonal width each
                        // cycle, whatever the placeholder's true size.
                        start = Offset(x = sweep * 800f - 400f, y = 0f),
                        end = Offset(x = sweep * 800f, y = 120f),
                    ),
                ).background(base),
    )
}

/**
 * The one footer every grid shares (the audit's C.3 sketch): a spinner
 * while a page loads, Retry after a failed page, and — what no grid
 * had — a closing line when the list ends, so a grid never simply
 * stops (F22: browse_end_reached declared, never used).
 *
 * The labels arrive as strings, not resources: each screen passes its
 * own module's words into the same component, so the design system
 * stays independent of any feature's strings.
 */
@Composable
fun GridFooter(
    endReached: Boolean,
    loadingMore: Boolean,
    error: Boolean,
    retryLabel: String,
    endReachedText: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    errorLabel: String? = null,
    openSiteLabel: String? = null,
    onOpenSite: (() -> Unit)? = null,
) {
    Box(
        modifier = modifier.fillMaxWidth().padding(vertical = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        when {
            loadingMore ->
                CircularProgressIndicator(modifier = Modifier.size(24.dp))
            error ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (errorLabel != null) {
                        Text(
                            text = errorLabel,
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (openSiteLabel != null && onOpenSite != null) {
                        TextButton(onClick = onOpenSite) {
                            Text(openSiteLabel)
                        }
                    }
                    TextButton(onClick = onRetry) {
                        Text(retryLabel)
                    }
                }
            endReached ->
                Text(
                    text = endReachedText,
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
        }
    }
}
