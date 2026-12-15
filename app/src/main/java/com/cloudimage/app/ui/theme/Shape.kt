package com.cloudimage.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/**
 * UI-audit R11: the shape and spacing tokens, in one place. The corners
 * are the values the screens already use — cards 16, lookalike cards 12,
 * bars and sheets 16 — promoted from repeated literals to the theme, so
 * the next screen inherits them instead of picking a new number.
 */
val CloudimageShapes =
    Shapes(
        extraSmall = RoundedCornerShape(8.dp),
        small = RoundedCornerShape(12.dp),
        medium = RoundedCornerShape(16.dp),
        large = RoundedCornerShape(20.dp),
        extraLarge = RoundedCornerShape(28.dp),
    )

/** The app's 4 dp base spacing scale — one rhythm for gaps and padding. */
object Spacing {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 20.dp
    val xxl = 24.dp
    val xxxl = 32.dp
}
