package com.cloudimage.feature.detail

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cloudimage.core.data.repository.ApplyError
import com.cloudimage.core.data.repository.ApplyResult
import com.cloudimage.core.data.repository.ApplyTarget
import com.cloudimage.core.data.repository.DownloadsRepository
import com.cloudimage.core.data.repository.FavoritesRepository
import com.cloudimage.core.data.repository.HistoryRepository
import com.cloudimage.core.data.repository.SaveError
import com.cloudimage.core.data.repository.SaveResult
import com.cloudimage.core.data.repository.SourceCapability
import com.cloudimage.core.data.repository.WallpaperApplier
import com.cloudimage.core.data.repository.WallpaperSaver
import com.cloudimage.core.data.repository.WallpaperSources
import com.cloudimage.core.data.viewer.ViewerSession
import com.cloudimage.core.datastore.UserPreferencesRepository
import com.cloudimage.core.model.CropRect
import com.cloudimage.core.model.HistoryAction
import com.cloudimage.core.model.Wallpaper
import com.cloudimage.core.model.WallpaperDetails
import com.cloudimage.core.model.WallpaperQuery
import com.cloudimage.core.model.savedMimeType
import com.cloudimage.core.network.FileSizeProber
import com.cloudimage.core.network.NetworkResult
import com.cloudimage.core.search.SearchBackendConfig
import com.cloudimage.core.search.SearchSizeVariant
import com.cloudimage.core.search.buildSizeVariants
import com.cloudimage.core.search.isGlobalSearchResult
import com.cloudimage.core.search.withSizeVariant
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** User-facing error taxonomy for the preview screen. */
enum class DetailError {
    OFFLINE,
    TIMEOUT,
    HTTP,
    BAD_IMAGE,
    UNSUPPORTED,
    STORAGE,
}

/** Which action a failure message refers to. */
enum class DetailAction {
    APPLY,
    SAVE,
    SHARE,
}

/** Lifecycle of one user-triggered operation (apply / save / share). */
sealed interface OperationState {
    data object Idle : OperationState

    data object Running : OperationState

    data object Succeeded : OperationState

    data class Failed(
        val error: DetailError,
    ) : OperationState
}

/** One-shot events the screen consumes (snackbars, share intents). */
sealed interface DetailEvent {
    data object WallpaperApplied : DetailEvent

    data object WallpaperSaved : DetailEvent

    data class ShareReady(
        val filePath: String,
        val mimeType: String,
    ) : DetailEvent

    data class ActionFailed(
        val action: DetailAction,
        val error: DetailError,
    ) : DetailEvent
}

/**
 * Live byte progress of one gallery download (v1.0.22): the running count
 * and the total when the server stated one. [fraction] is null exactly when
 * the total is unknown — the button degrades to an indeterminate ring and
 * the label shows the running count alone.
 */
data class DownloadProgress(
    val bytesRead: Long,
    val totalBytes: Long?,
) {
    val fraction: Float?
        get() =
            totalBytes
                ?.takeIf { it > 0 }
                ?.let { (bytesRead.toDouble() / it).toFloat().coerceIn(0f, 1f) }
}

