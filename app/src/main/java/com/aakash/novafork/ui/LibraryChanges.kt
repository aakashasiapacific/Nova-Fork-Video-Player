package com.aakash.novafork.ui

import com.aakash.novafork.data.db.MetadataEntity
import com.aakash.novafork.data.db.VideoEntity
import com.aakash.novafork.data.db.VideoWithMeta
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

// Which changes of the database are worth building the library's screens again for, and how often.

/**
 * Whether two readings of the library look the same on every screen: columns no screen shows (the
 * remembered tracks, when a match was tried, when details were fetched) may differ.
 */
internal fun sameLibrary(a: List<VideoWithMeta>, b: List<VideoWithMeta>): Boolean =
    a.size == b.size && a.indices.all { sameVideo(a[it].video, b[it].video) && sameMeta(a[it].meta, b[it].meta) }

private fun sameVideo(a: VideoEntity, b: VideoEntity): Boolean = a == b || a == b.copy(
    audioTrackId = a.audioTrackId,
    subtitleTrackId = a.subtitleTrackId,
    matchState = a.matchState,
    matchAttemptAt = a.matchAttemptAt,
)

private fun sameMeta(a: MetadataEntity?, b: MetadataEntity?): Boolean =
    a == b || (a != null && b != null && a == b.copy(updatedAt = a.updatedAt))

/**
 * The first value, and any that comes after a quiet moment, goes on at once. In a burst (posters
 * being fetched) only the newest does, every [GAP_MS], and every [BUSY_GAP_MS] once it has gone on
 * for a while. Nothing is asked of the source in between, so a database query behind it runs that
 * much less too.
 */
internal fun <T> Flow<T>.paced(): Flow<T> = flow {
    var freeAt = System.nanoTime()
    var burst = 0
    collect { value ->
        // Waiting already when the last gap ended: the burst goes on.
        burst = if (System.nanoTime() - freeAt < WAITING_NS) burst + 1 else 0
        emit(value)
        delay(if (burst > SHORT_BURST) BUSY_GAP_MS else GAP_MS)
        freeAt = System.nanoTime()
    }
}

private const val GAP_MS = 300L
private const val BUSY_GAP_MS = 1_000L
private const val SHORT_BURST = 3
private const val WAITING_NS = 50_000_000L
