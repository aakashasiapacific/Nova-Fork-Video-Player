package com.aakash.novafork.ui.common

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import coil.annotation.ExperimentalCoilApi
import coil.decode.DataSource
import coil.disk.DiskCache
import coil.intercept.Interceptor
import coil.memory.MemoryCache
import coil.request.ImageRequest
import coil.request.ImageResult
import coil.request.SuccessResult
import coil.size.Size
import coil.size.pxOrElse
import coil.transform.Transformation
import java.io.IOException
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// What happens to a picture between being asked for (Art.kt) and being loaded (data/Network.kt).

private const val RIGHT_SIZE = "nova#right_size"
private const val FRAME = "nova#frame"

/** Lets [RightSizePosters] pick the poster size for this request. */
internal fun ImageRequest.Builder.rightSized(): ImageRequest.Builder = setParameter(RIGHT_SIZE, true, memoryCacheKey = null)

/** Names the video frame this request grabs, so [SavedFrames] can keep it ("content://…@65000"). */
internal fun ImageRequest.Builder.savedFrame(name: String): ImageRequest.Builder = setParameter(FRAME, name, memoryCacheKey = null)

/**
 * TMDB posters: loads the smallest poster size that still fills the tile, unless the full one is
 * already on disk (so offline art never goes missing). The size comes from the request itself, so
 * a poster is asked for once, in the first layout pass; the disk is only looked at off the main
 * thread, and not at all for a poster still in memory.
 */
internal class RightSizePosters(
    private val memory: () -> MemoryCache?,
    private val disk: () -> DiskCache?,
) : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val request = chain.request
        val full = request.data as? String
        if (full == null || request.parameters.value<Boolean>(RIGHT_SIZE) != true) return chain.proceed(request)
        val sized = rightSizedPoster(full, chain.size.width.pxOrElse { 0 })
        if (sized == full) return chain.proceed(request)
        val loaded = memory()
        val useFull = when {
            loaded?.get(MemoryCache.Key(sized)) != null -> false
            loaded?.get(MemoryCache.Key(full)) != null -> true
            else -> withContext(Dispatchers.IO) { onDisk(full) }
        }
        return chain.proceed(if (useFull) request else request.newBuilder().data(sized).build())
    }

    @OptIn(ExperimentalCoilApi::class)
    private fun onDisk(url: String): Boolean = try {
        disk()?.openSnapshot(url)?.use { true } ?: false
    } catch (e: IOException) {
        false
    }
}

/**
 * Keeps the frames grabbed out of videos (Continue Watching's "where it was left") as small JPEGs
 * in [store], by video, position and size. Grabbing one opens and decodes the video, which is slow;
 * without this every start of the app did it again for each card. The store drops the ones not
 * looked at for longest once it is full.
 */
@OptIn(ExperimentalCoilApi::class)
internal class SavedFrames(
    private val memory: () -> MemoryCache?,
    private val store: () -> DiskCache?,
    private val scope: CoroutineScope,
) : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val request = chain.request
        val frame = request.parameters.value<String>(FRAME) ?: return chain.proceed(request)
        if (request.memoryCacheKey?.let { memory()?.get(it) } != null) return chain.proceed(request)
        val name = "$frame@${chain.size.width}x${chain.size.height}:${request.scale}"
        val saved = withContext(Dispatchers.IO) { open(name) }
        if (saved != null) {
            val result = saved.use { chain.proceed(request.newBuilder().data(it.data.toFile()).build()) }
            if (result is SuccessResult) return result
        }
        val result = chain.proceed(request)
        // A transformed picture is not the frame any more.
        if (result is SuccessResult && result.dataSource != DataSource.MEMORY_CACHE && request.transformations.isEmpty()) {
            val bitmap = (result.drawable as? BitmapDrawable)?.bitmap
            if (bitmap != null) scope.launch(Dispatchers.IO) { save(name, bitmap) }
        }
        return result
    }

    private fun open(name: String): DiskCache.Snapshot? = try {
        store()?.openSnapshot(name)
    } catch (e: IOException) {
        null
    }

    private fun save(name: String, bitmap: Bitmap) {
        val editor = try {
            store()?.openEditor(name)
        } catch (e: IOException) {
            null
        } ?: return
        try {
            val written = editor.data.toFile().outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, FRAME_QUALITY, it) }
            if (written) editor.commit() else editor.abort()
        } catch (e: Exception) {
            // Not kept: the next start grabs it from the video again.
            editor.abort()
        }
    }

    private companion object {
        const val FRAME_QUALITY = 95
    }
}

