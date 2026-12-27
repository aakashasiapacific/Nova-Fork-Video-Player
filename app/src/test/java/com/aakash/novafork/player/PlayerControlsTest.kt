package com.aakash.novafork.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.aakash.novafork.FakePlayer
import com.aakash.novafork.ui.adaptive.DeviceLayout
import com.aakash.novafork.ui.model.NoOpPlayerActions
import com.aakash.novafork.ui.model.PlayerActions
import com.aakash.novafork.ui.model.PlayerButton
import com.aakash.novafork.ui.player.PlayerScreen
import com.aakash.novafork.ui.theme.NovaPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w891dp-h411dp-land-420dpi")
class PlayerControlsTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `the controls hide again after the sleep timer's menu was used`() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            NovaPlayerTheme {
                PlayerScreen(
                    state = FakePlayer.paused().copy(isPlaying = true),
                    actions = remember { NoOpPlayerActions() },
                    layout = DeviceLayout.PHONE,
                ) { Box(Modifier) }
            }
        }
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithContentDescription("Sleep Timer").performClick()
        compose.mainClock.advanceTimeBy(6_000)
        // Open: the menu keeps the controls up.
        compose.onAllNodesWithContentDescription("Sleep Timer").assertCountEquals(1)
        compose.onNodeWithText("30 Minutes").performClick()
        compose.mainClock.advanceTimeBy(6_000)
        compose.onAllNodesWithContentDescription("Sleep Timer").assertCountEquals(0)
    }

    /** What the gestures asked the player to do. */
    private class Asked : PlayerActions by NoOpPlayerActions() {
        val seeks = mutableListOf<Long>()
        val steps = mutableListOf<Long>()
        val held = mutableListOf<Boolean>()
        var ended = 0
        override fun scrub(targetMs: Long, commit: Boolean) {
            if (commit) seeks += targetMs
        }
        override fun seekBy(deltaMs: Long) {
            steps += deltaMs
        }
        override fun endGesture() {
            ended++
        }
        override fun holdSpeed(on: Boolean) {
            held += on
        }
    }

    private var closed = 0
    private val shown = mutableStateOf(FakePlayer.paused().copy(isPlaying = true))

    private fun show(layout: DeviceLayout = DeviceLayout.PHONE): Asked {
        val asked = Asked()
        compose.mainClock.autoAdvance = false
        compose.setContent {
            NovaPlayerTheme {
                BackHandler { closed++ }
                PlayerScreen(state = shown.value, actions = asked, layout = layout) { Box(Modifier) }
            }
        }
        compose.mainClock.advanceTimeBy(500)
        return asked
    }

    /** Beside the buttons, above the seek bar. */
    private fun TouchInjectionScope.free() = Offset(width * 0.25f, height * 0.4f)

    @Test
    fun `a sideways drag seeks when the finger lifts`() {
        val asked = show()
        compose.onRoot().performTouchInput { down(free()); repeat(5) { moveBy(Offset(60f, 0f)) }; up() }
        assertEquals(1, asked.seeks.size)
    }

    @Test
    fun `a drag the system takes for its back swipe does not seek`() {
        val asked = show()
        compose.onRoot().performTouchInput { down(Offset(2f, height * 0.4f)); repeat(5) { moveBy(Offset(60f, 0f)) }; cancel() }
        assertEquals(emptyList<Long>(), asked.seeks)
        assertEquals(1, asked.ended)
    }

    @Test
    fun `a second finger turns a drag into a pinch without seeking`() {
        val asked = show()
        compose.onRoot().performTouchInput {
            down(0, free())
            repeat(3) { moveBy(0, Offset(40f, 0f)) }
            down(1, free() + Offset(300f, 0f))
            moveBy(1, Offset(40f, 0f))
            up(1)
            up(0)
        }
        assertEquals(emptyList<Long>(), asked.seeks)
    }

    @Test
    fun `a pull down closes the player only when the finger lifts`() {
        show()
        compose.onRoot().performTouchInput { down(free()); repeat(8) { moveBy(Offset(0f, 60f)) }; cancel() }
        compose.mainClock.advanceTimeBy(2_000)
        assertEquals(0, closed)
        compose.onRoot().performTouchInput { down(free()); repeat(8) { moveBy(Offset(0f, 60f)) }; up() }
        compose.mainClock.advanceTimeBy(2_000)
        assertEquals(1, closed)
    }

    @Test
    fun `a thumb drifting while it holds 2x neither seeks nor closes`() {
        val asked = show()
        compose.onRoot().performTouchInput { down(free()) }
        compose.mainClock.advanceTimeBy(1_000)
        compose.onRoot().performTouchInput { repeat(4) { moveBy(Offset(30f, 0f)) }; up() }
        compose.mainClock.advanceTimeBy(500)
        assertEquals(listOf(true, false), asked.held)
        assertEquals(emptyList<Long>(), asked.seeks)

        compose.onRoot().performTouchInput { down(free()) }
        compose.mainClock.advanceTimeBy(1_000)
        compose.onRoot().performTouchInput { repeat(8) { moveBy(Offset(0f, 60f)) }; up() }
        compose.mainClock.advanceTimeBy(2_000)
        assertEquals(0, closed)
    }

    @Test
    fun `2x under a held finger ends as Pop-Up Play takes the video`() {
        val asked = show()
        compose.onRoot().performTouchInput { down(free()) }
        compose.mainClock.advanceTimeBy(1_000)
        assertEquals(listOf(true), asked.held)
        // The finger is still down: the controls go from under it.
        shown.value = shown.value.copy(inPictureInPicture = true)
        // With the clock held by hand a change of state has to be handed over by hand too, or nothing is redrawn.
        Snapshot.sendApplyNotifications()
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        assertEquals(listOf(true, false), asked.held)
    }

    @Test
    fun `the seek bar let go of by Pop-Up Play ends its preview`() {
        val asked = show()
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))
            .performTouchInput { down(center); repeat(5) { moveBy(Offset(30f, 0f)) } }
        shown.value = shown.value.copy(inPictureInPicture = true)
        compose.mainClock.advanceTimeBy(500)
        assertEquals(emptyList<Long>(), asked.seeks)
        assertEquals(1, asked.ended)
    }

    @Test
    fun `every tap of a quick series on one side is a step`() {
        val asked = show()
        compose.onRoot().performTouchInput { doubleClick(Offset(width * 0.95f, height * 0.4f)) }
        compose.mainClock.advanceTimeBy(100)
        compose.onRoot().performTouchInput { doubleClick(Offset(width * 0.95f, height * 0.4f)) }
        compose.mainClock.advanceTimeBy(1_000)
        // Four taps: the pair that starts it, and one step for each after it.
        assertEquals(List(3) { shown.value.seekStepMs }, asked.steps)
    }

    @Test
    fun `the speed button names the speed that plays`() {
        shown.value = shown.value.copy(rate = 1.25f)
        show()
        compose.onNodeWithText("1.25x").assertExists()
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-320dpi")
    fun `a tablet has Capture too, unless it is switched off`() {
        show(DeviceLayout.TABLET_EXPANDED)
        compose.onNodeWithContentDescription("Capture").assertExists()
        shown.value = shown.value.copy(hiddenButtons = setOf(PlayerButton.CAPTURE.key))
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithContentDescription("Capture").assertDoesNotExist()
    }
}
