package com.aakash.novafork.core.audio

import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicPicksTest {
    // Lyrics inside files

    private fun read(bytes: ByteArray) = EmbeddedLyrics.read { position, length ->
        if (position >= bytes.size) ByteArray(0) else bytes.copyOfRange(position.toInt(), minOf(bytes.size.toLong(), position + length).toInt())
    }

    private fun be(value: Int) = byteArrayOf((value ushr 24).toByte(), (value ushr 16).toByte(), (value ushr 8).toByte(), value.toByte())
    private fun le(value: Int) = be(value).reversedArray()
    private fun safe(value: Int) = byteArrayOf((value ushr 21 and 127).toByte(), (value ushr 14 and 127).toByte(), (value ushr 7 and 127).toByte(), (value and 127).toByte())

    private fun id3(version: Int, vararg frames: Pair<String, ByteArray>): ByteArray {
        val body = frames.fold(ByteArray(0)) { all, (id, data) ->
            all + id.toByteArray() + (if (version == 4) safe(data.size) else be(data.size)) + byteArrayOf(0, 0) + data
        } + ByteArray(20)
        return "ID3".toByteArray() + byteArrayOf(version.toByte(), 0, 0) + safe(body.size) + body
    }

    private fun comments(vararg values: String): ByteArray =
        le(4) + "test".toByteArray() + le(values.size) + values.fold(ByteArray(0)) { all, v -> all + le(v.toByteArray().size) + v.toByteArray() }

    @Test
    fun lyricsInAnMp3() {
        val latin = byteArrayOf(0) + "eng".toByteArray() + byteArrayOf(0) + "One\r\nTwo".toByteArray()
        assertEquals("One\nTwo", read(id3(3, "TIT2" to byteArrayOf(0, 65), "USLT" to latin)))
        val utf16 = byteArrayOf(1) + "eng".toByteArray() + byteArrayOf(-1, -2, 0, 0) + "Café".toByteArray(Charsets.UTF_16)
        assertEquals("Café", read(id3(4, "USLT" to utf16)))
        assertNull("no lyrics", read(id3(3, "TIT2" to byteArrayOf(0, 65))))
        assertNull("cut short", read(id3(3, "USLT" to latin).copyOf(24)))
    }

    @Test
    fun lyricsInFlacAndOgg() {
        val block = comments("TITLE=A", "Lyrics=plain", "SYNCEDLYRICS=[00:01.00]timed")
        val flac = "fLaC".toByteArray() + byteArrayOf(0) + be(34).drop(1) + ByteArray(34) + byteArrayOf(0x84.toByte()) + be(block.size).drop(1) + block
        assertEquals("[00:01.00]timed", read(flac))

        // The comment packet runs over two pages.
        val packet = "OpusTags".toByteArray() + comments("LYRICS=" + "la ".repeat(200))
        fun page(segments: List<Int>, data: ByteArray) = "OggS".toByteArray() + ByteArray(22) + byteArrayOf(segments.size.toByte()) + segments.map { it.toByte() } + data
        val out = ByteArrayOutputStream()
        out.write(page(listOf(19), ByteArray(19)))
        out.write(page(listOf(255), packet.copyOf(255)))
        val rest = packet.copyOfRange(255, packet.size)
        out.write(page(List(rest.size / 255) { 255 } + rest.size % 255, rest))
        assertEquals("la ".repeat(200).trim(), read(out.toByteArray()))
    }

    @Test
    fun lyricsInAnM4a() {
        fun box(name: String, inside: ByteArray) = be(inside.size + 8) + name.toByteArray(Charsets.ISO_8859_1) + inside
        val lyrics = box("\u00A9lyr", box("data", be(1) + be(0) + "Söng".toByteArray()))
        val moov = box("moov", box("mvhd", ByteArray(20)) + box("udta", box("meta", be(0) + box("hdlr", ByteArray(8)) + box("ilst", box("\u00A9nam", ByteArray(4)) + lyrics))))
        assertEquals("Söng", read(box("ftyp", ByteArray(8)) + box("mdat", ByteArray(100)) + moov))
        assertNull(read(box("ftyp", ByteArray(8)) + box("mdat", ByteArray(100))))
    }

    // Pauses and timing

    @Test
    fun aLongWaitGetsDots() {
        val lyrics = LyricPauses.mark(LrcParser.parse("[00:12.00]Hello there\n[00:16.00]\n[00:18.00]Again\n[00:22.00]\n[00:40.00]Back\n[01:20.00]Late\n[01:30.00]"))
        assertEquals(listOf(0L, 12_000L, 18_000L, 22_000L, 40_000L, 43_000L, 80_000L), lyrics.lines.map { it.timeMs })
        assertEquals(listOf(true, false, false, true, false, true, false), lyrics.lines.map { it.pause })
        val plain = LrcParser.parse("One\n\nTwo")
        assertEquals("no times, no dots", plain, LyricPauses.mark(plain))
    }

    @Test
    fun lyricsMoveByTheOwnersTiming() {
        val lyrics = LrcParser.parse("[00:01.00]<00:01.00>One <00:02.00>two\n[00:05.00]Three")
        val later = LyricPauses.shift(lyrics, 500)
        assertEquals(listOf(1_500L, 5_500L), later.lines.map { it.timeMs })
        assertEquals(listOf(1_500L, 2_500L), later.lines[0].words.map { it.timeMs })
        assertEquals("never before the start", 0L, LyricPauses.shift(lyrics, -2_000).lines[0].timeMs)
    }

    // Singles & EPs

    @Test
    fun singlesAndEpsStandApartFromAlbums() {
        val song = 200_000L
        assertTrue(ReleaseKind.isSingleOrEp("Clocks", listOf(song), 1))
        assertTrue(ReleaseKind.isSingleOrEp("Safari Song - EP", List(8) { song }, 8))
        assertFalse("two songs of a whole album", ReleaseKind.isSingleOrEp("Help!", listOf(song, song), 13))
        assertFalse(ReleaseKind.isSingleOrEp("Parachutes", List(10) { song }, 10))
        assertFalse("five long pieces", ReleaseKind.isSingleOrEp("Kind of Blue", List(5) { 540_000L }, 5))
        assertFalse("one long piece", ReleaseKind.isSingleOrEp("Thick as a Brick", listOf(1_300_000L), 1))
        assertFalse("length unknown", ReleaseKind.isSingleOrEp("Mystery", listOf(null), null))
        assertFalse(ReleaseKind.isSingleOrEp("Unknown Album", listOf(song), null))
        assertFalse("not a word ending in ep", ReleaseKind.isSingleOrEp("Sleep", List(9) { song }, 9))
    }

    // Podcasts and radio

    @Test
    fun aFeedIsRead() {
        val feed = PodcastFeedParser.parse(
            """<?xml version="1.0"?><rss xmlns:itunes="x"><channel><title>Night &amp; Day</title><itunes:author>Ann</itunes:author>
            <image><url>http://a/old.jpg</url><title>Other</title></image><itunes:image href="http://a/new.jpg"/>
            <item><title>First</title><guid>1</guid><pubDate>Tue, 05 Mar 2024 10:00:00 GMT</pubDate><itunes:duration>62:03</itunes:duration>
            <description><![CDATA[<p>Hello&nbsp;there</p> <b>you</b>]]></description><enclosure url="http://a/1.mp3?x=1&amp;y=2" type="audio/mpeg"/></item>
            <item><title><![CDATA[Second]]></title><pubDate>Wed, 06 Mar 2024 10:00:00 EST</pubDate><itunes:duration>90</itunes:duration><enclosure url="http://a/2.mp3"/></item>
            <item><title>Just words</title></item></channel></rss>""",
        )
        requireNotNull(feed)
        assertEquals("Night & Day", feed.title)
        assertEquals("Ann", feed.author)
        assertEquals("http://a/new.jpg", feed.imageUrl)
        assertEquals("newest first; one without sound left out", listOf("Second", "First"), feed.episodes.map { it.title })
        val first = feed.episodes[1]
        assertEquals("http://a/1.mp3?x=1&y=2", first.audioUrl)
        assertEquals(3_723_000L, first.durationMs)
        assertEquals(1_709_632_800_000L, first.publishedAt)
        assertEquals("http://a/2.mp3", feed.episodes[0].id)
        assertNull("a web page", PodcastFeedParser.parse("<html><title>Hi</title></html>"))
    }

    @Test
    fun aStationsPlaylistGivesItsStream() {
        assertTrue(StationPlaylist.isPlaylist("http://a/listen.PLS?sid=1"))
        assertFalse("an HLS stream plays as it is", StationPlaylist.isPlaylist("http://a/live.m3u8"))
        assertEquals("http://a:8000/live", StationPlaylist.firstStream("[playlist]\nNumberOfEntries=1\nFile1=http://a:8000/live\nTitle1=A"))
        assertEquals("https://b/s", StationPlaylist.firstStream("#EXTM3U\n#EXTINF:-1,B\nhttps://b/s"))
        assertNull(StationPlaylist.firstStream("nothing"))
    }
}
