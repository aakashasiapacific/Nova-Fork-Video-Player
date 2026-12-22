package com.aakash.novafork

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.core.app.ApplicationProvider
import com.aakash.novafork.FakeLibrary.DUNE
import com.aakash.novafork.FakeLibrary.MOVIES_FOLDER
import com.aakash.novafork.FakeLibrary.SEVERANCE_KEY
import com.aakash.novafork.FakeLibrary.SEVERANCE_REWATCH
import com.aakash.novafork.FakeLibrary.SEVERANCE_S2E3
import com.aakash.novafork.ui.AppLock
import com.aakash.novafork.ui.AppLockPage
import com.aakash.novafork.ui.UiMappers
import com.aakash.novafork.ui.adaptive.DeviceLayout
import com.aakash.novafork.ui.model.AppUiState
import com.aakash.novafork.ui.model.LibraryFilter
import com.aakash.novafork.ui.model.Route
import com.aakash.novafork.ui.theme.NovaTheme
import com.github.takahirom.roborazzi.captureRoboImage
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

/**
 * Renders the phone UI to build/screens/phone_*.png with the fake library and generated artwork.
 * Sized like a Galaxy S21 FE: 411×891dp at 2.625x.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-420dpi")
class PhoneScreensTest {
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

    private fun capture(name: String, state: AppUiState, wholeScreen: Boolean = false) {
        var layout: DeviceLayout? = null
        // Dialogs open on top of the settled screen (see captureScreen).
        var shown by mutableStateOf(state.copy(dialog = null))
        val reveal: (() -> Unit)? = if (state.dialog == null) null else fun() { shown = state }
        compose.captureScreen("phone_$name", wholeScreen = wholeScreen, reveal = reveal) {
            AppUnderTest(shown) { layout = it }
        }
        assertEquals("a phone must get the phone UI", DeviceLayout.PHONE, layout)
    }

    @Test fun home() = capture("home", FakeScreens.home())

    /** First launch: no videos and no storage permission yet. */
    @Test fun homeEmpty() = capture("home_empty", FakeScreens.onboarding())

    @Test fun library() = capture("library", FakeScreens.library())

    @Test fun libraryShows() = capture("library_shows", FakeScreens.library(LibraryFilter.SHOWS))

    @Test fun movieDetails() = capture("movie_details", FakeScreens.videoDetails(DUNE))

    @Test fun episodeDetails() = capture("episode_details", FakeScreens.videoDetails(SEVERANCE_S2E3))

    @Test fun showDetails() = capture("show_details", FakeScreens.showDetails(SEVERANCE_KEY))

    @Test fun browse() = capture("browse", FakeScreens.browse())

    @Test fun browseDir() = capture("browse_dir", FakeScreens.browseDir(MOVIES_FOLDER))

    /** A Jellyfin library listed live by its NetworkBrowser, nothing scanned yet. */
    @Test fun browseRemote() = capture("browse_remote", FakeScreens.remoteDir())

    @Test fun search() = capture("search", FakeScreens.search("pa"))

    /** Nothing typed: the field under the title, then Apple TV's wall of bare posters. */
    @Test fun searchBrowse() = capture("search_browse", FakeScreens.search(""))

    @Test fun playlist() = capture("playlist", FakeScreens.playlist(SEVERANCE_REWATCH))

    @Test fun settings() = capture("settings", FakeScreens.settingsPage())

    @Test fun settingsSources() = capture("settings_sources", FakeScreens.settingsSection("LIBRARY"))

    @Test fun settingsPlayer() = capture("settings_player", FakeScreens.settingsSection("PLAYER"))

    /** Layout and the iOS 27 glass slider. */
    @Test fun settingsAppearance() = capture("settings_appearance", FakeScreens.settingsSection("APPEARANCE"))

    @Test fun smbDialog() = capture("dialog_smb", FakeScreens.smbDialog(), wholeScreen = true)

    @Test fun identifyDialog() = capture("dialog_identify", FakeScreens.identifyDialog(), wholeScreen = true)

    @Test fun addSourceDialog() = capture("dialog_add_source", FakeScreens.addSourceDialog(), wholeScreen = true)

    @Test fun jellyfinDialog() = capture("dialog_jellyfin", FakeScreens.jellyfinDialog(), wholeScreen = true)

    /** All that shows while Nova Fork is locked. */
    @Test fun appLock() = compose.captureScreen("phone_app_lock") {
        NovaTheme { AppLockPage(LocalLifecycleOwner.current.lifecycle, onUnlocked = {}) }
    }

    /** The lock's switch, for a device with a screen lock. */
    @Test
    fun appLockSwitch() {
        val before = AppLock.canAsk
        AppLock.canAsk = { true }
        try {
            capture("app_lock_switch", FakeScreens.settingsSection("APPEARANCE"))
            repeat(4) {
                compose.onRoot().performTouchInput { swipeUp(startY = height * 0.75f, endY = height * 0.2f, durationMillis = 200) }
                compose.mainClock.advanceTimeBy(2_000)
                compose.waitForIdle()
            }
            compose.onRoot().captureRoboImage("build/screens/phone_app_lock_switch.png")
        } finally {
            AppLock.canAsk = before
        }
    }

    @Test fun genre() = capture(
        "genre",
        FakeScreens.app(Route.Genre("Science Fiction")).copy(genre = UiMappers.genre(FakeLibrary.index(), "Science Fiction")),
    )

    /** The season menu with its rings: one season watched, one in part. */
    @Test
    fun seasonMenu() {
        val page = FakeScreens.showDetails(SEVERANCE_KEY)
        val show = requireNotNull(page.showDetails)
        val seasons = show.seasons.mapIndexed { index, season ->
            season.copy(episodes = season.episodes.mapIndexed { at, episode -> episode.copy(watched = index == 0 || at == 0) })
        }
        capture("season_menu", page.copy(showDetails = show.copy(seasons = seasons)))
        val label = SemanticsMatcher("Choose a season") { it.config.getOrNull(SemanticsActions.OnClick)?.label == "Choose a season" }
        compose.onNode(label).performSemanticsAction(SemanticsActions.OnClick)
        repeat(5) {
            compose.mainClock.advanceTimeBy(300)
            compose.waitForIdle()
        }
        captureScreenRoboImage("build/screens/phone_season_menu.png")
    }
}
