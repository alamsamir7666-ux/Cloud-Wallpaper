package com.cloudimage.feature.detail

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.cloudimage.core.data.repository.ApplyError
import com.cloudimage.core.data.repository.ApplyResult
import com.cloudimage.core.data.repository.ApplyTarget
import com.cloudimage.core.data.repository.SaveError
import com.cloudimage.core.data.repository.SaveResult
import com.cloudimage.core.data.repository.SourceCapability
import com.cloudimage.core.data.repository.SourceInfo
import com.cloudimage.core.data.viewer.ViewerSession
import com.cloudimage.core.datastore.UserPreferencesRepository
import com.cloudimage.core.model.CropRect
import com.cloudimage.core.model.Downloaded
import com.cloudimage.core.model.Favorite
import com.cloudimage.core.model.HistoryAction
import com.cloudimage.core.model.Page
import com.cloudimage.core.model.Wallpaper
import com.cloudimage.core.model.WallpaperDetails
import com.cloudimage.core.network.FileSizeProber
import com.cloudimage.core.network.NetworkError
import com.cloudimage.core.network.NetworkResult
import com.cloudimage.core.search.GLOBAL_SEARCH_PROVIDER_ID
import com.cloudimage.core.search.SearchBackendConfig
import com.cloudimage.core.search.SearchVariantName
import com.cloudimage.core.testing.FakeDownloadsRepository
import com.cloudimage.core.testing.FakeFavoritesRepository
import com.cloudimage.core.testing.FakeHistoryRepository
import com.cloudimage.core.testing.FakeWallpaperApplier
import com.cloudimage.core.testing.FakeWallpaperSaver
import com.cloudimage.core.testing.FakeWallpaperSources
import com.cloudimage.core.testing.MainDispatcherRule
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File

