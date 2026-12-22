package com.aakash.novafork.ui.common

import coil.annotation.ExperimentalCoilApi
import coil.disk.DiskCache
import coil.intercept.Interceptor
import coil.memory.MemoryCache
import coil.request.ImageRequest
import coil.request.ImageResult
import coil.size.pxOrElse
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// What happens to a picture between being asked for (Art.kt) and being loaded (data/Network.kt).

private const val RIGHT_SIZE = "nova#right_size"

/** Lets [RightSizePosters] pick the poster size for this request. */
internal fun ImageRequest.Builder.rightSized(): ImageRequest.Builder = setParameter(RIGHT_SIZE, true, memoryCacheKey = null)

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
