package com.aakash.novafork

import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import com.aakash.novafork.FakeLibrary.DUNE
import com.aakash.novafork.FakeLibrary.SEVERANCE_KEY
import com.aakash.novafork.ui.model.AppUiState
import com.aakash.novafork.ui.model.DialogUi
import com.aakash.novafork.ui.model.TitlePersonalUi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import java.time.Duration
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val PHONE = "w411dp-h891dp-port-420dpi"
private const val TABLET = "sw800dp-w1280dp-h800dp-land-xhdpi"

/** Ratings and notes, and the pages of the library features picked in round 5, on phone and tablet. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = PHONE)
class LibraryFeatureScreensTest {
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

    private fun capture(name: String, state: AppUiState) {
        var shown by mutableStateOf(state.copy(dialog = null))
        compose.captureScreen("lib_$name") { AppUnderTest(shown) {} }
        if (state.dialog == null) return
        // A sheet slides up once its window has been laid out: both the clock and the main looper move.
        compose.runOnUiThread {
            shown = state
            Snapshot.sendApplyNotifications()
        }
        repeat(12) {
            compose.mainClock.advanceTimeBy(100)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
        }
        captureScreenRoboImage("build/screens/lib_$name.png")
    }

    private val mine = TitlePersonalUi("movie:438631", "video:1", rating = 4, note = "Saw it at the Regal with Dad. The sandworm scene again, louder.", language = "hi-IN")

    private fun movie() = FakeScreens.videoDetails(DUNE).let { state ->
        state.copy(videoDetails = state.videoDetails?.copy(personal = mine, originalLanguage = "English"))
    }

    private fun show() = FakeScreens.showDetails(SEVERANCE_KEY).let { state ->
        state.copy(showDetails = state.showDetails?.copy(personal = mine, originalLanguage = "English"))
    }

    @Test fun ratedMovie() = capture("rated_movie", movie())

    @Test fun ratedShow() = capture("rated_show", show())

    @Test fun noteSheet() = capture("note_sheet", movie().copy(dialog = DialogUi.TitleNote("Dune", mine)))

    @Test fun languageSheet() = capture("language_sheet", movie().copy(dialog = DialogUi.TitleLanguage("Dune", mine, general = "en-US")))

    @Config(qualifiers = TABLET)
    @Test fun ratedMovieTablet() = capture("rated_movie_tablet", movie())

    @Config(qualifiers = TABLET)
    @Test fun ratedShowTablet() = capture("rated_show_tablet", show())

    @Config(qualifiers = TABLET)
    @Test fun noteSheetTablet() = capture("note_sheet_tablet", movie().copy(dialog = DialogUi.TitleNote("Dune", mine)))
}
