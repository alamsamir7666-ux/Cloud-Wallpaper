package com.cloudimage.app.ui

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.cloudimage.core.data.navigation.TabReselectionSignal
import com.cloudimage.core.data.viewer.ViewerSession
import com.cloudimage.core.datastore.UserPreferencesRepository
import com.cloudimage.core.model.UserPreferences
import com.cloudimage.core.testing.MainDispatcherRule
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AppViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @get:Rule
    val tmpFolder: TemporaryFolder = TemporaryFolder.builder().assureDeletion().build()

    @Test
    fun preferencesStartNullThenEmitDefaults() =
        runTest {
            val preferences = newPreferences()

            val viewModel = AppViewModel(preferences, ViewerSession(), TabReselectionSignal())

            assertNull(viewModel.preferences.value)
            assertEquals(UserPreferences(), viewModel.preferences.first { it != null })
        }

    @Test
    fun completingOnboardingPersistsTheSfwChoice() =
        runTest {
            val preferences = newPreferences()
            val viewModel = AppViewModel(preferences, ViewerSession(), TabReselectionSignal())

            viewModel.completeOnboarding(sfwOnly = false)

            val result = preferences.preferences.first { it.onboardingCompleted }
            assertEquals(false, result.sfwOnly)
        }

    @Test
    fun completingOnboardingKeepsTheDefaultSfwChoice() =
        runTest {
            val preferences = newPreferences()
            val viewModel = AppViewModel(preferences, ViewerSession(), TabReselectionSignal())

            viewModel.completeOnboarding(sfwOnly = true)

            val result = preferences.preferences.first { it.onboardingCompleted }
            assertEquals(true, result.sfwOnly)
        }

    @Test
    fun addSourceParksTheRouteAndCompletesTheFlow() =
        runTest {
            val preferences = newPreferences()
            val viewModel = AppViewModel(preferences, ViewerSession(), TabReselectionSignal())

            viewModel.completeOnboardingOpeningRoute(sfwOnly = true, route = "extensions")

            // The route is parked for the scaffold to consume, and the
            // flow completed underneath it.
            assertEquals("extensions", viewModel.pendingRoute.value)
            val result = preferences.preferences.first { it.onboardingCompleted }
            assertEquals(true, result.sfwOnly)
        }

    @Test
    fun takingThePendingRouteClearsIt() =
        runTest {
            val preferences = newPreferences()
            val viewModel = AppViewModel(preferences, ViewerSession(), TabReselectionSignal())
            viewModel.completeOnboardingOpeningRoute(sfwOnly = true, route = "extensions")

            assertEquals("extensions", viewModel.takePendingRoute())
            // Consumed exactly once — the second ask answers null.
            assertNull(viewModel.takePendingRoute())
            assertNull(viewModel.pendingRoute.value)
        }

    private fun TestScope.newPreferences(): UserPreferencesRepository =
        UserPreferencesRepository(
            PreferenceDataStoreFactory.create(scope = backgroundScope) {
                tmpFolder.newFile("preferences_${System.nanoTime()}.preferences_pb")
            },
        )
}
