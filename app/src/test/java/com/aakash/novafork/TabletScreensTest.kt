package com.aakash.novafork

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.aakash.novafork.FakeLibrary.DUNE
import com.aakash.novafork.FakeLibrary.MOVIES_FOLDER
import com.aakash.novafork.FakeLibrary.MOVIE_NIGHT
import com.aakash.novafork.FakeLibrary.SEVERANCE_KEY
import com.aakash.novafork.data.DetailsHeaderStyle
import com.aakash.novafork.data.LibraryLayout
import com.aakash.novafork.data.PosterColumns
import com.aakash.novafork.data.Settings
import com.aakash.novafork.ui.adaptive.DeviceLayout
import com.aakash.novafork.ui.common.FolderBookmarks
import com.aakash.novafork.ui.model.LibraryItemUi
import com.aakash.novafork.ui.model.AppUiState
import com.aakash.novafork.ui.model.CastUi
import com.aakash.novafork.ui.model.LibraryFilter
import com.aakash.novafork.ui.model.LibraryUi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val PORTRAIT = "sw800dp-w800dp-h1280dp-port-xhdpi"
private const val SMALL_PORTRAIT = "sw600dp-w600dp-h960dp-port-xhdpi"

/**
 * Renders the tablet UI to build/screens/tablet_*.png (landscape, list-detail) and
 * tabletport_*.png (portrait, compact) with the fake library and generated artwork.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "sw800dp-w1280dp-h800dp-land-xhdpi")
class TabletScreensTest {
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

    private fun capture(
        name: String,
        state: AppUiState,
        expected: DeviceLayout = DeviceLayout.TABLET_EXPANDED,
        wholeScreen: Boolean = false,
    ) {
        var layout: DeviceLayout? = null
        // Dialogs open on top of the settled screen (see captureScreen).
        var shown by mutableStateOf(state.copy(dialog = null))
        val reveal: (() -> Unit)? = if (state.dialog == null) null else fun() { shown = state }
        compose.captureScreen(name, wholeScreen = wholeScreen, reveal = reveal) {
            AppUnderTest(shown) { layout = it }
        }
        assertEquals(expected, layout)
    }

    @Test fun home() = capture("tablet_home", FakeScreens.home())

    /** List-detail: the grid on the left, Dune loaded into the preview pane on the right. */
    @Test fun libraryTwoPane() = capture("tablet_library_two_pane", FakeScreens.libraryPreview(DUNE))

    @Test fun movieDetails() = capture("tablet_movie_details", FakeScreens.videoDetails(DUNE))

    @Test fun showDetails() = capture("tablet_show_details", FakeScreens.showDetails(SEVERANCE_KEY))

    @Test fun browseDir() = capture("tablet_browse_dir", FakeScreens.browseDir(MOVIES_FOLDER))

    /** A Jellyfin library listed live by its NetworkBrowser, nothing scanned yet. */
    @Test fun browseRemote() = capture("tablet_browse_remote", FakeScreens.remoteDir())

    /** Browse with a playlist open in the right pane. */
    @Test fun playlist() = capture("tablet_playlist", FakeScreens.playlist(MOVIE_NIGHT))

    @Test fun settings() = capture("tablet_settings", FakeScreens.settingsPage())

    @Test fun addSourceDialog() = capture("tablet_dialog_add_source", FakeScreens.addSourceDialog(), wholeScreen = true)

    @Test fun jellyfinDialog() = capture("tablet_dialog_jellyfin", FakeScreens.jellyfinDialog(), wholeScreen = true)

    @Test
    @Config(qualifiers = PORTRAIT)
    fun portraitHome() = capture("tabletport_home", FakeScreens.home(), DeviceLayout.TABLET_COMPACT)

    /** Portrait has no room for the preview pane: the grid alone, tapping opens details. */
    @Test
    @Config(qualifiers = PORTRAIT)
    fun portraitLibrary() = capture("tabletport_library", FakeScreens.library(), DeviceLayout.TABLET_COMPACT)

    // --- What the phone's pages offer, on the tablet's ---------------------------------------

    /** [capture], then [act] on the settled screen and take it again with its menus and dialogs. */
    private fun captureAfter(name: String, state: AppUiState, expected: DeviceLayout = DeviceLayout.TABLET_EXPANDED, act: () -> Unit) {
        capture(name, state, expected)
        act()
        // Step by step, as in captureScreen: a menu's window needs a frame to open before it can fade in.
        repeat(5) {
            compose.mainClock.advanceTimeBy(300)
            compose.waitForIdle()
        }
        captureScreenRoboImage("build/screens/$name.png")
    }

    private fun tap(description: String) = compose.onAllNodesWithContentDescription(description).onFirst().performClick()

    private fun AppUiState.with(change: Settings.() -> Settings): AppUiState =
        copy(settings = settings.copy(settings = settings.settings.change()))

    private val cast = listOf(
        CastUi("Adam Scott", "Mark Scout", "https://image.tmdb.org/t/p/w185/scott.jpg"),
        CastUi("Britt Lower", "Helly R.", "https://image.tmdb.org/t/p/w185/lower.jpg"),
        CastUi("Zach Cherry", "Dylan George"),
        CastUi("John Turturro", "Irving Bailiff", "https://image.tmdb.org/t/p/w185/turturro.jpg"),
        CastUi("Tramell Tillman", "Seth Milchick", "https://image.tmdb.org/t/p/w185/tillman.jpg"),
    )

    /** Severance with what TMDB adds later: a trailer, the cast and who made it. */
    private fun fullShow(): AppUiState = FakeScreens.showDetails(SEVERANCE_KEY).let { state ->
        state.copy(
            showDetails = state.showDetails?.copy(
                trailerUrl = "https://www.youtube.com/watch?v=x",
                cast = cast,
                starring = "Adam Scott, Britt Lower, Zach Cherry",
                createdBy = "Dan Erickson",
                titleKey = SEVERANCE_KEY,
            ),
        )
    }

    /** Dune with a trailer, cast, its collection and everything the lines under Play can say. */
    private fun fullMovie(): AppUiState = FakeScreens.videoDetails(DUNE).let { state ->
        state.copy(
            videoDetails = state.videoDetails?.copy(
                trailerUrl = "https://www.youtube.com/watch?v=x",
                cast = cast,
                starring = "Timothée Chalamet, Zendaya, Rebecca Ferguson",
                directedBy = "Denis Villeneuve",
                collectionName = "Dune Collection",
                collection = state.library.items.filterIsInstance<LibraryItemUi.Video>().map { it.card }.take(2),
                downloadable = true,
                historyLine = "Played once · last on 2 Nov",
                languageLine = "Audio: English, French · Subtitles: English",
                titleKey = "v:$DUNE",
            ),
        )
    }

    @Test fun showEverything() = capture("tablet_show_full", fullShow())

    @Test fun showWithPoster() =
        capture("tablet_show_poster", fullShow().with { copy(detailsHeaderStyle = DetailsHeaderStyle.POSTER_AND_BACKDROP) })

    @Test fun showSpoilerSafe() = capture("tablet_show_spoiler_safe", fullShow().with { copy(spoilerSafe = true) })

    @Test fun showMenu() = captureAfter("tablet_show_menu", fullShow()) { tap("More options") }

    @Test fun showSeasonMenu() = captureAfter("tablet_show_season_menu", fullShow()) {
        compose.onNode(hasClickLabel("Episode options")).performClick()
    }

    @Test
    @Config(qualifiers = PORTRAIT)
    fun portraitShow() = capture("tabletport_show", fullShow(), DeviceLayout.TABLET_COMPACT)

    /** Under 720dp there is no room for two columns: the page stacks. */
    @Test
    @Config(qualifiers = SMALL_PORTRAIT)
    fun smallShow() = capture("tabletsmall_show", fullShow(), DeviceLayout.TABLET_COMPACT)

    @Test fun movieEverything() = capture("tablet_movie_full", fullMovie())

    @Test fun movieScrolled() = captureAfter("tablet_movie_full_foot", fullMovie()) {
        // By finger: with the clock stopped, performScrollTo never ends.
        repeat(4) {
            compose.onRoot().performTouchInput {
                down(Offset(centerX, height * 0.8f))
                repeat(10) { moveBy(Offset(0f, -30.dp.toPx())) }
                // Held still before letting go: no fling.
                advanceEventTime(400)
                up()
            }
            compose.mainClock.advanceTimeBy(300)
            compose.waitForIdle()
        }
        compose.onNodeWithText("Dune Collection").assertIsDisplayed()
    }

    @Test fun movieMenu() = captureAfter("tablet_movie_menu", fullMovie()) { tap("More options") }

    @Test
    @Config(qualifiers = PORTRAIT)
    fun portraitMovie() = capture("tabletport_movie", fullMovie(), DeviceLayout.TABLET_COMPACT)

    @Test fun libraryList() = capture("tablet_library_list", FakeScreens.libraryPreview(DUNE).with { copy(libraryLayout = LibraryLayout.LIST) })

    @Test fun libraryTwoPerRow() =
        capture("tablet_library_2_per_row", FakeScreens.libraryPreview(DUNE).with { copy(posterColumns = PosterColumns.TWO) })

    @Test
    @Config(qualifiers = PORTRAIT)
    fun portraitLibraryFourPerRow() =
        capture("tabletport_library_4_per_row", FakeScreens.library().with { copy(posterColumns = PosterColumns.FOUR) }, DeviceLayout.TABLET_COMPACT)

    private fun librarySources(): AppUiState = FakeScreens.libraryPreview(DUNE).let { state ->
        state.copy(library = state.library.copy(sources = state.browse.sources.map { it.id to it.name }))
    }

    @Test fun librarySortMenu() = captureAfter("tablet_library_sort_menu", librarySources()) {
        compose.onNodeWithText("Recently Added").performClick()
    }

    private fun startSelecting() {
        compose.onNodeWithText("Recently Added").performClick()
        compose.mainClock.advanceTimeBy(800)
        compose.onNodeWithText("Select Videos").performClick()
        compose.mainClock.advanceTimeBy(800)
        val videos = compose.onAllNodes(hasLongClickAction())
        videos[0].performClick()
        videos[2].performClick()
    }

    @Test fun librarySelecting() = captureAfter("tablet_library_selecting", librarySources()) {
        startSelecting()
        compose.mainClock.advanceTimeBy(300)
        compose.onNodeWithText("2 selected").assertExists()
    }

    @Test
    fun libraryListSelecting() =
        captureAfter("tablet_library_list_selecting", librarySources().with { copy(libraryLayout = LibraryLayout.LIST) }) {
            startSelecting()
            compose.mainClock.advanceTimeBy(300)
            compose.onNodeWithText("2 selected").assertExists()
        }

    @Test
    fun libraryWatchlist() = capture(
        "tablet_library_watchlist",
        FakeScreens.library().let { it.copy(library = LibraryUi(filter = LibraryFilter.WATCHLIST, items = it.library.items.take(5))) },
    )

    @Test fun homeContinueMenu() = captureAfter("tablet_home_continue_menu", FakeScreens.home()) {
        compose.onAllNodes(hasClickLabel("Play") and hasLongClickAction()).onFirst().performSemanticsAction(SemanticsActions.OnLongClick)
        repeat(4) {
            compose.mainClock.advanceTimeBy(200)
            compose.waitForIdle()
        }
        compose.onNodeWithText("Remove from Continue Watching").assertExists()
    }

    @Test
    fun browseBookmarks() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        FolderBookmarks.toggle(context, MOVIES_FOLDER, "", "Movies")
        try {
            capture("tablet_browse_bookmark", FakeScreens.browseDir(MOVIES_FOLDER))
        } finally {
            FolderBookmarks.toggle(context, MOVIES_FOLDER, "", "Movies")
        }
    }

    @Test fun search() = capture("tablet_search", FakeScreens.search("du"))

    private fun hasClickLabel(label: String) = SemanticsMatcher("click label \"$label\"") {
        it.config.getOrNull(SemanticsActions.OnClick)?.label == label
    }

    private fun hasLongClickAction() = SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick)
}
