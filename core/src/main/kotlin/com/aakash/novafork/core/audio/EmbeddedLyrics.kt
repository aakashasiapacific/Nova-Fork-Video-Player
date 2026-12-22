package com.aakash.novafork.core.audio

/** A file read at any place: up to [length] bytes from [position], fewer at its end, empty past it. */
fun interface ByteSource {
    fun read(position: Long, length: Int): ByteArray
}

/**
 * The lyrics stored inside a music file, as text for [LrcParser] (some are timed, most are plain):
 * ID3v2's USLT (MP3), a LYRICS comment (FLAC, Ogg Vorbis, Opus) and iTunes' ©lyr (M4A). Only the
 * file's tags are read, never its sound. Null for a file without any, or one that is damaged.
 */
object EmbeddedLyrics {
    fun read(source: ByteSource): String? = try {
        val head = source.read(0, 12)
        when {
            head.size < 12 -> null
            head.ascii(0, 3) == "ID3" -> id3(source, head)
            head.ascii(0, 4) == "fLaC" -> flac(source, 4)
            head.ascii(0, 4) == "OggS" -> ogg(source)
            head.ascii(4, 4) == "ftyp" -> mp4(source)
            else -> null
        }?.replace("\r\n", "\n")?.replace('\r', '\n')?.trim()?.trim('\u0000')?.takeIf { it.isNotBlank() }
    } catch (e: IndexOutOfBoundsException) {
        null
    }

    // ID3v2 (MP3; some FLAC files carry one in front too)

    private fun id3(source: ByteSource, head: ByteArray): String? {
        val version = head[3].toInt()
        val flags = head[5].toInt()
        val size = syncSafe(head, 6)
        if (version !in 2..4) return null
        if (size > MAX_TAG) return null
        var tag = source.read(10, size)
        val unsynchronised = flags and 0x80 != 0
        if (unsynchronised && version < 4) tag = resynchronise(tag)
        var at = 0
        if (flags and 0x40 != 0 && version > 2) at = if (version == 4) syncSafe(tag, 0) else int32(tag, 0) + 4
        val idLength = if (version == 2) 3 else 4
        val headerLength = if (version == 2) 6 else 10
        var custom: String? = null
        while (at + headerLength <= tag.size && tag[at] != 0.toByte()) {
            val id = tag.ascii(at, idLength)
            val length = when (version) {
                2 -> int24(tag, at + 3)
                3 -> int32(tag, at + 4)
                else -> syncSafe(tag, at + 4)
            }
            val start = at + headerLength
            if (length <= 0 || start + length > tag.size) break
            val frameFlags = if (version == 2) 0 else tag[at + 9].toInt()
            // Compressed or encrypted frames are left alone.
            val packed = if (version == 4) frameFlags and 0x0C != 0 else frameFlags and 0xC0 != 0
            if (!packed && (id == "USLT" || id == "ULT" || id == "TXXX" || id == "TXX")) {
                var body = tag.copyOfRange(start, start + length)
                if (version == 4) {
                    if (frameFlags and 0x01 != 0) body = body.copyOfRange(4, body.size)
                    if (frameFlags and 0x02 != 0 || unsynchronised) body = resynchronise(body)
                }
                val encoding = body[0].toInt()
                val textAt = if (id.startsWith("U")) 4 else 1
                val nameEnd = terminator(body, textAt, encoding)
                val text = text(body, nameEnd + unit(encoding), body.size, encoding)
                if (id.startsWith("U")) {
                    if (text.isNotBlank()) return text
                } else if (MusicKeys.normalize(text(body, textAt, nameEnd, encoding)).uppercase() in LYRIC_COMMENTS) {
                    custom = text
                }
            }
            at = start + length
        }
        // A FLAC file may follow an ID3 tag; its own comments then hold the lyrics.
        if (custom.isNullOrBlank() && source.read(10L + size, 4).let { it.size == 4 && it.ascii(0, 4) == "fLaC" }) return flac(source, 14L + size)
        return custom
    }

    private fun unit(encoding: Int): Int = if (encoding == 1 || encoding == 2) 2 else 1

    /** Where the text starting at [from] ends: its zero (two, aligned, for UTF-16), else the end. */
    private fun terminator(bytes: ByteArray, from: Int, encoding: Int): Int {
        val step = unit(encoding)
        var i = from
        while (i + step <= bytes.size) {
            if (bytes[i] == 0.toByte() && (step == 1 || bytes[i + 1] == 0.toByte())) return i
            i += step
        }
        return bytes.size
    }

    private fun text(bytes: ByteArray, from: Int, to: Int, encoding: Int): String {
        if (from >= to) return ""
        val charset = when (encoding) {
            1 -> Charsets.UTF_16
            2 -> Charsets.UTF_16BE
            3 -> Charsets.UTF_8
            else -> Charsets.ISO_8859_1
        }
        return String(bytes, from, to - from, charset).trimEnd('\u0000')
    }

    private fun resynchronise(bytes: ByteArray): ByteArray {
        val out = ByteArray(bytes.size)
        var n = 0
        var i = 0
        while (i < bytes.size) {
            out[n++] = bytes[i]
            if (bytes[i] == 0xFF.toByte() && i + 1 < bytes.size && bytes[i + 1] == 0.toByte()) i++
            i++
        }
        return out.copyOf(n)
    }

    // FLAC, Ogg Vorbis, Opus: "NAME=value" comments

