package com.aakash.novafork

import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.aakash.novafork.FakeLibrary.DUNE
import com.aakash.novafork.FakeLibrary.SEVERANCE_KEY
import com.aakash.novafork.ui.model.AppActions
import com.aakash.novafork.ui.model.AppUiState
import com.aakash.novafork.ui.model.DialogUi
import com.aakash.novafork.ui.model.HealthGroupUi
import com.aakash.novafork.ui.model.HealthItemUi
import com.aakash.novafork.ui.model.HealthKind
import com.aakash.novafork.ui.model.IdentifyResultUi
import com.aakash.novafork.ui.model.ImportWatchedUi
import com.aakash.novafork.ui.model.LibraryHealthUi
import com.aakash.novafork.ui.model.MatchFilesUi
import com.aakash.novafork.ui.model.MatchRowState
import com.aakash.novafork.ui.model.MatchRowUi
import com.aakash.novafork.ui.model.NoOpAppActions
import com.aakash.novafork.ui.model.RestorePreviewUi
import com.aakash.novafork.ui.model.Route
import com.aakash.novafork.ui.model.TitlePersonalUi
import com.aakash.novafork.ui.settings.RestoreDialog
import com.aakash.novafork.ui.theme.NovaTheme
import com.aakash.novafork.ui.yearReviews
import com.github.takahirom.roborazzi.captureScreenRoboImage
import java.time.Duration
import java.time.ZoneOffset
import kotlinx.coroutines.flow.MutableStateFlow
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

    private fun capture(name: String, state: AppUiState, actions: AppActions = NoOpAppActions()) {
        var shown by mutableStateOf(state.copy(dialog = null))
        compose.captureScreen("lib_$name") { AppUnderTest(shown, actions) {} }
        if (state.dialog == null) return
        compose.runOnUiThread {
            shown = state
            Snapshot.sendApplyNotifications()
        }
        captureSheet(name)
    }

    /** A sheet slides up once its window has been laid out: both the clock and the main looper move. */
    private fun captureSheet(name: String) {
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

    private val restore = RestorePreviewUi(
        createdAt = FakeLibrary.NOW, appVersion = "1.0.286", includesSecrets = false, settings = 64, sources = 3, videos = 128, matches = 12, playlists = 4,
    )

    private val imported = object : NoOpAppActions() {
        override fun importWatchedState() = MutableStateFlow(
            ImportWatchedUi(
                fileName = "letterboxd-export.zip", listed = 214, matched = 87, marked = 61, partway = 2,
                unmatched = listOf("Aftersun (2022)", "Lost (2004) · 12 episodes", "Past Lives (2023)", "Perfect Days (2023)", "The Holdovers (2023)"),
            ),
        )
    }

    private val matching = object : NoOpAppActions() {
        private fun found(id: Int, title: String, year: Int) = IdentifyResultUi(id, false, title, year, "A film.")
        private fun row(file: String, title: String, year: Int?, state: MatchRowState, choice: IdentifyResultUi? = null, selected: Boolean = false) =
            MatchRowUi(file, listOf(1L), false, file, title, year, state, listOfNotNull(choice), choice, selected)

        override fun matchFilesState() = MutableStateFlow(
            MatchFilesUi(
                listOf(
                    row("Arrival.2016.1080p.BluRay.x264.mkv", "Arrival", 2016, MatchRowState.READY, found(1, "Arrival", 2016), selected = true),
                    row("Drive.mkv", "Drive", null, MatchRowState.READY, found(2, "Drive", 2011), selected = true),
                    row("holiday cut final.mkv", "holiday cut final", null, MatchRowState.READY, found(3, "Final Cut", 2022)),
                    row("IMG export 4.mp4", "IMG export 4", null, MatchRowState.NOTHING_FOUND),
                    row("Sicario.2015.mkv", "Sicario", 2015, MatchRowState.SEARCHING),
                    row("Prisoners.2013.mkv", "Prisoners", 2013, MatchRowState.MATCHED, found(4, "Prisoners", 2013)),
                ),
            ),
        )
    }

    private fun year() = FakeScreens.app(Route.YearInReview).copy(yearReviews = yearReviews(FakeLibrary.index(), emptyMap(), ZoneOffset.UTC))

    @Test fun nameHelp() = capture("names", FakeScreens.app(Route.NameHelp))

    @Test fun importWatched() = capture("import", FakeScreens.app(Route.ImportWatched), imported)

    @Test fun matchFiles() = capture("match", FakeScreens.app(Route.MatchFiles), matching)

    @Test fun matchChoice() {
        capture("match_choice", FakeScreens.app(Route.MatchFiles), matching)
        compose.onAllNodesWithText("Change")[0].performClick()
        captureSheet("match_choice")
    }

    @Test fun healthRow() {
        val items = listOf("Drive.mkv", "Sicario.2015.mkv").mapIndexed { i, name -> HealthItemUi(name, name.substringBefore('.'), name, videoId = i + 1L) }
        capture("health", FakeScreens.app(Route.LibraryHealth).copy(health = LibraryHealthUi(listOf(HealthGroupUi(HealthKind.UNIDENTIFIED, items)), matchable = 5)))
    }

    @Test fun yearInReview() = capture("year", year())

    @Test fun restoreChoice() {
        compose.captureScreen("lib_restore", wholeScreen = true) {
            NovaTheme(FakeScreens.settings.settings.themeMode) { RestoreDialog(restore, onRestore = {}, onCancel = {}) }
        }
    }

    @Config(qualifiers = TABLET)
    @Test fun nameHelpTablet() = capture("names_tablet", FakeScreens.app(Route.NameHelp))

    @Config(qualifiers = TABLET)
    @Test fun importWatchedTablet() = capture("import_tablet", FakeScreens.app(Route.ImportWatched), imported)

    @Config(qualifiers = TABLET)
    @Test fun matchFilesTablet() = capture("match_tablet", FakeScreens.app(Route.MatchFiles), matching)

    @Config(qualifiers = TABLET)
    @Test fun yearInReviewTablet() = capture("year_tablet", year())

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
