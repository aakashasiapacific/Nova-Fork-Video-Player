package com.aakash.novafork.core.parse

import org.junit.Assert.assertEquals
import org.junit.Test

/** Hundreds of names as files are really called (test resource real-names.txt), all read in one go. */
class RealNamesTest {
    @Test
    fun everyNameIsReadAsListed() {
        val lines = requireNotNull(javaClass.getResource("/real-names.txt")).readText().lines()
            .filter { it.isNotBlank() && !it.startsWith("# ") }
        val wrong = lines.mapNotNull { line ->
            val (path, expected) = line.split(" => ")
            val parts = path.split("//")
            val read = describe(NameParser.parse(parts.last(), parts.dropLast(1).reversed()))
            if (read == expected) null else "$path\n  read     $read\n  expected $expected"
        }
        assertEquals("", wrong.joinToString("\n"))
    }

    private fun describe(name: ParsedName): String {
        val parts = mutableListOf(name.kind.name.take(1), name.title, name.year?.toString().orEmpty())
        if (name.kind == ParsedKind.EPISODE) {
            parts += name.season?.toString().orEmpty()
            parts += name.episode?.toString().orEmpty() + (name.episodeEnd?.let { "-$it" } ?: "")
            name.airDate?.let { parts += it }
        }
        return parts.joinToString("|")
    }
}
