package com.aakash.novafork

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import com.aakash.novafork.FakeLibrary.DUNE
import com.aakash.novafork.FakeLibrary.MOVIES_FOLDER
import com.aakash.novafork.FakeLibrary.SEVERANCE_KEY
import com.aakash.novafork.ui.model.AppUiState
import com.aakash.novafork.ui.model.Artwork
import com.aakash.novafork.ui.model.BrowseUi
import com.aakash.novafork.ui.model.HomeUi
import com.aakash.novafork.ui.model.LibraryUi
import com.aakash.novafork.ui.model.PermissionUi
import com.aakash.novafork.ui.model.Route
import com.aakash.novafork.ui.model.ScanUi
import com.aakash.novafork.ui.model.SearchUi
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val SMALL = "w360dp-h640dp-port-xhdpi"
private const val SIDEWAYS = "w891dp-h411dp-land-420dpi"
private const val SPLIT = "w411dp-h430dp-port-420dpi"
private const val FOLDABLE = "sw673dp-w673dp-h841dp-port-420dpi"
private const val SMALL_TABLET = "sw600dp-w960dp-h600dp-land-xhdpi"

/**
 * The states a full library never shows (nothing in it, nothing found, access refused, a source
 * out of reach, an endless title, twenty seasons) and the window sizes between the phone's and
 * the tablet's. Renders build/screens/state_*.png.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-420dpi")
class StateScreensTest {
    @get:Rule
    val compose = createComposeRule()

    @Before
    fun installImages() {
        FakeImages.install(ApplicationProvider.getApplicationContext())
    }

    @After
    fun resetImages() {
        FakeImages.reset()
    }

    /** Each state in turn on one settled screen; a new page per picture. */
    private fun captureAll(vararg pages: Pair<String, AppUiState>) {
        val shown = mutableStateOf(pages.first().second)
        pages.forEachIndexed { index, (name, state) ->
            shown.value = state
            if (index == 0) {
                compose.captureScreen("state_$name") { AppUnderTest(shown.value) {} }
            } else {
                Snapshot.sendApplyNotifications()
                repeat(6) {
                    compose.mainClock.advanceTimeBy(200)
                    compose.waitForIdle()
                }
                compose.onRoot().captureRoboImage("build/screens/state_$name.png")
            }
        }
    }

    private fun empty(route: Route) = FakeScreens.app(route).copy(
        libraryLoaded = true,
        home = HomeUi(),
        library = LibraryUi(),
        search = SearchUi(),
        browse = BrowseUi(sources = FakeScreens.settings.sources.take(1).map { it.copy(videoCount = 0) }),
    )

    @Test
    fun nothingInTheLibrary() = captureAll(
        "empty_home" to empty(Route.Home),
        "empty_library" to empty(Route.Library),
        "empty_search" to empty(Route.Search),
        "empty_browse" to empty(Route.Browse),
        "empty_history" to empty(Route.History),
        "empty_upcoming" to empty(Route.Upcoming),
        "empty_health" to empty(Route.LibraryHealth),
        "empty_hidden" to empty(Route.HiddenVideos),
        "empty_year" to empty(Route.YearInReview),
        "empty_match" to empty(Route.MatchFiles),
    )

    @Test
    @Config(qualifiers = "sw800dp-w1280dp-h800dp-land-xhdpi")
    fun nothingInTheTabletsLibrary() = captureAll(
        "tablet_empty_home" to empty(Route.Home),
        "tablet_empty_library" to empty(Route.Library),
        "tablet_empty_search" to empty(Route.Search),
        "tablet_empty_browse" to empty(Route.Browse),
    )

    // On its own: the search field keeps what a page before it had typed.
    @Test
    @Config(qualifiers = "sw800dp-w1280dp-h800dp-land-xhdpi")
    fun nothingFoundOnTheTablet() = captureAll("tablet_no_results" to FakeScreens.search("zzz"))

    private val far = "The network share nas.local didn't answer. Check that it's on and that this phone is on the same Wi-Fi."

    private fun offline(route: Route) = FakeScreens.app(route).let { state ->
        val sources = state.browse.sources.map { if (it.detail.contains("nas")) it.copy(error = far) else it }
        state.copy(browse = state.browse.copy(sources = sources), settings = state.settings.copy(sources = sources))
    }

    @Test
    fun outOfReachAndBusy() = captureAll(
        "no_results" to FakeScreens.search("zzz"),
        "permission_refused" to FakeScreens.home().copy(permission = PermissionUi(granted = false)),
        "permission_partial" to FakeScreens.home().copy(permission = PermissionUi(granted = true, partial = true)),
        "scanning" to FakeScreens.home().copy(scan = ScanUi(running = true, label = "Scanning Device Storage · 214 found")),
        "scanning_first" to empty(Route.Home).copy(scan = ScanUi(running = true, label = "Scanning Device Storage · 214 found")),
        "offline_browse" to offline(Route.Browse),
        "offline_sources" to offline(Route.SettingsPage("LIBRARY")),
        "offline_folder" to FakeScreens.remoteDir().let { it.copy(browseDir = it.browseDir?.copy(folders = emptyList(), files = emptyList(), error = far)) },
        "loading_folder" to FakeScreens.remoteDir().let { it.copy(browseDir = it.browseDir?.copy(folders = emptyList(), files = emptyList(), isLoading = true)) },
        "empty_folder" to FakeScreens.remoteDir().let { it.copy(browseDir = it.browseDir?.copy(folders = emptyList(), files = emptyList())) },
    )

    private val longTitle = "Dr. Strangelove or: How I Learned to Stop Worrying and Love the Bomb, the Complete Restored Edition"

    private fun bareMovie() = FakeScreens.videoDetails(DUNE).let { state ->
        state.copy(
            videoDetails = state.videoDetails?.copy(
                title = longTitle, artwork = Artwork(), overview = null, tagline = null, rating = null, genres = emptyList(),
                isMatched = false, runtimeLabel = null, year = null, progress = null, positionMs = 0, playLabel = "Play",
            ),
        )
    }

    private fun longShow() = FakeScreens.showDetails(SEVERANCE_KEY).let { state ->
        val show = requireNotNull(state.showDetails)
        val first = show.seasons.first()
        state.copy(
            showDetails = show.copy(
                title = longTitle,
                seasons = (1..20).map { number ->
                    first.copy(number = number, title = "Season $number", episodes = first.episodes.map { it.copy(season = number, videoId = it.videoId + number * 1_000) })
                },
            ),
        )
    }

    @Test fun longAndBare() = captureAll("bare_movie" to bareMovie(), "long_show" to longShow())

    @Test
    @Config(qualifiers = "sw800dp-w1280dp-h800dp-land-xhdpi")
    fun longAndBareOnTheTablet() = captureAll("tablet_bare_movie" to bareMovie(), "tablet_long_show" to longShow())

    private fun tour(size: String) = captureAll(
        "${size}_home" to FakeScreens.home(),
        "${size}_library" to FakeScreens.library(),
        "${size}_movie" to FakeScreens.videoDetails(DUNE),
        "${size}_show" to FakeScreens.showDetails(SEVERANCE_KEY),
        "${size}_folder" to FakeScreens.browseDir(MOVIES_FOLDER),
        "${size}_search" to FakeScreens.search("du"),
        "${size}_settings" to FakeScreens.settingsPage(),
        "${size}_sources" to FakeScreens.settingsSection("LIBRARY"),
    )

    @Test @Config(qualifiers = SMALL) fun smallPhone() = tour("small")

    @Test @Config(qualifiers = SIDEWAYS) fun phoneSideways() = tour("side")

    @Test @Config(qualifiers = SPLIT) fun splitScreen() = tour("split")

    @Test @Config(qualifiers = FOLDABLE) fun foldable() = tour("fold")

    @Test @Config(qualifiers = SMALL_TABLET) fun smallTablet() = tour("smalltab")
}
