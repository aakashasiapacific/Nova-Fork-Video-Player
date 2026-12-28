package com.aakash.novafork.data

import android.app.Application
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.aakash.novafork.core.library.LibraryKeys
import com.aakash.novafork.data.db.MatchState
import com.aakash.novafork.data.db.NovaDatabase
import com.aakash.novafork.data.db.SourceType
import com.aakash.novafork.data.db.TitleNoteEntity
import com.aakash.novafork.data.db.VideoEntity
import com.aakash.novafork.data.db.VideoKind
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * An app update keeps the library: a database exactly as the first release created it (built from
 * Room's exported schema, app/schemas/…/1.json) opens with the current [NovaDatabase] through
 * [NovaDatabase.MIGRATIONS] with every row intact. While opening, Room checks the migrated tables
 * against the current entities, so a migration that does not produce them fails here too.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class DatabaseUpgradeTest {
    private val context: Context = ApplicationProvider.getApplicationContext<Context>()

    /** The first release's tables, indices and Room bookkeeping, filled with one watched episode. */
    private fun writeVersion1Database() {
        val schema = Json.parseToJsonElement(schemaFile(1).readText()).jsonObject.getValue("database").jsonObject
        assertEquals(1, schema.getValue("version").jsonPrimitive.content.toInt())
        context.deleteDatabase(DATABASE_NAME)
        val file = context.getDatabasePath(DATABASE_NAME)
        file.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            for (element in schema.getValue("entities").jsonArray) {
                val entity = element.jsonObject
                val table = entity.getValue("tableName").jsonPrimitive.content
                db.execSQL(entity.createSql(table))
                for (index in entity["indices"]?.jsonArray.orEmpty()) {
                    db.execSQL(index.jsonObject.createSql(table))
                }
            }
            for (query in schema.getValue("setupQueries").jsonArray) {
                db.execSQL(query.jsonPrimitive.content)
            }
            db.execSQL(
                "INSERT INTO sources (id, type, name, location, username, password, domain, enabled, addedAt, " +
                    "lastScanAt, lastError) VALUES (1, 'SMB', 'NAS', '$SHARE', 'alice', 'secret', NULL, 1, 1000, " +
                    "$SCANNED_AT, NULL)",
            )
            db.execSQL(
                "INSERT INTO videos (id, sourceId, uri, fileName, folder, sizeBytes, durationMs, width, height, " +
                    "dateAdded, dateModified, kind, parsedTitle, parsedYear, season, episode, episodeEnd, " +
                    "metadataKey, showKey, episodeTitle, episodeOverview, episodeStillPath, episodeAirDate, " +
                    "matchState, matchAttemptAt, localPoster, localBackdrop, localThumb, positionMs, lastPlayedAt, " +
                    "watched, playCount, audioTrackId, subtitleTrackId, present) VALUES (10, 1, '$EPISODE_URI', " +
                    "'Severance.S01E02.mkv', 'TV/Severance', 1500000000, 3300000, 1920, 1080, 2000, NULL, " +
                    "'EPISODE', 'Severance', NULL, 1, 2, NULL, '$SHOW_KEY', '$SHOW_KEY', 'Half Loop', NULL, " +
                    "'/still.jpg', '2022-02-18', 'MANUAL', 3000, NULL, NULL, NULL, 1234000, 4000, 1, 1, 2, NULL, 1)",
            )
            db.execSQL(
                "INSERT INTO metadata (`key`, tmdbId, type, title, originalTitle, year, overview, tagline, " +
                    "posterPath, backdropPath, rating, genres, runtimeMin, seasonPostersJson, updatedAt) VALUES " +
                    "('$SHOW_KEY', 95396, 'tv', 'Severance', NULL, 2022, NULL, NULL, '/severance.jpg', NULL, 8.4, " +
                    "'Drama', 50, NULL, 3000)",
            )
            db.execSQL(
                "INSERT INTO match_cache (`query`, metadataKey, checkedAt) VALUES ('$MATCH_QUERY', '$SHOW_KEY', 3000)",
            )
            db.version = 1
        }
    }

    /** Version 9, the last without ratings and notes: a matched film and show, a media server's film and picked artwork. */
    private fun writeVersion9Database() {
        val schema = Json.parseToJsonElement(schemaFile(9).readText()).jsonObject.getValue("database").jsonObject
        context.deleteDatabase(DATABASE_NAME)
        val file = context.getDatabasePath(DATABASE_NAME)
        file.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            for (element in schema.getValue("entities").jsonArray) {
                val entity = element.jsonObject
                val table = entity.getValue("tableName").jsonPrimitive.content
                db.execSQL(entity.createSql(table))
                for (index in entity["indices"]?.jsonArray.orEmpty()) db.execSQL(index.jsonObject.createSql(table))
            }
            for (query in schema.getValue("setupQueries").jsonArray) db.execSQL(query.jsonPrimitive.content)
            for ((key, type) in listOf("movie:603" to "movie", SHOW_KEY to "tv", "server:1:movie:9" to "movie")) {
                db.execSQL(
                    "INSERT INTO metadata (`key`, tmdbId, type, title, genres, updatedAt, castNames, collectionId, collectionName) " +
                        "VALUES ('$key', 603, '$type', 'Title of $key', 'Drama', 3000, 'Someone', 7, 'Collection')",
                )
            }
            db.execSQL("INSERT INTO artwork_choices (metadataKey, posterPath, backdropPath) VALUES ('movie:603', NULL, '/mine.jpg')")
            db.version = 9
        }
    }

    @Test
    fun version9GainsNotesAndFetchesTmdbDetailsOnceMore() = runTest {
        writeVersion9Database()
        val database = NovaDatabase.create(context)
        try {
            val dao = database.metadataDao()
            val movie = requireNotNull(dao.get("movie:603"))
            assertEquals("Title of movie:603", movie.title)
            assertEquals("Collection", movie.collectionName)
            assertEquals("the cast stays until TMDB answers: he may be offline", "Someone", movie.castNames)
            assertNull(movie.originalLanguage)
            assertNull(movie.imdbId)
            // TMDB's titles come once more for the two new fields; a media server's row is its own.
            assertEquals(setOf("movie:603", SHOW_KEY), dao.keysWithoutDetails().toSet())
            assertEquals("Someone", dao.get("server:1:movie:9")?.castNames)
            // One TMDB no longer has isn't asked for again, one fetched again is done.
            dao.markDetailsChecked("movie:603", 7)
            dao.upsert(requireNotNull(dao.get(SHOW_KEY)).copy(updatedAt = 8))
            assertTrue(dao.keysWithoutDetails().isEmpty())
            assertEquals("Someone", dao.get("movie:603")?.castNames)
            assertEquals("/mine.jpg", dao.artworkChoices().single().backdropPath)

            assertTrue(database.titleNoteDao().all().isEmpty())
            val note = TitleNoteEntity("movie:603", rating = 4, note = "With Dad", language = "hi-IN", updatedAt = 5)
            database.titleNoteDao().upsert(note)
            assertEquals(note, database.titleNoteDao().get("movie:603"))
        } finally {
            database.close()
        }
    }

    @Test
    fun firstReleasesLibraryOpensWithEverythingKept() = runTest {
        writeVersion1Database()

        val database = NovaDatabase.create(context)
        try {
            val source = requireNotNull(database.sourceDao().byId(1))
            assertEquals(SourceType.SMB, source.type)
            assertEquals("NAS", source.name)
            assertEquals(SHARE, source.location)
            assertEquals("alice", source.username)
            assertEquals("secret", source.password)
            assertTrue(source.enabled)
            assertEquals(SCANNED_AT, source.lastScanAt)

            val episode = requireNotNull(database.videoDao().withMeta(10))
            episode.video.let {
                assertEquals(EPISODE_URI, it.uri)
                assertEquals(1L, it.sourceId)
                assertEquals(VideoKind.EPISODE, it.kind)
                assertEquals(MatchState.MANUAL, it.matchState)
                assertEquals(1, it.season)
                assertEquals(2, it.episode)
                assertEquals(SHOW_KEY, it.showKey)
                assertEquals("Half Loop", it.episodeTitle)
                assertEquals(3_300_000L, it.durationMs)
                assertEquals(1_234_000L, it.positionMs)
                assertEquals(4_000L, it.lastPlayedAt)
                assertTrue(it.watched)
                assertEquals(1, it.playCount)
                assertEquals(2, it.audioTrackId)
                assertNull(it.subtitleTrackId)
                assertTrue(it.present)
            }
            assertEquals("Severance", episode.meta?.title)
            assertEquals(SHOW_KEY, database.matchCacheDao().get(MATCH_QUERY)?.metadataKey)

            // Usable right away; ids go on after the old ones.
            val id = database.videoDao().insert(
                VideoEntity(
                    sourceId = 1,
                    uri = "$SHARE/TV/Severance/Severance.S01E03.mkv",
                    fileName = "Severance.S01E03.mkv",
                    folder = "TV/Severance",
                    parsedTitle = "Severance",
                ),
            )
            assertTrue("New id $id", id > 10)
            assertEquals(2, database.videoDao().bySource(1).size)
        } finally {
            database.close()
        }
    }

    /**
     * From every version he may still have: each table filled as that version could fill it, every
     * column of every row the same after the upgrade (but the time a title was fetched, which asks for it once more).
     */
    @Test
    fun everyOlderVersionKeepsEveryRow() = runTest {
        for (version in 1..9) {
            val schema = Json.parseToJsonElement(schemaFile(version).readText()).jsonObject.getValue("database").jsonObject
            context.deleteDatabase(DATABASE_NAME)
            val file = context.getDatabasePath(DATABASE_NAME)
            file.parentFile?.mkdirs()
            val before = LinkedHashMap<String, List<Map<String, String?>>>()
            SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
                for (element in schema.getValue("entities").jsonArray) {
                    val entity = element.jsonObject
                    val table = entity.getValue("tableName").jsonPrimitive.content
                    db.execSQL(entity.createSql(table))
                    for (index in entity["indices"]?.jsonArray.orEmpty()) db.execSQL(index.jsonObject.createSql(table))
                    val columns = entity.getValue("fields").jsonArray.map { it.jsonObject }
                    db.beginTransaction()
                    for (row in 1..ROWS) {
                        val values = columns.map { column -> valueFor(table, column.getValue("columnName").jsonPrimitive.content, column.getValue("affinity").jsonPrimitive.content, row) }
                        db.execSQL(
                            "INSERT INTO `$table` (${columns.joinToString { "`" + it.getValue("columnName").jsonPrimitive.content + "`" }}) VALUES (${columns.joinToString { "?" }})",
                            values.toTypedArray(),
                        )
                    }
                    db.setTransactionSuccessful()
                    db.endTransaction()
                }
                for (query in schema.getValue("setupQueries").jsonArray) db.execSQL(query.jsonPrimitive.content)
                db.version = version
                for (element in schema.getValue("entities").jsonArray) {
                    val table = element.jsonObject.getValue("tableName").jsonPrimitive.content
                    before[table] = rowsOf(db, table)
                }
            }
            val database = NovaDatabase.create(context)
            try {
                assertEquals(ROWS, database.sourceDao().all().size)
                assertEquals(ROWS, database.metadataDao().keysWithoutDetails().size)
            } finally {
                database.close()
            }
            SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                for ((table, rows) in before) {
                    val after = rowsOf(db, table)
                    assertEquals("version $version, $table", rows.size, after.size)
                    for ((old, new) in rows.zip(after)) {
                        for ((column, value) in old) {
                            if (table == "metadata" && column == "updatedAt") continue
                            assertEquals("version $version, $table.$column", value, new[column])
                        }
                    }
                }
            }
        }
    }

    private fun valueFor(table: String, column: String, affinity: String, row: Int): Any = when {
        table == "sources" && column == "type" -> "SMB"
        column == "kind" -> "EPISODE"
        column == "matchState" -> "MANUAL"
        column == "metadataKey" || (table == "metadata" && column == "key") -> if (row % 2 == 0) "tv:$row" else "movie:$row"
        column in setOf("enabled", "present", "watched") -> 1
        affinity == "INTEGER" -> row
        affinity == "REAL" -> row + 0.5
        else -> "$column $row"
    }

    private fun rowsOf(db: SQLiteDatabase, table: String): List<Map<String, String?>> =
        db.rawQuery("SELECT * FROM `$table` ORDER BY rowid", null).use { cursor ->
            buildList {
                while (cursor.moveToNext()) add(cursor.columnNames.indices.associate { cursor.getColumnName(it) to cursor.getString(it) })
            }
        }

    private fun JsonObject.createSql(table: String): String =
        getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", table)

    /** Room exports to app/schemas; unit tests run in the module directory. */
    private fun schemaFile(version: Int): File {
        val name = "com.aakash.novafork.data.db.NovaDatabase/$version.json"
        return listOf(File("schemas/$name"), File("app/schemas/$name")).firstOrNull { it.isFile }
            ?: throw AssertionError("Exported Room schema $name not found from ${File("").absolutePath}")
    }

    private companion object {
        /** NovaDatabase.create's file name. */
        const val DATABASE_NAME = "nova.db"
        const val ROWS = 40
        const val SHARE = "smb://nas.local/media"
        const val EPISODE_URI = "$SHARE/TV/Severance/Severance.S01E02.mkv"
        const val SCANNED_AT = 1_700_000_000_000L
        const val SHOW_KEY = "tv:95396"
        val MATCH_QUERY = LibraryKeys.matchQueryKey("tv", "Severance", null)
    }
}
