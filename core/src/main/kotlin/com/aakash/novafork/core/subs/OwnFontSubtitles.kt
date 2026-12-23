package com.aakash.novafork.core.subs

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.Locale

/** What a subtitle in the person's own font looks like; the same choices as every other subtitle's. */
data class OwnFontStyle(
    val family: String,
    /** Percent of the normal size. */
    val size: Int = 100,
    /** 0xRRGGBB. */
    val color: Int = 0xFFFFFF,
    val bold: Boolean = false,
    /** 0 none to 6 thick. */
    val outline: Int = 4,
    val box: Boolean = false,
    /** How far up from the foot, in pixels of a 1080-line picture. */
    val margin: Int = 0,
)

/**
 * Plain subtitle files (.srt, .vtt) as .ass ones. On Android libVLC draws plain subtitles only in
 * the system's fonts, but .ass subtitles in any font file it is given.
 */
object OwnFontSubtitles {
    private val TIMES = Regex("((?:\\d+:)?\\d{1,2}:\\d{2}[,.]\\d{1,3})\\s*-->\\s*((?:\\d+:)?\\d{1,2}:\\d{2}[,.]\\d{1,3})")
    private val TAG = Regex("<(/?)([a-zA-Z]+)([^>]*)>")
    private val ASS_BLOCK = Regex("\\{\\\\[^}]*\\}")
    private val VTT_TIME_TAG = Regex("<[\\d:.]+>")
    private val HEX_COLOR = Regex("#?([0-9a-fA-F]{6})\\b")

