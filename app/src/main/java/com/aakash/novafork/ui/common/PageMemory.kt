package com.aakash.novafork.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.SaveableStateHolder
import com.aakash.novafork.ui.model.Route

/**
 * Which pages keep their place (scroll position and the like): the tabs' first pages always, any
 * other only while it is on the back stack. A closed page is forgotten ([forget]), so opening it
 * again starts at its top. Pages are named by their key in the shell's [SaveableStateHolder].
 */
internal class PageMemory(private val roots: Set<String>, private val forget: (String) -> Unit) {
    private class Entry(val depth: Int, val page: String)

    private val stack = ArrayList<Entry>()

    /** Pages on screen now, one going out included: forgotten once they have left. */
    private val shown = HashSet<String>()

    private fun keeps(page: String): Boolean = page in roots || stack.any { it.page == page }

    /** [page] is now on top, [depth] pages deep, with [previous] under it. */
    fun follow(page: String, depth: Int, previous: String?) {
        val before = stack.map { it.page }
        stack.removeAll { it.depth >= if (previous != null) depth - 1 else depth }
        if (previous != null) stack += Entry(depth - 1, previous)
        stack += Entry(depth, page)
        before.distinct().filter { !keeps(it) && it !in shown }.forEach(forget)
    }

    fun onShown(page: String) {
        shown += page
    }

    fun onGone(page: String) {
        shown -= page
        if (!keeps(page)) forget(page)
    }
}

/** The shell's [PageMemory] for [pages], told which page is on top. */
@Composable
internal fun rememberPageMemory(pages: SaveableStateHolder, page: String, depth: Int, previous: String?): PageMemory {
    val memory = remember(pages) { PageMemory(TabRoots, pages::removeState) }
    SideEffect { memory.follow(page, depth, previous) }
    return memory
}

/** Goes around a page's content, to know when it is on screen. */
@Composable
internal fun PageMemory.Shown(page: String) {
    DisposableEffect(this, page) {
        onShown(page)
        onDispose { onGone(page) }
    }
}

private val TabRoots = listOf(Route.Home, Route.Audio, Route.Settings, Route.Search).map { it.toString() }.toSet()
