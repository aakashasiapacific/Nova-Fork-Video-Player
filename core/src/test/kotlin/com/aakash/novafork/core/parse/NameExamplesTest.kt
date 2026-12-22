package com.aakash.novafork.core.parse

import org.junit.Assert.assertEquals
import org.junit.Test

/** The File Names help page tells the truth: each example is read as the page says. */
class NameExamplesTest {
    @Test
    fun everyExampleIsReadAsShown() {
        val wrong = NameExamples.groups.flatMap { it.examples }.mapNotNull { example ->
            // The parser takes the nearest folder first.
            val read = NameParser.parse(example.fileName, example.folders.asReversed())
            if (read == example.reads) null else "${example.path}\n  page: ${example.reads}\n  app:  $read"
        }
        assertEquals("", wrong.joinToString("\n"))
    }
}
