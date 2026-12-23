package com.aakash.novafork.sources.net

import com.aakash.novafork.data.PartialScan
import com.aakash.novafork.data.ScannedVideo
import com.aakash.novafork.data.db.SourceEntity
import com.aakash.novafork.data.db.SourceType
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.videolan.libvlc.interfaces.IMedia

/** Scans of an FTP server whose port answers all the time, with libVLC's listings from memory. */
class VlcShareBrowserTest {
    private var last: List<ScannedVideo> = emptyList()

    /** Lists "Films" and "TV"; [tv] answers for the second, [root] for the server's own folder. */
    private fun scan(root: (visit: Int) -> Unit = {}, tv: () -> List<VlcItem>): List<String> {
        var found = emptyList<String>()
        ServerSocket(0, 5, InetAddress.getByName("127.0.0.1")).use { socket ->
            val server = "ftp://127.0.0.1:${socket.localPort}"
            var visits = 0
            val browser = VlcShareBrowser(SourceType.FTP, { mrl, _ ->
                when (mrl) {
                    server -> {
                        root(++visits)
                        listOf("Films", "TV").map { VlcItem("$server/$it", it, VlcItemKind.DIRECTORY) }
                    }
                    "$server/Films" -> listOf(VlcItem("$server/Films/Heat.mkv", "Heat.mkv", VlcItemKind.FILE))
                    else -> tv()
                }
            })
            runTest {
                found = browser.scan(SourceEntity(id = 1, type = SourceType.FTP, name = "nas", location = server)) {}.also { last = it }.map { it.fileName }
            }
        }
        return found
    }

    private fun failed(status: Int) = VlcBrowseException(status, "No")

    @Test
    fun aFolderThatCannotBeOpenedIsSkipped() {
        assertEquals(listOf("Heat.mkv"), scan { throw failed(IMedia.ParsedStatus.Failed) })
    }

    /** A disk waking up, a huge folder: its videos aren't gone, and the other folders are read. */
    @Test
    fun aFolderThatTakesTooLongIsReportedUnread() {
        assertEquals(listOf("Heat.mkv"), scan { throw failed(IMedia.ParsedStatus.Timeout) })
        val partial = last as PartialScan
        assertTrue(partial.missed("TV") && partial.missed("TV/Severance"))
        assertFalse(partial.missed("Films") || partial.missed("TV shows"))
    }

    @Test
    fun aServerThatTakesTooLongEndsTheScan() {
        assertThrows(IOException::class.java) {
            scan(root = { visit -> if (visit > 1) throw failed(IMedia.ParsedStatus.Timeout) }) { throw failed(IMedia.ParsedStatus.Timeout) }
        }
    }

    /** "421 Too many connections": the server is there, but lets nobody in any more. */
    @Test
    fun aServerThatStopsLettingInEndsTheScan() {
        assertThrows(IOException::class.java) {
            scan(root = { visit -> if (visit > 1) throw failed(IMedia.ParsedStatus.Failed) }) { throw failed(IMedia.ParsedStatus.Failed) }
        }
    }
}
