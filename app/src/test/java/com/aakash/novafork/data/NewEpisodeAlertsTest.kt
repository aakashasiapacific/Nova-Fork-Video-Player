package com.aakash.novafork.data

import com.aakash.novafork.data.db.VideoEntity
import com.aakash.novafork.data.db.VideoKind
import com.aakash.novafork.data.db.VideoWithMeta
import org.junit.Assert.assertEquals
import org.junit.Test

class NewEpisodeAlertsTest {
    private fun episode(id: Long, number: Int, showKey: String = "tv:1", watched: Boolean = false, sourceId: Long = 1L, dateAdded: Long = 0L) =
        VideoWithMeta(
            VideoEntity(
                id = id, sourceId = sourceId, uri = "x:$id", fileName = "e$number.mkv", folder = "", dateAdded = dateAdded,
                kind = VideoKind.EPISODE, parsedTitle = "Severance", season = 1, episode = number, showKey = showKey, watched = watched,
            ),
            null,
        )

    @Test
    fun anEpisodeCountsByWhenTheLibraryGotItNotByItsDate() {
        // Copied to the share with its old date, and not matched to the show yet.
        val videos = listOf(episode(1, 1, watched = true), episode(2, 2, dateAdded = 9_999L), episode(3, 3, showKey = "name:severance", dateAdded = 5L))
        assertEquals(listOf("Severance · S1 · E3"), NewEpisodeAlerts.newEpisodes(videos, lastId = 2))
    }

    @Test
    fun copiesNewSourcesAndUnwatchedShowsStayQuiet() {
        val videos = listOf(episode(1, 1, watched = true), episode(2, 2), episode(3, 2), episode(4, 4, sourceId = 2))
        assertEquals(emptyList<String>(), NewEpisodeAlerts.newEpisodes(videos, lastId = 2, newSources = setOf(2L)))
        assertEquals(emptyList<String>(), NewEpisodeAlerts.newEpisodes(listOf(episode(1, 1), episode(3, 3)), lastId = 2))
    }
}
