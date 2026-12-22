package com.aakash.novafork.download

import com.aakash.novafork.data.LibraryRepository
import com.aakash.novafork.data.db.SourceEntity
import com.aakash.novafork.data.db.SourceType
import com.aakash.novafork.data.db.VideoEntity
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** Which episodes of a season a "Download Season" still has to fetch (owner's pick 22). */
internal object SeasonDownloads {
    /** [missing]: one copy of each episode the phone doesn't have; [onPhone]: how many it has. */
    data class Plan(val missing: List<Long>, val onPhone: Int)

    suspend fun plan(library: LibraryRepository, episodeIds: List<Long>): Plan = withContext(Dispatchers.Default) {
        val videos = library.observeVideos().first().map { it.video }
        plan(videos, library.observeSources().first().associateBy { it.id }, episodeIds)
    }

    fun plan(videos: List<VideoEntity>, sources: Map<Long, SourceEntity>, episodeIds: List<Long>): Plan {
        val wanted = episodeIds.toSet()
        fun onPhone(video: VideoEntity) = sources[video.sourceId]?.type.let { it == SourceType.DEVICE || it == SourceType.FOLDER }
        // A copy on the phone can sit under another show (a media server names its own): the file tells.
        val files = videos.filter(::onPhone).groupBy({ nameKey(it.fileName) }, { it.sizeBytes })
        fun hasFile(video: VideoEntity) = files[nameKey(video.fileName)].orEmpty().any { size ->
            size == null || video.sizeBytes == null || size == video.sizeBytes
        }
        val missing = mutableListOf<Long>()
        var have = 0
        val copiesOfEach = videos.filter { it.id in wanted }.sortedBy { episodeIds.indexOf(it.id) }.groupBy { video ->
            video.episode?.let { "${video.season ?: 1}x$it" } ?: "file:${video.id}"
        }
        for (copies in copiesOfEach.values) {
            if (copies.any { onPhone(it) || hasFile(it) }) {
                have++
            } else {
                copies.firstOrNull { VideoDownloads.canDownload(sources[it.sourceId]?.type) }?.let { missing += it.id }
            }
        }
        return Plan(missing, have)
    }

    /** As the download writes it: characters a file system rejects became spaces. */
    private fun nameKey(name: String) = name.replace(BAD_CHARACTERS, " ").trim().lowercase(Locale.ROOT)

    private val BAD_CHARACTERS = Regex("[\\\\/:*?\"<>|]")
}
