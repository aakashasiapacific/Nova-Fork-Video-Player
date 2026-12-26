package com.aakash.novafork.ui.common

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.drawable.BitmapDrawable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.test.core.app.ApplicationProvider
import coil.ImageLoader
import coil.annotation.ExperimentalCoilApi
import coil.test.FakeImageLoaderEngine
import com.aakash.novafork.data.HeroStyle
import com.aakash.novafork.ui.model.Artwork
import com.aakash.novafork.ui.model.HeroTarget
import com.aakash.novafork.ui.model.HeroUi
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Which picture a hero shows, and that its colour is taken from the part of it that shows. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@OptIn(ExperimentalCoilApi::class)
class OpeningPicturesTest {
    private val app: Application = ApplicationProvider.getApplicationContext()

    private val art = Artwork(
        posterUrl = "https://art/poster.jpg",
        backdropUrl = "https://art/backdrop.jpg",
        tallUrl = "https://art/tall.jpg",
    )

    @Test
    fun `an upright hero shows the portrait key art, a wide one the backdrop`() {
        assertEquals("https://art/tall.jpg", heroPictures(art, wide = false).first())
        assertEquals("https://art/backdrop.jpg", heroPictures(art, wide = true).first())
        assertEquals("https://art/backdrop.jpg", heroPictures(art.copy(tallUrl = null), wide = false).first())
    }

    /** A 2:3 picture: blue where the hero cuts it off, red below that. */
    private fun loader(url: String): ImageLoader {
        val bitmap = Bitmap.createBitmap(24, 36, Bitmap.Config.ARGB_8888)
        for (y in 0 until 36) for (x in 0 until 24) bitmap.setPixel(x, y, if (y < 27) AndroidColor.BLUE else AndroidColor.RED)
        val engine = FakeImageLoaderEngine.Builder().intercept(url, BitmapDrawable(app.resources, bitmap)).build()
        return ImageLoader.Builder(app).components { add(engine) }.build()
    }

    @Test
    fun `the page takes its colour from the foot that shows, not from what the hero cuts off`() = runBlocking {
        val url = "https://art/two-colours.jpg"
        assertNull(ArtTints.of(url, UPRIGHT_HERO))
        val shown = ArtTints.find(app, loader(url), url, UPRIGHT_HERO) ?: Color.White
        assertTrue("blue foot, got $shown", shown.blue > shown.red)
        val whole = ArtTints.find(app, loader(url), url, 1f) ?: Color.White
        assertTrue("red foot, got $whole", whole.red > whole.blue)
        // Known from now on, for the next page that opens on it.
        assertEquals(shown, ArtTints.of(url, UPRIGHT_HERO))
    }

    @Test
    fun `what a start opens on is measured beforehand, and only used for that picture`() = runBlocking {
        val url = "https://art/kept-look.jpg"
        val images = loader(url)
        images.diskCache?.openEditor(url)?.run {
            data.toFile().writeText("x")
            metadata.toFile().writeText("x")
            commitAndOpenSnapshot()?.close()
        }
        val hero = HeroUi(target = HeroTarget.Video(1), title = "Kept", artwork = Artwork(tallUrl = url))
        OpeningPictures.keepLook(app, images, hero, HeroStyle.BACKDROP)
        val lines = File(app.filesDir, "opening_look.txt").readLines()
        assertEquals(url, lines[0])
        assertEquals(ArtTints.of(url, UPRIGHT_HERO)?.toArgb(), lines[2].toInt())
        assertTrue("0 to 1, got ${lines[3]}", lines[3].toFloat() in 0f..1f)
    }
}
