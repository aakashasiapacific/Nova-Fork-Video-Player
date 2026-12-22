package com.aakash.novafork.data

import com.aakash.novafork.data.db.NovaDatabase

/**
 * Keeps the Watchlist and Favorites on their titles when the library's key for one changes. Both
 * hold keys as the UI knows them: "v:<videoId>" for a movie or video, "s:<showKey>" for a show, and
 * a show's key changes with its match ("name:severance" → "tv:95396"). Call inside the transaction
 * that makes the change.
 */
internal class SavedItems(database: NovaDatabase) {
    private val videoDao = database.videoDao()
    private val watchlistDao = database.watchlistDao()
    private val favoriteDao = database.videoFavoriteDao()

    /** What was saved as [from] is saved as [to]; if both were, once, as [to]. */
    suspend fun move(from: String, to: String) {
        if (from == to) return
        watchlistDao.rename(from, to)
        watchlistDao.remove(from)
        favoriteDao.rename(from, to)
        favoriteDao.remove(from)
    }

    /**
     * Episodes went from the show key on the left to the one on the right, already written: a saved
     * show none of whose shown episodes is left under the old key goes along.
     */
    suspend fun followShows(changes: List<Pair<String?, String?>>) {
        val changed = LinkedHashMap<String, String>()
        for ((old, new) in changes) if (old != null && new != null && old != new) changed.putIfAbsent(old, new)
        if (changed.isEmpty()) return
        val saved = watchlistDao.all().mapTo(HashSet()) { it.itemKey }
        favoriteDao.all().mapTo(saved) { it.itemKey }
        for ((old, new) in changed) {
            if (show(old) in saved && videoDao.countPresent(old) == 0) move(show(old), show(new))
        }
    }

    companion object {
        fun show(showKey: String): String = "s:$showKey"
        fun video(id: Long): String = "v:$id"
    }
}
