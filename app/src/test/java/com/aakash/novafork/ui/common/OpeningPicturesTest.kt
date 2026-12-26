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
import coil.disk.DiskCache
import coil.memory.MemoryCache
import coil.test.FakeImageLoaderEngine
import com.aakash.novafork.data.HeroStyle
import com.aakash.novafork.ui.model.Artwork
import com.aakash.novafork.ui.model.HeroTarget
import com.aakash.novafork.ui.model.HeroUi
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Which picture a hero shows, and that its colour is taken from the part of it that shows. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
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

    /** An image loader that has [url] on disk from an earlier start: green on top, blue where the hero ends. */
    private fun loaderKeeping(url: String): ImageLoader {
        val bitmap = Bitmap.createBitmap(200, 300, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(AndroidColor.BLUE)
        for (y in 0 until 60) for (x in 0 until 200) bitmap.setPixel(x, y, AndroidColor.GREEN)
        val disk = DiskCache.Builder().directory(File(app.cacheDir, "opening-${url.hashCode()}")).maxSizeBytes(1_000_000).build()
        val editor = checkNotNull(disk.openEditor(url))
        editor.data.toFile().outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        editor.metadata.toFile().writeText("")
        editor.commit()
        return ImageLoader.Builder(app).diskCache(disk).build()
    }

    // runBlocking keeps the main thread busy, as making the screen does during a start.
    @Test
    fun `the picture is ready though the main thread is busy`() = runBlocking {
        val url = "https://art/opening.png"
        val images = loaderKeeping(url)
        val hero = HeroUi(target = HeroTarget.Video(1), title = "Opening", artwork = Artwork(tallUrl = url))
        withTimeout(20_000) { OpeningPictures.load(app, { images }, hero, HeroStyle.BACKDROP) }
        assertEquals(200, images.memoryCache?.get(MemoryCache.Key(url))?.bitmap?.width)
        assertTrue(OpeningPictures.done)
        val foot = ArtTints.of(url, UPRIGHT_HERO) ?: Color.White
        assertTrue("blue foot, got $foot", foot.blue > foot.green)
    }

    @Test
    fun `what the next start opens on is written down`() = runBlocking {
        val url = "https://art/next.png"
        val hero = HeroUi(target = HeroTarget.Video(1), title = "Next", artwork = Artwork(tallUrl = url))
        withTimeout(20_000) { OpeningPictures.keepLook(app, loaderKeeping(url), hero, HeroStyle.BACKDROP) }
        val lines = File(app.filesDir, "opening_look.txt").readLines()
        assertEquals(url, lines[0])
        assertEquals(ArtTints.of(url, UPRIGHT_HERO)?.toArgb(), lines[2].toInt())
        assertEquals(0.7152f, lines[3].toFloat(), 0.05f)
    }
}
