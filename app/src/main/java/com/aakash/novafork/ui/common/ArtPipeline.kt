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
import coil.size.pxOrElse
import java.io.IOException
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
        if (result is SuccessResult && result.dataSource != DataSource.MEMORY_CACHE) {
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
