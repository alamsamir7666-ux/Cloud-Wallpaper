package com.cloudimage.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cloudimage.core.data.navigation.TabReselectionSignal
import com.cloudimage.core.data.viewer.ViewerSession
import com.cloudimage.core.datastore.UserPreferencesRepository
import com.cloudimage.core.model.UserPreferences
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * App-shell state: decides between the first-run onboarding and the main
 * scaffold, and keeps the theme's dynamic-color switch in sync with
 * preferences. Also hands the navigation graph the [ViewerSession] the
 * grids park their lists in, so the fullscreen viewer can page through
 * them with sideways swipes, and the bottom bar the
 * [TabReselectionSignal] it fires when the user re-taps the destination
 * already on screen (UI-audit R15).
 *
 * [preferences] is null only until DataStore's first emission arrives —
 * the splash screen covers that window.
 */
@HiltViewModel
class AppViewModel
    @Inject
    constructor(
        private val userPreferencesRepository: UserPreferencesRepository,
        val viewerSession: ViewerSession,
        val tabReselectionSignal: TabReselectionSignal,
    ) : ViewModel() {
        val preferences: StateFlow<UserPreferences?> =
            userPreferencesRepository.preferences
                .stateIn(viewModelScope, SharingStarted.Eagerly, null)

        /**
         * UI-audit R19: a route the shell navigates to once the scaffold
         * exists — onboarding's "Add a source" completes the flow AND asks
         * to open Extensions, which is impossible to navigate to from a
         * screen that composes before the NavHost does. The consumer
         * navigates and nulls it in one move; null means nothing is
         * pending.
         */
        private val _pendingRoute = MutableStateFlow<String?>(null)
        val pendingRoute: StateFlow<String?> = _pendingRoute

        /** Finishes the welcome flow, applying the content-safety choice. */
        fun completeOnboarding(sfwOnly: Boolean) {
            viewModelScope.launch {
                userPreferencesRepository.setSfwOnly(sfwOnly)
                userPreferencesRepository.setOnboardingCompleted()
            }
        }

        /**
         * UI-audit R19: completes the flow like [completeOnboarding] and
         * parks [route] for the scaffold to open — the first-launch dead
         * end (empty Browse, no way out) is prevented, not explained.
         */
        fun completeOnboardingOpeningRoute(
            sfwOnly: Boolean,
            route: String,
        ) {
            _pendingRoute.value = route
            completeOnboarding(sfwOnly)
        }

        /**
         * Consumes the parked route; null when nothing was pending. The
         * read-then-clear pair is safe on the main thread (the only
         * thread that ever calls this — the scaffold's first effect).
         */
        fun takePendingRoute(): String? {
            val route = _pendingRoute.value
            _pendingRoute.value = null
            return route
        }
    }

