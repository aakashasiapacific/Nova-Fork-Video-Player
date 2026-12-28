package com.aakash.novafork.ui.player

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.unit.dp
import com.aakash.novafork.data.AspectMode
import com.aakash.novafork.ui.model.PlayerActions
import com.aakash.novafork.ui.model.PlayerUiState
import kotlin.math.abs
import kotlin.math.min

/** Pointers that go down this close to the top or bottom edge are the system's (shade, home), not ours. */
private val SystemGestureEdge = 48.dp

/** A drag across the full width seeks at most this far, so long films stay precise. */
private const val MAX_SCRUB_SPAN_MS = 600_000L

/**
 * Full-screen touch layer under the controls.
 *
 * Unlocked: tap, double tap ([onDoubleTap] with the third of the screen it hit), horizontal drag
 * scrubs. A drag down pulls the video down to close the player ([onPullDown] with each move,
 * [onPullDownEnd] with the release speed and the height, the speed null when the system or a
 * second finger took the drag away), as iOS's player closes; other vertical
 * drags do nothing: brightness and volume are the phone's own (the volume keys show the player's
 * indicator, see PlayerController.onVolumeKey).
 * Locked: only [onLockedTap].
 */
@Composable
internal fun PlayerGestureLayer(
    state: PlayerUiState,
    actions: PlayerActions,
    onTap: (TapZone) -> Unit,
    onDoubleTap: (TapZone) -> Unit,
    onLockedTap: () -> Unit,
    modifier: Modifier = Modifier,
    onPullDown: (dy: Float) -> Unit = {},
    onPullDownEnd: (velocity: Float?, height: Float) -> Unit = { _, _ -> },
) {
    // Gesture coroutines outlive recompositions (state changes every 250 ms); read the latest through these.
    val currentState by rememberUpdatedState(state)
    val currentPosition by rememberUpdatedState(LocalPlayerPosition.current)
    val currentActions by rememberUpdatedState(actions)
    val currentOnTap by rememberUpdatedState(onTap)
    val currentOnDoubleTap by rememberUpdatedState(onDoubleTap)
    val currentOnLockedTap by rememberUpdatedState(onLockedTap)
    val currentOnPullDown by rememberUpdatedState(onPullDown)
    val currentOnPullDownEnd by rememberUpdatedState(onPullDownEnd)
    val locked = state.locked
    // Playing at 2× under a held finger.
    val boosted = remember { BooleanArray(1) }
    // Two fingers were down in this touch: a pinch, whatever one of them had begun.
    val pinched = remember { BooleanArray(1) }
    fun release() {
        if (!boosted[0]) return
        boosted[0] = false
        currentActions.holdSpeed(false)
    }
    // Pop-Up Play takes this layer away under the finger: 2× must not stay on.
    DisposableEffect(Unit) { onDispose { release() } }

    Box(
        modifier
            .fillMaxSize()
            .pointerInput(locked) {
                if (locked) {
                    detectTapGestures(onTap = { currentOnLockedTap() })
                } else {
                    detectTapGestures(
                        // Holding anywhere plays at 2× until the finger lifts (owner).
                        onPress = {
                            try {
                                tryAwaitRelease()
                            } finally {
                                release()
                            }
                        },
                        onLongPress = {
                            if (currentState.isPlaying) {
                                boosted[0] = true
                                currentActions.holdSpeed(true)
                            }
                        },
                        onDoubleTap = { offset -> currentOnDoubleTap(tapZone(offset.x, size.width.toFloat(), currentState.doubleTapZone)) },
                        onTap = { offset -> currentOnTap(tapZone(offset.x, size.width.toFloat(), currentState.doubleTapZone)) },
                    )
                }
            }
            .pointerInput(locked) {
                if (!locked) {
                    detectPlayerDrags(
                        state = { currentState },
                        position = { currentPosition() },
                        actions = { currentActions },
                        holding = { boosted[0] },
                        pinched = { pinched[0] },
                        onPullDown = { currentOnPullDown(it) },
                        onPullDownEnd = { velocity, height -> currentOnPullDownEnd(velocity, height) },
                    )
                }
            }
            .pointerInput(locked) {
                if (!locked) detectPinchZoom(actions = { currentActions }, onPinching = { pinched[0] = it })
            },
    )
}

/**
 * Two fingers spread to fill the screen (cropping the edges) or pinch in to fit the whole picture,
 * as Samsung's and Apple's players do; the player names the new fit.
 */
private suspend fun PointerInputScope.detectPinchZoom(actions: () -> PlayerActions, onPinching: (Boolean) -> Unit) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false)
        onPinching(false)
        var startSpan = 0f
        var decided = false
        do {
            val event = awaitPointerEvent()
            val pressed = event.changes.filter { it.pressed }
            if (pressed.size >= 2) {
                onPinching(true)
                val span = (pressed[0].position - pressed[1].position).getDistance()
                if (startSpan == 0f) {
                    startSpan = span
                } else if (!decided) {
                    when {
                        span / startSpan > PINCH_OUT -> {
                            actions().setAspect(AspectMode.FIT_SCREEN)
                            decided = true
                        }
                        span / startSpan < PINCH_IN -> {
                            actions().setAspect(AspectMode.BEST_FIT)
                            decided = true
                        }
                    }
                }
                // Two fingers are a pinch, never a scrub or a tap.
                event.changes.forEach { it.consume() }
            }
        } while (event.changes.any { it.pressed })
    }
}

