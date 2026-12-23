package com.aakash.novafork

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.aakash.novafork.data.db.SourceEntity
import com.aakash.novafork.data.db.SourceType
import com.aakash.novafork.data.db.VideoEntity
import com.aakash.novafork.data.db.VideoKind
import com.aakash.novafork.download.DownloadItem
import com.aakash.novafork.download.DownloadState
import com.aakash.novafork.download.VideoDownloads
import com.aakash.novafork.ui.model.AppUiState
import com.aakash.novafork.ui.model.CastDeviceUi
import com.aakash.novafork.ui.settings.DownloadRows
import com.aakash.novafork.ui.settings.DownloadedVideo
import com.aakash.novafork.ui.settings.SettingsCard
import com.aakash.novafork.ui.settings.SourceSpeedTest
import com.aakash.novafork.ui.theme.NovaTheme
import com.github.takahirom.roborazzi.captureScreenRoboImage
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The network and download picks (21 to 30) on the phone's and the tablet's pages: build/screens/net_*.png. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-420dpi")
class NetworkPicksScreensTest {
    @get:Rule
    val compose = createComposeRule()

    @Before
    fun setUp() {
        FakeImages.install(ApplicationProvider.getApplicationContext())
        VideoDownloads.forget()
    }

    @After
    fun tearDown() {
        FakeImages.reset()
        VideoDownloads.forget()
    }

    private fun page(name: String, state: AppUiState) = compose.captureScreen("net_$name") { AppUnderTest(state) {} }

    private fun after(name: String, vararg taps: String, index: Int = 0) {
        for (text in taps) {
            compose.onAllNodesWithText(text)[index].performClick()
            repeat(6) {
                compose.mainClock.advanceTimeBy(300)
                compose.waitForIdle()
                Thread.sleep(30)
            }
        }
        repeat(6) {
            compose.mainClock.advanceTimeBy(300)
            compose.waitForIdle()
        }
        captureScreenRoboImage(File("build/screens/net_$name.png").path)
    }

    private fun piece(name: String, content: @Composable () -> Unit) = compose.captureScreen("net_$name") {
        NovaTheme { Box(Modifier.fillMaxSize().background(Color.Black).padding(16.dp)) { content() } }
    }

    /** Season 2 of Severance on a share, its first episode on the phone. */
    private fun seasonInLibrary() = runBlocking(Dispatchers.IO) {
        val database = NovaApp.graph(ApplicationProvider.getApplicationContext()).database
        database.clearAllTables()
        database.sourceDao().insert(SourceEntity(id = 1, type = SourceType.DEVICE, name = "Phone", location = ""))
        database.sourceDao().insert(SourceEntity(id = 2, type = SourceType.SMB, name = "NAS", location = "smb://nas/tv"))
        fun episode(id: Long, source: Long, number: Int) = VideoEntity(
            id = id, sourceId = source, uri = "smb://nas/tv/$source/$number.mkv", fileName = "$number.mkv", folder = "", sizeBytes = 1,
            parsedTitle = "Severance", kind = VideoKind.EPISODE, showKey = FakeLibrary.SEVERANCE_KEY, season = 2, episode = number,
        )
        for (n in 1..4) database.videoDao().insert(episode(FakeLibrary.SEVERANCE_S1E1 + 3 + n, 2, n))
        database.videoDao().insert(episode(900, 1, 1))
    }

    @Test
    fun seasonMenu() {
        seasonInLibrary()
        page("season", FakeScreens.showDetails(FakeLibrary.SEVERANCE_KEY))
        after("season_menu", "Season 2")
        compose.onNodeWithText("Download 3 More").assertExists()
    }

    @Test
    @Config(qualifiers = "sw800dp-w1280dp-h800dp-land-xhdpi")
    fun seasonMenuRunningOnTablet() {
        seasonInLibrary()
        VideoDownloads.put(DownloadItem(FakeLibrary.SEVERANCE_S2E3, title = "3.mkv", copied = 40, total = 100, state = DownloadState.RUNNING))
        page("tablet_season", FakeScreens.showDetails(FakeLibrary.SEVERANCE_KEY))
        // Named in the list of seasons first, then over the episodes, which opens the menu.
        after("tablet_season_menu", "Season 2", index = 1)
        compose.onNodeWithText("Pause Season Download").assertExists()
        compose.onAllNodesWithText("Cancel Season Download").assertCountEquals(1)
    }

    @Test
    fun downloadsList() = piece("downloads") {
        SettingsCard {
            DownloadRows(
                shape = RoundedCornerShape(20.dp),
                unfinished = listOf(
                    DownloadItem(1, "Severance S02E04.mkv", copied = 412_000_000, total = 1_300_000_000, state = DownloadState.RUNNING),
                    DownloadItem(2, "Dune Part Two", copied = 2_100_000_000, total = 8_000_000_000, state = DownloadState.PAUSED),
                    DownloadItem(3, "Paddington in Peru", copied = 90_000_000, total = 900_000_000, state = DownloadState.INTERRUPTED, note = "No connection. Goes on when you open the app."),
                    DownloadItem(4, "Severance S02E05.mkv"),
                ),
                finished = listOf(DownloadedVideo(1, "Arrival (2016) 2160p.mkv", 6_400_000_000), DownloadedVideo(2, "Severance S02E03.mkv", 1_100_000_000)),
                onToggle = {},
                onCancel = {},
                onRemove = {},
            )
        }
    }

