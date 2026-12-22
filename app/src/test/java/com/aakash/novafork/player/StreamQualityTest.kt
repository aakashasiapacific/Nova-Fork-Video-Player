package com.aakash.novafork.player

import com.aakash.novafork.TestFileServer
import java.io.IOException
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** The quality picker for .m3u8 streams (29). */
class StreamQualityTest {
    /** As ffmpeg wrote it; desktop VLC 3 kept to v0, v1 and v2 with the options below. */
    private val master = """
        #EXTM3U
        #EXT-X-VERSION:3
        #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="a",NAME="English",URI="en.m3u8"
        #EXT-X-STREAM-INF:BANDWIDTH=1175900,AVERAGE-BANDWIDTH=900000,RESOLUTION=854x480,CODECS="avc1.42c01e,mp4a.40.2"
        v1.m3u8

        #EXT-X-STREAM-INF:BANDWIDTH=2825900,RESOLUTION=1280x720,CODECS="avc1.42c01f,mp4a.40.2"
        v0.m3u8
        #EXT-X-STREAM-INF:BANDWIDTH=2825900,RESOLUTION=1280x720,CODECS="avc1.42c01f,mp4a.40.2",AUDIO="b"
        v0b.m3u8
        #EXT-X-I-FRAME-STREAM-INF:BANDWIDTH=90000,URI="i.m3u8"
        #EXT-X-STREAM-INF:CODECS="mp4a.40.2",BANDWIDTH=405900
        v2.m3u8
    """.trimIndent()

    @Test
    fun listsTheVersionsBestFirst() {
        assertEquals(
            listOf("720p · 2.8 Mbps" to 2_825_900L, "480p · 1.2 Mbps" to 1_175_900L, "405 kbps" to 405_900L),
            StreamQuality.parse(master).map { it.label to it.bandwidth },
        )
        assertTrue("one version is no choice", StreamQuality.parse("#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1\na.m3u8").isEmpty())
        assertTrue("a list of parts", StreamQuality.parse("#EXTM3U\n#EXTINF:4,\n0.ts").isEmpty())
    }

    @Test
    fun theOptionsFitOnlyThePickedVersion() {
        val bandwidths = StreamQuality.parse(master).map { it.bandwidth }
        for (picked in bandwidths) {
            val limit = StreamQuality.options(picked).last().substringAfter('=').toLong() * 8192
            assertEquals(picked, bandwidths.filter { it <= limit }.max())
        }
    }

    @Test
    fun readsThePlaylistFromTheServer() = runBlocking {
        TestFileServer(master.toByteArray()).use { server ->
            assertEquals(3, StreamQuality.load(OkHttpClient(), server.url).size)
            server.file = ByteArray(100)
            try {
                StreamQuality.load(OkHttpClient(), server.url)
                fail()
            } catch (e: IOException) {
                // Not a playlist.
            }
        }
        assertTrue(StreamQuality.isPlaylist("https://a.b/c.M3U8?x=1"))
        assertFalse(StreamQuality.isPlaylist("https://a.b/c.mp4"))
        assertFalse(StreamQuality.isPlaylist("smb://a/c.m3u8"))
    }
}
