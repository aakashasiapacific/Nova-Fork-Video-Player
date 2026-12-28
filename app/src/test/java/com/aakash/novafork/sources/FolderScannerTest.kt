package com.aakash.novafork.sources

import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import androidx.test.core.app.ApplicationProvider
import com.aakash.novafork.data.db.SourceEntity
import com.aakash.novafork.data.db.SourceType
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

/** [FolderScanner] against a document provider for a card that can be taken out while it is read. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class FolderScannerTest {
    private lateinit var card: FakeCard
    private val scanner = FolderScanner(ApplicationProvider.getApplicationContext())
    private val source = SourceEntity(
        id = 1,
        type = SourceType.FOLDER,
        name = "Movies",
        location = DocumentsContract.buildTreeDocumentUri(AUTHORITY, ROOT).toString(),
    )

    @Before
    fun setUp() {
        card = Robolectric.setupContentProvider(FakeCard::class.java, AUTHORITY)
    }

    @Test
    fun aSubfolderThatCannotBeReadIsSkipped() = runTest {
        card.unreadable = "$ROOT/B"
        assertEquals(listOf("Heat (1995).mkv"), scanner.scan(source) {}.map { it.fileName })
    }

    /** Half a list would hide every video of the folders not reached yet. */
    @Test
    fun aCardTakenOutHalfWayFailsTheScan() = runTest {
        card.removedAt = "$ROOT/B"
        try {
            fail("Listed ${scanner.scan(source) {}.map { it.fileName }}")
        } catch (e: IOException) {
            assertEquals("Can't open Movies. Is the storage connected?", e.message)
        }
    }

    class FakeCard : ContentProvider() {
        var unreadable: String? = null

        /** Listing this folder is when the card goes. */
        var removedAt: String? = null
        private var removed = false

        override fun onCreate(): Boolean = true

        override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? {
            val id = DocumentsContract.getDocumentId(uri)
            if (id == removedAt) removed = true
            if (removed || id == unreadable) return null
            val columns = projection.orEmpty().map { it }.toTypedArray()
            val names = if (uri.lastPathSegment == "children") FILES[id].orEmpty() else listOf(id.substringAfterLast(':'))
            return MatrixCursor(columns).apply {
                for (name in names) {
                    val row = mapOf(
                        Document.COLUMN_DOCUMENT_ID to "$id/$name",
                        Document.COLUMN_DISPLAY_NAME to name,
                        Document.COLUMN_MIME_TYPE to if ('.' in name) "video/x-matroska" else Document.MIME_TYPE_DIR,
                        Document.COLUMN_SIZE to 100L,
                        Document.COLUMN_LAST_MODIFIED to 5_000L,
                    )
                    addRow(columns.map { row[it] }.toTypedArray())
                }
            }
        }

        override fun getType(uri: Uri): String? = null

        override fun insert(uri: Uri, values: ContentValues?): Uri? = null

        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
    }

    private companion object {
        const val AUTHORITY = "com.android.externalstorage.documents"
        const val ROOT = "1234-5678:Movies"
        val FILES = mapOf(
            ROOT to listOf("A", "B"),
            "$ROOT/A" to listOf("Heat (1995).mkv"),
            "$ROOT/B" to listOf("Ronin (1998).mkv"),
        )
    }
}
