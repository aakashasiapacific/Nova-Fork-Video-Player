package com.aakash.novafork.player

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.aakash.novafork.FakePlayer
import com.aakash.novafork.ui.adaptive.DeviceLayout
import com.aakash.novafork.ui.model.NoOpPlayerActions
import com.aakash.novafork.ui.player.PlayerScreen
import com.aakash.novafork.ui.theme.NovaPlayerTheme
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
        compose.onNodeWithContentDescription("Sleep timer").performClick()
        compose.mainClock.advanceTimeBy(6_000)
        // Open: the menu keeps the controls up.
        compose.onAllNodesWithContentDescription("Sleep timer").assertCountEquals(1)
        compose.onNodeWithText("30 Minutes").performClick()
        compose.mainClock.advanceTimeBy(6_000)
        compose.onAllNodesWithContentDescription("Sleep timer").assertCountEquals(0)
    }
}
