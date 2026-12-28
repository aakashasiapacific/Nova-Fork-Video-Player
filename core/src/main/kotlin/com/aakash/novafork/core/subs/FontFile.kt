package com.aakash.novafork.core.subs

/** What a TrueType or OpenType font file says about itself. */
class FontFile private constructor(
    val family: String,
    private val covered: List<IntRange>,
) {
    /** Whether nearly all of [letters] are in the font: a line with holes in it is worse than another font. */
    fun covers(letters: Set<Int>): Boolean {
        if (letters.isEmpty()) return true
        val missing = letters.count { letter -> covered.none { letter in it } }
        return missing * 20 <= letters.size
    }

    companion object {
        /** Reads a font file (the first font of a collection), or null when it is not one libVLC can use. */
        fun read(bytes: ByteArray): FontFile? = try {
            Reader(bytes).read()
        } catch (e: IndexOutOfBoundsException) {
            null
        }
    }

    private class Reader(private val bytes: ByteArray) {
        fun u8(at: Int): Int = bytes[at].toInt() and 0xFF
        fun u16(at: Int): Int = (u8(at) shl 8) or u8(at + 1)
        fun u32(at: Int): Int = (u16(at) shl 16) or u16(at + 2)

        fun read(): FontFile? {
            val start = if (u32(0) == TTCF) u32(12) else 0
            if (u32(start) !in KINDS) return null
            val tables = (0 until u16(start + 4)).associate { index ->
                val record = start + 12 + index * 16
                val from = u32(record + 8)
                // A download cut short, say: the names may be there, the letters are not.
                if (from < 0 || from.toLong() + (u32(record + 12).toLong() and 0xFFFFFFFFL) > bytes.size) return null
                u32(record) to from
            }
            val family = family(tables[NAME] ?: return null) ?: return null
            return FontFile(family, covered(tables[CMAP] ?: return null))
        }

        /** The family name (id 1), in English where there is one. */
        private fun family(table: Int): String? {
            val texts = table + u16(table + 4)
            return (0 until u16(table + 2)).mapNotNull { index ->
                val record = table + 6 + index * 12
                if (u16(record + 6) != 1) return@mapNotNull null
                val platform = u16(record)
                val charset = if (platform == 1) Charsets.ISO_8859_1 else Charsets.UTF_16BE
                val length = u16(record + 8)
                val from = texts + u16(record + 10)
                if (from + length > bytes.size) return@mapNotNull null
                val name = String(bytes, from, length, charset).trim()
                val order = if (platform == 3 && u16(record + 4) == ENGLISH) 0 else if (platform == 1) 2 else 1
                if (name.isEmpty()) null else order to name
            }.minByOrNull { it.first }?.second
        }

        private fun covered(table: Int): List<IntRange> {
            val ranges = ArrayList<IntRange>()
            val offsets = (0 until u16(table + 2)).map { table + u32(table + 4 + it * 8 + 4) }.distinct()
            for (offset in offsets) {
                when (u16(offset)) {
                    4 -> {
                        val segments = u16(offset + 6) / 2
                        for (index in 0 until segments) {
                            val end = u16(offset + 14 + index * 2)
                            val from = u16(offset + 16 + segments * 2 + index * 2)
                            if (from in 1..end && from != 0xFFFF) ranges += from..end
                        }
                    }
                    12 -> repeat(u32(offset + 12).coerceIn(0, MOST_GROUPS)) { index ->
                        val group = offset + 16 + index * 12
                        ranges += u32(group)..u32(group + 4)
                    }
                }
            }
            return ranges
        }
    }
}

private const val TTCF = 0x74746366
private const val NAME = 0x6E616D65
private const val CMAP = 0x636D6170
private const val ENGLISH = 0x409
private const val MOST_GROUPS = 100_000

/** TrueType, Apple's TrueType and OpenType with PostScript outlines. */
private val KINDS = setOf(0x00010000, 0x74727565, 0x4F54544F)
