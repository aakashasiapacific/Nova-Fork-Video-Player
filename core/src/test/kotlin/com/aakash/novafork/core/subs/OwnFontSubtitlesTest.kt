package com.aakash.novafork.core.subs

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class OwnFontSubtitlesTest {
    private fun events(text: String, style: OwnFontStyle = OwnFontStyle("Inter")) =
        OwnFontSubtitles.toAss(text, style).orEmpty().lines().filter { it.startsWith("Dialogue") }.map { it.removePrefix("Dialogue: 0,") }

    @Test
    fun anSrtFileKeepsItsTimesLinesAndTags() {
        val srt = "1\r\n00:00:01,500 --> 00:00:03,040\r\n<i>Hello</i> there\r\nFriend\r\n\r\n2\r\n01:02:03,000 --> 01:02:04,000\r\n{\\an8}<font color=\"#FF8000\">Sign</font> {x}\r\n"
        assertEquals(
            listOf(
                "0:00:01.50,0:00:03.04,Own,,0,0,0,,{\\i1}Hello{\\i0} there\\NFriend",
                "1:02:03.00,1:02:04.00,Own,,0,0,0,,{\\an8}{\\c&H0080FF&}Sign{\\c} \\{x\\}",
            ),
            events(srt),
        )
    }

    @Test
    fun aPlaceInsideAnotherTagIsNotShownAsText() {
        assertEquals(
            listOf("0:00:01.00,0:00:02.00,Own,,0,0,0,,{\\i1}{\\an8}Sign{\\i0}\\N{\\an8}\\{two\\}"),
            events("00:00:01,000 --> 00:00:02,000\n<i>{\\an8}Sign</i>\n{\\an8}{two}\n"),
        )
    }

    @Test
    fun rightToLeftLinesAreLaidOutInTheirOwnDirection() {
        // libass reads a style's Encoding of -1 as "find each line's direction", anything else as left to right.
        val style = OwnFontSubtitles.toAss("00:01.000 --> 00:02.000\n\u05E9\u05DC\u05D5\u05DD!", OwnFontStyle("Alef")).orEmpty().lines().single { it.startsWith("Style:") }
        assertEquals("-1", style.substringAfterLast(','))
    }

    @Test
    fun aVttFileLosesWhatIsNotSpeech() {
        val vtt = "WEBVTT\n\nNOTE made by hand\n\nintro\n00:01.000 --> 00:02.500 line:0\n<v Ann>Tom &amp; Jerry <00:01.500><c.loud>now</c>\n"
        assertEquals(listOf("0:00:01.00,0:00:02.50,Own,,0,0,0,,Tom & Jerry now"), events(vtt))
    }

    @Test
    fun captionsWithoutAGapDontSayTheirNumbers() {
        assertEquals(
            listOf("0:00:01.00,0:00:02.00,Own,,0,0,0,,One", "0:00:03.00,0:00:04.00,Own,,0,0,0,,1984"),
            events("1\n00:00:01,000 --> 00:00:02,000\nOne\n2\n00:00:03,000 --> 00:00:04,000\n1984\n"),
        )
        assertNull(OwnFontSubtitles.toAss("just text", OwnFontStyle("Inter")))
    }

    @Test
    fun theStyleIsThePersons() {
        val ass = OwnFontSubtitles.toAss("00:01.000 --> 00:02.000\nA", OwnFontStyle("My, Font", 150, 0xFFCC00, bold = true, box = true, margin = 108)).orEmpty()
        val style = ass.lines().single { it.startsWith("Style:") }
        assertEquals("Style: Own,My  Font,31.5,&H0000CCFF,&H0000CCFF,&H5F000000,&H5F000000,-1,0,0,0,100,100,0,0,3,2.0,0,2,20,20,42,-1", style)
    }

    @Test
    fun oldEncodingsAreRead() {
        assertEquals("é", OwnFontSubtitles.decode("é".toByteArray(), "Windows-1251"))
        assertEquals("Привет", OwnFontSubtitles.decode("Привет".toByteArray(charset("windows-1251")), "Windows-1251"))
        assertEquals("é", OwnFontSubtitles.decode(byteArrayOf(0xE9.toByte()), "no such one"))
    }

    @Test
    fun aFontFileTellsItsNameAndLetters() {
        assertNull(FontFile.read("not a font at all, only words".toByteArray()))
        assertNull(FontFile.read(ByteArray(0)))
        val file = File("../app/src/main/res/font").listFiles().orEmpty().firstOrNull { it.extension in setOf("ttf", "otf") }
        assumeTrue(file != null)
        val font = FontFile.read(requireNotNull(file).readBytes())
        assertNotNull(font)
        assertNull("cut short", file.readBytes().let { FontFile.read(it.copyOf(it.size * 9 / 10)) })
        assertTrue(font?.family.orEmpty().startsWith("Inter"))
        assertTrue(font?.covers(OwnFontSubtitles.letters("Hello, café 42")) == true)
        assertFalse("no Hindi in it", font?.covers(OwnFontSubtitles.letters("नमस्ते दुनिया")) == true)
    }
}
