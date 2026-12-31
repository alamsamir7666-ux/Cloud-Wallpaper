package com.cloudimage.app.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.cloudimage.core.designsystem.SystemBarSurfaces
import com.cloudimage.core.model.ThemeMode

private val LightColors =
    lightColorScheme(
        primary = md_light_primary,
        onPrimary = md_light_onPrimary,
        primaryContainer = md_light_primaryContainer,
        onPrimaryContainer = md_light_onPrimaryContainer,
        secondary = md_light_secondary,
        onSecondary = md_light_onSecondary,
        secondaryContainer = md_light_secondaryContainer,
        onSecondaryContainer = md_light_onSecondaryContainer,
        tertiary = md_light_tertiary,
        onTertiary = md_light_onTertiary,
        tertiaryContainer = md_light_tertiaryContainer,
        onTertiaryContainer = md_light_onTertiaryContainer,
        error = md_light_error,
        onError = md_light_onError,
        errorContainer = md_light_errorContainer,
        onErrorContainer = md_light_onErrorContainer,
        background = md_light_background,
        onBackground = md_light_onBackground,
        surface = md_light_surface,
        onSurface = md_light_onSurface,
        surfaceVariant = md_light_surfaceVariant,
        onSurfaceVariant = md_light_onSurfaceVariant,
        outline = md_light_outline,
        outlineVariant = md_light_outlineVariant,
        inverseSurface = md_light_inverseSurface,
        inverseOnSurface = md_light_inverseOnSurface,
        inversePrimary = md_light_inversePrimary,
        scrim = md_light_scrim,
        // UI-audit R11: the container ramp in the teal family — before,
        // these reads fell back to material3's baseline palette and the
        // browse FAB rendered in a grey that belonged to no brand.
        surfaceContainerLowest = md_light_surfaceContainerLowest,
        surfaceContainerLow = md_light_surfaceContainerLow,
        surfaceContainer = md_light_surfaceContainer,
        surfaceContainerHigh = md_light_surfaceContainerHigh,
        surfaceContainerHighest = md_light_surfaceContainerHighest,
        surfaceBright = md_light_surfaceBright,
        surfaceDim = md_light_surfaceDim,
    )

private val DarkColors =
    darkColorScheme(
        primary = md_dark_primary,
        onPrimary = md_dark_onPrimary,
        primaryContainer = md_dark_primaryContainer,
        onPrimaryContainer = md_dark_onPrimaryContainer,
        secondary = md_dark_secondary,
        onSecondary = md_dark_onSecondary,
        secondaryContainer = md_dark_secondaryContainer,
        onSecondaryContainer = md_dark_onSecondaryContainer,
        tertiary = md_dark_tertiary,
        onTertiary = md_dark_onTertiary,
        tertiaryContainer = md_dark_tertiaryContainer,
        onTertiaryContainer = md_dark_onTertiaryContainer,
        error = md_dark_error,
        onError = md_dark_onError,
        errorContainer = md_dark_errorContainer,
        onErrorContainer = md_dark_onErrorContainer,
        background = md_dark_background,
        onBackground = md_dark_onBackground,
        surface = md_dark_surface,
        onSurface = md_dark_onSurface,
        surfaceVariant = md_dark_surfaceVariant,
        onSurfaceVariant = md_dark_onSurfaceVariant,
        outline = md_dark_outline,
        outlineVariant = md_dark_outlineVariant,
        inverseSurface = md_dark_inverseSurface,
        inverseOnSurface = md_dark_inverseOnSurface,
        inversePrimary = md_dark_inversePrimary,
        scrim = md_dark_scrim,
        // UI-audit R11: the dark container ramp, same teal family.
        surfaceContainerLowest = md_dark_surfaceContainerLowest,
        surfaceContainerLow = md_dark_surfaceContainerLow,
        surfaceContainer = md_dark_surfaceContainer,
        surfaceContainerHigh = md_dark_surfaceContainerHigh,
        surfaceContainerHighest = md_dark_surfaceContainerHighest,
        surfaceBright = md_dark_surfaceBright,
        surfaceDim = md_dark_surfaceDim,
    )

