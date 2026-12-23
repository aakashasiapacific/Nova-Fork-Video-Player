package com.aakash.novafork.data

import com.aakash.novafork.TestFileServer
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Test

/** Channel lists as providers and home servers write them. */
class IptvPlaylistTest {
    @Test
    fun aCommaInTheNameStays() {
        val list = IptvPlaylist.parse(
            """
            #EXTM3U
            #EXTINF:-1 tvg-name="News, Weather" group-title="Local, UK",News, Weather & Sport
            http://tv.example.com/1
            #EXTINF:-1 tvg-name="24" 7",Broken quotes
            http://tv.example.com/2
            """.trimIndent(),
        )
        assertEquals(listOf("News, Weather & Sport", "Broken quotes"), list.map { it.name })
        assertEquals("Local, UK", list[0].group)
    }

    /** Windows tools begin the file with a byte order mark. */
    @Test
    fun aByteOrderMarkIsNoChannel() {
        val list = IptvPlaylist.parse("\uFEFF#EXTM3U\n#EXTINF:-1,One\nhttp://tv.example.com/1\n")
        assertEquals(listOf("One"), list.map { it.name })
    }

    /** "http://bob:pass@tvheadend:9981/playlist/channels.m3u", as Tvheadend's own guide writes it. */
    @Test
    fun theLoginInTheLinkIsSent() {
        TestFileServer("#EXTM3U\n#EXTINF:-1,One\nstream/1.ts\n#EXTINF:-1,Two\nhttps://tv.example.com/2\n".toByteArray()).use { server ->
            val link = server.url.replace("http://", "http://bob:p%40ss@").replace("film.mkv", "lists/tv.m3u")
            val list = IptvPlaylist.load(OkHttpClient(), link)
            assertEquals(listOf(okhttp3.Credentials.basic("bob", "p@ss")), server.authorizations.toList())
            // A channel named by its path stands beside the list, behind the same login.
            assertEquals(listOf(link.replace("tv.m3u", "stream/1.ts"), "https://tv.example.com/2"), list.map { it.url })
        }
    }

    /** Some lists put a comma after the length too, with the logo and group behind it. */
    @Test
    fun aCommaBeforeTheAttributesIsNotTheName() {
        val list = IptvPlaylist.parse(
            """
            #EXTM3U
            #EXTINF:-1,tvg-name="X" group-title="News, UK",BBC, One
            http://tv.example.com/1
            #EXTINF:-1, tvg-id="2", tvg-logo="http://a/b.png",Two
            http://tv.example.com/2
            """.trimIndent(),
        )
        assertEquals(listOf("BBC, One", "Two"), list.map { it.name })
        assertEquals("News, UK", list[0].group)
    }
}
