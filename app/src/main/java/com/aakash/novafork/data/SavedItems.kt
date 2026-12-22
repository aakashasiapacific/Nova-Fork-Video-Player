package com.aakash.novafork.data

import com.aakash.novafork.data.db.NovaDatabase

/**
 * Keeps the Watchlist, Favorites and the user's ratings and notes ([TitleNotes]) on their titles
 * when the library's key for one changes. The two lists hold keys as the UI knows them: "v:<videoId>" for a movie or video, "s:<showKey>" for a show, and
 * a show's key changes with its match ("name:severance" → "tv:95396"). Call inside the transaction
 * that makes the change.
 */
internal class SavedItems(database: NovaDatabase) {
    private val videoDao = database.videoDao()
    private val watchlistDao = database.watchlistDao()
    private val favoriteDao = database.videoFavoriteDao()
    private val noteDao = database.titleNoteDao()

    /** What was saved as [from] is saved as [to]; if both were, once, as [to]. */
    suspend fun move(from: String, to: String) {
        if (from == to) return
        watchlistDao.rename(from, to)
        watchlistDao.remove(from)
        favoriteDao.rename(from, to)
        favoriteDao.remove(from)
        moveNote(noteKey(from), noteKey(to))
    }

    /**
     * Identify gave a file another title: the rating and note were about that file's film, so they
     * go along once nothing in the library is matched to [oldKey] any more.
     */
    suspend fun followTitle(oldKey: String?, newKey: String) {
        if (oldKey == null || oldKey == newKey || videoDao.byMetadataKey(oldKey).isNotEmpty()) return
        moveNote(oldKey, newKey)
    }

    /** The details language stays behind: it was chosen for the other title's details. */
    private suspend fun moveNote(from: String, to: String) {
        if (from == to) return
        // Only the match is gone for now (details cleared); the note waits under TMDB's key for the next one.
        if (!from.startsWith("show:") && to.startsWith("show:")) return
        val moved = noteDao.get(from)?.copy(titleKey = to, language = null) ?: return
        val merged = moved.mergedWith(noteDao.get(to))
        noteDao.delete(from)
        if (!merged.isEmpty) noteDao.upsert(merged)
    }

    private fun noteKey(itemKey: String): String =
        if (itemKey.startsWith("s:")) TitleNotes.showKey(itemKey.removePrefix("s:")) else TitleNotes.videoKey(itemKey.removePrefix("v:"))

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
        val noted = noteDao.all().mapTo(HashSet()) { it.titleKey }
        for ((old, new) in changed) {
            if ((show(old) in saved || TitleNotes.showKey(old) in noted) && videoDao.countPresent(old) == 0) move(show(old), show(new))
        }
    }

    companion object {
        fun show(showKey: String): String = "s:$showKey"
        fun video(id: Long): String = "v:$id"
    }
}
