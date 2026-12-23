package com.aakash.novafork.core.watched

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Watched lists as Letterboxd and Trakt write them, and what they find in a library. */
class WatchedImportTest {
    private fun read(name: String, text: String) = WatchedFiles.read(name, text.toByteArray())

    private fun movie(id: Long, title: String, year: Int?, tmdb: Int? = null, imdb: String? = null) =
        LibraryTitle(id, false, tmdb?.let { "movie:$it" } ?: "video:$id", listOf(title), year, tmdb, imdb)

    private fun episode(id: Long, show: String, season: Int, episode: Int, end: Int? = null, tmdb: Int? = null) =
        LibraryTitle(id, true, show, listOf(show), 2005, tmdb, null, season, episode, end)

    @Test
    fun letterboxdCsv() {
        val csv = "\uFEFFDate,Name,Year,Letterboxd URI\r\n2024-01-02,\"Good, the Bad and the \"\"Ugly\"\"\",1966,https://boxd.it/a\r\n" +
            "2024-01-03,Heat,1995,https://boxd.it/b\r\n2024-01-03,Heat,1995,https://boxd.it/b\r\n\r\n2024-01-04,Unknown Year,,x"
        assertEquals(
            listOf(
                WatchedTitle(false, "Good, the Bad and the \"Ugly\"", 1966),
                WatchedTitle(false, "Heat", 1995),
                WatchedTitle(false, "Unknown Year"),
            ),
            read("watched.csv", csv),
        )
    }

    /** The same list opened in a spreadsheet and saved again, as one set to a European language writes it. */
    @Test
    fun aCsvSavedAgainBySpreadsheetsIsRead() {
        val expected = listOf(WatchedTitle(false, "Amélie, encore", 2001), WatchedTitle(false, "Heat", 1995))
        val semicolons = "Date;Name;Year;Letterboxd URI\r\n02/01/2024;Amélie, encore;2001;x\r\n03/01/2024;Heat;1995;x\r\n"
        assertEquals(expected, read("watched.csv", semicolons))
        assertEquals("not UTF-8", expected, WatchedFiles.read("watched.csv", semicolons.toByteArray(charset("windows-1252"))))
        assertEquals("tabs, UTF-16", expected, WatchedFiles.read("watched.txt", ("\uFEFF" + semicolons.replace(';', '\t')).toByteArray(Charsets.UTF_16LE)))
        assertEquals("old Mac line ends", expected, read("watched.csv", semicolons.replace("\r\n", "\r")))
    }

    @Test
    fun aStrayQuoteCostsNoOtherRows() {
        val csv = "Date,Name,Year\n2024-01-02,7\" Single,2020\n2024-01-03,Heat,1995\n2024-01-04,\"Alien, \"\"Director\"\"\",1979"
        assertEquals(listOf("7\" Single", "Heat", "Alien, \"Director\""), read("watched.csv", csv).map { it.title })
    }

    @Test
    fun twoUnidentifiedCopiesWithoutAYearAreBothFound() {
        val copies = listOf(movie(1, "Heat", null), movie(2, "Heat", null))
        val watched = listOf(WatchedTitle(false, "Heat", 1995))
        assertEquals(setOf(1L, 2L), WatchedMatcher.match(watched, copies).videoIds)
        // Two films of one name, neither from that year: nobody knows which.
        val films = listOf(movie(1, "Heat", 1994, tmdb = 1), movie(2, "Heat", 1996, tmdb = 2))
        assertTrue(WatchedMatcher.match(watched, films).videoIds.isEmpty())
    }

    /** "Frieren - 12.mkv", not placed in a season: Trakt's season one counts the same, and "number_abs" does for later ones. */
    @Test
    fun animeNumberedThroughIsFoundWhenNothingElseFits() {
        fun file(id: Long, number: Int, season: Int? = null) = LibraryTitle(id, true, "show", listOf("Frieren"), null, season = season, episode = number)
        fun seen(vararg episodes: String) = read("history.json", episodes.joinToString(",", "[", "]") {
            """{"watched_at":"x","episode":{$it},"show":{"title":"Frieren","year":2023}}"""
        })
        val files = listOf(file(1, 12), file(2, 30))
        assertEquals(setOf(1L, 2L), WatchedMatcher.match(seen(""""season":1,"number":12""", """"season":2,"number":2,"number_abs":30"""), files).videoIds)
        assertTrue("season 2's twelfth is not the twelfth", WatchedMatcher.match(seen(""""season":2,"number":12"""), files).videoIds.isEmpty())
        assertTrue("a special", WatchedMatcher.match(seen(""""season":0,"number":12"""), files).videoIds.isEmpty())
        assertTrue("two files numbered 12", WatchedMatcher.match(seen(""""season":1,"number":12"""), files + file(3, 12)).videoIds.isEmpty())
        assertEquals("the one in season 1 is meant", setOf(4L), WatchedMatcher.match(seen(""""season":1,"number":12"""), files + file(4, 12, season = 1)).videoIds)
        assertTrue("files that count by season", WatchedMatcher.match(seen(""""season":1,"number":12"""), files + file(5, 3, season = 2)).videoIds.isEmpty())
    }

