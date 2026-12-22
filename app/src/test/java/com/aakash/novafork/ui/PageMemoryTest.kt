package com.aakash.novafork.ui

import com.aakash.novafork.ui.common.PageMemory
import org.junit.Assert.assertEquals
import org.junit.Test

/** A page keeps its place while it is on the back stack, a tab's first page always, a closed one not. */
class PageMemoryTest {
    private val forgotten = ArrayList<String>()
    private val memory = PageMemory(setOf("Home", "Audio")) { forgotten += it }

    @Test
    fun aClosedPageIsForgottenOnceItHasLeftTheScreen() {
        memory.follow("Home", 1, null)
        memory.follow("Library", 2, "Home")
        memory.onShown("Library")
        memory.follow("Movie", 3, "Library")
        memory.onShown("Movie")
        memory.onGone("Library")
        assertEquals("still under the movie", emptyList<String>(), forgotten)

        memory.follow("Library", 2, "Home")
        assertEquals("still sliding out", emptyList<String>(), forgotten)
        memory.onShown("Library")
        memory.onGone("Movie")
        assertEquals(listOf("Movie"), forgotten)
    }

    @Test
    fun aPageOpenedAgainWhileItSlidesOutIsKept() {
        memory.follow("Home", 1, null)
        memory.follow("Movie", 2, "Home")
        memory.onShown("Movie")
        memory.follow("Home", 1, null)
        memory.follow("Movie", 2, "Home")
        memory.onGone("Movie")
        assertEquals(emptyList<String>(), forgotten)
    }

    @Test
    fun anotherTabKeepsTheTabsFirstPagesAndDropsWhatWasOpenOverThem() {
        memory.follow("Home", 1, null)
        memory.follow("Library", 2, "Home")
        memory.follow("Movie", 3, "Library")
        memory.onShown("Movie")
        memory.follow("Audio", 2, "Home")
        assertEquals(listOf("Library"), forgotten)
        memory.onGone("Movie")
        assertEquals(listOf("Library", "Movie"), forgotten)
        memory.follow("Home", 1, null)
        memory.onGone("Audio")
        assertEquals(listOf("Library", "Movie"), forgotten)
    }
}