    @Test
    fun speedTest() = piece("speed_test") {
        val graph = NovaApp.graph(ApplicationProvider.getApplicationContext())
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        androidx.compose.foundation.layout.Column {
            SettingsCard {
                for ((name, test) in listOf(
                    "Living Room NAS" to SourceSpeedTest(graph, 1, scope).apply { mbps = 84.0 },
                    "Jellyfin" to SourceSpeedTest(graph, 2, scope).apply { mbps = 41.0; running = true },
                    "Old NAS" to SourceSpeedTest(graph, 3, scope).apply { error = "old-nas didn't answer" },
                )) {
                    com.aakash.novafork.ui.settings.RowSurface(RoundedCornerShape(20.dp)) {
                        com.aakash.novafork.ui.settings.RowIcon(R.drawable.ic_lan)
                        com.aakash.novafork.ui.settings.RowTitle(name)
                    }
                    com.aakash.novafork.ui.settings.SpeedTestLine(test)
                    com.aakash.novafork.ui.settings.RowSeparator()
                }
            }
        }
    }

    @Test
    fun sourceMenu() {
        page("sources_page", FakeScreens.settingsSection("LIBRARY"))
        // With large text the row starts below the fold.
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasContentDescription("Options for NAS · Media"))
        compose.onNodeWithContentDescription("Options for NAS · Media").performClick()
        after("source_menu")
        compose.onNodeWithText("Speed Test").assertExists()
    }

    @Test
    fun recentStreams() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val recent = com.aakash.novafork.data.RecentStreams(app)
        recent.opened("https://cdn.example.com/channels/news/master.m3u8", 1)
        recent.opened("rtsp://admin:hunter2@192.168.1.20:554/stream1", 2)
        recent.opened("https://media.example.org/a/very/long/folder/name/with/many/parts/film-2160p.mkv?token=abcdef", 3)
        var shown by androidx.compose.runtime.mutableStateOf(FakeScreens.browse())
        compose.captureScreen("net_recent_streams", wholeScreen = true, reveal = { shown = shown.copy(dialog = com.aakash.novafork.ui.model.DialogUi.OpenUrl) }) {
            AppUnderTest(shown) {}
        }
    }

    private fun player(name: String, state: com.aakash.novafork.ui.model.PlayerUiState) = compose.captureScreen("net_$name") {
        com.aakash.novafork.ui.theme.NovaPlayerTheme {
            val layout = com.aakash.novafork.ui.adaptive.rememberDeviceLayout()
            com.aakash.novafork.ui.player.PlayerScreen(state, com.aakash.novafork.ui.model.NoOpPlayerActions(), layout) {}
        }
    }

    private fun stream() = FakePlayer.paused().copy(
        title = "News channel", rate = 1f,
        qualities = com.aakash.novafork.player.StreamQuality.parse(
            """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=5200000,RESOLUTION=1920x1080
            a.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=2800000,RESOLUTION=1280x720
            b.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=640000,RESOLUTION=640x360
            c.m3u8
            """.trimIndent(),
        ),
        quality = 2_800_000,
    )

    @Test
    fun qualityOnThePhone() {
        player("quality", stream())
        after("quality_sheet", "1.0x")
        compose.onNodeWithText("720p · 2.8 Mbps").assertExists()
    }

    @Test
    @Config(qualifiers = "sw800dp-w1280dp-h800dp-land-xhdpi")
    fun qualityOnTheTablet() {
        player("tablet_quality", stream())
        after("tablet_quality_panel", "Speed 1.0×")
        compose.onNodeWithText("Auto").assertExists()
    }

    private val devices = listOf(CastDeviceUi("Chromecast-1", "Bedroom Chromecast"), CastDeviceUi("dlna:uuid:1", "Living Room TV"))

    @Test
    fun castToATvOnThePhone() {
        player("cast", FakePlayer.casting().copy(castDevices = devices, castingTo = "Living Room TV", isPlaying = false))
        castList("cast_sheet")
    }

    @Test
    @Config(qualifiers = "sw800dp-w1280dp-h800dp-land-xhdpi")
    fun castToATvOnTheTablet() {
        player("tablet_cast", FakePlayer.casting().copy(castDevices = devices, castingTo = "Living Room TV", isPlaying = false))
        castList("tablet_cast_sheet")
    }

    private fun castList(name: String) {
        compose.onNodeWithContentDescription("Casting to Living Room TV").performClick()
        after(name)
        compose.onNodeWithText("Bedroom Chromecast").assertExists()
    }

    @Test
    fun aTvThatCantPlayTheFormat() = player(
        "cast_refused",
        FakePlayer.casting().copy(
            castingTo = "Living Room TV",
            isPlaying = false,
            isBuffering = false,
            error = "Living Room TV can't play this video (MKV). A TV only plays the formats it knows itself",
        ),
    )
}
