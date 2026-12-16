package com.cloudimage.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cloudimage.app.ui.onboarding.OnboardingScreen
import com.cloudimage.app.ui.theme.CloudimageTheme
import com.cloudimage.core.model.ThemeMode

/**
 * The root composable: owns the theme (dynamic colors follow preferences)
 * and picks between the first-run welcome flow and the main app scaffold.
 */
@Composable
fun CloudimageAppRoot(modifier: Modifier = Modifier) {
    val viewModel: AppViewModel = hiltViewModel()
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()

    // UI-audit R11: the theme mode rides the same preferences flow as
    // dynamic color — the theme recomposes the moment the setting lands.
    CloudimageTheme(
        themeMode = preferences?.themeMode ?: ThemeMode.SYSTEM,
        dynamicColor = preferences?.dynamicColorsEnabled ?: true,
    ) {
        val loaded = preferences
        when {
            // Still reading DataStore — the splash screen covers this window.
            loaded == null ->
                Box(
                    modifier =
                        modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background),
                )

            !loaded.onboardingCompleted ->
                OnboardingScreen(
                    onDone = viewModel::completeOnboarding,
                    // UI-audit R19: the first-launch dead end's way out —
                    // completes the flow and parks the Extensions route
                    // for the scaffold this switch is about to compose.
                    onAddSource = { sfwOnly ->
                        viewModel.completeOnboardingOpeningRoute(
                            sfwOnly,
                            com.cloudimage.app.navigation.TopLevelDestination.EXTENSIONS.route,
                        )
                    },
                )

            else -> CloudimageApp()
        }
    }
}
