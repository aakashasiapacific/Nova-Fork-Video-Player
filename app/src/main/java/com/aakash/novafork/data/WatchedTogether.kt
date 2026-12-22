package com.aakash.novafork.data

import androidx.room.withTransaction
import com.aakash.novafork.data.db.NovaDatabase

/**
 * [LibraryRepository.setWatched] for a whole season, show or selection as one database write: all
 * of them or none, and the library is read again once instead of once for each video. Each is
 * still reported to its server.
 */
suspend fun LibraryRepository.setAllWatched(database: NovaDatabase, videoIds: List<Long>, watched: Boolean) {
    database.withTransaction { videoIds.forEach { setWatched(it, watched) } }
}
