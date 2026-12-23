package com.aakash.novafork.ui

import android.app.Application
import android.os.Bundle
import android.os.Looper
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.aakash.novafork.FakeLibrary
import com.aakash.novafork.FakeLibrary.DUNE
import com.aakash.novafork.FakeLibrary.OPPENHEIMER
import com.aakash.novafork.FakeLibrary.SEVERANCE_KEY
import com.aakash.novafork.NovaApp
import com.aakash.novafork.download.DownloadItem
import com.aakash.novafork.download.DownloadService
import com.aakash.novafork.download.DownloadState
import com.aakash.novafork.download.VideoDownloads
import com.aakash.novafork.ui.model.AppUiState
import com.aakash.novafork.ui.model.LibraryFilter
import com.aakash.novafork.ui.model.Route
import com.aakash.novafork.ui.model.TopDestination
import java.time.Duration
import java.util.concurrent.Executors
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The view model over the app's own graph and a real database, for when its state changes and when it must not. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MainViewModelTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val graph = NovaApp.graph(app)

    @Before
    fun fill() = runBlocking {
        // All on the phone, whose videos nothing scans here (there is no permission): the tests change them.
        graph.database.sourceDao().insert(FakeLibrary.sources.first { it.id == FakeLibrary.DEVICE })
        for (meta in FakeLibrary.rows.mapNotNull { it.meta }.distinctBy { it.key }) graph.database.metadataDao().upsert(meta)
        graph.database.videoDao().insertAll(FakeLibrary.rows.map { it.video.copy(sourceId = FakeLibrary.DEVICE) })
        Unit
    }

    @After
    fun close() {
        HomeSnapshot.file(app.filesDir).delete()
        Executors.newSingleThreadExecutor().run {
            submit { graph.database.clearAllTables() }.get()
            shutdown()
        }
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun waitUntil(what: String, done: () -> Boolean) {
        val end = System.nanoTime() + 15_000_000_000L
        while (!done()) {
            idle()
            if (System.nanoTime() > end) throw AssertionError("Timed out waiting for $what")
            Thread.sleep(2)
        }
    }

    private fun pass(ms: Long) {
        val end = System.nanoTime() + ms * 1_000_000L
        while (System.nanoTime() < end) {
            idle()
            Thread.sleep(2)
        }
    }

    private fun started(saved: SavedStateHandle = SavedStateHandle()): MainViewModel = MainViewModel(app, saved).also { vm ->
        waitUntil("the library") { vm.state.value.libraryLoaded && vm.state.value.library.items.isNotEmpty() }
        pass(500)
    }

    private fun MainViewModel.continueIds() = state.value.home.continueWatching.map { it.id }

    @Test
    fun aTabShowsInTheSameMomentItIsTapped() {
        val vm = started()
        val tabs = listOf(TopDestination.SEARCH to Route.Search, TopDestination.SETTINGS to Route.Settings, TopDestination.AUDIO to Route.Audio, TopDestination.VIDEO to Route.Home)
        for ((tab, route) in tabs) {
            vm.selectTab(tab)
            // Nothing ran in between: no waiting for the rest of the state.
            assertEquals(route, vm.state.value.route)
            assertEquals(route != Route.Home, vm.state.value.canGoBack)
        }
        vm.selectTab(TopDestination.SETTINGS)
        waitUntil("Preferences' sums") { !vm.state.value.settings.space.isEmpty && vm.state.value.settings.videoFolders.isNotEmpty() }
        assertEquals(Route.Settings, vm.state.value.route)
    }

    @Test
    fun aPageIsNeverShownBeforeWhatItDraws() {
        val vm = started()
        // How soon the page is built varies; each state seen on the way has to be whole.
        fun opens(route: Route, whole: (AppUiState) -> Boolean) = waitUntil("$route") {
            val seen = vm.state.value
            if (seen.route == route) assertTrue("$route without what it draws", whole(seen))
            seen.route == route
        }
        repeat(20) {
            vm.openShow(SEVERANCE_KEY)
            opens(Route.ShowDetails(SEVERANCE_KEY)) { it.showDetails?.key == SEVERANCE_KEY }
            vm.back()
            vm.openLibrary(if (it % 2 == 0) LibraryFilter.SHOWS else LibraryFilter.MOVIES)
            opens(Route.Library) { seen -> seen.library.filter == if (it % 2 == 0) LibraryFilter.SHOWS else LibraryFilter.MOVIES }
            vm.back()
        }
    }

    @Test
    fun theLastTapWinsHoweverFastTheTapsCome() {
        val vm = started()
        repeat(40) { n ->
            vm.selectTab(TopDestination.entries[n % 4])
            vm.openVideo(DUNE)
            vm.selectTab(if (n % 2 == 0) TopDestination.SEARCH else TopDestination.VIDEO)
            val want = if (n % 2 == 0) Route.Search else Route.Home
            repeat(5) {
                assertEquals(want, vm.state.value.route)
                Thread.sleep(1)
                idle()
            }
        }
        pass(300)
        assertEquals(Route.Home, vm.state.value.route)
    }

    @Test
    fun aScanThatFoundNothingNewDoesNotBuildTheLibraryAgain() {
        val vm = started()
        val home = vm.state.value.home
        runBlocking { graph.database.sourceDao().markScanned(FakeLibrary.DEVICE, 4_000_000_000_000L) }
        waitUntil("the scan's time") { vm.state.value.settings.lastScanAt == 4_000_000_000_000L }
        runBlocking { graph.library.saveTracks(DUNE, 3, 4) }
        pass(800)
        assertSame(home.hero, vm.state.value.home.hero)
    }

    @Test
    fun nothingIsBuiltBehindThePlayerAndComingBackShowsWhereItWasLeft() {
        val vm = started()
        assertEquals(DUNE, vm.continueIds().first())
        // The player's screen starts, then the library's stops.
        graph.startedActivities.value = 1
        vm.onShown(false)
        pass(100)
        val before = vm.state.value
        repeat(3) { n ->
            runBlocking { graph.library.savePlayback(OPPENHEIMER, 1_000_000L + n * 10_000, 10_800_000) }
            pass(400)
        }
        assertSame(before, vm.state.value)

        vm.onShown(true)
        waitUntil("Home") { vm.continueIds().first() == OPPENHEIMER }
        val card = vm.state.value.home.continueWatching.first()
        assertEquals(1_020_000f / requireNotNull(card.durationMs), requireNotNull(card.progress), 1e-4f)
        // And it follows the library again.
        vm.setWatched(OPPENHEIMER, true)
        waitUntil("the change") { OPPENHEIMER !in vm.continueIds() }
        graph.startedActivities.value = 0
    }

    @Test
    fun leavingTheAppFromThePlayerKeepsHomeForTheNextStart() {
        val vm = started()
        graph.startedActivities.value = 1
        vm.onShown(false)
        runBlocking { graph.library.savePlayback(OPPENHEIMER, 2_000_000L, 10_800_000) }
        pass(1_500)
        assertFalse(OPPENHEIMER in vm.continueIds())
        graph.startedActivities.value = 0
        waitUntil("the page kept") { HomeSnapshot.read(app.filesDir)?.continueWatching?.firstOrNull()?.id == OPPENHEIMER }
    }

    /** What left the library just before the app was closed must not be on the page the next start opens with. */
    @Test
    fun leavingRightAfterAChangeKeepsTheChangedHome() {
        val vm = started()
        assertTrue(DUNE in vm.continueIds())
        HomeSnapshot.write(app.filesDir, vm.state.value.home)
        vm.hideVideo(DUNE)
        waitUntil("Dune to go") { DUNE !in vm.continueIds() }
        // The three seconds it waits for more changes have begun.
        pass(100)
        vm.onShown(false)
        pass(700)
        assertFalse(requireNotNull(HomeSnapshot.read(app.filesDir)).continueWatching.any { it.id == DUNE })
    }

    @Test
    fun aFolderTurnedOffLeavesTheLibraryAndStaysInBrowse() {
        val vm = started()
        val dune = FakeLibrary.rows.first { it.video.id == DUNE }.video
        vm.updateSettings { it.copy(hiddenFolders = dune.folder) }
        waitUntil("the folder to go") { DUNE !in vm.continueIds() }
        vm.openVideo(DUNE)
        waitUntil("its page") { vm.state.value.videoDetails?.id == DUNE }
        vm.updateSettings { it.copy(hiddenFolders = "") }
        waitUntil("the folder to come back") { DUNE in vm.continueIds() }
    }

    /** Turning the switch on stops a download over mobile data ("Waiting for Wi-Fi"); off again, it goes on. */
    @Test
    fun wifiOnlyTurnedOffLetsWaitingDownloadsGoOn() {
        graph.settings.update { it.copy(networkWifiOnly = true) }
        val vm = started()
        graph.startedActivities.value = 1
        VideoDownloads.put(DownloadItem(DUNE, state = DownloadState.INTERRUPTED, note = "Waiting for Wi-Fi"))
        try {
            while (shadowOf(app).nextStartedService != null) Unit
            vm.updateSettings { it.copy(networkWifiOnly = false) }
            waitUntil("the download") {
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
                shadowOf(app).nextStartedService?.action == DownloadService.ACTION_CONTINUE
            }
        } finally {
            graph.settings.update { it.copy(networkWifiOnly = false) }
            graph.startedActivities.value = 0
            VideoDownloads.forget()
        }
    }

    @Test
    fun openOnStartsOnThatTab() {
        graph.settings.update { it.copy(startTab = "AUDIO") }
        try {
            assertEquals(Route.Audio, MainViewModel(app, SavedStateHandle()).state.value.route)
        } finally {
            graph.settings.update { it.copy(startTab = "VIDEO") }
        }
    }

    @Test
    fun thePagesAreThereAfterAndroidClosedTheApp() {
        val handle = SavedStateHandle()
        val vm = started(handle)
        vm.openLibrary(LibraryFilter.SHOWS)
        vm.openShow(SEVERANCE_KEY)
        waitUntil("the show") { vm.state.value.route == Route.ShowDetails(SEVERANCE_KEY) }
        val saved: Bundle = handle.savedStateProvider().saveState()

        val again = MainViewModel(app, SavedStateHandle.createHandle(saved, null))
        val first = again.state.value
        assertEquals("in the first frame", Route.ShowDetails(SEVERANCE_KEY), first.route)
        assertEquals(Route.Library, first.previousRoute)
        // The library is read on another thread and may be there already: the show has to be too then.
        assertTrue("never loaded without the show", !first.libraryLoaded || first.showDetails?.key == SEVERANCE_KEY)
        waitUntil("the show again") { again.state.value.showDetails?.key == SEVERANCE_KEY }
        again.back()
        waitUntil("the library") { again.state.value.route == Route.Library }
        assertEquals(LibraryFilter.SHOWS, again.state.value.library.filter)
    }

    @Test
    fun everyPageIsSavedAndReadBackButHiddenVideos() {
        val pages = listOf(
            Route.Home, Route.Library, Route.Browse, Route.Settings, Route.Audio, Route.Search, Route.ContinueWatching, Route.UpNext,
            Route.History, Route.Upcoming, Route.LibraryHealth, Route.VideoDetails(7), Route.ShowDetails("tv:95396"),
            Route.ShowDetails("name:a:b"), Route.BrowseDir(3, ""), Route.BrowseDir(3, "Movies/A: B"), Route.Playlist(4),
            Route.SettingsPage("LIBRARY"), Route.Person("Ms: Casey"), Route.Genre("Sci-Fi & Fantasy"), Route.Channels("https://x.test:8080/list.m3u?a=b"),
        )
        assertEquals(pages, SavedPages.decode(SavedPages.encode(pages)))
        assertEquals(listOf(Route.Home, Route.Settings), SavedPages.decode(SavedPages.encode(listOf(Route.Home, Route.Settings, Route.HiddenVideos))))
        assertEquals(listOf(Route.Home), SavedPages.decode(listOf("home", "from-a-newer-version", "audio")))
        assertEquals(null, SavedPages.decode(listOf("audio")))
        assertEquals(null, SavedPages.decode(null))
    }

    /** A folder on a share that couldn't be listed is listed again when the Wi-Fi is back (25). */
    @Test
    fun aFailedFolderReloadsWhenTheNetworkReturns() {
        com.aakash.novafork.TestFileServer(ByteArray(0)).use { server ->
            server.status = 500
            val location = server.url.substringBeforeLast('/')
            val dav = com.aakash.novafork.data.db.SourceEntity(id = 77, type = com.aakash.novafork.data.db.SourceType.WEBDAV, name = "NAS", location = location)
            runBlocking(kotlinx.coroutines.Dispatchers.IO) { graph.database.sourceDao().insert(dav) }
            val vm = started()
            vm.navigate(Route.BrowseDir(77, ""))
            waitUntil("an error") { vm.state.value.browseDir?.error != null }
            pass(300)
            val before = server.ranges.size
            val callbacks = shadowOf(app.getSystemService(android.net.ConnectivityManager::class.java)).networkCallbacks.toList()
            val wifi = org.robolectric.shadows.ShadowNetworkCapabilities.newInstance()
            shadowOf(wifi).addTransportType(android.net.NetworkCapabilities.TRANSPORT_WIFI)
            for ((id, lost) in listOf(5 to true, 6 to false)) callbacks.forEach {
                val network = org.robolectric.shadows.ShadowNetwork.newInstance(id)
                it.onCapabilitiesChanged(network, wifi)
                if (lost) it.onLost(network)
            }
            waitUntil("another try") {
                shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100))
                server.ranges.size > before
            }
        }
    }

    /** Wi-Fi only (26): a channel list is fetched from the network too. */
    @Test
    fun aChannelListWaitsForWifiAsWell() {
        com.aakash.novafork.TestFileServer("#EXTM3U\n#EXTINF:-1,News\nhttp://tv.example/1".toByteArray()).use { server ->
            val vm = started()
            val manager = app.getSystemService(android.net.ConnectivityManager::class.java)
            val before = manager.getNetworkCapabilities(manager.activeNetwork)
            val mobile = org.robolectric.shadows.ShadowNetworkCapabilities.newInstance()
            shadowOf(mobile).addTransportType(android.net.NetworkCapabilities.TRANSPORT_CELLULAR)
            shadowOf(manager).setNetworkCapabilities(manager.activeNetwork, mobile)
            graph.settings.update { it.copy(networkWifiOnly = true) }
            try {
                vm.openChannelList(server.url.replace("film.mkv", "list.m3u"))
                waitUntil("the page") { vm.state.value.channels?.loading == false }
                assertEquals(com.aakash.novafork.data.WifiOnly.MESSAGE, vm.state.value.channels?.error)
                assertEquals(0, server.ranges.size)
            } finally {
                graph.settings.update { it.copy(networkWifiOnly = false) }
                shadowOf(manager).setNetworkCapabilities(manager.activeNetwork, before)
            }
        }
    }
}