/** Immutable snapshot of everything the preview screen renders. */
data class DetailUiState(
    val wallpaper: Wallpaper? = null,
    val isFavorite: Boolean = false,
    val applyOp: OperationState = OperationState.Idle,
    val saveOp: OperationState = OperationState.Idle,
    val shareOp: OperationState = OperationState.Idle,
    /** Live bytes of an in-flight gallery download; null when idle. */
    val downloadProgress: DownloadProgress? = null,
    /** True the moment a wallpaper has ever been downloaded from the app —
     * the save button settles into a static, untappable checkmark. */
    val isDownloaded: Boolean = false,
    /**
     * The list the viewer pages through with sideways swipes — the grid
     * it was opened from, or the lookalike fallback when no list was
     * parked. Always at least the wallpaper itself, so the pager always
     * has the page it was opened on.
     */
    val viewerList: List<Wallpaper> = emptyList(),
    /** The position in [viewerList] the pager should start at. */
    val viewerIndex: Int = 0,
    /**
     * Same-provider lookalikes over the wallpaper's top tags (v1.0.9) —
     * empty means the row stays hidden: the source does not declare
     * SEARCH + TAGS, the item carries no tags, or the query answered
     * nothing. A bonus row, never a complaint.
     */
    val moreLikeThis: List<Wallpaper> = emptyList(),
    /**
     * True when the wallpaper's real file URL could not be resolved — the
     * listing carried a BLANK full URL (a source that mints the original's
     * address per wallpaper, wallpaperflare-style) and the detail record
     * that mints it failed to arrive. The preview shows its retry surface
     * instead of an image that can never load (v1.2.7).
     */
    val resolutionFailed: Boolean = false,
    /**
     * The source's definitive record (v1.0.21) — the TRUE resolution and
     * download size a listing could not carry, plus the author and the
     * page URL. Null until it arrives, and permanently when the listing
     * already knew the dimensions (no fetch happens — see
     * [loadDetails]) or the source had nothing truer to say; the info
     * sheet degrades to the grid item's own values either way.
     */
    val details: WallpaperDetails? = null,
    /**
     * The download sizes the current search result offers (v1.2.0) —
     * empty for every other wallpaper and until the backend's address
     * resolves. One entry (the Original alone) means the engine could
     * not verify the image's size, so there is nothing honest to choose
     * between and the download proceeds directly.
     */
    val sizeVariants: List<SearchSizeVariant> = emptyList(),
    /**
     * UI-audit R08: provider ids resolved to their display names (from the
     * sources pipeline), so the info sheet can say "Wallhaven" instead of
     * "com.cloudimage.wallhaven". Empty until the source list arrives.
     */
    val sourceNames: Map<String, String> = emptyMap(),
    /**
     * UI-audit R09: the target the user last picked in the apply sheet,
     * or null until the first pick — the main button then applies here
     * directly instead of reopening the sheet every time.
     */
    val lastApplyTarget: ApplyTarget? = null,
)

/**
 * Drives the fullscreen preview: favorite toggle, set-as-wallpaper
 * (home/lock/both), save-to-gallery and share. Opening the screen records a
 * VIEWED history entry; successful applies and saves are recorded as well.
 *
 * When the wallpaper's source declares SEARCH + TAGS and the item carries
 * tags, a same-provider "More like this" carousel loads alongside (v1.0.9):
 * the top tags become one query, broadening to the single strongest tag
 * when the combination was too narrow.
 *
 * The screen also pages through its list: the grid it was opened from
 * parks the list in the [ViewerSession], which this ViewModel snapshots
 * and owns — a page that settles rebinds history, recommendations and
 * details to the image that landed.
 */
