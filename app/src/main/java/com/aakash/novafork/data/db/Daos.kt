package com.aakash.novafork.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import com.aakash.novafork.data.KindCount
import com.aakash.novafork.data.PlaylistWithCount
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.runningFold

/** SQLite allows 999 bound arguments per statement on older Android versions; stay well below. */
const val SQL_CHUNK = 900

// Metadata rows a media server described have keys starting "server:" (ServerMetadata.KEY_PREFIX);
// the queries below that must leave them to their server spell the prefix as the literal 'server:%'.

@Dao
interface SourceDao {
    @Query("SELECT * FROM sources WHERE enabled = 1 ORDER BY type, name COLLATE NOCASE, id")
    fun observeEnabled(): Flow<List<SourceEntity>>

    @Query("SELECT * FROM sources ORDER BY type, id")
    suspend fun all(): List<SourceEntity>

    @Query("SELECT * FROM sources WHERE id = :id")
    suspend fun byId(id: Long): SourceEntity?

    /** [type] is a [SourceType] name. */
    @Query("SELECT * FROM sources WHERE type = :type AND location = :location ORDER BY id LIMIT 1")
    suspend fun byLocation(type: String, location: String): SourceEntity?

    @Query("SELECT * FROM sources WHERE type = 'DEVICE' ORDER BY id LIMIT 1")
    suspend fun device(): SourceEntity?

    @Query("SELECT * FROM sources WHERE type = 'SMB' ORDER BY id")
    suspend fun smbSources(): List<SourceEntity>

    @Insert
    suspend fun insert(source: SourceEntity): Long

    @Update
    suspend fun update(source: SourceEntity)

