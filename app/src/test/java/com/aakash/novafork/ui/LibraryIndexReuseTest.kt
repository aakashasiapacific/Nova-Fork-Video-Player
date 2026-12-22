package com.aakash.novafork.ui

import com.aakash.novafork.FakeLibrary
import com.aakash.novafork.data.db.SourceEntity
import com.aakash.novafork.data.db.VideoWithMeta
import com.aakash.novafork.ui.model.LibraryFilter
import com.aakash.novafork.ui.model.LibrarySort
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Test

/** An index built over the one before a change has to be what building it from nothing gives. */
class LibraryIndexReuseTest {
    private val rows = FakeLibrary.rows
    private val sources = FakeLibrary.sources
    private val before = LibraryIndex.build(rows, sources, preferLocalArtwork = false)

    private fun change(video: Long, edit: (VideoWithMeta) -> VideoWithMeta) = rows.map { if (it.video.id == video) edit(it) else it }

    private fun assertSameAsNew(
        rows: List<VideoWithMeta> = this.rows,
        sources: List<SourceEntity> = this.sources,
        preferLocal: Boolean = false,
        hidden: Set<Long> = emptySet(),
        titles: Map<String, String> = emptyMap(),
    ) {
        val fresh = LibraryIndex.build(rows, sources, preferLocal, hidden, titles)
        val reused = LibraryIndex.build(rows, sources, preferLocal, hidden, titles, previous = before)
        fun facts(index: LibraryIndex) = listOf(
            index.allVideos.map { listOf(it.video, it.meta, it.source, it.card, it.title, it.titleKey, it.titleCustomised, it.sortKey) },
            index.shows.map { show -> listOf(show.key, show.card, show.meta, show.episodes.map { it.id }, show.latestAdded, show.titleCustomised) },
            UiMappers.home(index),
            UiMappers.library(index, LibraryFilter.ALL, LibrarySort.RECENT, now = 1_800_000_000_000L),
        )
        assertEquals(facts(fresh), facts(reused))
    }

    @Test
    fun whateverChangedShows() {
        val episode = requireNotNull(rows.firstOrNull { it.video.showKey == FakeLibrary.SEVERANCE_KEY }).video.id
        assertSameAsNew()
        assertSameAsNew(change(FakeLibrary.DUNE) { it.copy(video = it.video.copy(watched = true, positionMs = 0)) })
        assertSameAsNew(change(episode) { it.copy(video = it.video.copy(watched = !it.video.watched)) })
        assertSameAsNew(change(episode) { it.copy(video = it.video.copy(showKey = "name:other"), meta = null) })
        assertSameAsNew(rows.map { row -> row.copy(meta = row.meta?.copy(title = "New " + row.meta?.title, posterPath = "/new.jpg")) })
        assertSameAsNew(rows.filter { it.video.id != episode })
        assertSameAsNew(hidden = setOf(episode))
        assertSameAsNew(sources = sources.map { it.copy(name = it.name + " 2") })
        assertSameAsNew(preferLocal = true)
        assertSameAsNew(titles = mapOf(FakeLibrary.SEVERANCE_KEY to "Mine"))
    }

    @Test
    fun onlyWhatChangedIsBuiltAgain() {
        val after = LibraryIndex.build(change(FakeLibrary.DUNE) { it.copy(video = it.video.copy(watched = true)) }, sources, false, previous = before)
        assertNotSame(before.videosById[FakeLibrary.DUNE], after.videosById[FakeLibrary.DUNE])
        assertSame(before.videosById[FakeLibrary.OPPENHEIMER], after.videosById[FakeLibrary.OPPENHEIMER])
        assertSame(before.showsByKey[FakeLibrary.SEVERANCE_KEY], after.showsByKey[FakeLibrary.SEVERANCE_KEY])
    }

    /** The Watchlist and Favorites look their titles up; a trailer or a removed video isn't one. */
    @Test
    fun savedTitlesComeInTheOrderTheyWereSaved() {
        val all = UiMappers.library(before, LibraryFilter.ALL, LibrarySort.RECENT).items.associateBy { it.key }
        val keys = all.keys.reversed() + listOf("v:999999", "s:gone") + before.extraIds.map { "v:$it" }
        assertEquals(keys.mapNotNull { all[it] }, UiMappers.saved(before, keys))
    }
}
