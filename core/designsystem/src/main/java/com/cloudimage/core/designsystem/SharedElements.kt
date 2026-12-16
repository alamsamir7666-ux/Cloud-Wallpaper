package com.cloudimage.core.designsystem

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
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

/**
 * The shared-element modifier for one end of a card→viewer pair:
 * a plain no-op unless BOTH scopes exist, so previews, tests and any
 * host without the shell's wiring render exactly as before. The scopes
 * are read when the node composes, not when the chain is built —
 * a destination's AnimatedVisibilityScope only exists once its
 * content composes.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
fun Modifier.sharedElementIfPossible(key: String): Modifier =
    composed {
        val sharedScope = LocalSharedTransitionScope.current
        val visibilityScope = LocalNavAnimatedVisibilityScope.current
        if (sharedScope == null || visibilityScope == null) {
            Modifier
        } else {
            with(sharedScope) {
                Modifier.sharedElement(
                    rememberSharedContentState(key = key),
                    animatedVisibilityScope = visibilityScope,
                )
            }
        }
    }