/**
 * UI-audit R11: the AMOLED scheme — the dark teal palette with true black
 * surfaces, for OLED panels where every non-black pixel costs battery.
 * AMOLED ignores dynamic color: the point of the mode is the black.
 */
private val AmoledColors =
    darkColorScheme(
        primary = md_amoled_primary,
        onPrimary = md_amoled_onPrimary,
        primaryContainer = md_amoled_primaryContainer,
        onPrimaryContainer = md_amoled_onPrimaryContainer,
        secondary = md_amoled_secondary,
        onSecondary = md_amoled_onSecondary,
        secondaryContainer = md_amoled_secondaryContainer,
        onSecondaryContainer = md_amoled_onSecondaryContainer,
        tertiary = md_amoled_tertiary,
        onTertiary = md_amoled_onTertiary,
        tertiaryContainer = md_amoled_tertiaryContainer,
        onTertiaryContainer = md_amoled_onTertiaryContainer,
        error = md_amoled_error,
        onError = md_amoled_onError,
        errorContainer = md_amoled_errorContainer,
        onErrorContainer = md_amoled_onErrorContainer,
        background = md_amoled_background,
        onBackground = md_amoled_onBackground,
        surface = md_amoled_surface,
        onSurface = md_amoled_onSurface,
        surfaceVariant = md_amoled_surfaceVariant,
        onSurfaceVariant = md_amoled_onSurfaceVariant,
        outline = md_amoled_outline,
        outlineVariant = md_amoled_outlineVariant,
        inverseSurface = md_amoled_inverseSurface,
        inverseOnSurface = md_amoled_inverseOnSurface,
        inversePrimary = md_amoled_inversePrimary,
        scrim = md_amoled_scrim,
        surfaceContainerLowest = md_amoled_surfaceContainerLowest,
        surfaceContainerLow = md_amoled_surfaceContainerLow,
        surfaceContainer = md_amoled_surfaceContainer,
        surfaceContainerHigh = md_amoled_surfaceContainerHigh,
        surfaceContainerHighest = md_amoled_surfaceContainerHighest,
        surfaceBright = md_amoled_surfaceBright,
        surfaceDim = md_amoled_surfaceDim,
    )

/**
 * Material 3 theme with dynamic color on Android 12+ (theme follows the
 * user's current wallpaper) and the Cloudimage teal brand palette otherwise.
 *
 * UI-audit R11: [themeMode] is the Appearance setting the app never had —
 * SYSTEM follows the platform, LIGHT and DARK force one side, AMOLED
 * picks the true-black scheme. Dynamic color still wins the palette for
 * SYSTEM/LIGHT/DARK; AMOLED keeps its black. The shapes come from
 * [CloudimageShapes] — the card corners promoted to the theme.
 */
@Composable
fun CloudimageTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val colorScheme =
        when {
            themeMode == ThemeMode.AMOLED -> AmoledColors
            dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
                val context = LocalContext.current
                if (systemDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            }

            themeMode == ThemeMode.DARK || (themeMode == ThemeMode.SYSTEM && systemDark) -> DarkColors
            else -> LightColors
        }

    SystemBarIcons(lightBackground = colorScheme.background.luminance() > 0.5f)

    MaterialTheme(
        colorScheme = colorScheme,
        typography = CloudimageTypography,
        shapes = CloudimageShapes,
        content = content,
    )
}

/**
 * Dark icons over a light background, light icons otherwise — including
 * while a screen has something dark behind the bars. Follows the app's
 * own theme, which can differ from the system's.
 */
@Composable
private fun SystemBarIcons(lightBackground: Boolean) {
    val view = LocalView.current
    val overDark = SystemBarSurfaces.darkCount > 0
    DisposableEffect(view, lightBackground, overDark) {
        val window = (view.context as? Activity)?.window
        if (window != null) {
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = lightBackground && !overDark
            controller.isAppearanceLightNavigationBars = lightBackground && !overDark
            // Three-button navigation gets a system scrim by default, which
            // would sit as a pale strip under the fullscreen viewer.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                window.isNavigationBarContrastEnforced = !overDark
            }
        }
        onDispose {}
    }
}
