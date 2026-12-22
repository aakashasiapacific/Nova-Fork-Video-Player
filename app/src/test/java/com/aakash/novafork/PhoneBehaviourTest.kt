package com.aakash.novafork

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.aakash.novafork.data.LibraryLayout
import com.aakash.novafork.data.Settings
import com.aakash.novafork.ui.NovaRoot
import com.aakash.novafork.ui.model.AppUiState
import com.aakash.novafork.ui.model.LibraryFilter
import com.aakash.novafork.ui.model.LibraryItemUi
import com.aakash.novafork.ui.model.NoOpAppActions
import com.aakash.novafork.ui.model.Route
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What the phone UI does with taps, drags and Back, on the whole app shell. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-420dpi")
class PhoneBehaviourTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var state by mutableStateOf(AppUiState())
    private var backs = 0
    private val opened = ArrayList<Long>()
    private val routes = ArrayList<Route>()
    private val hasHoldMenu = SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick)
    private val actions = object : NoOpAppActions() {
        override fun back() {
            backs++
        }

        override fun navigate(route: Route) {
            routes += route
        }

        override fun openVideo(videoId: Long) {
            opened += videoId
        }

        override fun updateSettings(transform: (Settings) -> Settings) {
            state = state.copy(settings = state.settings.copy(settings = transform(state.settings.settings)))
        }
    }

    @Before
    fun installImages() {
        FakeImages.install(ApplicationProvider.getApplicationContext())
        // Spinners and drifting pictures never idle: the clock moves by hand.
        compose.mainClock.autoAdvance = false
    }

    @After
    fun resetImages() {
        FakeImages.reset()
    }

    private fun settle() = repeat(6) {
        compose.mainClock.advanceTimeBy(300)
        compose.waitForIdle()
    }

    private fun start(first: AppUiState) {
        state = first
        compose.setContent { NovaRoot(state, actions) }
        settle()
    }

    /** Pushes the page up a little at a time until [until] holds (with the clock stopped, performScrollToNode never ends). */
    private fun scrollDown(until: () -> Boolean) {
        repeat(40) {
            if (until()) return
            compose.onNode(hasScrollToNodeAction()).performTouchInput {
                down(Offset(centerX, height * 0.6f))
                repeat(6) { moveBy(Offset(0f, -30.dp.toPx())) }
                // Held still before letting go: no fling.
                advanceEventTime(400)
                up()
            }
            settle()
        }
        throw AssertionError("scrolled to the end without finding it")
    }

    private fun show(next: AppUiState) {
        compose.runOnIdle { state = next }
        settle()
    }

    @Test
    fun listRowsAreTickedWhileSelectingAndBackEndsThat() {
        val library = FakeScreens.library(LibraryFilter.MOVIES)
        start(library.copy(settings = library.settings.copy(settings = library.settings.settings.copy(libraryLayout = LibraryLayout.LIST))))
        compose.onNodeWithContentDescription("Sort").performTouchInput { click() }
        settle()
        compose.onNodeWithText("Select Videos").performTouchInput { click() }
        settle()
        compose.onNodeWithText("Select videos").assertIsDisplayed()

        compose.onAllNodesWithText("Interstellar").onFirst().performTouchInput { click() }
        settle()
        compose.onNodeWithText("1 selected").assertIsDisplayed()
        assertEquals("ticked, not opened", emptyList<Long>(), opened)

        // The page was there from the first composition, as after the screen is built again.
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        settle()
        compose.onNodeWithText("1 selected").assertDoesNotExist()
        assertEquals("Back ended the selection only", 0, backs)
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        assertEquals(1, backs)
    }

    @Test
    fun aHomeRowIsDraggedPastTwoOthersInOneGo() {
        start(FakeScreens.settingsSection("APPEARANCE"))
        val handle = hasContentDescription("Move Continue Watching")
        scrollDown { compose.onAllNodes(handle).fetchSemanticsNodes().any { it.boundsInRoot.bottom < compose.onRoot().fetchSemanticsNode().size.height * 0.5f && it.boundsInRoot.height > 0f } }
        compose.onNode(handle).performTouchInput { down(center) }
        repeat(14) {
            compose.onNode(handle).performTouchInput { moveBy(Offset(0f, 10.dp.toPx())) }
            compose.mainClock.advanceTimeBy(50)
            compose.waitForIdle()
        }
        compose.onNode(handle).performTouchInput { up() }
        settle()
        assertEquals("upNext,watchlist,continue", state.settings.settings.homeRowOrder)
    }

    @Test
    fun aPageKeepsItsPlaceUntilItIsClosed() {
        val top = FakeScreens.settingsPage().copy(canGoBack = true, stackDepth = 2, previousRoute = Route.Home)
        val player = FakeScreens.settingsSection("PLAYER").copy(stackDepth = 3, previousRoute = Route.Settings)
        val over = FakeScreens.browse().copy(stackDepth = 4, previousRoute = player.route)
        val firstRow = "Hardware decoding"
        fun atTop() = compose.onAllNodesWithText(firstRow).fetchSemanticsNodes().isNotEmpty()

        start(top)
        show(player)
        assertTrue(atTop())
        scrollDown { !atTop() }

        show(over)
        show(player)
        assertEquals("back to it: where it was left", false, atTop())

        show(top)
        show(player)
        assertTrue("closed and opened again: at its top", atTop())
    }

    /** A mouse's right button opens the menu press and hold does, and never opens the title. */
    @OptIn(ExperimentalTestApi::class)
    @Test
    fun rightClickOpensTheMenu() {
        start(FakeScreens.library(LibraryFilter.MOVIES))
        val poster = compose.onAllNodes(hasHoldMenu).onFirst()
        poster.performMouseInput { rightClick() }
        settle()
        assertTrue(opened.isEmpty())
        compose.onNodeWithText("Add to Playlist").assertIsDisplayed()
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun leftClickStillOpensTheTitle() {
        start(FakeScreens.library(LibraryFilter.MOVIES))
        compose.onAllNodes(hasHoldMenu).onFirst().performMouseInput { click() }
        settle()
        assertEquals(1, opened.size)
    }

    @Test
    fun aGenreOnATitlePageOpensThatGenre() {
        start(FakeScreens.videoDetails(FakeLibrary.DUNE))
        val genre = requireNotNull(state.videoDetails).genres.first()
        val line = compose.onNodeWithText(genre, substring = true)
        // Where the first genre's first letter is drawn.
        val layouts = ArrayList<TextLayoutResult>()
        line.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val letter = layouts.first().getBoundingBox(1).center
        line.performTouchInput { click(letter) }
        settle()
        assertEquals(listOf<Route>(Route.Genre(genre)), routes)
    }

    @Test
    fun watchlistVideosHaveTheHoldMenu() {
        val home = FakeScreens.home()
        start(home.copy(home = home.home.copy(hero = emptyList(), continueWatching = emptyList(), upNext = emptyList(), watchlist = home.library.items.filterIsInstance<LibraryItemUi.Video>().take(3))))
        compose.onAllNodes(hasHoldMenu).onFirst().performSemanticsAction(SemanticsActions.OnLongClick)
        settle()
        compose.onNodeWithText("Hide from Home").assertIsDisplayed()
    }

    @Test
    fun aShowWithOneSeasonOffersTheEpisodeOptions() {
        val page = FakeScreens.showDetails(FakeLibrary.SEVERANCE_KEY)
        val show = requireNotNull(page.showDetails)
        start(page.copy(showDetails = show.copy(seasons = show.seasons.takeLast(1))))
        val title = hasText(show.seasons.last().title)
        scrollDown { compose.onAllNodes(title).fetchSemanticsNodes().any { it.boundsInRoot.height > 0f && it.boundsInRoot.bottom < compose.onRoot().fetchSemanticsNode().size.height * 0.7f } }
        compose.onAllNodes(title).onFirst().performTouchInput { click() }
        settle()
        compose.onNodeWithText("Hide Watched Episodes").assertIsDisplayed()
    }
}
