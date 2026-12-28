package com.aakash.novafork.data

import java.io.File
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Test

class PlainMessageTest {
    @Test
    fun `an error without words of its own never shows its class name`() {
        assertEquals("Couldn't read it", IllegalStateException().plainMessage("Couldn't read it"))
        assertEquals("Couldn't read it", IOException(" ").plainMessage("Couldn't read it"))
        assertEquals("Couldn't read it", IOException(IllegalStateException()).plainMessage("Couldn't read it"))
        assertEquals("Disk full", IOException(IOException("Disk full")).plainMessage("Couldn't read it"))
        assertEquals("No route", IOException("No route", IOException("x")).plainMessage("Couldn't read it"))
    }

    /** Only logs may name a class: a new message to the owner must not. */
    @Test
    fun `no message for the screen is made from a class name`() {
        val root = File("src/main/java")
        val shown = root.walkTopDown().filter { it.extension == "kt" }.flatMap { file ->
            file.readLines().filter { "javaClass.simpleName" in it }.map { "${file.name}: ${it.trim()}" }
        }.filterNot { line ->
            line.substringBefore(':') in LOG_ONLY || LOG_CALLS.any { it in line }
        }.toList()
        assertEquals(emptyList<String>(), shown)
    }

    private companion object {
        val LOG_ONLY = setOf("CrashReporter.kt", "MediaServerSupport.kt")
        val LOG_CALLS = listOf("Log.", "CrashReporter.log", "Diagnostics.record")
    }
}
