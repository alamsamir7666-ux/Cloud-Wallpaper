package com.cloudimage.core.designsystem

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/**
 * How many dark surfaces are behind the system bars right now. The theme
 * is the only writer of the bar icons' colour and reads this; screens
 * just say when they are dark. A count, not a saved-and-restored value:
 * two screens overlap during a transition and leave in either order.
 */
object SystemBarSurfaces {
    var darkCount by mutableIntStateOf(0)
        internal set
}

/** Asks for light system bar icons for as long as [active] holds. */
@Composable
fun DarkBehindSystemBars(active: Boolean = true) {
    DisposableEffect(active) {
        if (active) SystemBarSurfaces.darkCount++
        onDispose { if (active) SystemBarSurfaces.darkCount-- }
    }
}