/**
 * The preview screen's logic is tested against the shared fakes: state
 * transitions, history records, re-entrancy guards and event emission.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DetailViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    /**
     * The DataStore actor's home for this test method: unconfined like the
     * Main the rule installs (everything runs eagerly, nothing parks on a
     * scheduler the test never advances), and cancelled in [After] — which
     * runs before the rule's resetMain, so the actor never delivers an
     * emission into a Main that no longer exists (runs five and six's
     * UncaughtExceptionsBeforeTest).
     */
    private val prefsScope = TestScope(UnconfinedTestDispatcher())

    @After
    fun cancelPrefsActor() {
        prefsScope.cancel()
    }

    private val applier = FakeWallpaperApplier()
    private val saver = FakeWallpaperSaver()
    private val favorites = FakeFavoritesRepository()
    private val history = FakeHistoryRepository()
    private val downloads = FakeDownloadsRepository()
    private val sources = FakeWallpaperSources()
    private val viewerSession = ViewerSession()

    /** The size-probe seam's stand-in: answers exactly what the test stages. */
    private val prober = FakeFileSizeProber()

    /** The backend config as tests need it: the remote fetch refuses instantly, the default stands. */
    private val backendConfig =
        SearchBackendConfig(
            baseClient = OkHttpClient(),
            json = Json { ignoreUnknownKeys = true },
            remoteUrl = "http://127.0.0.1:1/config.json",
            defaultBaseUrl = "https://bridge.test",
        )

    /** A search result the way the engine mints them. */
    private val searchResult =
        Wallpaper(
            id = "gs:https://z-cdn.example.com/mountain.jpg",
            providerId = GLOBAL_SEARCH_PROVIDER_ID,
            thumbUrl = "https://z-cdn.example.com/mountain.jpg",
            fullUrl = "https://z-cdn.example.com/mountain.jpg",
            title = "Unsplash",
            width = 2560,
            height = 1600,
        )

    private val wallpaper =
        Wallpaper(
            id = "e1abc2",
            providerId = "wallhaven",
            thumbUrl = "https://w.wallhaven.cc/full/e1abc2/large.jpg",
            fullUrl = "https://w.wallhaven.cc/full/e1abc2/original.png",
            width = 1920,
            height = 1080,
        )

    /** [wallpaper] carrying tags — the seed the recommendation row needs. */
    private val taggedWallpaper = wallpaper.copy(tags = listOf("forest", "mist", "night", "mountain"))

    /** A capable source entry: SEARCH + TAGS, the More-like-this gate. */
    private val capableSource =
        SourceInfo(
            id = "wallhaven",
            name = "Wallhaven",
            requiresApiKey = false,
            capabilities = setOf(SourceCapability.SEARCH, SourceCapability.TAGS),
        )

    private fun createViewModel(
        encoded: String?,
        session: ViewerSession = viewerSession,
    ): DetailViewModel =
        DetailViewModel(
            savedStateHandle = SavedStateHandle(mapOf(DetailDestination.arg to encoded)),
            applier = applier,
            saver = saver,
            backendConfig = backendConfig,
            sizeProber = prober,
            favoritesRepository = favorites,
            historyRepository = history,
            downloadsRepository = downloads,
            sources = sources,
            viewerSession = session,
            // UI-audit R09: a real DataStore-backed repository over a temp
            // file — the apply-target memory must behave exactly as it will
            // on a device. The file lives in the JVM temp dir with
            // deleteOnExit (nobody deletes it mid-write), and the actor
            // rides prefsScope, cancelled in @After before the Main rule
            // resets — so it can never deliver an emission into a Main
            // that no longer exists (runs five and six's leak).
            userPreferencesRepository =
                UserPreferencesRepository(
                    PreferenceDataStoreFactory.create(scope = prefsScope) {
                        File.createTempFile("detail_prefs_", ".preferences_pb").apply { deleteOnExit() }
                    },
                ),
        )

    @Test
    fun decodesWallpaperFromTheRouteArgument() {
        val viewModel = createViewModel(DetailDestination.encode(wallpaper))

        assertEquals(wallpaper, viewModel.state.value.wallpaper)
    }

    @Test
    fun aParkedFrameBecomesTheViewerList() =
        runTest {
            val neighbor = wallpaper.copy(id = "zzz999")
            val previous = wallpaper.copy(id = "aaa111")
            val session = ViewerSession()
            session.open(listOf(previous, wallpaper, neighbor), index = 1)

            val viewModel = createViewModel(DetailDestination.encode(wallpaper), session)
            advanceUntilIdle()

            assertEquals(listOf(previous, wallpaper, neighbor), viewModel.state.value.viewerList)
            assertEquals(1, viewModel.state.value.viewerIndex)
        }

    @Test
    fun aFrameParkedForAnotherWallpaperIsIgnored() =
        runTest {
            val other = wallpaper.copy(id = "someone.else")
            val session = ViewerSession()
            session.open(listOf(other), index = 0)

            val viewModel = createViewModel(DetailDestination.encode(wallpaper), session)
            advanceUntilIdle()

            // No frame means a lone page: the wallpaper itself.
            assertEquals(listOf(wallpaper), viewModel.state.value.viewerList)
            assertEquals(0, viewModel.state.value.viewerIndex)
        }

    @Test
    fun aSettledPageRebindsTheScreenToTheImageThatLanded() =
        runTest {
            sources.setSources(capableSource)
            val neighbor = taggedWallpaper.copy(id = "zzz999", tags = listOf("forest"))
            val neighborLookalike = taggedWallpaper.copy(id = "mno321", tags = listOf("forest"))
            val session = ViewerSession()
            session.open(listOf(taggedWallpaper, neighbor), index = 0)
            sources.enqueueSearch(NetworkResult.Success(Page(wallpapers = listOf(neighbor), nextPage = null)))
            sources.enqueueSearch(
                NetworkResult.Success(Page(wallpapers = listOf(neighborLookalike), nextPage = null)),
            )

            val viewModel = createViewModel(DetailDestination.encode(taggedWallpaper), session)
            advanceUntilIdle()
            assertEquals(listOf(neighbor), viewModel.state.value.moreLikeThis)

            // The pager settles on the next page.
            viewModel.onPageSettled(1)
            advanceUntilIdle()

            assertEquals(neighbor, viewModel.state.value.wallpaper)
            assertEquals(1, viewModel.state.value.viewerIndex)
            assertEquals(
                listOf(HistoryAction.VIEWED, HistoryAction.VIEWED),
                history.entries.map { it.action },
            )
            // The lookalike row reloads for the image that landed.
            assertEquals(listOf(neighborLookalike), viewModel.state.value.moreLikeThis)
        }

    @Test
    fun settlingThePageAlreadyShownOrOutOfBoundsChangesNothing() =
        runTest {
            val neighbor = wallpaper.copy(id = "zzz999")
            val session = ViewerSession()
            session.open(listOf(wallpaper, neighbor), index = 0)

            val viewModel = createViewModel(DetailDestination.encode(wallpaper), session)
            advanceUntilIdle()

            viewModel.onPageSettled(0)
            viewModel.onPageSettled(7)
            advanceUntilIdle()

            assertEquals(wallpaper, viewModel.state.value.wallpaper)
            assertEquals(
                listOf(HistoryAction.VIEWED),
                history.entries.map { it.action },
            )
        }

    @Test
    fun withoutAParkedFrameTheLookalikesBecomeTheViewerList() =
        runTest {
            sources.setSources(capableSource)
            val lookalike = taggedWallpaper.copy(id = "zzz999")
            sources.enqueueSearch(NetworkResult.Success(Page(wallpapers = listOf(lookalike), nextPage = null)))

            val viewModel = createViewModel(DetailDestination.encode(taggedWallpaper))
            advanceUntilIdle()

            // Led by the wallpaper on screen, so "previous" from the first
            // lookalike steps back to it.
            assertEquals(listOf(taggedWallpaper, lookalike), viewModel.state.value.viewerList)
            assertEquals(0, viewModel.state.value.viewerIndex)
        }

    @Test
    fun detailsLoadWhenTheListingCannotStateDimensions() =
        runTest {
            sources.setSources(capableSource)
            val undimensioned = wallpaper.copy(width = null, height = null)
            val record =
                WallpaperDetails(
                    wallpaper = undimensioned,
                    author = "dreemaxx",
                    resolution = "3840x2159",
                    fileSizeBytes = 3_627_606,
                )
            sources.enqueueDetails(NetworkResult.Success(record))

            val viewModel = createViewModel(DetailDestination.encode(undimensioned))
            advanceUntilIdle()

            assertEquals(record, viewModel.state.value.details)
            assertEquals(listOf(undimensioned), sources.detailsCalls)
        }

    @Test
    fun detailsAreNotFetchedWhenTheListingAlreadyKnowsDimensions() =
        runTest {
            sources.setSources(capableSource)

            val viewModel = createViewModel(DetailDestination.encode(wallpaper))
            advanceUntilIdle()

            assertNull(viewModel.state.value.details)
            assertTrue(sources.detailsCalls.isEmpty())
        }

    @Test
    fun detailsFailureDegradesSilentlyToTheListingValues() =
        runTest {
            sources.setSources(capableSource)
            val undimensioned = wallpaper.copy(width = null, height = null)
            sources.enqueueDetails(NetworkResult.Failure(NetworkError.Source("source failed")))

            val viewModel = createViewModel(DetailDestination.encode(undimensioned))
            advanceUntilIdle()

            assertNull(viewModel.state.value.details)
            assertEquals(undimensioned, viewModel.state.value.wallpaper)
        }

    @Test
    fun aBlankFileUrlIsResolvedThroughDetailsAndMergedOntoTheScreen() =
        runTest {
            sources.setSources(capableSource)
            // A listing that knows the dimensions but NOT the file URL —
            // wallpaperflare's shape: the grid keeps everything but the
            // original's address, which the site mints per wallpaper.
            val unresolved = wallpaper.copy(fullUrl = "")
            val minted =
                Wallpaper(
                    id = "e1abc2",
                    providerId = "wallhaven",
                    thumbUrl = "",
                    fullUrl = "https://r4.wallpaperflare.com/wallpaper/1/2/3/base-9b468c3dc3116f4905f43bc9cddc0cf0.jpg",
                    width = 2560,
                    height = 1440,
                )
            sources.enqueueDetails(
                NetworkResult.Success(
                    WallpaperDetails(wallpaper = minted, resolution = "2560x1440", fileSizeBytes = 237_639),
                ),
            )

            val viewModel = createViewModel(DetailDestination.encode(unresolved))
            advanceUntilIdle()

            assertEquals(listOf(unresolved), sources.detailsCalls)
            val onScreen = viewModel.state.value.wallpaper
            // The minted URL replaced the blank one; the listing's own
            // thumb (the record's was blank) and title survived.
            assertEquals(minted.fullUrl, onScreen?.fullUrl)
            assertEquals(unresolved.thumbUrl, onScreen?.thumbUrl)
            assertEquals(2560, onScreen?.width)
            assertEquals(1440, onScreen?.height)
            assertFalse(viewModel.state.value.resolutionFailed)
            // The pager's own slot carries the resolved item too — swiping
            // away and back rebinds the MINTED wallpaper, not the blank one.
            assertEquals(
                minted.fullUrl,
                viewModel.state.value.viewerList
                    .first()
                    .fullUrl,
            )
        }

    @Test
    fun aBlankFileUrlThatFailsToResolveSurfacesItsRetryState() =
        runTest {
            sources.setSources(capableSource)
            val unresolved = wallpaper.copy(fullUrl = "")
            sources.enqueueDetails(NetworkResult.Failure(NetworkError.Source("challenge refused")))

            val viewModel = createViewModel(DetailDestination.encode(unresolved))
            advanceUntilIdle()

            assertTrue(viewModel.state.value.resolutionFailed)
            assertEquals(
                "",
                viewModel.state.value.wallpaper
                    ?.fullUrl,
            )

            // The preview's retry surface: one more attempt, a fresh load.
            sources.enqueueDetails(
                NetworkResult.Success(
                    WallpaperDetails(wallpaper = wallpaper.copy(fullUrl = "https://r4.example.com/1-abc.jpg")),
                ),
            )
            viewModel.retryDetails()
            advanceUntilIdle()

            assertFalse(viewModel.state.value.resolutionFailed)
            assertEquals(
                "https://r4.example.com/1-abc.jpg",
                viewModel.state.value.wallpaper
                    ?.fullUrl,
            )
        }

    @Test
    fun retryDetailsDoesNothingOnceTheUrlIsResolved() =
        runTest {
            sources.setSources(capableSource)
            val viewModel = createViewModel(DetailDestination.encode(wallpaper))
            advanceUntilIdle()

            viewModel.retryDetails()
            advanceUntilIdle()

            assertTrue(sources.detailsCalls.isEmpty())
        }

    @Test
    fun moreLikeThisLoadsOverTopTagsFromTheSameSource() =
        runTest {
            sources.setSources(capableSource)
            val lookalike = taggedWallpaper.copy(id = "zzz999")
            sources.enqueueSearch(
                NetworkResult.Success(Page(wallpapers = listOf(lookalike, taggedWallpaper), nextPage = null)),
            )

            val viewModel = createViewModel(DetailDestination.encode(taggedWallpaper))
            advanceUntilIdle()

            // The wallpaper itself is filtered out of its own row.
            assertEquals(listOf(lookalike), viewModel.state.value.moreLikeThis)
            // Top three tags join the query; the source is pinned.
            val call = sources.searchCalls.single()
            assertEquals("forest mist night", call.first.text)
            assertEquals(1, call.second)
            assertEquals("wallhaven", sources.searchSourceIds.single())
        }

    @Test
    fun moreLikeThisBroadensToTheSingleTagWhenTheCombinationMatchesNothing() =
        runTest {
            sources.setSources(capableSource)
            val lookalike = taggedWallpaper.copy(id = "zzz999")
            sources.enqueueSearch(NetworkResult.Success(Page(wallpapers = emptyList(), nextPage = null)))
            sources.enqueueSearch(
                NetworkResult.Success(Page(wallpapers = listOf(lookalike), nextPage = null)),
            )

            val viewModel = createViewModel(DetailDestination.encode(taggedWallpaper))
            advanceUntilIdle()

            assertEquals(listOf(lookalike), viewModel.state.value.moreLikeThis)
            assertEquals(
                listOf("forest mist night", "forest"),
                sources.searchCalls.map { it.first.text },
            )
        }

    @Test
    fun moreLikeThisStaysHiddenWhenTheSourceLacksTagSearch() =
        runTest {
            sources.setSources(
                SourceInfo(
                    id = "wallhaven",
                    name = "Wallhaven",
                    requiresApiKey = false,
                    capabilities = setOf(SourceCapability.SEARCH),
                ),
            )

            val viewModel = createViewModel(DetailDestination.encode(taggedWallpaper))
            advanceUntilIdle()

            val settled = viewModel.state.value
            assertTrue(settled.moreLikeThis.isEmpty())
            assertTrue(sources.searchCalls.isEmpty())
        }

    @Test
    fun moreLikeThisStaysHiddenWhenTheItemHasNoTags() =
        runTest {
            sources.setSources(capableSource)

            val viewModel = createViewModel(DetailDestination.encode(wallpaper))
            advanceUntilIdle()

            val settled = viewModel.state.value
            assertTrue(settled.moreLikeThis.isEmpty())
            assertTrue(sources.searchCalls.isEmpty())
        }

    // ------------------------------------------------- the late-suggestion run

    @Test
    fun aTaglessListingWhoseDetailsBringTagsFillsTheRowLate() =
        runTest {
            sources.setSources(capableSource)
            // zedge's shape: a grid tile with no tags and no dimensions —
            // the row's own load walked out at the tag gate before the
            // record ever landed (the v1.3.2 bug: never retried).
            val bare = wallpaper.copy(width = null, height = null, tags = emptyList())
            val lookalike = wallpaper.copy(id = "zzz999")
            sources.enqueueDetails(
                NetworkResult.Success(
                    WallpaperDetails(
                        wallpaper = bare.copy(tags = listOf("hair", "makeover")),
                        author = "Manaswini_manu",
                    ),
                ),
            )
            sources.enqueueSearch(
                NetworkResult.Success(Page(wallpapers = listOf(lookalike), nextPage = null)),
            )

            val viewModel = createViewModel(DetailDestination.encode(bare))
            advanceUntilIdle()

            // The screen carries the record's tags; the row answered.
            val onScreen = viewModel.state.value.wallpaper
            assertEquals(listOf("hair", "makeover"), onScreen?.tags)
            assertEquals(listOf(lookalike), viewModel.state.value.moreLikeThis)
            // The late query keys on the tags the RECORD stated — the
            // listing had none to offer.
            val call = sources.searchCalls.single()
            assertEquals("hair makeover", call.first.text)
            assertEquals(1, call.second)
            // No grid parked a list: the late row becomes the browsing
            // list, led by the MERGED item.
            assertEquals(
                listOf(bare.copy(tags = listOf("hair", "makeover")), lookalike),
                viewModel.state.value.viewerList,
            )
        }

    @Test
    fun aRecordThatBringsNoTagsNeverArmsTheRow() =
        runTest {
            sources.setSources(capableSource)
            val bare = wallpaper.copy(width = null, height = null, tags = emptyList())
            sources.enqueueDetails(
                NetworkResult.Success(WallpaperDetails(wallpaper = bare, author = "dreemaxx")),
            )

            val viewModel = createViewModel(DetailDestination.encode(bare))
            advanceUntilIdle()

            val settled = viewModel.state.value
            assertTrue(settled.moreLikeThis.isEmpty())
            assertTrue(sources.searchCalls.isEmpty())
        }

    @Test
    fun aRowTheListingAlreadyFilledIsNotReAskedWhenDetailsLand() =
        runTest {
            sources.setSources(capableSource)
            val undimensioned = taggedWallpaper.copy(width = null, height = null)
            val lookalike = taggedWallpaper.copy(id = "zzz999")
            sources.enqueueSearch(
                NetworkResult.Success(Page(wallpapers = listOf(lookalike), nextPage = null)),
            )
            sources.enqueueDetails(
                NetworkResult.Success(
                    WallpaperDetails(wallpaper = undimensioned.copy(tags = listOf("forest", "river"))),
                ),
            )

            val viewModel = createViewModel(DetailDestination.encode(undimensioned))
            advanceUntilIdle()

            assertEquals(1, sources.searchCalls.size)
            assertEquals(listOf(lookalike), viewModel.state.value.moreLikeThis)
        }

    @Test
    fun moreLikeThisStaysHiddenWhenTheSourceIsUnknown() =
        runTest {
            sources.setSources(capableSource.copy(id = "some.other.source"))

            val viewModel = createViewModel(DetailDestination.encode(taggedWallpaper))
            advanceUntilIdle()

            val settled = viewModel.state.value
            assertTrue(settled.moreLikeThis.isEmpty())
            assertTrue(sources.searchCalls.isEmpty())
        }

    @Test
    fun moreLikeThisHidesWhenTheSourceFails() =
        runTest {
            sources.setSources(capableSource)
            sources.enqueueSearch(NetworkResult.Failure(NetworkError.Timeout))

            val viewModel = createViewModel(DetailDestination.encode(taggedWallpaper))
            advanceUntilIdle()

            val settled = viewModel.state.value
            assertTrue(settled.moreLikeThis.isEmpty())
        }

    @Test
    fun invalidArgumentYieldsEmptyStateAndNoHistory() =
        runTest {
            val viewModel = createViewModel(encoded = "not-a-valid-argument!!!")

            assertNull(viewModel.state.value.wallpaper)
            advanceUntilIdle()
            assertTrue(history.entries.isEmpty())

            viewModel.onApply(ApplyTarget.HOME)
            viewModel.onSave()
            viewModel.onShare()
            advanceUntilIdle()

            assertTrue(applier.calls.isEmpty())
            assertTrue(saver.galleryCalls.isEmpty())
            assertTrue(saver.shareCalls.isEmpty())
        }

    @Test
    fun openingTheScreenRecordsViewedHistory() =
        runTest {
            createViewModel(DetailDestination.encode(wallpaper))
            advanceUntilIdle()

            assertEquals(listOf(HistoryAction.VIEWED), history.entries.map { it.action })
            assertEquals(wallpaper, history.entries.single().wallpaper)
        }

    @Test
    fun favoriteFlagFollowsTheRepository() =
        runTest {
            favorites.setFavorites(listOf(Favorite(wallpaper, addedAtMillis = 1L)))
            val viewModel = createViewModel(DetailDestination.encode(wallpaper))
            advanceUntilIdle()

            assertTrue(viewModel.state.value.isFavorite)

            viewModel.onToggleFavorite()
            advanceUntilIdle()

            assertTrue(favorites.favorites.isEmpty())
        }

    @Test
    fun applyCarriesTheCropHintToTheApplier() =
        runTest {
            // UI-audit R18: the region the crop preview chose rides the
            // apply call, and a hint-less apply still passes null.
            val viewModel = createViewModel(DetailDestination.encode(wallpaper))
            val crop = CropRect(left = 0f, top = 0.1f, right = 1f, bottom = 0.9f)

            viewModel.onApply(ApplyTarget.HOME, crop)
            advanceUntilIdle()

            assertEquals(listOf(Triple(wallpaper, ApplyTarget.HOME, crop)), applier.calls)
        }

    @Test
    fun applySuccessRecordsAppliedHistoryAndEmitsEvent() =
        runTest {
            val viewModel = createViewModel(DetailDestination.encode(wallpaper))

            viewModel.events.test {
                viewModel.onApply(ApplyTarget.BOTH)
                advanceUntilIdle()

                assertEquals(OperationState.Succeeded, viewModel.state.value.applyOp)
                assertEquals(
                    listOf(HistoryAction.VIEWED, HistoryAction.APPLIED),
                    history.entries.map { it.action },
                )
                assertEquals(listOf(Triple(wallpaper, ApplyTarget.BOTH, null)), applier.calls)
                assertEquals(DetailEvent.WallpaperApplied, awaitItem())
            }
        }

    @Test
    fun applyFailureEmitsMappedError() =
        runTest {
            applier.result = ApplyResult.Failure(ApplyError.UNSUPPORTED)
            val viewModel = createViewModel(DetailDestination.encode(wallpaper))

            viewModel.events.test {
                viewModel.onApply(ApplyTarget.LOCK)
                advanceUntilIdle()

                assertEquals(OperationState.Failed(DetailError.UNSUPPORTED), viewModel.state.value.applyOp)
                assertEquals(
                    DetailEvent.ActionFailed(DetailAction.APPLY, DetailError.UNSUPPORTED),
                    awaitItem(),
                )
                assertTrue(history.entries.none { it.action == HistoryAction.APPLIED })
            }
        }

    @Test
    fun applyIsIgnoredWhileAlreadyRunning() =
        runTest {
            applier.gate = CompletableDeferred()
            val viewModel = createViewModel(DetailDestination.encode(wallpaper))

            viewModel.onApply(ApplyTarget.HOME)
            assertEquals(OperationState.Running, viewModel.state.value.applyOp)

            viewModel.onApply(ApplyTarget.LOCK)
            assertEquals(listOf(Triple(wallpaper, ApplyTarget.HOME, null)), applier.calls)

            applier.gate?.complete(Unit)
            advanceUntilIdle()
            assertEquals(listOf(Triple(wallpaper, ApplyTarget.HOME, null)), applier.calls)
        }

    @Test
    fun applyCanBeRetriedAfterFailure() =
        runTest {
            applier.result = ApplyResult.Failure(ApplyError.OFFLINE)
            val viewModel = createViewModel(DetailDestination.encode(wallpaper))

            viewModel.onApply(ApplyTarget.HOME)
            advanceUntilIdle()
            assertEquals(OperationState.Failed(DetailError.OFFLINE), viewModel.state.value.applyOp)

            applier.result = ApplyResult.Success
            viewModel.onApply(ApplyTarget.HOME)
            advanceUntilIdle()

            assertEquals(OperationState.Succeeded, viewModel.state.value.applyOp)
            assertEquals(2, applier.calls.size)
        }

    @Test
    fun saveSuccessRecordsDownloadedHistoryAndEmitsEvent() =
        runTest {
            val viewModel = createViewModel(DetailDestination.encode(wallpaper))

            viewModel.events.test {
                viewModel.onSave()
                advanceUntilIdle()

                assertEquals(OperationState.Succeeded, viewModel.state.value.saveOp)
                assertEquals(
                    listOf(HistoryAction.VIEWED, HistoryAction.DOWNLOADED),
                    history.entries.map { it.action },
                )
                assertEquals(listOf(wallpaper), saver.galleryCalls)
                assertEquals(DetailEvent.WallpaperSaved, awaitItem())
            }
        }

    @Test
    fun saveProgressFlowsIntoTheStateAndClearsOnCompletion() =
        runTest {
            saver.progressScript =
                listOf(
                    1_200L to 4_500L,
                    3_400L to 4_500L,
                    4_500L to 4_500L,
                )
            saver.gate = CompletableDeferred()
            val viewModel = createViewModel(DetailDestination.encode(wallpaper))

            viewModel.onSave()
            runCurrent()

            // Mid-flight: running state with the LAST tick's bytes on it.
            assertTrue(viewModel.state.value.saveOp is OperationState.Running)
            assertEquals(
                DownloadProgress(bytesRead = 4_500L, totalBytes = 4_500L),
                viewModel.state.value.downloadProgress,
            )
            // The label's math: half the total, and honest null when unknown.
            assertEquals(0.5f, DownloadProgress(2_250L, 4_500L).fraction)
            assertEquals(null, DownloadProgress(2_250L, null).fraction)

            saver.gate?.complete(Unit)
            advanceUntilIdle()

            // Completion settles the button, not the byte count.
            assertEquals(null, viewModel.state.value.downloadProgress)
            assertEquals(OperationState.Succeeded, viewModel.state.value.saveOp)
        }

    @Test
    fun saveSuccessMarksTheWallpaperDownloaded() =
        runTest {
            val viewModel = createViewModel(DetailDestination.encode(wallpaper))

            viewModel.onSave()
            advanceUntilIdle()

            assertEquals(listOf(wallpaper), downloads.downloads.map { it.wallpaper })
            assertTrue(viewModel.state.value.isDownloaded)
        }

    @Test
    fun downloadedFlagFollowsTheRepository() =
        runTest {
            downloads.setDownloads(listOf(Downloaded(wallpaper, downloadedAtMillis = 1)))
            val viewModel = createViewModel(DetailDestination.encode(wallpaper))

            advanceUntilIdle()

            assertTrue(viewModel.state.value.isDownloaded)
        }

    @Test
    fun alreadyDownloadedWallpaperSavesNothingOnAnotherTap() =
        runTest {
            downloads.setDownloads(listOf(Downloaded(wallpaper, downloadedAtMillis = 1)))
            val viewModel = createViewModel(DetailDestination.encode(wallpaper))
            advanceUntilIdle()

            viewModel.onSave()
            advanceUntilIdle()

            assertTrue(saver.galleryCalls.isEmpty())
            assertEquals(OperationState.Idle, viewModel.state.value.saveOp)
            assertEquals(null, viewModel.state.value.downloadProgress)
        }

    @Test
    fun saveFailureClearsProgressSoTheButtonReturnsToIdle() =
        runTest {
            saver.galleryResult = SaveResult.Failure(SaveError.HTTP)
            val viewModel = createViewModel(DetailDestination.encode(wallpaper))

            viewModel.events.test {
                viewModel.onSave()
                advanceUntilIdle()

                assertEquals(OperationState.Failed(DetailError.HTTP), viewModel.state.value.saveOp)
                assertEquals(null, viewModel.state.value.downloadProgress)
                assertEquals(DetailEvent.ActionFailed(DetailAction.SAVE, DetailError.HTTP), awaitItem())
            }

            // The retry is a fresh tap: the wall between failures resets.
            saver.galleryResult = SaveResult.Success(uri = "content://media/43", fileName = "retry.png")
            viewModel.onSave()
            advanceUntilIdle()
            assertEquals(OperationState.Succeeded, viewModel.state.value.saveOp)
        }

    @Test
    fun searchResultsExposeTheProxyBackedSizeVariants() =
        runTest {
            val viewModel = createViewModel(DetailDestination.encode(searchResult))
            advanceUntilIdle()

            val variants = viewModel.state.value.sizeVariants
            assertEquals(
                listOf(
                    SearchVariantName.SMALL,
                    SearchVariantName.MEDIUM,
                    SearchVariantName.LARGE,
                    SearchVariantName.HD,
                    SearchVariantName.ORIGINAL,
                ),
                variants.map { it.name },
            )
            assertEquals(
                "https://bridge.test/api/proxy-image?url=https%3A%2F%2Fz-cdn.example.com%2Fmountain.jpg&w=320&q=90&fmt=jpeg",
                variants.first().downloadUrl,
            )
            assertEquals(searchResult.fullUrl, variants.last().downloadUrl)
        }

    @Test
    fun unverifiedSizesOfferOnlyTheOriginalSoTheSaveStaysDirect() =
        runTest {
            val viewModel =
                createViewModel(
                    DetailDestination.encode(searchResult.copy(width = null, height = null)),
                )
            advanceUntilIdle()

            assertEquals(
                listOf(SearchVariantName.ORIGINAL),
                viewModel.state.value.sizeVariants
                    .map { it.name },
            )
        }

    @Test
    fun otherProvidersExposeNoVariants() =
        runTest {
            val viewModel = createViewModel(DetailDestination.encode(wallpaper))
            advanceUntilIdle()

            assertTrue(
                viewModel.state.value.sizeVariants
                    .isEmpty(),
            )
        }

    @Test
    fun savingAVariantDownloadsTheProxyUrlAndRecordsTheOriginalIdentity() =
        runTest {
            val viewModel = createViewModel(DetailDestination.encode(searchResult))
            advanceUntilIdle()
            val large = viewModel.state.value.sizeVariants[2]

            viewModel.events.test {
                viewModel.onSaveVariant(large)
                advanceUntilIdle()

                assertEquals(OperationState.Succeeded, viewModel.state.value.saveOp)
                // The saver saw the proxy URL carrying the variant's size...
                val saved = saver.galleryCalls.single()
                assertEquals(large.downloadUrl, saved.fullUrl)
                assertEquals(1024, saved.width)
                assertEquals(640, saved.height)
                // ...while the download record keys on the image's identity.
                assertEquals(listOf(searchResult.id), downloads.downloads.map { it.wallpaper.id })
                assertEquals(
                    listOf(HistoryAction.VIEWED, HistoryAction.DOWNLOADED),
                    history.entries.map { it.action },
                )
                assertEquals(DetailEvent.WallpaperSaved, awaitItem())
            }
        }

    @Test
    fun shareEmitsReadyEventWithFileAndMime() =
        runTest {
            val viewModel = createViewModel(DetailDestination.encode(wallpaper))

            viewModel.events.test {
                viewModel.onShare()
                advanceUntilIdle()

                assertEquals(OperationState.Succeeded, viewModel.state.value.shareOp)
                assertEquals(
                    DetailEvent.ShareReady(
                        filePath = "/cache/shared/wallhaven-e1abc2.jpg",
                        mimeType = "image/png",
                    ),
                    awaitItem(),
                )
                // Sharing is not history-worthy: only VIEWED is on record.
                assertEquals(listOf(HistoryAction.VIEWED), history.entries.map { it.action })
            }
        }

    @Test
    fun shareFailureEmitsMappedError() =
        runTest {
            saver.shareResult = SaveResult.Failure(SaveError.IO)
            val viewModel = createViewModel(DetailDestination.encode(wallpaper))

            viewModel.events.test {
                viewModel.onShare()
                advanceUntilIdle()

                assertEquals(OperationState.Failed(DetailError.STORAGE), viewModel.state.value.shareOp)
                assertEquals(DetailEvent.ActionFailed(DetailAction.SHARE, DetailError.STORAGE), awaitItem())
            }
        }

    // --- the Original's true size (v1.2.10) ------------------------------

    @Test
    fun theOriginalVariantCarriesTheProbedTrueSize() =
        runTest {
            prober.answers[searchResult.fullUrl] = NetworkResult.Success(88210L)

            val viewModel = createViewModel(DetailDestination.encode(searchResult))
            advanceUntilIdle()

            // One HEAD to the file's own host, and only the Original earned
            // its answer — the scaled tiers' bytes are minted server-side at
            // download time, so no honest pre-answer exists for them.
            assertEquals(listOf(searchResult.fullUrl), prober.calls)
            val variants = viewModel.state.value.sizeVariants
            assertEquals(88210L, variants.last().exactBytes)
            assertTrue(variants.dropLast(1).all { it.exactBytes == null })
            // The estimate still backs the sheet while nothing truer is known.
            assertTrue(variants.all { it.estKb > 0 })
        }

    @Test
    fun aRefusedProbeLeavesTheEstimateStandingOnEveryTier() =
        runTest {
            val viewModel = createViewModel(DetailDestination.encode(searchResult))
            advanceUntilIdle()

            assertEquals(listOf(searchResult.fullUrl), prober.calls)
            assertTrue(
                viewModel.state.value.sizeVariants
                    .all { it.exactBytes == null },
            )
        }

    @Test
    fun aHostThatStatesNoLengthKeepsTheEstimate() =
        runTest {
            prober.answers[searchResult.fullUrl] = NetworkResult.Success(null)

            val viewModel = createViewModel(DetailDestination.encode(searchResult))
            advanceUntilIdle()

            assertTrue(
                viewModel.state.value.sizeVariants
                    .all { it.exactBytes == null },
            )
        }

    @Test
    fun aSwipedAwayPagesProbeNeverLandsOnThePageThatReplacedIt() =
        runTest {
            val neighbor =
                searchResult.copy(
                    id = "gs:https://z-cdn.example.com/neighbor.jpg",
                    thumbUrl = "https://z-cdn.example.com/neighbor.jpg",
                    fullUrl = "https://z-cdn.example.com/neighbor.jpg",
                )
            val session = ViewerSession()
            session.open(listOf(searchResult, neighbor), index = 0)
            // The first page's HEAD parks on the gate; the neighbor's own
            // probe answers instantly with a DIFFERENT size so a landing
            // mistake is distinguishable from the truth.
            val gate = CompletableDeferred<Unit>()
            prober.parkNextAnswerBehind(gate)
            prober.answers[searchResult.fullUrl] = NetworkResult.Success(999L)
            prober.answers[neighbor.fullUrl] = NetworkResult.Success(88210L)

            val viewModel = createViewModel(DetailDestination.encode(searchResult), session)
            advanceUntilIdle()
            assertEquals(listOf(searchResult.fullUrl), prober.calls)

            // The pager settles on the neighbor: the parked HEAD is
            // cancelled and the neighbor's own probe answers in its place.
            viewModel.onPageSettled(1)
            advanceUntilIdle()
            assertEquals(neighbor, viewModel.state.value.wallpaper)
            assertEquals(listOf(searchResult.fullUrl, neighbor.fullUrl), prober.calls)

            // The cancelled answer arrives late — it must change nothing.
            gate.complete(Unit)
            advanceUntilIdle()

            val variants = viewModel.state.value.sizeVariants
            assertEquals(88210L, variants.last().exactBytes)
            assertEquals(listOf(searchResult.fullUrl, neighbor.fullUrl), prober.calls)
        }
}

/**
 * The [FileSizeProber] seam's test stand-in: per-URL staged answers, a call
 * ledger, and an optional one-shot gate that parks the next HEAD the way a
 * slow host parks a real one.
 */
private class FakeFileSizeProber : FileSizeProber {
    val calls = mutableListOf<String>()
    val answers = mutableMapOf<String, NetworkResult<Long?>>()
    private var gate: CompletableDeferred<Unit>? = null

    /** Parks the NEXT [contentLength] call behind `gate` (one-shot). */
    fun parkNextAnswerBehind(gate: CompletableDeferred<Unit>) {
        this.gate = gate
    }

    override suspend fun contentLength(url: String): NetworkResult<Long?> {
        calls += url
        gate?.let {
            gate = null
            it.await()
        }
        return answers[url] ?: NetworkResult.Failure(NetworkError.Http(403, url))
    }
}
