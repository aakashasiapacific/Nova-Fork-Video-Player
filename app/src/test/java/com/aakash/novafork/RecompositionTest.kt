package com.aakash.novafork

import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Recomposer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ApplicationProvider
import com.aakash.novafork.ui.model.AppUiState
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** How often a page is composed again while something moves every frame: not once for each frame. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-420dpi")
class RecompositionTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Before
    fun installImages() = FakeImages.install(ApplicationProvider.getApplicationContext())

    @After
    fun resetImages() = FakeImages.reset()

    private lateinit var view: View

    private fun show(state: AppUiState) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            view = LocalView.current
            AppUnderTest(state) {}
        }
        repeat(6) {
            compose.mainClock.advanceTimeBy(200)
            compose.waitForIdle()
        }
    }

    private fun compositions(): Long = Recomposer.runningRecomposers.value.sumOf { it.changeCount }

    private fun during(frames: Int, step: (Int) -> Unit): Long {
        val before = compositions()
        repeat(frames) { n ->
            step(n)
            compose.mainClock.advanceTimeByFrame()
        }
        return compositions() - before
    }

    @Test
    fun theKeyboardSlidingUpDoesNotRebuildSearch() {
        show(FakeScreens.search(""))
        val count = during(30) { n ->
            val insets = WindowInsetsCompat.Builder().setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, (n + 1) * 25)).build()
            compose.runOnUiThread { ViewCompat.dispatchApplyWindowInsets(view, insets) }
        }
        assertTrue("$count compositions in 30 frames", count <= 6)
    }

    @Test
    fun aFingerMovingOnHomeDoesNotRebuildIt() {
        show(FakeScreens.home())
        compose.onRoot().performTouchInput { down(Offset(300f, 1_800f)) }
        compose.mainClock.advanceTimeBy(100)
        // Shorter than a long press, which opens the card's menu.
        val count = during(10) { compose.onRoot().performTouchInput { moveBy(Offset(0.2f, 0f)) } }
        compose.onRoot().performTouchInput { up() }
        assertTrue("$count compositions in 10 frames", count <= 3)
    }
}
