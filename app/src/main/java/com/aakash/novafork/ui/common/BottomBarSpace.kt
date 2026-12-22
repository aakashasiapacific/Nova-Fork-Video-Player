package com.aakash.novafork.ui.common

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/**
 * How much of the bottom of the screen the phone's floating tab bar covers (bar, its margins and
 * the system navigation bar). Pages scroll on behind it, as on iOS; scrolling lists add this to
 * their bottom padding so their last item can still scroll clear of it. 0 on tablets.
 */
val LocalBottomBarSpace = staticCompositionLocalOf { 0.dp }

/**
 * How much of the bottom of the screen the keyboard covers right now, on a page that is typed in
 * (Search); null elsewhere. A function, to be called while laying out or drawing: the keyboard
 * moves every frame as it slides, and reading it there moves the list's end without building the
 * page again each time.
 */
val LocalKeyboardSpace = staticCompositionLocalOf<(() -> Dp)?> { null }

/** A page's list padding, its end clear of the bars or, while typing, of the keyboard. */
@Composable
fun listPadding(start: Dp, end: Dp, top: Dp, gap: Dp = EndOfListGap): PaddingValues {
    val bars = LocalBottomBarSpace.current
    val keyboard = LocalKeyboardSpace.current
    return remember(start, end, top, gap, bars, keyboard) {
        if (keyboard == null) {
            PaddingValues(start = start, end = end, top = top, bottom = gap + bars)
        } else {
            KeyboardPadding(PaddingValues(start = start, end = end, top = top)) { gap + maxOf(keyboard(), bars) }
        }
    }
}

/** [base] with a bottom that is asked for each time the list is laid out. */
private class KeyboardPadding(private val base: PaddingValues, private val bottom: () -> Dp) : PaddingValues {
    override fun calculateLeftPadding(layoutDirection: LayoutDirection): Dp = base.calculateLeftPadding(layoutDirection)
    override fun calculateTopPadding(): Dp = base.calculateTopPadding()
    override fun calculateRightPadding(layoutDirection: LayoutDirection): Dp = base.calculateRightPadding(layoutDirection)
    override fun calculateBottomPadding(): Dp = bottom()
}

/**
 * The little room a page's list leaves after its last item, above the bars (owner: no empty
 * space at the end of pages).
 */
val EndOfListGap = 8.dp
