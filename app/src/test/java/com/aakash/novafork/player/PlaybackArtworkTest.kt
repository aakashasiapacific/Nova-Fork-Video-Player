package com.aakash.novafork.player

import android.app.Application
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.test.core.app.ApplicationProvider
import coil.request.ImageRequest
import com.aakash.novafork.NovaApp
import com.aakash.novafork.ui.model.Artwork
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What notifications, the lock screen and the widgets are handed of a very large picture. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlaybackArtworkTest {
    private val app: Application = ApplicationProvider.getApplicationContext()

    private fun <T> wait(block: suspend () -> T): T = runBlocking {
        val work = async(Dispatchers.IO) { block() }
        while (!work.isCompleted) {
            shadowOf(app.mainLooper).idle()
            Thread.sleep(5)
        }
        work.await()
    }

    @Test
    fun aHugePosterIsHandedOverSmallEvenWhenItIsInMemoryLarger() {
        val poster = File(app.cacheDir, "poster.jpg")
        val huge = Bitmap.createBitmap(4000, 6000, Bitmap.Config.RGB_565)
        poster.outputStream().use { huge.compress(Bitmap.CompressFormat.JPEG, 80, it) }
        huge.recycle()
        val loader = NovaApp.graph(app).imageLoader
        val uri = "file://${poster.path}"

        // As a page of the library shows it.
        val shown = wait { loader.execute(ImageRequest.Builder(app).data(uri).size(1080, 1620).allowHardware(false).build()) }
        assertEquals(1620, (shown.drawable as BitmapDrawable).bitmap.height)

        val small = wait { PlaybackArtwork(app, loader).load(Artwork(posterUrl = uri)) }
        assertEquals(512, small?.height)
        assertEquals(341, small?.width)
    }
}
