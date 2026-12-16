package com.cloudimage.feature.search

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.cloudimage.core.data.repository.SearchOutcome
import com.cloudimage.core.data.repository.SourceAlbum
import com.cloudimage.core.data.repository.SourceCategory
import com.cloudimage.core.data.repository.SourceInfo
import com.cloudimage.core.data.repository.SourceSection
import com.cloudimage.core.data.repository.WallpaperSources
import com.cloudimage.core.datastore.UserPreferencesRepository
import com.cloudimage.core.model.Page
import com.cloudimage.core.model.Wallpaper
import com.cloudimage.core.model.WallpaperDetails
import com.cloudimage.core.model.WallpaperQuery
import com.cloudimage.core.network.NetworkResult
import com.cloudimage.core.search.GLOBAL_SEARCH_PROVIDER_ID
import com.cloudimage.core.search.GlobalSearchFilters
import com.cloudimage.core.search.ImageSearchEngine
import com.cloudimage.core.search.ImageSearchError
import com.cloudimage.core.search.ImageSearchPage
import com.cloudimage.core.search.ImageSearchResult
import com.cloudimage.core.search.SearchAspect
import com.cloudimage.core.search.SearchSizeTier
import com.cloudimage.core.testing.MainDispatcherRule
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * The global search state machine: commits, pagination with cross-page
 * dedup, the barren-page walk, tier re-runs, history and failures —
 * plus the R16 additions: the scope switch, per-scope history and
 * "results that stay" between same-scope runs.
 */
class SearchViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @get:Rule
    val tmpFolder: TemporaryFolder = TemporaryFolder.builder().assureDeletion().build()

    private fun newViewModel(
        engine: ImageSearchEngine,
        scope: kotlinx.coroutines.CoroutineScope,
        sources: WallpaperSources = FakeSources(),
    ): SearchViewModel {
        val preferences =
            UserPreferencesRepository(
                PreferenceDataStoreFactory.create(scope = scope) {
                    tmpFolder.newFile("preferences_${System.nanoTime()}.preferences_pb")
                },
            )
        return SearchViewModel(engine = engine, sources = sources, userPreferencesRepository = preferences)
    }

    @Test
    fun initialStateIsIdle() =
        runTest {
            val viewModel = newViewModel(FakeEngine(), backgroundScope)

            val state = viewModel.state.first { it.gridColumns == 2 }

            assertTrue(state.isIdle)
            assertNull(state.activeQuery)
            assertTrue(state.results.isEmpty())
            assertTrue(state.history.isEmpty())
        }

    @Test
    fun committedSearchRecordsHistoryAndShowsResults() =
        runTest {
            val engine = FakeEngine()
            engine.script = { _, page, _ ->
                ImageSearchResult.Success(
                    ImageSearchPage(
                        results = listOf(result("a"), result("b")),
                        hasMore = true,
                        page = page,
                    ),
                )
            }
            val viewModel = newViewModel(engine, backgroundScope)

            viewModel.onQueryChange("mountain")
            viewModel.onSearchSubmit()

            val state = viewModel.state.first { it.results.isNotEmpty() }
            assertEquals("mountain", state.activeQuery)
            assertEquals(listOf("a", "b"), state.results.map { it.id })
            assertTrue(state.hasMore)
            assertNull(state.error)
            assertEquals("mountain", engine.calls.single().first)
            assertEquals(1, engine.calls.single().second)
            assertTrue(
                viewModel.state
                    .first { it.history.contains("mountain") }
                    .history
                    .contains("mountain"),
            )
        }

    @Test
    fun blankCommitsAreIgnored() =
        runTest {
            val engine = FakeEngine()
            val viewModel = newViewModel(engine, backgroundScope)

            viewModel.onQueryChange("   ")
            viewModel.onSearchSubmit()

            assertEquals(0, engine.calls.size)
            assertTrue(viewModel.state.value.isIdle)
        }

    @Test
    fun loadMoreAppendsAcrossPagesAndDedups() =
        runTest {
            val engine = FakeEngine()
            engine.script = { _, page, _ ->
                val ids =
                    when (page) {
                        1 -> listOf("a", "b")
                        else -> listOf("b", "c") // "b" again: modifier pages overlap
                    }
                ImageSearchResult.Success(
                    ImageSearchPage(results = ids.map { result(it) }, hasMore = page == 1, page = page),
                )
            }
            val viewModel = newViewModel(engine, backgroundScope)
            viewModel.onQueryChange("mountain")
            viewModel.onSearchSubmit()
            viewModel.state.first { it.results.isNotEmpty() }

            viewModel.loadMore()

            val state = viewModel.state.first { !it.isLoadingMore }
            assertEquals(listOf("a", "b", "c"), state.results.map { it.id })
            assertEquals(2, engine.calls.size)
            assertEquals(2, engine.calls[1].second)
        }

    @Test
    fun barrenPageWalksOnUntilSomethingNewLands() =
        runTest {
            val engine = FakeEngine()
            engine.script = { _, page, _ ->
                // Pages 1-2 are all-filtered (empty) while the RAW batch still
                // says more; page 3 finally lands something new.
                val ids =
                    when (page) {
                        1, 2 -> emptyList()
                        else -> listOf("a")
                    }
                ImageSearchResult.Success(
                    ImageSearchPage(results = ids.map { result(it) }, hasMore = true, page = page),
                )
            }
            val viewModel = newViewModel(engine, backgroundScope)
            viewModel.onQueryChange("mountain")
            viewModel.onSearchSubmit()

            val state = viewModel.state.first { engine.calls.size >= 3 }

            assertEquals(listOf("a"), state.results.map { it.id })
            assertEquals(listOf(1, 2, 3), engine.calls.map { it.second })
        }

    @Test
    fun failureSurfacesTheError() =
        runTest {
            val engine = FakeEngine()
            engine.script = { _, _, _ ->
                ImageSearchResult.Failure(ImageSearchError.RATE_LIMITED, "the engine is busy")
            }
            val viewModel = newViewModel(engine, backgroundScope)

            viewModel.onQueryChange("mountain")
            viewModel.onSearchSubmit()

            val state = viewModel.state.first { it.error != null }
            assertEquals(ImageSearchError.RATE_LIMITED, state.error)
            assertEquals("the engine is busy", state.errorDetail)
            assertTrue(state.results.isEmpty())
        }

    @Test
    fun loadMoreWithoutMorePagesDoesNothing() =
        runTest {
            val engine = FakeEngine()
            engine.script = { _, page, _ ->
                ImageSearchResult.Success(
                    ImageSearchPage(results = listOf(result("a")), hasMore = false, page = page),
                )
            }
            val viewModel = newViewModel(engine, backgroundScope)
            viewModel.onQueryChange("mountain")
            viewModel.onSearchSubmit()
            viewModel.state.first { it.results.isNotEmpty() }

            viewModel.loadMore()
            viewModel.loadMore()

            assertEquals(1, engine.calls.size)
        }

    @Test
    fun pickingATierReRunsTheActiveSearch() =
        runTest {
            val engine = FakeEngine()
            engine.script = { _, page, _ ->
                ImageSearchResult.Success(
                    ImageSearchPage(results = listOf(result("a")), hasMore = false, page = page),
                )
            }
            val viewModel = newViewModel(engine, backgroundScope)
            viewModel.onQueryChange("mountain")
            viewModel.onSearchSubmit()
            viewModel.state.first { it.results.isNotEmpty() }

            viewModel.onSizeTierSelected(SearchSizeTier.UHD)

            // The tier flag flips synchronously; the re-search rides a
            // DataStore write first, so wait for the call itself.
            val state = viewModel.state.first { engine.calls.size >= 2 }
            assertEquals(SearchSizeTier.UHD, engine.calls[1].third.sizeTier)
            assertEquals(SearchSizeTier.UHD, state.sizeTier)
            assertTrue(state.results.isNotEmpty())
        }

    @Test
    fun historySelectionSearchesVerbatim() =
        runTest {
            val engine = FakeEngine()
            engine.script = { _, page, _ ->
                ImageSearchResult.Success(
                    ImageSearchPage(results = listOf(result("a")), hasMore = false, page = page),
                )
            }
            val viewModel = newViewModel(engine, backgroundScope)

            viewModel.onSuggestionSelected("neon city")

            val state = viewModel.state.first { it.results.isNotEmpty() }
            assertEquals("neon city", state.activeQuery)
            assertEquals("neon city", engine.calls.single().first)
        }

    @Test
    fun clearingHistoryEmptiesTheIdleScreen() =
        runTest {
            val engine = FakeEngine()
            val preferences =
                UserPreferencesRepository(
                    PreferenceDataStoreFactory.create(scope = backgroundScope) {
                        tmpFolder.newFile("preferences_${System.nanoTime()}.preferences_pb")
                    },
                )
            preferences.addSearchQuery("cat")
            preferences.addSearchQuery("dog")
            val viewModel =
                SearchViewModel(engine = engine, sources = FakeSources(), userPreferencesRepository = preferences)
            viewModel.state.first { it.history.size == 2 }

            viewModel.onClearHistory()

            assertTrue(
                viewModel.state
                    .first { it.history.isEmpty() }
                    .history
                    .isEmpty(),
            )
        }

    // ---- UI-audit R16: results that stay, the scope switch, per-scope history ----

    @Test
    fun newRunKeepsThePreviousResultsOnScreen() =
        runTest {
            // F28: the second run of the SAME scope keeps the old grid
            // visible under the reloading flag — no blank spinner.
            val engine = FakeEngine()
            engine.script = { _, page, _ ->
                ImageSearchResult.Success(
                    ImageSearchPage(
                        results = listOf(result("first-$page")),
                        hasMore = false,
                        page = page,
                    ),
                )
            }
            val viewModel = newViewModel(engine, backgroundScope)
            viewModel.onQueryChange("mountain")
            viewModel.onSearchSubmit()
            viewModel.state.first { it.results.isNotEmpty() }

            viewModel.onQueryChange("valley")
            viewModel.onSearchSubmit()

            // Mid-run: the old results are still on screen, flagged.
            val midRun = viewModel.state.first { it.activeQuery == "valley" }
            assertTrue(midRun.isFirstLoading)
            assertTrue(midRun.isReloadingWithResults)
            assertEquals(listOf("first-1"), midRun.results.map { it.id })

            val landed = viewModel.state.first { !it.isFirstLoading && it.activeQuery == "valley" }
            assertEquals(listOf("first-1"), landed.results.map { it.id })
        }

    @Test
    fun scopeSwitchClearsResultsAndKeepsChips() =
        runTest {
            val engine = FakeEngine()
            engine.script = { _, page, _ ->
                ImageSearchResult.Success(
                    ImageSearchPage(results = listOf(result("a")), hasMore = false, page = page),
                )
            }
            val viewModel = newViewModel(engine, backgroundScope)
            viewModel.onAspectSelected(SearchAspect.PORTRAIT)
            viewModel.onQueryChange("mountain")
            viewModel.onSearchSubmit()
            viewModel.state.first { it.results.isNotEmpty() }

            viewModel.onScopeSelected(SearchViewModel.SearchScope.SOURCES)

            val state = viewModel.state.value
            assertTrue(state.results.isEmpty())
            assertNull(state.activeQuery)
            assertTrue(state.isIdle)
            // The chips survive the switch: a portrait filter still means
            // portrait whichever engine the field points at.
            assertEquals(SearchAspect.PORTRAIT, state.aspect)
        }

    @Test
    fun eachScopeKeepsItsOwnHistory() =
        runTest {
            // F30: a term searched on the web is not a suggestion inside
            // a source, and the other way round.
            val engine = FakeEngine()
            engine.script = { _, page, _ ->
                ImageSearchResult.Success(
                    ImageSearchPage(results = listOf(result("a")), hasMore = false, page = page),
                )
            }
            // The SOURCES scope needs its engine to answer, or the
            // run never lands anything to wait on.
            val sources = FakeSources()
            sources.script = { _, _ ->
                NetworkResult.Success(SearchOutcome(page = Page(wallpapers = listOf(sourceResult("s1")))))
            }
            val preferences =
                UserPreferencesRepository(
                    PreferenceDataStoreFactory.create(scope = backgroundScope) {
                        tmpFolder.newFile("preferences_${System.nanoTime()}.preferences_pb")
                    },
                )
            val viewModel =
                SearchViewModel(engine = engine, sources = sources, userPreferencesRepository = preferences)

            viewModel.onQueryChange("web-term")
            viewModel.onSearchSubmit()
            viewModel.state.first { it.results.isNotEmpty() }

            viewModel.onScopeSelected(SearchViewModel.SearchScope.SOURCES)
            viewModel.onQueryChange("sources-term")
            viewModel.onSearchSubmit()
            viewModel.state.first { it.results.isNotEmpty() && it.scope == SearchViewModel.SearchScope.SOURCES }

            // The sources scope's idle screen shows only its own ledger.
            viewModel.onScopeSelected(SearchViewModel.SearchScope.WEB)
            val webHistory = viewModel.state.first { it.scope == SearchViewModel.SearchScope.WEB }.history
            assertTrue(webHistory.contains("web-term"))
            assertFalse(webHistory.contains("sources-term"))
            viewModel.onScopeSelected(SearchViewModel.SearchScope.SOURCES)
            val sourcesHistory = viewModel.state.first { it.scope == SearchViewModel.SearchScope.SOURCES }.history
            assertTrue(sourcesHistory.contains("sources-term"))
            assertFalse(sourcesHistory.contains("web-term"))
        }

    @Test
    fun sourcesScopeSearchesTheMergedRepository() =
        runTest {
            val sources = FakeSources()
            sources.script = { query, page ->
                NetworkResult.Success(
                    SearchOutcome(
                        page =
                            Page(
                                wallpapers = listOf(sourceResult("s1"), sourceResult("s2")),
                                nextPage = if (page == 1) 2 else null,
                            ),
                    ),
                )
            }
            val viewModel = newViewModel(FakeEngine(), backgroundScope, sources)

            viewModel.onScopeSelected(SearchViewModel.SearchScope.SOURCES)
            viewModel.onQueryChange("forest")
            viewModel.onSearchSubmit()

            val state = viewModel.state.first { it.results.isNotEmpty() }
            assertEquals(SearchViewModel.SearchScope.SOURCES, state.resultsScope)
            assertEquals(listOf("s1", "s2"), state.results.map { it.id })
            assertTrue(state.hasMore)
            assertEquals(
                "forest",
                sources
                    .calls
                    .single()
                    .first
                    .text,
            )
            assertEquals(1, sources.calls.single().second)
        }

    @Test
    fun aspectChipReRunsTheActiveSearchWithTheFilter() =
        runTest {
            val engine = FakeEngine()
            engine.script = { _, page, _ ->
                ImageSearchResult.Success(
                    ImageSearchPage(results = listOf(result("a")), hasMore = false, page = page),
                )
            }
            val viewModel = newViewModel(engine, backgroundScope)
            viewModel.onQueryChange("mountain")
            viewModel.onSearchSubmit()
            viewModel.state.first { it.results.isNotEmpty() }

            viewModel.onAspectSelected(SearchAspect.PORTRAIT)

            val state = viewModel.state.first { engine.calls.size >= 2 }
            assertEquals(SearchAspect.PORTRAIT, engine.calls[1].third.aspect)
            assertEquals(SearchAspect.PORTRAIT, state.aspect)
        }

    @Test
    fun sourcesScopeAppliesTheAspectFilterLocally() =
        runTest {
            // The sources hosts have no aspect vocabulary — the scope
            // verifies the shape itself, the same honesty rule the web
            // engines apply at parse time.
            val sources = FakeSources()
            sources.script = { _, page ->
                NetworkResult.Success(
                    SearchOutcome(
                        page =
                            Page(
                                wallpapers =
                                    listOf(
                                        sourceResult("portrait", width = 1080, height = 1920),
                                        sourceResult("landscape", width = 1920, height = 1080),
                                    ),
                                nextPage = null,
                            ),
                    ),
                )
            }
            val viewModel = newViewModel(FakeEngine(), backgroundScope, sources)
            viewModel.onScopeSelected(SearchViewModel.SearchScope.SOURCES)
            viewModel.onAspectSelected(SearchAspect.PORTRAIT)
            viewModel.onQueryChange("forest")
            viewModel.onSearchSubmit()

            val state = viewModel.state.first { it.results.isNotEmpty() }
            assertEquals(listOf("portrait"), state.results.map { it.id })
        }

    private fun result(id: String): Wallpaper =
        Wallpaper(
            id = id,
            providerId = GLOBAL_SEARCH_PROVIDER_ID,
            thumbUrl = "https://thumbs.example.com/$id",
            fullUrl = "https://images.example.com/$id",
            title = "result $id",
            width = 3840,
            height = 2160,
            sourceUrl = "https://www.example.com/$id",
        )

    /** A sources-engine result: a real source id, wall-shaped. */
    private fun sourceResult(
        id: String,
        width: Int = 3840,
        height: Int = 2160,
    ): Wallpaper =
        Wallpaper(
            id = id,
            providerId = "wallhaven",
            thumbUrl = "https://thumbs.example.com/$id",
            fullUrl = "https://images.example.com/$id",
            title = "source result $id",
            width = width,
            height = height,
            sourceUrl = "https://www.example.com/$id",
        )

    /** A scripted engine that records every call. */
    private class FakeEngine : ImageSearchEngine {
        override val name = "fake"

        val calls = mutableListOf<Triple<String, Int, GlobalSearchFilters>>()

        var script: (String, Int, GlobalSearchFilters) -> ImageSearchResult = { _, _, _ ->
            ImageSearchResult.Failure(ImageSearchError.NETWORK)
        }

        override suspend fun search(
            query: String,
            page: Int,
            filters: GlobalSearchFilters,
        ): ImageSearchResult {
            calls += Triple(query, page, filters)
            return script(query, page, filters)
        }
    }

    /** A scripted sources facade that records the queries it answers. */
    private class FakeSources : WallpaperSources {
        val calls = mutableListOf<Pair<WallpaperQuery, Int>>()

        override val sources: kotlinx.coroutines.flow.StateFlow<List<SourceInfo>?> =
            kotlinx.coroutines.flow.MutableStateFlow(null)

        override val loadFailures: kotlinx.coroutines.flow.StateFlow<Map<String, String>> =
            kotlinx.coroutines.flow.MutableStateFlow(emptyMap())

        var script: (WallpaperQuery, Int) -> NetworkResult<SearchOutcome> =
            { _, _ ->
                NetworkResult.Success(
                    SearchOutcome(page = Page(wallpapers = emptyList())),
                )
            }

        override suspend fun search(
            query: WallpaperQuery,
            page: Int,
            sourceId: String?,
        ): NetworkResult<SearchOutcome> {
            calls += query to page
            return script(query, page)
        }

        override suspend fun suggestTags(
            query: String,
            sourceId: String?,
        ): List<String> = emptyList()

        override suspend fun refresh() {}

        override suspend fun sections(sourceId: String?) = NetworkResult.Success(emptyList<SourceSection>())

        override suspend fun details(wallpaper: Wallpaper) = NetworkResult.Success(WallpaperDetails(wallpaper = wallpaper))

        override suspend fun categories(sourceId: String) = NetworkResult.Success(emptyList<SourceCategory>())

        override suspend fun homeAlbums(sourceId: String) = NetworkResult.Success(emptyList<SourceAlbum>())

        override suspend fun albums(
            sourceId: String,
            categoryId: String,
        ) = NetworkResult.Success(emptyList<SourceAlbum>())

        override suspend fun albumWallpapers(
            sourceId: String,
            albumId: String,
        ) = NetworkResult.Success(emptyList<Wallpaper>())

        override suspend fun searchAlbums(
            sourceId: String,
            query: String,
        ) = NetworkResult.Success(emptyList<SourceAlbum>())
    }
}
