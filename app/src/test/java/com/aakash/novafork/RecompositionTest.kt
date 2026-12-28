package com.aakash.novafork

import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composer
import androidx.compose.runtime.CompositionTracer
import androidx.compose.runtime.InternalComposeTracingApi
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ApplicationProvider
import com.aakash.novafork.data.db.SongEntity
import com.aakash.novafork.data.music.MusicLibrary
import com.aakash.novafork.data.music.MusicScanState
import com.aakash.novafork.music.MusicPlayerState
import com.aakash.novafork.music.NowPlaying
import com.aakash.novafork.ui.audio.AudioActions
import com.aakash.novafork.ui.audio.AudioContent
import com.aakash.novafork.ui.audio.MiniPlayerBar
import com.aakash.novafork.ui.model.AppUiState
import com.aakash.novafork.ui.theme.AudioTheme
import com.aakash.novafork.ui.theme.NovaTheme
import java.lang.reflect.Proxy
import java.util.concurrent.ConcurrentHashMap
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

/** How often a page is composed again while something moves every frame: not once for each frame. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-420dpi")
class RecompositionTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Before
    fun installImages() = FakeImages.install(ApplicationProvider.getApplicationContext())

    @After
    fun resetImages() = FakeImages.reset()

    private lateinit var view: View

    private fun show(state: AppUiState) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            view = LocalView.current
            AppUnderTest(state) {}
        }
        repeat(6) {
            compose.mainClock.advanceTimeBy(200)
            compose.waitForIdle()
        }
    }

    private fun compositions(): Long = Recomposer.runningRecomposers.value.sumOf { it.changeCount }

    private fun during(frames: Int, step: (Int) -> Unit): Long {
        val before = compositions()
        repeat(frames) { n ->
            step(n)
            compose.mainClock.advanceTimeByFrame()
        }
        return compositions() - before
    }

    @Test
    fun theKeyboardSlidingUpDoesNotRebuildSearch() {
        show(FakeScreens.search(""))
        val count = during(30) { n ->
            val insets = WindowInsetsCompat.Builder().setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, (n + 1) * 25)).build()
            compose.runOnUiThread { ViewCompat.dispatchApplyWindowInsets(view, insets) }
        }
        assertTrue("$count compositions in 30 frames", count <= 6)
    }

    @Test
    fun aFingerMovingOnHomeDoesNotRebuildIt() {
        show(FakeScreens.home())
        compose.onRoot().performTouchInput { down(Offset(300f, 1_800f)) }
        compose.mainClock.advanceTimeBy(100)
        // Shorter than a long press, which opens the card's menu.
        val count = during(10) { compose.onRoot().performTouchInput { moveBy(Offset(0.2f, 0f)) } }
        compose.onRoot().performTouchInput { up() }
        assertTrue("$count compositions in 10 frames", count <= 3)
    }

    /** How often each of the app's composables really ran, by name, during [block]. */
    @OptIn(InternalComposeTracingApi::class)
    private fun ran(block: () -> Unit): Map<String, Int> {
        val counts = ConcurrentHashMap<String, Int>()
        Composer.setTracer(object : CompositionTracer {
            override fun isTraceInProgress(): Boolean = true
            override fun traceEventStart(key: Int, dirty1: Int, dirty2: Int, info: String) {
                counts.merge(info.substringBefore(" (").substringAfterLast(".ui."), 1, Int::plus)
            }
            override fun traceEventEnd() = Unit
        })
        try {
            block()
        } finally {
            Composer.setTracer(object : CompositionTracer {
                override fun isTraceInProgress(): Boolean = false
                override fun traceEventStart(key: Int, dirty1: Int, dirty2: Int, info: String) = Unit
                override fun traceEventEnd() = Unit
            })
        }
        return counts
    }

    private fun frames(count: Int) = repeat(count) {
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
    }

    /** The backdrop's colour eases into the page for 600 ms, just as the page slides in. */
    @Test
    fun aShowPageOpeningIsNotBuiltAgainOnEveryFrame() {
        var state by mutableStateOf(FakeScreens.library())
        compose.mainClock.autoAdvance = false
        compose.setContent { AppUnderTest(state) {} }
        frames(20)
        val ran = ran {
            compose.runOnUiThread { state = FakeScreens.showDetails(FakeLibrary.SEVERANCE_KEY) }
            frames(45)
        }
        val header = ran.getValue("phone.PhoneDetailsHeader")
        assertTrue("$header times in 45 frames", header <= 4)
    }

    /** The same colour easing in under Home's hero, each time it turns. */
    @Test
    fun theHerosColourEasingInDoesNotRebuildIt() {
        compose.mainClock.autoAdvance = false
        val ran = ran {
            compose.setContent { AppUnderTest(FakeScreens.home()) {} }
            frames(45)
        }
        val hero = ran.getValue("phone.DetailsStyleHeroPage")
        assertTrue("$hero times in 45 frames", hero <= 6)
    }

    private val audioActions = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(AudioActions::class.java)) { proxy, method, args ->
        when (method.name) {
            "equals" -> proxy === args[0]
            "hashCode" -> 1
            else -> null
        }
    } as AudioActions

    private fun playing(songId: Long, art: String = "") =
        MusicPlayerState(active = true, nowPlaying = NowPlaying(songId, "Song $songId", "Artist", "Album", art), isPlaying = true, durationMs = 200_000)

    @Test
    fun theNextSongOnlyRedrawsItsOwnRowAndTheLastOnes() {
        val songs = (1..9L).map { id ->
            SongEntity(id = id, sourceId = 1, uri = "content://s/$id", fileName = "$id.mp3", folder = "Music", title = "Song $id", albumKey = "a", artistKey = "r")
        }
        val library = MusicLibrary.build(songs)
        var player by mutableStateOf(playing(1))
        compose.mainClock.autoAdvance = false
        compose.setContent {
            NovaTheme {
                AudioTheme {
                    AudioContent(
                        library = library,
                        scan = MusicScanState(lastScanAt = 1L),
                        playlists = emptyList(),
                        player = player,
                        hasAccess = true,
                        openPlaylist = null,
                        actions = audioActions,
                        onRequestAccess = {},
                        pageRequest = "songs",
                    )
                }
            }
        }
        frames(40)
        val paused = ran {
            compose.runOnUiThread { player = player.copy(isPlaying = false) }
            frames(3)
        }
        assertEquals(0, paused["audio.SwipeActionsRow"] ?: 0)
        val next = ran {
            compose.runOnUiThread { player = playing(2) }
            frames(3)
        }
        assertTrue("the page was not built again", next.getValue("audio.AudioContent") > 0)
        assertEquals(2, next["audio.SongRowContent"] ?: 0)
    }

    @Test
    fun theNextSongsColourEasingInDoesNotRebuildTheMiniPlayer() {
        var player by mutableStateOf(playing(1, "https://image.tmdb.org/t/p/w500/a.jpg"))
        compose.mainClock.autoAdvance = false
        compose.setContent {
            NovaTheme { AudioTheme { MiniPlayerBar(player = player, actions = audioActions, onOpen = {}, docked = true, positionMs = { 0L }) } }
        }
        frames(45)
        val ran = ran {
            compose.runOnUiThread { player = playing(2, "https://image.tmdb.org/t/p/w500/other.jpg") }
            frames(45)
        }
        val bar = ran.getValue("audio.MiniPlayerBar")
        assertTrue("$bar times in 45 frames", bar <= 4)
    }
}
