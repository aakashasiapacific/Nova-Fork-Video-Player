package com.aakash.novafork.ui.common

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import coil.ImageLoader
import coil.annotation.ExperimentalCoilApi
import coil.decode.DataSource
import coil.disk.DiskCache
import coil.intercept.Interceptor
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Size
import java.io.File
import java.util.Collections
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@OptIn(ExperimentalCoilApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class ArtPipelineTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val app: Application = ApplicationProvider.getApplicationContext()
    private val scope = CoroutineScope(Job() + Dispatchers.IO)
    private lateinit var disk: DiskCache

    /** What was really loaded, after the app's own interceptors. */
    private val loaded = Collections.synchronizedList(mutableListOf<Any>())

    @Before
    fun openDisk() {
        disk = DiskCache.Builder().directory(File(temp.root, "cache")).maxSizeBytes(10L * 1024 * 1024).build()
    }

    @After
    fun stop() = scope.cancel()

    private fun load(request: ImageRequest.Builder) {
        val source = Interceptor { chain ->
            loaded += chain.request.data
            val picture = Bitmap.createBitmap(40, 20, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
            SuccessResult(BitmapDrawable(app.resources, picture), chain.request, DataSource.DISK)
        }
        val loader = ImageLoader.Builder(app).components {
            add(RightSizePosters(memory = { null }, disk = { disk }))
            add(SavedFrames(memory = { null }, store = { disk }, scope = scope))
            add(source)
        }.build()
        // Coil finishes on the main thread, which is this one: it is kept running, never blocked.
        scope.launch { loader.execute(request.build()) }
        val end = System.nanoTime() + 10_000_000_000L
        while (checkNotNull(scope.coroutineContext[Job]).children.any()) {
            shadowOf(Looper.getMainLooper()).idle()
            check(System.nanoTime() < end) { "The picture never loaded" }
            Thread.sleep(2)
        }
    }

    private val full = "https://image.tmdb.org/t/p/w500/poster.jpg"

    @Test
    fun aSmallTileLoadsASmallPoster() {
        load(ImageRequest.Builder(app).data(full).size(150, 225).rightSized())
        assertEquals(listOf<Any>(rightSizedPoster(full, 150)), loaded)
        assertTrue(loaded.single() != full)
    }

    @Test
    fun aFullPosterAlreadyOnDiskIsUsed() {
        checkNotNull(disk.openEditor(full)).run {
            data.toFile().writeText("poster")
            commit()
        }
        load(ImageRequest.Builder(app).data(full).size(150, 225).rightSized())
        assertEquals(listOf<Any>(full), loaded)
    }

    @Test
    fun aGrabbedFrameComesFromDiskTheNextTime() {
        fun frame(at: Long) = ImageRequest.Builder(app).data("content://media/1").size(40, 20).savedFrame("content://media/1@$at")
        load(frame(65_000))
        load(frame(65_000))
        assertEquals("content://media/1", loaded[0])
        assertTrue("${loaded[1]}", loaded[1] is File)
        // Another position is another picture.
        load(frame(90_000))
        assertEquals("content://media/1", loaded[2])
    }

    @Test
    fun theSoftBlurIsTinyAndKeepsTheColour() = runBlocking {
        val picture = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(200, 100, 50)) }
        val blurred = SoftBlur(sigmaPx = 40f).transform(picture, Size(400, 600))
        assertTrue("${blurred.width}x${blurred.height}", blurred.width <= 60 && blurred.height <= 90)
        assertEquals(Color.rgb(200, 100, 50), blurred.getPixel(blurred.width / 2, 0))
    }
}