@HiltViewModel
class DetailViewModel
    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        private val applier: WallpaperApplier,
        private val saver: WallpaperSaver,
        private val backendConfig: SearchBackendConfig,
        private val sizeProber: FileSizeProber,
        private val favoritesRepository: FavoritesRepository,
        private val historyRepository: HistoryRepository,
        private val downloadsRepository: DownloadsRepository,
        private val sources: WallpaperSources,
        private val viewerSession: ViewerSession,
        private val userPreferencesRepository: UserPreferencesRepository,
    ) : ViewModel() {
        private val initialWallpaper = DetailDestination.decode(savedStateHandle[DetailDestination.arg])

        /** The list this viewer pages through — the grid it was opened from, or the lookalike fallback. */
        private var frame: ViewerSession.Frame? = initialWallpaper?.let(viewerSession::take)

        /** The per-wallpaper loads (recommendations, details), cancelled on every page. */
        private var loadsJob: Job? = null

        /**
         * The in-flight true-size HEAD for the current wallpaper's Original
         * row (v1.2.10) — cancelled by the next page's [loadSizeVariants]
         * run, so a swiped-away image's answer can never land on the one
         * that replaced it (the update guard below backstops the race).
         */
        private var originalSizeJob: Job? = null

        private val _state =
            MutableStateFlow(
                DetailUiState(
                    wallpaper = initialWallpaper,
                    viewerList = frame?.wallpapers ?: listOfNotNull(initialWallpaper),
                    viewerIndex = frame?.index ?: 0,
                ),
            )
        val state: StateFlow<DetailUiState> = _state.asStateFlow()

        private val _events = MutableSharedFlow<DetailEvent>(extraBufferCapacity = 8)
        val events: SharedFlow<DetailEvent> = _events.asSharedFlow()

        init {
            // UI-audit R09: the remembered apply target streams into the
            // state, so the main button knows whether to apply directly
            // or open the sheet on first use.
            userPreferencesRepository.lastApplyTarget
                .onEach { stored ->
                    val target = stored?.let { runCatching { ApplyTarget.valueOf(it) }.getOrNull() }
                    _state.update { it.copy(lastApplyTarget = target) }
                }.launchIn(viewModelScope)

            // UI-audit R08: source ids resolved to display names for the
            // info sheet.
            sources.sources
                .onEach { list ->
                    val names = list.orEmpty().associate { it.id to it.name }
                    _state.update { it.copy(sourceNames = names) }
                }.launchIn(viewModelScope)

            initialWallpaper?.let { wallpaper ->
                viewModelScope.launch { historyRepository.record(wallpaper, HistoryAction.VIEWED) }
                observeWallpaperFlags()
                loadsJob =
                    viewModelScope.launch {
                        // The size variants come first: they wait on nothing
                        // the sources pipeline owes, so a slow or stalled
                        // source list cannot delay the download sizes.
                        loadSizeVariants(wallpaper)
                        loadMoreLikeThis(wallpaper)
                        loadDetails(wallpaper)
                    }
            }
        }

        /** Saves or removes the wallpaper from favorites. */
        fun onToggleFavorite() {
            val wallpaper = _state.value.wallpaper ?: return
            viewModelScope.launch { favoritesRepository.toggleFavorite(wallpaper) }
        }

        /**
         * A page the pager settled on is a selection: the wallpaper swaps
         * in place — history, recommendations and details reload for the
         * image that lands while the loads belonging to the one that
         * leaves are cancelled, and the favorite/downloaded observers
         * rebind through [observeWallpaperFlags]. A page the ViewModel
         * already shows (the opening emission, a duplicate settle) is a
         * no-op, and so is anything past either end.
         */
        fun onPageSettled(page: Int) {
            val current = frame ?: return
            if (page == current.index || page !in current.wallpapers.indices) return
            val wallpaper = current.wallpapers[page]
            frame = current.copy(index = page)
            _state.update {
                it.copy(
                    wallpaper = wallpaper,
                    viewerIndex = page,
                    details = null,
                    moreLikeThis = emptyList(),
                    resolutionFailed = false,
                    isFavorite = false,
                    isDownloaded = false,
                    applyOp = OperationState.Idle,
                    saveOp = OperationState.Idle,
                    shareOp = OperationState.Idle,
                    downloadProgress = null,
                    sizeVariants = emptyList(),
                )
            }
            loadsJob?.cancel()
            loadsJob =
                viewModelScope.launch {
                    historyRepository.record(wallpaper, HistoryAction.VIEWED)
                    loadSizeVariants(wallpaper)
                    loadMoreLikeThis(wallpaper)
                    loadDetails(wallpaper)
                }
        }

        /**
         * Follows the wallpaper on screen through favorites and downloads:
         * the observers re-bind on every in-place page, so a swipe never
         * carries the previous image's flags over to the next one.
         */
        @OptIn(ExperimentalCoroutinesApi::class)
        private fun observeWallpaperFlags() {
            _state
                .map { it.wallpaper }
                .filterNotNull()
                .distinctUntilChanged()
                .flatMapLatest { wallpaper ->
                    combine(
                        favoritesRepository.observeIsFavorite(wallpaper.providerId, wallpaper.id),
                        downloadsRepository.observeIsDownloaded(wallpaper.providerId, wallpaper.id),
                    ) { isFavorite, isDownloaded -> isFavorite to isDownloaded }
                }.onEach { (isFavorite, isDownloaded) ->
                    _state.update { it.copy(isFavorite = isFavorite, isDownloaded = isDownloaded) }
                }.launchIn(viewModelScope)
        }

        /**
         * Applies the wallpaper to the chosen target screen(s).
         *
         * UI-audit R18: [cropHint] is the region the user positioned in
         * the crop preview — null (the remembered-target fast path, the
         * rotator, every pre-R18 caller) applies the whole image.
         */
        fun onApply(
            target: ApplyTarget,
            cropHint: CropRect? = null,
        ) {
            val wallpaper = _state.value.wallpaper ?: return
            if (_state.value.applyOp is OperationState.Running) return
            // UI-audit R09: every explicit pick becomes the remembered
            // target, so the next apply starts with this choice.
            viewModelScope.launch { userPreferencesRepository.setLastApplyTarget(target.name) }
            viewModelScope.launch {
                _state.update { it.copy(applyOp = OperationState.Running) }
                when (val result = applier.apply(wallpaper, target, cropHint)) {
                    is ApplyResult.Success -> {
                        _state.update { it.copy(applyOp = OperationState.Succeeded) }
                        historyRepository.record(wallpaper, HistoryAction.APPLIED)
                        _events.tryEmit(DetailEvent.WallpaperApplied)
                    }
                    is ApplyResult.Failure -> {
                        val error = result.error.toDetailError()
                        _state.update { it.copy(applyOp = OperationState.Failed(error)) }
                        _events.tryEmit(DetailEvent.ActionFailed(DetailAction.APPLY, error))
                    }
                }
            }
        }

        /**
         * Saves the full-resolution image into the system gallery.
         *
         * While the bytes stream, [DetailUiState.downloadProgress] carries the
         * running count for the button's ring and size label. A successful save
         * records the download (the Library's Downloaded tab and this button's
         * checkmark both live off that record) next to the usual history entry;
         * a failure clears the progress and leaves the button idle — the retry
         * is a fresh tap.
         */
        fun onSave() {
            val wallpaper = _state.value.wallpaper ?: return
            performSave(wallpaper)
        }

        /**
         * Saves a chosen size of a search result (v1.2.0): the variant rides
         * the backend's image proxy, which downscales server-side so the
         * phone pays only for the pixels it asked for. The record — the
         * Library's Downloaded tab, this button's checkmark — still keys on
         * the image's identity, which a size choice never changes; apply and
         * share keep using the full-resolution original, where quality is
         * the whole point.
         */
        fun onSaveVariant(variant: SearchSizeVariant) {
            val wallpaper = _state.value.wallpaper ?: return
            performSave(wallpaper.withSizeVariant(variant))
        }

        /** The one save path every caller funnels through. */
        private fun performSave(target: Wallpaper) {
            val original = _state.value.wallpaper ?: return
            if (_state.value.saveOp is OperationState.Running) return
            if (_state.value.isDownloaded) return
            viewModelScope.launch {
                _state.update { it.copy(saveOp = OperationState.Running, downloadProgress = null) }
                when (
                    val result =
                        saver.saveToGallery(target) { bytesRead, totalBytes ->
                            _state.update { it.copy(downloadProgress = DownloadProgress(bytesRead, totalBytes)) }
                        }
                ) {
                    is SaveResult.Success -> {
                        _state.update { it.copy(saveOp = OperationState.Succeeded, downloadProgress = null) }
                        historyRepository.record(original, HistoryAction.DOWNLOADED)
                        downloadsRepository.recordDownload(original)
                        _events.tryEmit(DetailEvent.WallpaperSaved)
                    }
                    is SaveResult.Failure -> {
                        val error = result.error.toDetailError()
                        _state.update { it.copy(saveOp = OperationState.Failed(error), downloadProgress = null) }
                        _events.tryEmit(DetailEvent.ActionFailed(DetailAction.SAVE, error))
                    }
                }
            }
        }

        /** Stages a cache file for sharing; the screen fires the intent. */
        fun onShare() {
            val wallpaper = _state.value.wallpaper ?: return
            if (_state.value.shareOp is OperationState.Running) return
            viewModelScope.launch {
                _state.update { it.copy(shareOp = OperationState.Running) }
                when (val result = saver.prepareShareFile(wallpaper)) {
                    is SaveResult.Success -> {
                        _state.update { it.copy(shareOp = OperationState.Succeeded) }
                        _events.tryEmit(DetailEvent.ShareReady(result.uri, wallpaper.savedMimeType()))
                    }
                    is SaveResult.Failure -> {
                        val error = result.error.toDetailError()
                        _state.update { it.copy(shareOp = OperationState.Failed(error)) }
                        _events.tryEmit(DetailEvent.ActionFailed(DetailAction.SHARE, error))
                    }
                }
            }
        }

        /**
         * Waits for source discovery, then gates the row honestly: the
         * wallpaper's own source must declare SEARCH + TAGS (disabled
         * sources never appear in the list, so they simply offer nothing)
         * and the item must carry at least one usable tag. Only then does
         * the recommendation query run.
         */
        private suspend fun loadMoreLikeThis(wallpaper: Wallpaper) {
            val available = sources.sources.filterNotNull().first()
            val info = available.firstOrNull { it.id == wallpaper.providerId } ?: return
            val canRecommend =
                SourceCapability.SEARCH in info.capabilities && SourceCapability.TAGS in info.capabilities
            if (!canRecommend || wallpaper.tags.none { it.isNotBlank() }) return
            val results = searchMoreLikeThis(wallpaper) ?: return
            _state.update { it.copy(moreLikeThis = results) }
            // No grid parked a list for this screen (process death, a deep
            // link): the row itself becomes the browsing list, led by the
            // wallpaper on screen so "previous" from the first lookalike
            // steps back to it.
            if (frame == null && results.isNotEmpty()) {
                frame = ViewerSession.Frame(listOf(wallpaper) + results, index = 0)
                _state.update { it.copy(viewerList = frame?.wallpapers ?: emptyList(), viewerIndex = 0) }
            }
        }

        /**
         * Asks the source for the definitive record — but only when the
         * listing could not state the whole story. Listings that publish
         * true dimensions AND a real file URL (Wallhaven's API,
         * WallpaperCave's topic pages) have nothing to gain: one extra
         * request per opened preview would cost an API-keyed source real
         * quota for a file size the info sheet can live without. Listings
         * that cannot — HDQWalls's grid publishes only its uniform card
         * crop — gain the file's TRUE resolution, and with it the download
         * size and the page URL when the site states them. And since
         * v1.2.7, a listing whose full URL is BLANK (wallpaperflare's: the
         * original's address is minted by the site's download page, never
         * derivable) gains the minted URL itself — the preview and every
         * save depend on it.
         *
         * A successful record is MERGED onto the grid item (v1.2.7): the
         * definitive values overlay the listing's — a non-blank resolved
         * URL replaces the blank one, truer dimensions replace absent ones
         * — while everything the grid already knew better than the detail
         * page (its preview, its tags, its title) survives. The pager's own
         * slot in [DetailUiState.viewerList] is updated too, so swiping
         * away and back rebinds the RESOLVED wallpaper, not the blank one.
         * Every failure is quiet unless the listing left the file URL
         * blank — that failure the preview must surface as a retry, so
         * [DetailUiState.resolutionFailed] carries it.
         */
        private suspend fun loadDetails(wallpaper: Wallpaper) {
            if (wallpaper.width != null && wallpaper.height != null && wallpaper.fullUrl.isNotBlank()) return
            sources.sources.filterNotNull().first()
            when (val outcome = sources.details(wallpaper)) {
                is NetworkResult.Failure ->
                    if (wallpaper.fullUrl.isBlank()) {
                        _state.update { state ->
                            if (state.wallpaper?.id == wallpaper.id && state.wallpaper?.providerId == wallpaper.providerId) {
                                state.copy(resolutionFailed = true)
                            } else {
                                state
                            }
                        }
                    }
                is NetworkResult.Success -> {
                    val record = outcome.value
                    val resolved = record.wallpaper
                    val merged =
                        wallpaper.copy(
                            fullUrl = resolved.fullUrl.ifBlank { wallpaper.fullUrl },
                            thumbUrl = resolved.thumbUrl.ifBlank { wallpaper.thumbUrl },
                            width = resolved.width ?: wallpaper.width,
                            height = resolved.height ?: wallpaper.height,
                            title = resolved.title ?: wallpaper.title,
                            tags = if (resolved.tags.isNotEmpty()) resolved.tags else wallpaper.tags,
                        )
                    _state.update { state ->
                        val onScreen =
                            state.wallpaper?.id == wallpaper.id && state.wallpaper?.providerId == wallpaper.providerId
                        state.copy(
                            details = if (onScreen) record else state.details,
                            resolutionFailed = if (onScreen) false else state.resolutionFailed,
                            wallpaper = if (onScreen) merged else state.wallpaper,
                            viewerList =
                                state.viewerList.mapIndexed { index, item ->
                                    if (index == state.viewerIndex &&
                                        item.id == wallpaper.id &&
                                        item.providerId == wallpaper.providerId
                                    ) {
                                        merged
                                    } else {
                                        item
                                    }
                                },
                        )
                    }
                    // The tags this record states are the recommendation
                    // row's fuel (v1.3.2): a listing that shipped the item
                    // without any — zedge's grids state none — walked out
                    // of the row's load before this record ever landed, so
                    // the row re-runs on the merged item now that it has
                    // what it keys on. A row already filled keeps its
                    // answer, and the guard reads the CURRENT state so a
                    // swiped-away page's record can never fill this one —
                    // the same settle's loadsJob cancellation owns the rest.
                    if (
                        wallpaper.tags.none { it.isNotBlank() } &&
                        resolved.tags.any { it.isNotBlank() } &&
                        _state.value.moreLikeThis.isEmpty()
                    ) {
                        loadMoreLikeThis(merged)
                    }
                }
            }
        }

        /**
         * One more attempt at minting the current wallpaper's file URL —
         * the preview's retry surface calls this when a blank full URL
         * never resolved (v1.2.7). A fresh load, not a cache replay: the
         * failure that left the URL blank may have been a transient
         * challenge trip, and the source remembers its successes anyway.
         */
        fun retryDetails() {
            val wallpaper = _state.value.wallpaper ?: return
            if (wallpaper.fullUrl.isNotBlank()) return
            loadsJob?.cancel()
            loadsJob =
                viewModelScope.launch { loadDetails(wallpaper) }
        }

        /**
         * Resolves the download sizes a search result offers (v1.2.0). It
         * rides the same per-process config fetch the engine's prewarm
         * started, so it normally resolves instantly; if this screen opens
         * before that lands, the download button simply proceeds at the
         * original size until the variants arrive. Non-search wallpapers
         * expose nothing — their sources serve exactly one file.
         *
         * v1.2.10: the sheet's Original row used to state a pixel-derived
         * estimate as the file's size, and CDNs that compress leaner than
         * the q90-calibrated guess (Pinterest's originals run ~0.06
         * bytes/pixel) made the download's honest progress label look like
         * a downgrade — "~768 KB" promised, 86 KB delivered. The estimate
         * still leads (the HEAD needs a round trip), but a background
         * [FileSizeProber.contentLength] replaces it with the file's OWN
         * answer as soon as the host states one.
         */
        private suspend fun loadSizeVariants(wallpaper: Wallpaper) {
            // First on every run: a departed page's HEAD must never answer
            // onto this one — including the swipe to a non-search wallpaper
            // below, which clears the variants and has no row to fill.
            originalSizeJob?.cancel()
            if (!wallpaper.isGlobalSearchResult()) return
            val baseUrl = backendConfig.baseUrl()
            // The config fetch is a blocking call a page swap cannot
            // interrupt — a departed page's variants must never land on the
            // one that replaced it.
            val current = _state.value.wallpaper
            if (current?.providerId != wallpaper.providerId || current.id != wallpaper.id) return
            _state.update { it.copy(sizeVariants = buildSizeVariants(wallpaper, baseUrl)) }
            // The true-size HEAD runs beside the recommendations and details
            // loads, not ahead of them: a slow host must never delay the
            // info the screen actually renders first.
            originalSizeJob = viewModelScope.launch { resolveOriginalSize(wallpaper) }
        }

        /**
         * Asks the Original's own server how big it is and swaps the
         * estimate for the truth. Every failure mode keeps the estimate —
         * a refused HEAD, a host that states no length, a transport error:
         * the "~" prefix is the sheet's contract for a guess, and only the
         * file's own Content-Length earns its removal.
         */
        private suspend fun resolveOriginalSize(wallpaper: Wallpaper) {
            if (wallpaper.fullUrl.isBlank()) return
            val exact =
                when (val answer = sizeProber.contentLength(wallpaper.fullUrl)) {
                    is NetworkResult.Failure -> return
                    is NetworkResult.Success -> answer.value ?: return
                }
            _state.update { state ->
                val current = state.wallpaper
                if (current?.providerId != wallpaper.providerId || current.id != wallpaper.id) {
                    // The page moved while the HEAD flew; nothing to fill.
                    state
                } else {
                    state.copy(
                        sizeVariants =
                            state.sizeVariants.map { variant ->
                                if (variant.isOriginal && variant.exactBytes == null) {
                                    variant.copy(exactBytes = exact)
                                } else {
                                    variant
                                }
                            },
                    )
                }
            }
        }

        /**
         * The same-provider tag query with one broadening step: the top
         * [MORE_LIKE_THIS_TAG_LIMIT] tags together first (precision — a
         * wallpaper tagged forest, mist, mountain should look like all
         * three), then the single strongest tag when that combination
         * matched nothing (recall). Any source failure returns null and the
         * row stays hidden — recommendations degrade silently.
         */
        private suspend fun searchMoreLikeThis(wallpaper: Wallpaper): List<Wallpaper>? {
            val topTags = wallpaper.tags.filter { it.isNotBlank() }.take(MORE_LIKE_THIS_TAG_LIMIT)
            if (topTags.isEmpty()) return null
            val attempts =
                buildList {
                    add(topTags)
                    if (topTags.size > 1) add(listOf(topTags.first()))
                }
            for (tags in attempts) {
                when (
                    val outcome =
                        sources.search(
                            WallpaperQuery(text = tags.joinToString(" ")),
                            page = 1,
                            sourceId = wallpaper.providerId,
                        )
                ) {
                    is NetworkResult.Failure -> return null
                    is NetworkResult.Success -> {
                        val results =
                            outcome.value.page.wallpapers
                                .filter { it.id != wallpaper.id }
                                .distinctBy { it.id }
                                .take(MORE_LIKE_THIS_LIMIT)
                        if (results.isNotEmpty()) return results
                        // Empty on the combined tags — fall through to the
                        // single-tag attempt when one exists.
                    }
                }
            }
            return emptyList()
        }

        private fun ApplyError.toDetailError(): DetailError =
            when (this) {
                ApplyError.OFFLINE -> DetailError.OFFLINE
                ApplyError.TIMEOUT -> DetailError.TIMEOUT
                ApplyError.HTTP -> DetailError.HTTP
                ApplyError.DECODE -> DetailError.BAD_IMAGE
                ApplyError.UNSUPPORTED -> DetailError.UNSUPPORTED
                ApplyError.IO -> DetailError.STORAGE
            }

        private fun SaveError.toDetailError(): DetailError =
            when (this) {
                SaveError.OFFLINE -> DetailError.OFFLINE
                SaveError.TIMEOUT -> DetailError.TIMEOUT
                SaveError.HTTP -> DetailError.HTTP
                SaveError.IO -> DetailError.STORAGE
            }

        private companion object {
            /** How many of the wallpaper's tags join the recommendation query. */
            const val MORE_LIKE_THIS_TAG_LIMIT = 3

            /**
             * How many lookalikes the carousel shows at most — the source
             * sites' own related shelves serve one 24-tile batch (zedge's
             * does, probe-verified live), and the row matches them since
             * v1.3.2 instead of clipping their answer short.
             */
            const val MORE_LIKE_THIS_LIMIT = 24
        }
    }
