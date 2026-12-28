package com.aakash.novafork

import com.aakash.novafork.ui.HomeSnapshot
import com.aakash.novafork.ui.model.Artwork
import com.aakash.novafork.ui.model.HeroTarget
import com.aakash.novafork.ui.model.HeroUi
import com.aakash.novafork.ui.model.HomeUi
import com.aakash.novafork.ui.model.LibraryCounts
import com.aakash.novafork.ui.model.LibraryItemUi
import com.aakash.novafork.ui.model.MediaKind
import com.aakash.novafork.ui.model.ShowCardUi
import com.aakash.novafork.ui.model.VideoCardUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class HomeSnapshotTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val home = HomeUi(
        hero = listOf(
            HeroUi(
                target = HeroTarget.Video(7),
                title = "Dune",
                overview = "Sand.",
                artwork = Artwork(posterUrl = "https://x/p.jpg", backdropUrl = "https://x/b.jpg", seed = "Dune", frameAtMs = 5_000),
                metaLine = "2021 · 2h 35m",
                rating = 8.1f,
                genres = listOf("Science Fiction", "Adventure"),
                progress = 0.4f,
                playVideoId = 7,
                playLabel = "Resume · 1h 30m left",
            ),
            HeroUi(target = HeroTarget.Show("tv:severance"), title = "Severance"),
        ),
        continueWatching = listOf(
            VideoCardUi(id = 7, title = "Dune", subtitle = "2021", kind = MediaKind.MOVIE, progress = 0.4f, durationMs = 9_300_000, newEpisode = true),
        ),
        upNext = listOf(VideoCardUi(id = 9, title = "Hello, Ms. Cobel", year = 2022, rating = 8.3f, sourceId = 2)),
        watchlist = listOf(
            LibraryItemUi.Show(ShowCardUi(key = "tv:1396", title = "Breaking Bad", year = 2008, rating = 8.9f, seasonCount = 5, episodeCount = 62, unwatchedCount = 60)),
            LibraryItemUi.Video(VideoCardUi(id = 12, title = "Arrival", kind = MediaKind.MOVIE, year = 2016)),
        ),
        isEmpty = false,
        libraryCounts = LibraryCounts(favorites = 3, all = 42),
    )

    @Test
    fun aHomePageSurvivesTheRoundTrip() {
        val back = requireNotNull(HomeSnapshot.decode(HomeSnapshot.encode(home)))
        assertEquals(home.hero, back.hero)
        assertEquals(home.continueWatching, back.continueWatching)
        assertEquals(home.upNext, back.upNext)
        assertEquals(home.watchlist, back.watchlist)
        assertEquals(home.libraryCounts, back.libraryCounts)
        assertTrue(!back.isEmpty)
    }

    @Test
    fun garbageOrAnOtherVersionIsIgnored() {
        assertNull(HomeSnapshot.decode("not json"))
        assertNull(HomeSnapshot.decode("{\"v\":99}"))
        assertNull(HomeSnapshot.decode(HomeSnapshot.encode(HomeUi())))
    }

    @Test
    fun aDamagedFileNeverStopsTheStart() {
        val text = HomeSnapshot.encode(home)
        for (length in text.indices) assertNull(HomeSnapshot.decode(text.take(length)))
        // Whole, but with values of the wrong kind: what can be read is kept.
        for (value in listOf("null", "7", "\"x\"", "[]", "{}")) {
            HomeSnapshot.decode(text.replace("\"id\":7", "\"id\":$value"))
            HomeSnapshot.decode("""{"v":1,"all":3,"hero":$value,"continueWatching":[$value],"upNext":[{"id":1,"title":"A","art":$value,"kind":$value}]}""")
        }
        val dir = folder.newFolder()
        HomeSnapshot.file(dir).writeText(text.take(300))
        HomeSnapshot.readAhead(dir)
        assertNull(HomeSnapshot.read(dir))
    }

    /** The file an older version wrote (every card of the library in it) still opens the first start after an update. */
    @Test
    fun anOlderFileStillOpens() {
        val old = HomeSnapshot.encode(home).dropLast(1) + ""","movies":[{"id":9,"title":"Heat"}],"shows":[],"videos":[],"recentlyAdded":[]}"""
        assertEquals(home.hero, requireNotNull(HomeSnapshot.decode(old)).hero)
    }

    @Test
    fun aLibraryWithOnlyVideosIsNotTakenForAnEmptyOne() {
        val plain = HomeUi(isEmpty = false, libraryCounts = LibraryCounts(all = 3))
        assertEquals(plain, HomeSnapshot.decode(HomeSnapshot.encode(plain)))
    }

    @Test
    fun theFileIsReadAheadOnceAndGoesWithTheLastVideo() {
        val dir = folder.newFolder()
        HomeSnapshot.write(dir, home)
        HomeSnapshot.readAhead(dir)
        assertEquals(home, HomeSnapshot.read(dir))
        // Read ahead before a newer page was kept: the newer one counts.
        HomeSnapshot.readAhead(dir)
        val newer = home.copy(upNext = emptyList())
        HomeSnapshot.write(dir, newer)
        HomeSnapshot.file(dir).setLastModified(System.currentTimeMillis() + 5_000)
        assertEquals(newer, HomeSnapshot.read(dir))
        HomeSnapshot.write(dir, HomeUi())
        assertFalse(HomeSnapshot.file(dir).exists())
        assertNull(HomeSnapshot.read(dir))
    }
}
