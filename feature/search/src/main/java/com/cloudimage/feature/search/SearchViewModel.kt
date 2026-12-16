package com.cloudimage.feature.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cloudimage.core.data.repository.WallpaperSources
import com.cloudimage.core.datastore.UserPreferencesRepository
import com.cloudimage.core.model.ContentRating
import com.cloudimage.core.model.Wallpaper
import com.cloudimage.core.model.WallpaperQuery
import com.cloudimage.core.model.WallpaperSorting
import com.cloudimage.core.network.NetworkError
import com.cloudimage.core.network.NetworkResult
import com.cloudimage.core.search.GlobalSearchFilters
import com.cloudimage.core.search.ImageSearchEngine
import com.cloudimage.core.search.ImageSearchError
import com.cloudimage.core.search.ImageSearchPage
import com.cloudimage.core.search.ImageSearchResult
import com.cloudimage.core.search.SearchAspect
import com.cloudimage.core.search.SearchSizeTier
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * UI-audit R16 — one search, two engines behind it.
 *
 * The screen offers one field with a scope switch: WEB (the global image
 * search of v1.2.0) and SOURCES (the installed providers' merged search,
 * the browse tab's own engine). Each scope keeps its OWN history (F30: a
 * term searched on the web is not a suggestion inside a source), its own
 * chips — the size tiers are web-only, the aspect tier is both — and
 * its own pagination model, because the two engines answer different
 * questions ("what does the internet have" against "what do my sources
 * have").
 *
 * The state machine keeps the v1.2.0 guarantees (cross-page dedup, the
 * barren-page walk, cancel-on-new-commit) and adds the R16 guarantee the
 * audit named "results that stay": a new run of the SAME scope keeps the
 * previous results on screen while the new ones load (F28: no blank
 * spinner between runs), and only a scope SWITCH clears — a different
 * scope is a different question, and mixing answers on one grid would
 * read as noise.
 */
@HiltViewModel
class SearchViewModel
    @Inject
    constructor(
        private val engine: ImageSearchEngine,
        private val sources: WallpaperSources,
        private val userPreferencesRepository: UserPreferencesRepository,
    ) : ViewModel() {
        /** UI-audit R16: the two engines one field fronts. */
        enum class SearchScope {
            /** The global web image search (v1.2.0). */
            WEB,

            /** The installed sources' merged search (the browse model). */
            SOURCES,
        }

        data class SearchUiState(
            /** Live text-field content; not committed until submit. */
            val query: String = "",
            /** The query the current results answer; null on the idle screen. */
            val activeQuery: String? = null,
            val scope: SearchScope = SearchScope.WEB,
            val sizeTier: SearchSizeTier = SearchSizeTier.ANY,
            /** UI-audit R16: the shape filter — both scopes verify it. */
            val aspect: SearchAspect = SearchAspect.ANY,
            val results: List<Wallpaper> = emptyList(),
            /**
             * R16: the scope the on-screen results came from — the
             * keep-results decision reads it (same scope keeps, a switch
             * clears), and it survives a fresh search starting so a
             * mid-run cancel cannot leave a half-cleared grid.
             */
            val resultsScope: SearchScope? = null,
            val isFirstLoading: Boolean = false,
            val isLoadingMore: Boolean = false,
            val hasMore: Boolean = false,
            val error: ImageSearchError? = null,
            val errorDetail: String? = null,
            val history: List<String> = emptyList(),
            val gridColumns: Int = 2,
        ) {
            val isIdle: Boolean get() = activeQuery == null && !isFirstLoading
            val showEmptyState: Boolean
                get() = activeQuery != null && !isFirstLoading && results.isEmpty() && error == null

            /** R16: true when the previous results are still on screen under a new run. */
            val isReloadingWithResults: Boolean
                get() = isFirstLoading && results.isNotEmpty()
        }

        private val _state = MutableStateFlow(SearchUiState())
        val state: StateFlow<SearchUiState> = _state

        /** Result ids already on screen — the cross-page dedup. */
        private val seenIds = HashSet<String>()

        /** The page the next loadMore will fetch. */
        private var nextPage = 1

        /**
         * R16: true while a keep-results run is in flight — the first page
         * that lands replaces the kept grid instead of appending to it.
         */
        private var pendingFreshRun = false

        /** R16: each ledger's latest snapshot, so a scope switch swaps the
         *  visible history without waiting for a DataStore emission. */
        private var webHistorySnapshot: List<String> = emptyList()
        private var sourcesHistorySnapshot: List<String> = emptyList()

        private var searchJob: Job? = null

        init {
            viewModelScope.launch { engine.prewarm() }
            viewModelScope.launch {
                // Both ledgers stream; the state rides the scope's own.
                combine(
                    userPreferencesRepository.searchHistory(UserPreferencesRepository.SearchScope.WEB),
                    userPreferencesRepository.searchHistory(UserPreferencesRepository.SearchScope.SOURCES),
                    userPreferencesRepository.preferences,
                ) { web, sources, preferences ->
                    Triple(web, sources, preferences.gridColumns)
                }.collect { (web, sources, columns) ->
                    webHistorySnapshot = web
                    sourcesHistorySnapshot = sources
                    _state.update {
                        it.copy(
                            history = if (it.scope == SearchScope.WEB) web else sources,
                            gridColumns = columns,
                        )
                    }
                }
            }
        }

        fun onQueryChange(text: String) = _state.update { it.copy(query = text) }

        /** Commits the field's text as a search. Blank commits are ignored. */
        fun onSearchSubmit() {
            val query = _state.value.query.trim()
            if (query.isEmpty()) return
            runSearch(query)
        }

        /** A history row or suggestion: search [text] verbatim. */
        fun onSuggestionSelected(text: String) {
            _state.update { it.copy(query = text) }
            runSearch(text.trim())
        }

        /**
         * UI-audit R16: the scope switch. It clears the field and the
         * results — a different scope is a different question — but NOT
         * the chips: a user who filtered by portrait still means
         * portrait, whichever engine the field points at.
         */
        fun onScopeSelected(scope: SearchScope) {
            if (scope == _state.value.scope) return
            searchJob?.cancel()
            seenIds.clear()
            pendingFreshRun = false
            _state.update {
                it.copy(
                    scope = scope,
                    query = "",
                    activeQuery = null,
                    results = emptyList(),
                    resultsScope = null,
                    isFirstLoading = false,
                    isLoadingMore = false,
                    hasMore = false,
                    error = null,
                    errorDetail = null,
                    // The visible ledger flips with the scope immediately —
                    // the snapshots the combine keeps fresh make the switch
                    // read as one atomic change, not a history flash.
                    history = if (scope == SearchScope.WEB) webHistorySnapshot else sourcesHistorySnapshot,
                )
            }
        }

        /**
         * Picks a new size tier (WEB only — the sources' hosts have no
         * such vocabulary). With results on screen the query re-runs —
         * a filter that only shaped future searches would read as broken.
         */
        fun onSizeTierSelected(tier: SearchSizeTier) {
            if (tier == _state.value.sizeTier) return
            _state.update { it.copy(sizeTier = tier) }
            _state.value.activeQuery?.let { runSearch(it) }
        }

        /** Picks a new aspect tier; re-runs the active query like the size row. */
        fun onAspectSelected(aspect: SearchAspect) {
            if (aspect == _state.value.aspect) return
            _state.update { it.copy(aspect = aspect) }
            _state.value.activeQuery?.let { runSearch(it) }
        }

        fun onRetry() {
            _state.value.activeQuery?.let { runSearch(it) }
        }

        /** The grid's near-the-end hook; guards make it safe to call freely. */
        fun loadMore() {
            val current = _state.value
            if (current.activeQuery == null || current.isFirstLoading || current.isLoadingMore) return
            if (!current.hasMore || current.error != null) return
            continueJob(current.activeQuery, append = true)
        }

        /** Clears the scope's own ledger (R16: one history per scope). */
        fun onClearHistory() {
            viewModelScope.launch {
                userPreferencesRepository.clearSearchHistory(_state.value.scope.toLedger())
            }
        }

        private fun runSearch(query: String) {
            searchJob?.cancel()
            seenIds.clear()
            nextPage = 1
            // R16 "results that stay" (F28): the previous results of THIS
            // scope stay on screen while the new query runs; only a scope
            // switch or a first search clears the grid. The run IS a load
            // either way — isFirstLoading stays true so the grid shows the
            // kept results under the "reloading" capsule (isReloading),
            // the full-screen spinner only ever covers an empty grid, and
            // the first page that lands REPLACES the kept batch
            // (appendPage) — the kept grid is a loading state, never part
            // of the new answer.
            val keepResults =
                _state.value.results.isNotEmpty() && _state.value.resultsScope == _state.value.scope
            pendingFreshRun = keepResults
            _state.update {
                it.copy(
                    activeQuery = query,
                    results = if (keepResults) it.results else emptyList(),
                    resultsScope = it.scope,
                    isFirstLoading = true,
                    isLoadingMore = false,
                    hasMore = false,
                    error = null,
                    errorDetail = null,
                )
            }
            searchJob =
                viewModelScope.launch {
                    userPreferencesRepository.addSearchQuery(query, _state.value.scope.toLedger())
                    if (_state.value.scope == SearchScope.WEB) {
                        fetchWebPages(query)
                    } else {
                        fetchSourcesPage(query, append = false)
                    }
                }
        }

        private fun continueJob(
            query: String,
            append: Boolean,
        ) {
            searchJob?.cancel()
            searchJob =
                viewModelScope.launch {
                    if (append) _state.update { it.copy(isLoadingMore = true, error = null, errorDetail = null) }
                    if (_state.value.scope == SearchScope.WEB) {
                        fetchWebPages(query)
                    } else {
                        fetchSourcesPage(query, append = append)
                    }
                }
        }

        /**
         * Walks the web engine's pages until one of them contributes
         * something new — or the walk hits its bounds. The bound exists
         * because the engine legally returns all-filtered pages with
         * `hasMore = true` (raw batch vs. exact tier); an endless walk
         * would spin the footer's spinner forever on a query the tiers
         * cannot satisfy.
         */
        private suspend fun fetchWebPages(query: String) {
            var barrenPages = 0
            while (true) {
                val page = nextPage
                val filters = currentFilters()
                when (val outcome = engine.search(query, page, filters)) {
                    is ImageSearchResult.Success -> {
                        val before = _state.value.results.size
                        appendPage(outcome.page)
                        nextPage = page + 1
                        val appended = _state.value.results.size - before
                        if (appended == 0 && outcome.page.hasMore && barrenPages < MAX_BARREN_PAGES) {
                            barrenPages++
                            continue
                        }
                        return
                    }
                    is ImageSearchResult.Failure -> {
                        _state.update {
                            it.copy(
                                isFirstLoading = false,
                                isLoadingMore = false,
                                error = outcome.error,
                                errorDetail = outcome.detail,
                            )
                        }
                        return
                    }
                }
            }
        }

        /**
         * R16: the SOURCES scope's contract — the sources' merged search
         * serves cursor pages ([Page.nextPage]), so each loadMore is one
         * merged call and "hasMore" rides the cursor. A fresh run
         * (append = false) REPLACES the kept results once it lands — the
         * keep only covers the loading window — and rebuilds the seen-id
         * set from the landing page; a loadMore appends through the same
         * dedup the web path uses.
         */
        private suspend fun fetchSourcesPage(
            query: String,
            append: Boolean,
        ) {
            val page = nextPage
            val sfwOnly = userPreferencesRepository.preferences.first().sfwOnly
            val searchQuery =
                WallpaperQuery(
                    text = query,
                    contentRatings =
                        if (sfwOnly) {
                            setOf(ContentRating.SFW)
                        } else {
                            setOf(ContentRating.SFW, ContentRating.SKETCHY)
                        },
                    sorting = WallpaperSorting.RELEVANCE,
                )
            when (val outcome = sources.search(searchQuery, page)) {
                is NetworkResult.Success -> {
                    val filters = currentFilters()
                    val matching =
                        outcome.value.page.wallpapers
                            .filter { filters.aspect.matches(it.aspectRatio) }
                            .filter { filters.sizeTier.matches(it.width, it.height) }
                    if (append) {
                        val fresh = matching.filter { "${it.providerId}:${it.id}" !in seenIds }
                        seenIds.addAll(fresh.map { "${it.providerId}:${it.id}" })
                        _state.update {
                            it.copy(
                                results = it.results + fresh,
                                hasMore = outcome.value.page.nextPage != null,
                                isFirstLoading = false,
                                isLoadingMore = false,
                                error = null,
                                errorDetail = null,
                            )
                        }
                    } else {
                        seenIds.clear()
                        seenIds.addAll(matching.map { "${it.providerId}:${it.id}" })
                        _state.update {
                            it.copy(
                                results = matching,
                                resultsScope = SearchScope.SOURCES,
                                hasMore = outcome.value.page.nextPage != null,
                                isFirstLoading = false,
                                isLoadingMore = false,
                                error = null,
                                errorDetail = null,
                            )
                        }
                    }
                    nextPage = outcome.value.page.nextPage ?: page
                    // Every source failing at once reads as a failure the
                    // shared error state can say; partial failures with
                    // results on screen stay silent (a chip would pretend
                    // the grid is broken while it works).
                    if (outcome.value.sourceFailures.isNotEmpty() && _state.value.results.isEmpty()) {
                        _state.update {
                            it.copy(error = ImageSearchError.SERVER, errorDetail = null)
                        }
                    }
                }
                is NetworkResult.Failure -> {
                    _state.update {
                        it.copy(
                            isFirstLoading = false,
                            isLoadingMore = false,
                            error = outcome.error.toImageSearchError(),
                            errorDetail = null,
                        )
                    }
                }
            }
        }

        private fun currentFilters(): GlobalSearchFilters =
            GlobalSearchFilters(
                sizeTier = _state.value.sizeTier,
                safeSearch = true,
                aspect = _state.value.aspect,
            )

        private fun appendPage(page: ImageSearchPage) {
            val fresh = page.results.filter { seenIds.add(it.id) }
            // A fresh run's first landing REPLACES the kept grid (the keep
            // only covered the loading window); a loadMore appends.
            val replacing = pendingFreshRun
            pendingFreshRun = false
            _state.update { current ->
                current.copy(
                    results = if (replacing) fresh else current.results + fresh,
                    hasMore = page.hasMore,
                    isFirstLoading = false,
                    isLoadingMore = false,
                    error = null,
                    errorDetail = null,
                )
            }
        }

        private companion object {
            /** How many all-duplicate/all-filtered pages the walk will skip past. */
            const val MAX_BARREN_PAGES = 3
        }
    }

/** Maps the scope the screen knows onto the ledger the DataStore knows. */
private fun SearchViewModel.SearchScope.toLedger(): UserPreferencesRepository.SearchScope =
    when (this) {
        SearchViewModel.SearchScope.WEB -> UserPreferencesRepository.SearchScope.WEB
        SearchViewModel.SearchScope.SOURCES -> UserPreferencesRepository.SearchScope.SOURCES
    }

/** The sources scope's failure taxonomy, translated for the shared error UI. */
private fun NetworkError.toImageSearchError(): ImageSearchError =
    when (this) {
        is NetworkError.Http -> ImageSearchError.SERVER
        NetworkError.Timeout -> ImageSearchError.TIMEOUT
        is NetworkError.Io -> ImageSearchError.NETWORK
        is NetworkError.Serialization -> ImageSearchError.BAD_RESPONSE
        is NetworkError.Source -> ImageSearchError.SERVER
    }