    @Query("UPDATE sources SET enabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: Long, enabled: Boolean)

    @Query("UPDATE sources SET lastScanAt = :scannedAt, lastError = NULL WHERE id = :id")
    suspend fun markScanned(id: Long, scannedAt: Long)

    @Query("UPDATE sources SET lastError = :error WHERE id = :id")
    suspend fun markFailed(id: Long, error: String)

    /** What signing in to a media server gave; the other columns stay as they are. */
    @Query("UPDATE sources SET token = :token, userId = :userId, serverId = :serverId WHERE id = :id")
    suspend fun updateAuth(id: Long, token: String?, userId: String?, serverId: String?)

    @Query("DELETE FROM sources WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface VideoDao {
    /**
     * What the library shows, newest first, again after every change. The details are kept from one
     * time to the next while only videos change (a watched mark, a position), and joined here: with
     * thousands of videos Room's own join reads every row twice.
     */
    fun observePresent(): Flow<List<VideoWithMeta>> = flow {
        var details: Map<String, MetadataEntity> = emptyMap()
        var detailsOf = 0
        combine(videoChanges(), metadataChanges().runningFold(0) { count, _ -> count + 1 }.drop(1)) { _, count -> count }
            .collect { count ->
                // A video matched a moment ago may be here before the word that its details are.
                val known = if (count == detailsOf) present().takeIf { all -> all.all { it.metadataKey == null || it.metadataKey in details } } else null
                val videos = known ?: presentAndMetadata().let { (all, metadata) ->
                    details = metadata.associateBy { it.key }
                    detailsOf = count
                    all
                }
                emit(videos.map { VideoWithMeta(it, it.metadataKey?.let(details::get)) })
            }
    }

    /** Emits at once and after every change of the videos or sources; the number says nothing. */
    @Query("SELECT EXISTS(SELECT 1 FROM videos) + EXISTS(SELECT 1 FROM sources)")
    fun videoChanges(): Flow<Int>

    /** The same for the details. */
    @Query("SELECT EXISTS(SELECT 1 FROM metadata)")
    fun metadataChanges(): Flow<Int>

    @Query(
        "SELECT * FROM videos WHERE present = 1 AND sourceId IN (SELECT id FROM sources WHERE enabled = 1) " +
            "ORDER BY dateAdded DESC, id DESC",
    )
    suspend fun present(): List<VideoEntity>

    @Query("SELECT * FROM metadata")
    suspend fun allMetadata(): List<MetadataEntity>

    @Transaction
    suspend fun presentAndMetadata(): Pair<List<VideoEntity>, List<MetadataEntity>> = present() to allMetadata()

    @Transaction
    @Query("SELECT * FROM videos WHERE id = :id")
    suspend fun withMeta(id: Long): VideoWithMeta?

    /** At most [SQL_CHUNK] ids per call. */
    @Transaction
    @Query("SELECT * FROM videos WHERE id IN (:ids)")
    suspend fun withMeta(ids: List<Long>): List<VideoWithMeta>

    @Transaction
    @Query("SELECT * FROM videos WHERE uri = :uri LIMIT 1")
    suspend fun withMetaByUri(uri: String): VideoWithMeta?

    @Transaction
    @Query("SELECT * FROM videos WHERE showKey = :showKey AND present = 1")
    suspend fun episodesOf(showKey: String): List<VideoWithMeta>

    @Query("SELECT * FROM videos WHERE id = :id")
    suspend fun byId(id: Long): VideoEntity?

    @Query("SELECT * FROM videos WHERE uri = :uri LIMIT 1")
    suspend fun byUri(uri: String): VideoEntity?

    @Query("SELECT * FROM videos WHERE sourceId = :sourceId")
    suspend fun bySource(sourceId: Long): List<VideoEntity>

    @Query("SELECT * FROM videos WHERE metadataKey = :metadataKey")
    suspend fun byMetadataKey(metadataKey: String): List<VideoEntity>

    /** Every episode grouped under a show, present or not. */
    @Query("SELECT * FROM videos WHERE showKey = :showKey")
    suspend fun byShowKey(showKey: String): List<VideoEntity>

    /** At most [SQL_CHUNK] URIs per call. */
    @Query("SELECT * FROM videos WHERE uri IN (:uris)")
    suspend fun byUris(uris: List<String>): List<VideoEntity>

    /**
     * Episodes whose numbering came from automatic matching (may hold resolved absolute numbers).
     * A media server's numbering is its own and not included.
     */
    @Query(
        "SELECT * FROM videos WHERE kind = 'EPISODE' AND matchState != 'MANUAL' " +
            "AND (metadataKey IS NULL OR metadataKey NOT LIKE 'server:%')",
    )
    suspend fun automaticEpisodes(): List<VideoEntity>

    /** Movies and episodes to look up: never tried, or tried without success before [retryBefore]. */
    @Query(
        "SELECT * FROM videos WHERE present = 1 AND kind IN ('MOVIE', 'EPISODE') AND " +
            "(matchState = 'PENDING' OR (matchState = 'UNMATCHED' AND (matchAttemptAt IS NULL OR matchAttemptAt < :retryBefore)))",
    )
    suspend fun needingMatch(retryBefore: Long): List<VideoEntity>

    /**
     * TMDB keys that videos point at but whose metadata row is missing (cleared, or a failed
     * write). A server's rows come back with the next scan of its source, not from TMDB.
     */
    @Query(
        "SELECT DISTINCT metadataKey FROM videos WHERE metadataKey IS NOT NULL " +
            "AND metadataKey NOT LIKE 'server:%' AND metadataKey NOT IN (SELECT `key` FROM metadata)",
    )
    suspend fun orphanMetadataKeys(): List<String>

    @Query(
        "SELECT DISTINCT parsedTitle FROM videos WHERE kind = 'EPISODE' AND matchState != 'MANUAL' " +
            "AND (metadataKey IS NULL OR metadataKey NOT LIKE 'server:%')",
    )
    suspend fun automaticEpisodeTitles(): List<String>

    /** Every show the library has and the names its files give it. */
    @Query("SELECT DISTINCT parsedTitle, showKey FROM videos WHERE kind = 'EPISODE' AND present = 1 AND showKey IS NOT NULL")
    suspend fun showNames(): List<ShowName>

    // Queues

    /** Present files of one source, the raw material of a folder queue. */
    @Query("SELECT id, fileName, folder FROM videos WHERE sourceId = :sourceId AND present = 1")
    suspend fun folderEntries(sourceId: Long): List<FolderEntry>

    /** A show's episodes the library shows: present, from a source that is turned on. */
    @Query(
        "SELECT * FROM videos WHERE showKey = :showKey AND kind = 'EPISODE' AND present = 1 " +
            "AND sourceId IN (SELECT id FROM sources WHERE enabled = 1)",
    )
    suspend fun shownEpisodesOf(showKey: String): List<VideoEntity>

    /** Those of [ids] that still have a row. At most [SQL_CHUNK] ids per call. */
    @Query("SELECT id FROM videos WHERE id IN (:ids)")
    suspend fun existingIds(ids: List<Long>): List<Long>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(video: VideoEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(videos: List<VideoEntity>): List<Long>

    @Update
    suspend fun update(video: VideoEntity)

    @Update
    suspend fun updateAll(videos: List<VideoEntity>)

    /** At most [SQL_CHUNK] ids per call. */
    @Query("UPDATE videos SET present = 0 WHERE id IN (:ids)")
    suspend fun markMissing(ids: List<Long>)

    @Query("DELETE FROM videos WHERE sourceId = :sourceId")
    suspend fun deleteBySource(sourceId: Long)

    /** The highest video id given out so far among the rows there are; null for an empty library. */
    @Query("SELECT MAX(id) FROM videos")
    suspend fun newestId(): Long?

    /** Puts a video under another URI (its file moved, or the server's address changed). */
    @Query("UPDATE videos SET uri = :uri WHERE id = :id")
    suspend fun setUri(id: Long, uri: String)

    /** Shown episodes grouped under [showKey]. */
    @Query("SELECT COUNT(*) FROM videos WHERE showKey = :showKey AND present = 1")
    suspend fun countPresent(showKey: String): Int

    /** Hands videos to another source that also covers them. At most [SQL_CHUNK] ids per call. */
    @Query("UPDATE videos SET sourceId = :sourceId WHERE id IN (:ids)")
    suspend fun moveToSource(ids: List<Long>, sourceId: Long)

    // Library diagnostics

    /** Videos per source, shown (present) and hidden. */
    @Query("SELECT sourceId, present, COUNT(*) AS count FROM videos GROUP BY sourceId, present")
    suspend fun countsBySource(): List<SourceVideoCount>

    /** Videos the library shows (present, source turned on) by kind and match state. */
    @Query(
        "SELECT kind, matchState, COUNT(*) AS count FROM videos WHERE present = 1 " +
            "AND sourceId IN (SELECT id FROM sources WHERE enabled = 1) GROUP BY kind, matchState",
    )
    suspend fun shownCountsByKind(): List<KindCount>

    // Playback

    @Query("UPDATE videos SET positionMs = :positionMs, lastPlayedAt = :playedAt WHERE id = :id")
    suspend fun updatePosition(id: Long, positionMs: Long, playedAt: Long)

    /**
     * Marks a video finished. The play count only grows when this finishes a viewing in progress,
     * so the player saving the end position twice does not count two plays.
     */
    @Query(
        "UPDATE videos SET playCount = playCount + (CASE WHEN watched = 1 AND positionMs = 0 THEN 0 ELSE 1 END), " +
            "watched = 1, positionMs = 0, lastPlayedAt = :playedAt WHERE id = :id",
    )
    suspend fun markFinished(id: Long, playedAt: Long)

    @Query("UPDATE videos SET durationMs = :durationMs WHERE id = :id AND (durationMs IS NULL OR durationMs = 0)")
    suspend fun fillDuration(id: Long, durationMs: Long)

    @Query("UPDATE videos SET watched = :watched, positionMs = 0 WHERE id = :id")
    suspend fun setWatched(id: Long, watched: Boolean)

    @Query("UPDATE videos SET audioTrackId = :audioTrackId, subtitleTrackId = :subtitleTrackId WHERE id = :id")
    suspend fun saveTracks(id: Long, audioTrackId: Int?, subtitleTrackId: Int?)

    // Automatic matching. These only touch rows still waiting for a match and still carrying the
    // parse the lookup was made for, so neither a manual match nor a rename (re-parsed while the
    // lookup was in flight) is overwritten with a stale answer. [kind] is a [VideoKind] name.

    /** At most [SQL_CHUNK] ids per call. */
    @Query(
        "UPDATE videos SET metadataKey = :metadataKey, matchState = 'MATCHED', matchAttemptAt = :attemptAt " +
            "WHERE id IN (:ids) AND matchState IN ('PENDING', 'UNMATCHED') " +
            "AND kind = :kind AND parsedTitle = :parsedTitle AND parsedYear IS :parsedYear",
    )
    suspend fun setMovieMatch(
        ids: List<Long>,
        metadataKey: String,
        attemptAt: Long,
        kind: String,
        parsedTitle: String,
        parsedYear: Int?,
    )

    /**
     * [fileName]: the name the numbering was parsed from; a renamed file is left for the next pass.
     * Returns the rows changed (0 or 1).
     */
    @Query(
        "UPDATE videos SET metadataKey = :metadataKey, showKey = :metadataKey, season = :season, episode = :episode, " +
            "episodeTitle = :episodeTitle, episodeOverview = :episodeOverview, episodeStillPath = :episodeStillPath, " +
            "episodeAirDate = :episodeAirDate, matchState = 'MATCHED', matchAttemptAt = :attemptAt " +
            "WHERE id = :id AND matchState IN ('PENDING', 'UNMATCHED') AND kind = 'EPISODE' " +
            "AND fileName = :fileName AND parsedTitle = :parsedTitle AND parsedYear IS :parsedYear",
    )
    suspend fun setEpisodeMatch(
        id: Long,
        metadataKey: String,
        season: Int?,
        episode: Int?,
        episodeTitle: String?,
        episodeOverview: String?,
        episodeStillPath: String?,
        episodeAirDate: String?,
        attemptAt: Long,
        fileName: String,
        parsedTitle: String,
        parsedYear: Int?,
    ): Int

    /** At most [SQL_CHUNK] ids per call. */
    @Query(
        "UPDATE videos SET matchState = 'UNMATCHED', matchAttemptAt = :attemptAt " +
            "WHERE id IN (:ids) AND matchState IN ('PENDING', 'UNMATCHED') " +
            "AND kind = :kind AND parsedTitle = :parsedTitle AND parsedYear IS :parsedYear",
    )
    suspend fun setUnmatched(ids: List<Long>, attemptAt: Long, kind: String, parsedTitle: String, parsedYear: Int?)

    /** Refreshes TMDB episode data without touching the match itself (used for manual matches too). */
    @Query(
        "UPDATE videos SET episodeTitle = :episodeTitle, episodeOverview = :episodeOverview, " +
            "episodeStillPath = :episodeStillPath, episodeAirDate = :episodeAirDate WHERE id = :id",
    )
    suspend fun setEpisodeDetails(
        id: Long,
        episodeTitle: String?,
        episodeOverview: String?,
        episodeStillPath: String?,
        episodeAirDate: String?,
    )

    @Query("UPDATE videos SET matchState = 'PENDING' WHERE matchState = 'UNMATCHED' AND kind != 'VIDEO'")
    suspend fun resetUnmatched()

    /**
     * Forgets every automatic TMDB match; what a media server described stays. Episode show keys are
     * reset separately ([setShowKeyForTitle]).
     */
    @Query(
        "UPDATE videos SET matchState = 'PENDING', matchAttemptAt = NULL, metadataKey = NULL, episodeTitle = NULL, " +
            "episodeOverview = NULL, episodeStillPath = NULL, episodeAirDate = NULL " +
            "WHERE kind IN ('MOVIE', 'EPISODE') AND matchState != 'MANUAL' " +
            "AND (metadataKey IS NULL OR metadataKey NOT LIKE 'server:%')",
    )
    suspend fun resetAutomaticMatches()

    /** Leaves a media server's shows (and manual matches) alone. */
    @Query(
        "UPDATE videos SET showKey = :showKey WHERE kind = 'EPISODE' AND matchState != 'MANUAL' " +
            "AND parsedTitle = :parsedTitle AND (showKey IS NULL OR showKey NOT LIKE 'server:%')",
    )
    suspend fun setShowKeyForTitle(parsedTitle: String, showKey: String)

    /** Puts back the numbering from the file name (absolute anime numbers are re-placed on the next match). */
    @Query("UPDATE videos SET season = :season, episode = :episode, episodeEnd = :episodeEnd WHERE id = :id")
    suspend fun setEpisodeNumbers(id: Long, season: Int?, episode: Int?, episodeEnd: Int?)

    // Backup and restore (data.backup)

    /** Videos with something of the user's to back up: progress, plays, track choices or a manual match. */
    @Query(
        "SELECT * FROM videos WHERE positionMs > 0 OR watched = 1 OR lastPlayedAt IS NOT NULL OR playCount > 0 " +
            "OR audioTrackId IS NOT NULL OR subtitleTrackId IS NOT NULL OR matchState = 'MANUAL'",
    )
    suspend fun withUserState(): List<VideoEntity>

    /** Every video, present or not, as a restored backup's entries are matched against it. */
    @Query("SELECT id, sourceId, uri, folder, fileName, sizeBytes, present FROM videos")
    suspend fun identities(): List<VideoIdentity>

    /** At most [SQL_CHUNK] ids per call. */
    @Query("SELECT * FROM videos WHERE id IN (:ids)")
    suspend fun byIds(ids: List<Long>): List<VideoEntity>

    /** Puts back a video's playback state from a backup. */
    @Query(
        "UPDATE videos SET positionMs = :positionMs, watched = :watched, lastPlayedAt = :lastPlayedAt, " +
            "playCount = :playCount, audioTrackId = :audioTrackId, subtitleTrackId = :subtitleTrackId WHERE id = :id",
    )
    suspend fun restorePlayback(
        id: Long,
        positionMs: Long,
        watched: Boolean,
        lastPlayedAt: Long?,
        playCount: Int,
        audioTrackId: Int?,
        subtitleTrackId: Int?,
    )
}

/** What identifies a video when a restored backup's entries are matched to the library. */
data class VideoIdentity(
    val id: Long,
    val sourceId: Long,
    val uri: String,
    /** [VideoEntity.folder]. */
    val folder: String,
    val fileName: String,
    val sizeBytes: Long?,
    val present: Boolean,
)

/** A show's library key, and a name its files give it. */
data class ShowName(val parsedTitle: String, val showKey: String)

/** How many videos of a source are shown ([present]) or hidden. */
data class SourceVideoCount(
    val sourceId: Long,
    val present: Boolean,
    val count: Int,
)

/** A video's place in its source, for folder queues. */
data class FolderEntry(
    val id: Long,
    val fileName: String,
    /** [VideoEntity.folder]. */
    val folder: String,
)

/**
 * Playlists. Items whose video the library hides (missing from its folder, or from a source that
 * is turned off) stay in the playlist but are left out of what [observeWithCounts] counts and
 * [shownVideos] lists, so they come back with the file.
 */
@Dao
interface PlaylistDao {
    /**
     * Most recently changed first; the cover is the first shown video. A playlist that only holds
     * songs is the Audio tab's and left out.
     */
    @Query(
        "SELECT p.id AS id, p.name AS name, p.updatedAt AS updatedAt, " +
            "(SELECT COUNT(*) FROM playlist_items i JOIN videos v ON v.id = i.videoId " +
            "WHERE i.playlistId = p.id AND v.present = 1 " +
            "AND v.sourceId IN (SELECT s.id FROM sources s WHERE s.enabled = 1)) AS itemCount, " +
            "(SELECT i.videoId FROM playlist_items i JOIN videos v ON v.id = i.videoId " +
            "WHERE i.playlistId = p.id AND v.present = 1 " +
            "AND v.sourceId IN (SELECT s.id FROM sources s WHERE s.enabled = 1) " +
            "ORDER BY i.`position`, i.id LIMIT 1) AS coverVideoId " +
            "FROM playlists p WHERE EXISTS (SELECT 1 FROM playlist_items i WHERE i.playlistId = p.id) " +
            "OR NOT EXISTS (SELECT 1 FROM playlist_songs ps WHERE ps.playlistId = p.id) " +
            "ORDER BY p.updatedAt DESC, p.id DESC",
    )
    fun observeWithCounts(): Flow<List<PlaylistWithCount>>

    @Query("SELECT * FROM playlists WHERE id = :id")
    suspend fun byId(id: Long): PlaylistEntity?

    /** Every playlist, oldest first (backup and restore). */
    @Query("SELECT * FROM playlists ORDER BY id")
    suspend fun all(): List<PlaylistEntity>

    @Insert
    suspend fun insert(playlist: PlaylistEntity): Long

    @Query("UPDATE playlists SET name = :name, updatedAt = :updatedAt WHERE id = :id")
    suspend fun rename(id: Long, name: String, updatedAt: Long)

    @Query("UPDATE playlists SET updatedAt = :updatedAt WHERE id = :id")
    suspend fun touch(id: Long, updatedAt: Long)

    /** Its items go with it (foreign key cascade). */
    @Query("DELETE FROM playlists WHERE id = :id")
    suspend fun delete(id: Long)

    /** Every item, shown or not, in playlist order. */
    @Query("SELECT * FROM playlist_items WHERE playlistId = :playlistId ORDER BY `position`, id")
    suspend fun items(playlistId: Long): List<PlaylistItemEntity>

    /** Item ids (not video ids) of the shown videos, in playlist order: the indices of [shownVideos]. */
    @Query(
        "SELECT i.id FROM playlist_items i JOIN videos v ON v.id = i.videoId " +
            "WHERE i.playlistId = :playlistId AND v.present = 1 " +
            "AND v.sourceId IN (SELECT s.id FROM sources s WHERE s.enabled = 1) " +
            "ORDER BY i.`position`, i.id",
    )
    suspend fun shownItemIds(playlistId: Long): List<Long>

    @Transaction
    @Query(
        "SELECT v.* FROM playlist_items i JOIN videos v ON v.id = i.videoId " +
            "WHERE i.playlistId = :playlistId AND v.present = 1 " +
            "AND v.sourceId IN (SELECT s.id FROM sources s WHERE s.enabled = 1) " +
            "ORDER BY i.`position`, i.id",
    )
    suspend fun shownVideos(playlistId: Long): List<VideoWithMeta>

    @Insert
    suspend fun insertItems(items: List<PlaylistItemEntity>)

    @Query("UPDATE playlist_items SET `position` = :position WHERE id = :id")
    suspend fun setPosition(id: Long, position: Int)

    /** Puts video [to] in the place of [from] in every playlist that doesn't hold it already. */
    @Query(
        "UPDATE playlist_items SET videoId = :to WHERE videoId = :from AND playlistId NOT IN " +
            "(SELECT playlistId FROM playlist_items WHERE videoId = :to)",
    )
    suspend fun replaceVideo(from: Long, to: Long)

    @Query("DELETE FROM playlist_items WHERE playlistId = :playlistId AND videoId = :videoId")
    suspend fun removeVideo(playlistId: Long, videoId: Long)
}

@Dao
interface MetadataDao {
    @Query("SELECT * FROM metadata WHERE `key` = :key")
    suspend fun get(key: String): MetadataEntity?

    @Upsert
    suspend fun upsert(metadata: MetadataEntity)

    @Query("DELETE FROM metadata")
    suspend fun clear()

    /** Drops what came from TMDB; the rows media servers described stay. */
    @Query("DELETE FROM metadata WHERE `key` NOT LIKE 'server:%'")
    suspend fun clearTmdb()

    @Query("DELETE FROM metadata WHERE `key` NOT IN (SELECT metadataKey FROM videos WHERE metadataKey IS NOT NULL)")
    suspend fun deleteUnreferenced()

    /** TMDB rows without credits yet, and those an upgrade marked to be fetched once more ([NovaDatabase], updatedAt 0). */
    @Query("SELECT `key` FROM metadata WHERE (castNames IS NULL OR updatedAt = 0) AND `key` NOT LIKE 'server:%'")
    suspend fun keysWithoutDetails(): List<String>

    /** TMDB no longer has the title: don't ask again for its details, and keep those there are. */
    @Query("UPDATE metadata SET castNames = COALESCE(castNames, ''), updatedAt = :checkedAt WHERE `key` = :key")
    suspend fun markDetailsChecked(key: String, checkedAt: Long)

    /** Has the next metadata pass that reaches TMDB fetch the title again; what there is stays until then. */
    @Query("UPDATE metadata SET updatedAt = 0 WHERE `key` = :key")
    suspend fun fetchAgain(key: String)

    @Query("SELECT * FROM artwork_choices")
    fun observeArtworkChoices(): Flow<List<ArtworkChoiceEntity>>

    @Query("SELECT * FROM artwork_choices")
    suspend fun artworkChoices(): List<ArtworkChoiceEntity>

    @Upsert
    suspend fun setArtworkChoice(choice: ArtworkChoiceEntity)

    @Query("DELETE FROM artwork_choices WHERE metadataKey = :metadataKey")
    suspend fun clearArtworkChoice(metadataKey: String)
}

@Dao
interface TitleNoteDao {
    @Query("SELECT * FROM title_notes")
    fun observeAll(): Flow<List<TitleNoteEntity>>

    @Query("SELECT * FROM title_notes")
    suspend fun all(): List<TitleNoteEntity>

    @Query("SELECT * FROM title_notes WHERE titleKey = :titleKey")
    suspend fun get(titleKey: String): TitleNoteEntity?

    @Query("SELECT language FROM title_notes WHERE titleKey = :titleKey")
    suspend fun language(titleKey: String): String?

    @Upsert
    suspend fun upsert(note: TitleNoteEntity)

    @Query("DELETE FROM title_notes WHERE titleKey = :titleKey")
    suspend fun delete(titleKey: String)
}

@Dao
interface MatchCacheDao {
    @Query("SELECT * FROM match_cache WHERE `query` = :query")
    suspend fun get(query: String): MatchCacheEntity?

    @Upsert
    suspend fun put(entry: MatchCacheEntity)

    @Query("DELETE FROM match_cache")
    suspend fun clear()

    @Query("DELETE FROM match_cache WHERE metadataKey IS NULL")
    suspend fun clearMisses()
}
