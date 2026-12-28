package com.aakash.novafork.download

import com.aakash.novafork.data.db.SourceEntity
import com.aakash.novafork.data.db.SourceType
import com.aakash.novafork.data.db.VideoEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class SeasonDownloadsTest {
    private val sources = listOf(
        SourceEntity(id = 1, type = SourceType.DEVICE, name = "Phone", location = ""),
        SourceEntity(id = 2, type = SourceType.SMB, name = "NAS", location = "smb://nas/tv"),
        SourceEntity(id = 3, type = SourceType.JELLYFIN, name = "Jellyfin", location = "http://jf"),
        SourceEntity(id = 4, type = SourceType.FTP, name = "FTP", location = "ftp://x"),
    ).associateBy { it.id }

    private fun video(id: Long, source: Long, episode: Int?, name: String = "Show S01E0$episode.mkv", size: Long? = 100) =
        VideoEntity(id = id, sourceId = source, uri = "u$id", fileName = name, folder = "", sizeBytes = size, parsedTitle = "Show", season = 1, episode = episode)

    @Test
    fun fetchesOneCopyOfWhatIsMissing() {
        val videos = listOf(
            // 1: on the phone already, in the same show.
            video(1, 1, 1), video(2, 2, 1),
            // 2: two copies on the network, one is enough.
            video(3, 2, 2), video(4, 3, 2),
            // 3: downloaded, but filed under another show (not in this season's list); "?" became a space.
            video(5, 3, 3, name = "What? S01E03.mkv"), video(6, 1, 3, name = "What  S01E03.mkv"),
            // 4: only where nothing can be read from; then on a server too.
            video(7, 4, 4), video(8, 4, 5), video(9, 3, 5),
            // No number: each file is itself.
            video(10, 2, null, name = "Extra a.mkv"), video(11, 2, null, name = "Extra b.mkv"),
        )
        val plan = SeasonDownloads.plan(videos, sources, listOf(1, 2, 3, 4, 5, 7, 8, 9, 10, 11))
        assertEquals(listOf(3L, 9L, 10L, 11L), plan.missing)
        assertEquals(2, plan.onPhone)
    }

    @Test
    fun anotherFileWithTheSameNameIsNotACopy() {
        val videos = listOf(video(1, 1, 7, name = "01.mkv", size = 5), video(2, 2, 1, name = "01.mkv", size = 9))
        assertEquals(listOf(2L), SeasonDownloads.plan(videos, sources, listOf(2)).missing)
    }

    /** Two shows with an "01.mkv": Android names the second download "01 (1).mkv". */
    @Test
    fun aDownloadThatAndroidRenamedIsNotFetchedAgain() {
        val videos = listOf(video(1, 1, null, name = "01 (1).mkv", size = 9), video(2, 2, 1, name = "01.mkv", size = 9))
        assertEquals(emptyList<Long>(), SeasonDownloads.plan(videos, sources, listOf(2)).missing)
        // Only the size tells it from another one then.
        val unsure = listOf(video(1, 1, null, name = "01 (1).mkv", size = 9), video(2, 2, 1, name = "01.mkv", size = null))
        assertEquals(listOf(2L), SeasonDownloads.plan(unsure, sources, listOf(2)).missing)
    }

    /** One without an extension is saved as .mkv. */
    @Test
    fun aDownloadThatGotItsExtensionIsNotFetchedAgain() {
        val videos = listOf(video(1, 1, null, name = "Pilot.mkv"), video(2, 2, 1, name = "Pilot"))
        assertEquals(emptyList<Long>(), SeasonDownloads.plan(videos, sources, listOf(2)).missing)
    }
}