    private fun flac(source: ByteSource, from: Long): String? {
        var at = from
        repeat(MAX_BLOCKS) {
            val header = source.read(at, 4)
            if (header.size < 4) return null
            val length = int24(header, 1)
            if (header[0].toInt() and 0x7F == 4) return if (length > MAX_TAG) null else comments(source.read(at + 4, length), 0)
            if (header[0].toInt() and 0x80 != 0) return null
            at += 4 + length
        }
        return null
    }

    /** The second packet of an Ogg file holds its comments; it may run over several pages. */
    private fun ogg(source: ByteSource): String? {
        var at = 0L
        var packet = 0
        val out = java.io.ByteArrayOutputStream()
        repeat(MAX_PAGES) {
            val header = source.read(at, 27)
            if (header.size < 27 || header.ascii(0, 4) != "OggS") return null
            val segments = header[26].toInt() and 0xFF
            val table = source.read(at + 27, segments)
            var data = at + 27 + segments
            var pending = 0
            for (segment in table) {
                val length = segment.toInt() and 0xFF
                pending += length
                if (length == 255) continue
                if (packet == 1) out.write(source.read(data, pending))
                data += pending
                pending = 0
                if (packet == 1) return oggComments(out.toByteArray())
                packet++
            }
            if (pending > 0) {
                if (packet == 1) out.write(source.read(data, pending))
                data += pending
            }
            if (out.size() > MAX_TAG) return null
            at = data
        }
        return null
    }

    private fun oggComments(packet: ByteArray): String? = when {
        packet.size > 8 && packet.ascii(0, 8) == "OpusTags" -> comments(packet, 8)
        packet.size > 7 && packet.ascii(1, 6) == "vorbis" -> comments(packet, 7)
        else -> null
    }

    private fun comments(block: ByteArray, from: Int): String? {
        var at = from + 4 + int32le(block, from)
        val count = int32le(block, at)
        at += 4
        var found: String? = null
        for (i in 0 until count) {
            val length = int32le(block, at)
            at += 4
            if (length < 0 || at + length > block.size) return found
            val comment = String(block, at, length, Charsets.UTF_8)
            at += length
            val equals = comment.indexOf('=')
            if (equals <= 0) continue
            val name = comment.substring(0, equals).uppercase()
            if (name !in LYRIC_COMMENTS) continue
            val value = comment.substring(equals + 1)
            // Timed lyrics win over plain ones, whichever comes first.
            if (value.isNotBlank() && (found == null || name == "SYNCEDLYRICS")) found = value
        }
        return found
    }

    // MP4 (M4A): moov > udta > meta > ilst > ©lyr > data

    private fun mp4(source: ByteSource): String? {
        var start = 0L
        var end = Long.MAX_VALUE
        for (name in listOf("moov", "udta", "meta", "ilst", "\u00A9lyr", "data")) {
            val box = box(source, start, end, name) ?: return null
            // "meta" is a full box: four bytes of version and flags before what it holds.
            start = box.first + if (name == "meta" && source.read(box.first + 4, 4).ascii(0, 4) != "hdlr") 4 else 0
            end = box.second
        }
        val length = end - start - 8
        if (length !in 1..MAX_TAG) return null
        return String(source.read(start + 8, length.toInt()), Charsets.UTF_8)
    }

    /** The inside of the first box called [name] between [from] and [to]: its start and end. */
    private fun box(source: ByteSource, from: Long, to: Long, name: String): Pair<Long, Long>? {
        var at = from
        repeat(MAX_BOXES) {
            if (at + 8 > to) return null
            val header = source.read(at, 16)
            if (header.size < 8) return null
            var size = int32(header, 0).toLong() and 0xFFFFFFFFL
            var inside = at + 8
            if (size == 1L && header.size == 16) {
                size = (int32(header, 8).toLong() shl 32) or (int32(header, 12).toLong() and 0xFFFFFFFFL)
                inside = at + 16
            }
            val end = if (size == 0L) to else at + size
            if (end < inside) return null
            if (String(header, 4, 4, Charsets.ISO_8859_1) == name) return inside to minOf(end, to)
            at = end
        }
        return null
    }

    private fun ByteArray.ascii(from: Int, length: Int): String =
        if (from + length > size) "" else String(this, from, length, Charsets.ISO_8859_1)

    private fun u8(b: ByteArray, i: Int): Int = b[i].toInt() and 0xFF
    private fun syncSafe(b: ByteArray, i: Int): Int = (u8(b, i) shl 21) or (u8(b, i + 1) shl 14) or (u8(b, i + 2) shl 7) or u8(b, i + 3)
    private fun int24(b: ByteArray, i: Int): Int = (u8(b, i) shl 16) or (u8(b, i + 1) shl 8) or u8(b, i + 2)
    private fun int32(b: ByteArray, i: Int): Int = (u8(b, i) shl 24) or int24(b, i + 1)
    private fun int32le(b: ByteArray, i: Int): Int = u8(b, i) or (u8(b, i + 1) shl 8) or (u8(b, i + 2) shl 16) or (u8(b, i + 3) shl 24)

    private val LYRIC_COMMENTS = setOf("LYRICS", "UNSYNCEDLYRICS", "SYNCEDLYRICS", "UNSYNCED LYRICS")

    /** Tags larger than this (huge pictures) aren't read into memory. */
    private const val MAX_TAG = 16 * 1024 * 1024
    private const val MAX_BLOCKS = 128
    private const val MAX_PAGES = 400
    private const val MAX_BOXES = 4_000
}
