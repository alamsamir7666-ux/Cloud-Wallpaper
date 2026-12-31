package com.cloudimage.core.designsystem

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.cloudimage.core.model.Wallpaper

/**
 * UI-audit R17: the wiring for the card→viewer shared-element
 * transition.
 *
 * A shared element needs two scopes that both live above the two ends
 * of the transition: the [SharedTransitionScope] (owned by the app
 * shell, wrapping the whole NavHost) and the [AnimatedVisibilityScope]
 * of the destination the element renders in (each NavHost destination
 * is one). Rather than threading both through every screen's parameter
 * list, the app provides them as CompositionLocals — the shell writes
 * them at the NavHost level, and [WallpaperCard] and the viewer's page
 * read whatever is nearest.
 *
 * The key names the element: one wallpaper's card and the same
 * wallpaper's viewer page share `card→provider:id`, so only the tapped
 * card and the page it opened animate into each other — never two
 * cards, never a neighbouring page.
 */
object SharedElementKeys {
    /** The shared-element key of one wallpaper's card/page pair. */
    fun forWallpaper(wallpaper: Wallpaper): String = "card:${wallpaper.providerId}:${wallpaper.id}"
}

/** The shell's SharedTransitionScope, or null where none was provided. */
@OptIn(ExperimentalSharedTransitionApi::class)
val LocalSharedTransitionScope = compositionLocalOf<SharedTransitionScope?> { null }

/**
 * The nearest destination's AnimatedVisibilityScope — what a NavHost
 * destination's content lambda runs inside. Null in previews and any
 * non-navigation host.
 */
val LocalNavAnimatedVisibilityScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

/** The area a flying element must stay inside, or null for no limit. */
@OptIn(ExperimentalSharedTransitionApi::class)
private val LocalSharedElementClip = compositionLocalOf<SharedTransitionScope.OverlayClip?> { null }

/**
 * Keeps cards flying back from the viewer inside this box. A shared
 * element draws in an overlay above the whole app, so a card partly
 * scrolled under a search bar or tab row would otherwise paint over it.
 * Wrap the scrolling content, below the header.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun SharedElementViewport(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    var viewport by remember { mutableStateOf<Rect?>(null) }
    val clip =
        remember {
            object : SharedTransitionScope.OverlayClip {
                private val path = Path()

                override fun getClipPath(
                    sharedContentState: SharedTransitionScope.SharedContentState,
                    bounds: Rect,
                    layoutDirection: LayoutDirection,
                    density: Density,
                ): Path? =
                    viewport?.let {
                        path.reset()
                        path.addRect(it)
                        path
                    }
            }
        }
    Box(modifier = modifier.onGloballyPositioned { viewport = it.boundsInRoot() }) {
        CompositionLocalProvider(LocalSharedElementClip provides clip, content = content)
    }
}

/**
 * The shared-element modifier for one end of a card→viewer pair:
 * a plain no-op unless BOTH scopes exist, so previews, tests and any
 * host without the shell's wiring render exactly as before. The scopes
 * are read when the node composes, not when the chain is built —
 * a destination's AnimatedVisibilityScope only exists once its
 * content composes.
 *
 * [enabled] is the pair's membership switch. The viewer's pager keeps
 * the shown page's neighbours composed too, and a neighbour's key
 * matches its own grid card — v1.7.1 shipped exactly that, so on every
 * viewer exit the pre-composed neighbours configured matches as well
 * and their morphs flew back over whatever sat between them and their
 * cards (the search bar included) for the transition's duration before
 * vanishing. The gate is the caller's notion of the page the viewer is
 * actually showing; a page the viewer is not showing never joins a
 * pair. When the flag flips, this factory rebuilds the chain as a
 * no-op, so a page that stops being shown leaves its pair cleanly.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
fun Modifier.sharedElementIfPossible(
    key: String,
    enabled: Boolean = true,
): Modifier =
    composed {
        val sharedScope = LocalSharedTransitionScope.current
        val visibilityScope = LocalNavAnimatedVisibilityScope.current
        // Only grid cards sit in a viewport, so only the trip back is
        // clipped; the viewer page still opens to full screen.
        val viewportClip = LocalSharedElementClip.current
        if (!enabled || sharedScope == null || visibilityScope == null) {
            Modifier
        } else {
            with(sharedScope) {
                val state = rememberSharedContentState(key = key)
                if (viewportClip == null) {
                    Modifier.sharedElement(state, animatedVisibilityScope = visibilityScope)
                } else {
                    Modifier.sharedElement(
                        state,
                        animatedVisibilityScope = visibilityScope,
                        clipInOverlayDuringTransition = viewportClip,
                    )
                }
            }
        }
    }