    fun canConvert(fileName: String): Boolean = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT) in setOf("srt", "vtt")

    /** Reads [bytes] as the marked or valid Unicode they are, else in [encoding], else as Western European. */
    fun decode(bytes: ByteArray, encoding: String): String {
        fun at(index: Int) = bytes.getOrNull(index)?.toInt()?.and(0xFF)
        if (at(0) == 0xEF && at(1) == 0xBB && at(2) == 0xBF) return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        if (at(0) == 0xFF && at(1) == 0xFE) return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        if (at(0) == 0xFE && at(1) == 0xFF) return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        return try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes)).toString()
        } catch (e: CharacterCodingException) {
            val charset = listOf(encoding, "windows-1252").firstNotNullOfOrNull { name ->
                name.trim().takeIf { it.isNotEmpty() }?.let { runCatching { Charset.forName(it) }.getOrNull() }
            }
            String(bytes, charset ?: Charsets.ISO_8859_1)
        }
    }

    /** [text] as an .ass file in [style], or null when it holds no timed lines. */
    fun toAss(text: String, style: OwnFontStyle): String? {
        val lines = text.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        val events = ArrayList<String>()
        var index = 0
        while (index < lines.size) {
            val times = TIMES.find(lines[index++]) ?: continue
            val start = millis(times.groupValues[1])
            val end = millis(times.groupValues[2])
            val said = ArrayList<String>()
            while (index < lines.size && lines[index].isNotBlank() && !TIMES.containsMatchIn(lines[index])) said += lines[index++].trim()
            // A file with no empty line between captions: the next one's number is not speech.
            if (index < lines.size && lines[index].isNotBlank() && said.lastOrNull()?.all(Char::isDigit) == true) said.removeAt(said.lastIndex)
            if (said.isEmpty() || end <= start) continue
            events += "Dialogue: 0,${stamp(start)},${stamp(end)},Own,,0,0,0,,${said.joinToString("\\N", transform = ::styled)}"
        }
        if (events.isEmpty()) return null
        return header(style) + events.joinToString("\n") + "\n"
    }

    /** The letters and digits [text] needs drawn; to tell whether a font has them. */
    fun letters(text: String): Set<Int> {
        val found = HashSet<Int>()
        var index = 0
        while (index < text.length) {
            val point = text.codePointAt(index)
            if (Character.isLetterOrDigit(point)) found += point
            index += Character.charCount(point)
        }
        return found
    }

    private fun header(style: OwnFontStyle): String {
        // 288 lines high, as is usual for converted subtitles: sizes are the same share of any picture.
        val size = NORMAL_SIZE * style.size.coerceIn(50, 200) / 100f
        val outline = if (style.box) 2f else style.outline.coerceIn(0, 6) * 0.3f
        val margin = 14 + style.margin.coerceAtLeast(0) * 288 / 1080
        val family = style.family.replace(",", " ").replace("\n", " ")
        val outlineColor = if (style.box) "&H5F000000" else "&H00000000"
        // The last value, -1: each line is laid out in its own direction, so Arabic and Hebrew keep
        // their full stops and dashes on the right side; any other number means left to right.
        return "[Script Info]\nScriptType: v4.00+\nWrapStyle: 0\nScaledBorderAndShadow: yes\nPlayResX: 512\nPlayResY: 288\n\n" +
            "[V4+ Styles]\n" +
            "Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, " +
            "StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding\n" +
            "Style: Own,$family,${number(size)},&H00${bgr(style.color)},&H00${bgr(style.color)},$outlineColor,$outlineColor," +
            "${if (style.bold) -1 else 0},0,0,0,100,100,0,0,${if (style.box) 3 else 1},${number(outline)},0,2,20,20,$margin,-1\n\n" +
            "[Events]\nFormat: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text\n"
    }

    /** One line's tags as .ass ones: italic, bold, underline and colour stay, the rest goes. */
    private fun styled(line: String): String {
        // "{\an8}" (at the top) and its kind are .ass already, and common in .srt files, also inside
        // other tags; every other bracket is speech.
        val plain = StringBuilder()
        var at = 0
        for (block in ASS_BLOCK.findAll(line)) {
            plain.append(spoken(line.substring(at, block.range.first))).append(block.value)
            at = block.range.last + 1
        }
        plain.append(spoken(line.substring(at)))
        val tagged = TAG.replace(plain) { found ->
            val closing = found.groupValues[1].isNotEmpty()
            when (val name = found.groupValues[2].lowercase(Locale.ROOT)) {
                "i", "b", "u" -> "{\\$name${if (closing) 0 else 1}}"
                "font" -> when {
                    closing -> "{\\c}"
                    else -> HEX_COLOR.find(found.groupValues[3].substringAfter("color", ""))
                        ?.let { "{\\c&H${bgr(it.groupValues[1].toInt(16))}&}" }.orEmpty()
                }
                else -> ""
            }
        }
        return tagged
            .replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", "\\h")
            .replace("&lrm;", "\u200E").replace("&rlm;", "\u200F").replace("&amp;", "&")
    }

    private fun spoken(text: String): String =
        VTT_TIME_TAG.replace(text, "").replace("\\", "\\\u2060").replace("{", "\\{").replace("}", "\\}")

    private fun millis(stamp: String): Long {
        val (clock, fraction) = stamp.replace(',', '.').split('.')
        val seconds = clock.split(':').fold(0L) { sum, part -> sum * 60 + part.toLong() }
        return seconds * 1000 + fraction.padEnd(3, '0').toLong()
    }

    private fun stamp(ms: Long): String =
        String.format(Locale.ROOT, "%d:%02d:%02d.%02d", ms / 3_600_000, ms / 60_000 % 60, ms / 1000 % 60, ms % 1000 / 10)

    private fun bgr(rgb: Int): String =
        String.format(Locale.ROOT, "%02X%02X%02X", rgb and 0xFF, rgb shr 8 and 0xFF, rgb shr 16 and 0xFF)

    private fun number(value: Float): String = String.format(Locale.ROOT, "%.1f", value)

    /** As high as libVLC's own subtitles; .ass sizes measure the whole line rather than the letter. */
    private const val NORMAL_SIZE = 21
}