    @Test
    fun aReviewWithLineBreaksIsOneRow() {
        val csv = "Date,Name,Year,Letterboxd URI,Rating,Rewatch,Review\n2024-01-02,Heat,1995,x,5,,\"Line one\nLine, two\"\n2024-01-03,Alien,1979,x,5,,"
        assertEquals(listOf("Heat", "Alien"), read("reviews.csv", csv).map { it.title })
    }

    @Test
    fun traktMoviesShowsAndHistory() {
        val movies = """[{"plays":2,"last_watched_at":"2024-01-01T00:00:00.000Z","movie":{"title":"Heat","year":1995,"ids":{"trakt":1,"imdb":"tt0113277","tmdb":949}}}]"""
        assertEquals(listOf(WatchedTitle(false, "Heat", 1995, 949, "tt0113277")), read("watched-movies.json", movies))

        val shows = """[{"plays":2,"last_watched_at":"x","show":{"title":"Lost","year":2004,"ids":{"tmdb":4607}},
            "seasons":[{"number":1,"episodes":[{"number":1,"plays":1},{"number":2,"plays":0},{"number":3}]}]}]"""
        assertEquals(listOf(1 to 1, 1 to 3), read("watched-shows.json", shows).map { it.season to it.episode })

        val history = """{"history":[{"watched_at":"x","action":"watch","type":"episode","episode":{"season":2,"number":5,"title":"T"},
            "show":{"title":"Lost","year":2004,"ids":{}}},{"watched_at":"x","type":"movie","movie":{"title":"Heat","year":1995}}]}"""
        assertEquals(listOf("Lost" to 5, "Heat" to null), read("history.json", history).map { it.title to it.episode })
    }

    @Test
    fun whatWasNotWatchedIsNotTaken() {
        val watchlist = """[{"rank":1,"listed_at":"2024-01-01","type":"movie","movie":{"title":"Heat","year":1995}}]"""
        val collection = """[{"last_collected_at":"x","show":{"title":"Lost","year":2004},"seasons":[{"number":1,"episodes":[{"number":1,"collected_at":"x"}]}]}]"""
        for ((name, text) in listOf(
            "list.json" to watchlist,
            "collection.json" to collection,
            "watchlist.csv" to "Date,Name,Year\n2024,Heat,1995",
            "notes.csv" to "a,b\n1,2",
            "broken.json" to "{\"a\":",
            "empty.csv" to "",
        )) {
            assertThrows(name, WatchedFileException::class.java) { read(name, text) }
        }
    }

    @Test
    fun aZipGivesItsWatchedListsOnly() {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            for ((name, title) in listOf("watched.csv" to "Heat", "watchlist.csv" to "Alien", "deleted/diary.csv" to "Gone", "x/diary.csv" to "Dune")) {
                zip.putNextEntry(ZipEntry(name))
                zip.write("Date,Name,Year\n2024,$title,1995".toByteArray())
                zip.closeEntry()
            }
        }
        assertEquals(listOf("Heat", "Dune"), WatchedFiles.read("letterboxd.zip", bytes.toByteArray()).map { it.title })
    }

    @Test
    fun idsComeBeforeTitles() {
        val library = listOf(movie(1, "Los Angeles Heat", 1995, tmdb = 949), movie(2, "Heat", 1995, tmdb = 1), movie(3, "Alien", 1979, imdb = "tt0078748"))
        val match = WatchedMatcher.match(
            listOf(WatchedTitle(false, "Heat", 1995, tmdbId = 949), WatchedTitle(false, "Alien 1", 1980, imdbId = "tt0078748")),
            library,
        )
        assertEquals(setOf(1L, 3L), match.videoIds)
        // The same name under another id is another film.
        assertTrue(WatchedMatcher.match(listOf(WatchedTitle(false, "Heat", 1995, tmdbId = 7)), library).videoIds.isEmpty())
    }

    @Test
    fun titleAndYear() {
        val library = listOf(movie(1, "Dune", 1984), movie(2, "Dune", 2021), movie(3, "Dune", 2021), movie(4, "Amélie", 2001), movie(5, "Solaris", null))
        fun ids(title: String, year: Int?) = WatchedMatcher.match(listOf(WatchedTitle(false, title, year)), library).videoIds
        assertEquals(setOf(1L), ids("Dune", 1984))
        // Both copies.
        assertEquals(setOf(2L, 3L), ids("Dune", 2021))
        assertEquals("another film of the name", emptySet<Long>(), ids("Dune", 2000))
        assertEquals("which one is not known", emptySet<Long>(), ids("Dune", null))
        assertEquals("a release a year later elsewhere", setOf(4L), ids("The Amelie", 2002))
        assertEquals(setOf(5L), ids("Solaris", 1972))
    }

    @Test
    fun episodesAndTheListOfWhatIsMissing() {
        val library = listOf(episode(1, "The Office", 1, 1, end = 2), episode(2, "The Office", 1, 3))
        val watched = (1..5).map { WatchedTitle(true, "The Office", 2005, season = 1, episode = it) } + WatchedTitle(false, "Heat", 1995)
        val match = WatchedMatcher.match(watched, library)
        assertEquals(setOf(1L, 2L), match.videoIds)
        assertEquals(3, match.matchedCount)
        assertEquals(listOf("Heat (1995)", "The Office (2005) · 2 episodes"), match.unmatched)
    }
}