/**
 * A picture blurred by [sigmaPx] screen pixels, as a tiny copy to be stretched over its tile. A
 * blur this wide leaves nothing finer than the tiny copy holds, so it looks the same as blurring
 * the tile itself, but is worked out once instead of on every frame the tile is on screen.
 */
internal class SoftBlur(private val sigmaPx: Float) : Transformation {
    override val cacheKey: String = "softblur-$sigmaPx"

    override suspend fun transform(input: Bitmap, size: Size): Bitmap {
        val width = size.width.pxOrElse { input.width }.coerceAtLeast(1)
        val height = size.height.pxOrElse { input.height }.coerceAtLeast(1)
        val step = max(sigmaPx / TINY_SIGMA, 1f)
        val w = ceil(width / step).toInt().coerceAtLeast(2)
        val h = ceil(height / step).toInt().coerceAtLeast(2)
        // The part of the picture the tile shows (ContentScale.Crop, centred).
        val scale = max(width.toFloat() / input.width, height.toFloat() / input.height)
        val cropW = (width / scale).roundToInt().coerceIn(1, input.width)
        val cropH = (height / scale).roundToInt().coerceIn(1, input.height)
        val pixels = IntArray(cropW * cropH)
        input.getPixels(pixels, 0, cropW, (input.width - cropW) / 2, (input.height - cropH) / 2, cropW, cropH)
        val out = IntArray(w * h)
        // Red, green and blue apart: shrunk by averaging, then blurred across and down.
        for (shift in intArrayOf(16, 8, 0)) {
            val tiny = shrink(pixels, cropW, cropH, w, h, shift)
            val across = blur(tiny, w, h, sigmaPx * w / width, dx = 1, dy = 0)
            val down = blur(across, w, h, sigmaPx * h / height, dx = 0, dy = 1)
            for (i in out.indices) out[i] = out[i] or (down[i].roundToInt().coerceIn(0, 255) shl shift)
        }
        for (i in out.indices) out[i] = out[i] or (0xFF shl 24)
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun shrink(from: IntArray, fromW: Int, fromH: Int, w: Int, h: Int, shift: Int): FloatArray = FloatArray(w * h) { i ->
        val x0 = i % w * fromW / w
        val x1 = max((i % w + 1) * fromW / w, x0 + 1).coerceAtMost(fromW)
        val y0 = i / w * fromH / h
        val y1 = max((i / w + 1) * fromH / h, y0 + 1).coerceAtMost(fromH)
        var sum = 0L
        for (y in y0 until y1) for (x in x0 until x1) sum += (from[y * fromW + x] ushr shift) and 0xFF
        sum.toFloat() / ((x1 - x0) * (y1 - y0))
    }

    /** One pass of a Gaussian; past the edge the edge's own colour goes on. */
    private fun blur(from: FloatArray, w: Int, h: Int, sigma: Float, dx: Int, dy: Int): FloatArray {
        val reach = ceil(sigma * 3f).toInt()
        val weights = FloatArray(reach * 2 + 1) { exp(-((it - reach) * (it - reach)) / (2f * sigma * sigma)) }
        val total = weights.sum()
        return FloatArray(w * h) { i ->
            var sum = 0f
            for (k in -reach..reach) {
                val x = (i % w + k * dx).coerceIn(0, w - 1)
                val y = (i / w + k * dy).coerceIn(0, h - 1)
                sum += from[y * w + x] * weights[k + reach]
            }
            sum / total
        }
    }

    override fun equals(other: Any?): Boolean = other is SoftBlur && other.sigmaPx == sigmaPx

    override fun hashCode(): Int = sigmaPx.hashCode()

    private companion object {
        /** The blur's width in the tiny copy's own pixels: enough of them that stretching it shows no steps. */
        const val TINY_SIGMA = 4f
    }
}