private const val PINCH_OUT = 1.15f
private const val PINCH_IN = 0.87f

/** Reports whether any pointer is down anywhere below this node, without consuming anything. */
internal fun Modifier.observeTouches(onTouchingChanged: (Boolean) -> Unit): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            onTouchingChanged(event.changes.any { it.pressed })
        }
    }
}

/**
 * A mouse's wheel (DeX, a tablet's mouse): up and down change the volume; a sideways wheel, one
 * turned with Shift, or one turned over the seek bar ([seekBarHeight] from the bottom) seeks a step
 * at a time. What a list under the pointer has scrolled with is left alone.
 */
@Composable
internal fun Modifier.playerWheel(enabled: Boolean, seekBarHeight: () -> Int, onVolume: (up: Boolean) -> Unit, onSeek: (forward: Boolean) -> Unit): Modifier {
    val volume by rememberUpdatedState(onVolume)
    val seek by rememberUpdatedState(onSeek)
    if (!enabled) return this
    return pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent()
                if (event.type != PointerEventType.Scroll) continue
                val change = event.changes.firstOrNull { !it.isConsumed } ?: continue
                val by = change.scrollDelta
                val overBar = seekBarHeight() > 0 && change.position.y > size.height - seekBarHeight()
                when {
                    by.x != 0f && abs(by.x) > abs(by.y) -> seek(by.x > 0f)
                    by.y == 0f -> continue
                    event.keyboardModifiers.isShiftPressed || overBar -> seek(by.y < 0f)
                    else -> volume(by.y < 0f)
                }
                change.consume()
            }
        }
    }
}

private fun tapZone(x: Float, width: Float, side: Float): TapZone = when {
    x < width * side -> TapZone.LEFT
    x > width * (1f - side) -> TapZone.RIGHT
    else -> TapZone.CENTER
}

private suspend fun PointerInputScope.detectPlayerDrags(
    state: () -> PlayerUiState,
    position: () -> Long,
    actions: () -> PlayerActions,
    holding: () -> Boolean,
    pinched: () -> Boolean,
    onPullDown: (Float) -> Unit,
    onPullDownEnd: (velocity: Float?, height: Float) -> Unit,
) {
    val edge = SystemGestureEdge.toPx()
    awaitEachGesture {
        // The tap detector consumes downs, so this one must look at consumed downs too.
        val down = awaitFirstDown(requireUnconsumed = false)
        val height = size.height.toFloat()
        if (down.position.y < edge || down.position.y > height - edge) return@awaitEachGesture

        var overSlop = Offset.Zero
        val start = awaitTouchSlopOrCancellation(down.id) { change, slop ->
            // Consuming marks the slop as reached and cancels the pending tap.
            change.consume()
            overSlop = slop
        } ?: return@awaitEachGesture

        val moved = start.position - down.position
        if (holding()) {
            // A thumb held down for 2× drifts: that is no scrub, and must not close the player.
            drag(start.id) { it.consume() }
        } else if (abs(moved.x) > abs(moved.y)) {
            scrub(start, overSlop.x, state(), position(), actions, pinched)
        } else if (moved.y > 0f) {
            // Down: the video follows the finger, to close the player.
            val tracker = VelocityTracker()
            tracker.addPosition(start.uptimeMillis, start.position)
            var lifted = false
            try {
                onPullDown(overSlop.y)
                lifted = drag(start.id) { change ->
                    tracker.addPosition(change.uptimeMillis, change.position)
                    onPullDown(change.positionChange().y)
                    change.consume()
                }
            } finally {
                onPullDownEnd(if (lifted && !pinched()) tracker.calculateVelocity().y else null, height)
            }
        } else {
            // Swallowed, so a vertical swipe is not read as a tap either.
            drag(start.id) { it.consume() }
        }
    }
}

private suspend fun AwaitPointerEventScope.scrub(
    start: PointerInputChange,
    initialDx: Float,
    state: PlayerUiState,
    startMs: Long,
    actions: () -> PlayerActions,
    pinched: () -> Boolean,
) {
    val duration = state.durationMs
    if (!state.seekable || duration <= 0L) {
        drag(start.id) { it.consume() }
        return
    }
    val msPerPx = min(duration, MAX_SCRUB_SPAN_MS).toFloat() / size.width.coerceAtLeast(1)
    var dx = initialDx
    fun target(): Long = (startMs + dx * msPerPx).toLong().coerceIn(0L, duration)

    var committed = false
    try {
        actions().scrub(target(), false)
        val lifted = drag(start.id) { change ->
            dx += change.positionChange().x
            change.consume()
            actions().scrub(target(), false)
        }
        if (lifted && !pinched()) {
            actions().scrub(target(), true)
            committed = true
        }
    } finally {
        // Cancelled mid-drag (the system's back swipe, a second finger, lock, PiP): drop the preview instead of seeking.
        if (!committed) actions().endGesture()
    }
}
