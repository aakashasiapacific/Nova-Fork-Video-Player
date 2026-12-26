package com.aakash.novafork.ui.common

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import android.util.Log
import android.util.LruCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import coil.ImageLoader
import coil.annotation.ExperimentalCoilApi
import coil.memory.MemoryCache
import coil.request.ImageRequest
import com.aakash.novafork.StartTimes
import com.aakash.novafork.data.HeroStyle
import com.aakash.novafork.ui.audio.coverColors
import com.aakash.novafork.ui.model.Artwork
import com.aakash.novafork.ui.model.HeroUi
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What can fill a hero, best first: upright, portrait key art when TMDB has it; wide, the landscape backdrop. */
internal fun heroPictures(artwork: Artwork, wide: Boolean): List<String> = if (wide) {
    listOfNotNull(artwork.backdropUrl, artwork.stillUrl, artwork.frameSource, artwork.tallUrl, artwork.posterUrl).distinct()
} else {
    listOfNotNull(artwork.tallUrl, artwork.backdropUrl, artwork.stillUrl, artwork.frameSource, artwork.posterUrl).distinct()
}

/**
 * The picture the app opens on. Home's first page is known from last time (HomeSnapshot) long before
 * the screen is made, so its picture, title logo and colour are read and decoded meanwhile: they are
 * in the first frame instead of arriving after it.
 */
internal object OpeningPictures {
    private const val TAG = "OpeningPictures"

    /** Tablets, in dp: their hero is the wide one whichever way they are held. */
    private const val TABLET_DP = 600

    private const val LOOK_FILE = "opening_look.txt"

    private val loaded = CompletableDeferred<Unit>()

    /** Nothing more is coming: what was on disk is in memory by now. */
    val done: Boolean get() = loaded.isCompleted

    /** Only what is kept on the phone is read; a picture still to be downloaded comes the usual way. */
    suspend fun load(context: Context, loader: () -> ImageLoader, hero: HeroUi?, style: HeroStyle) {
        try {
            if (hero != null && !hero.artwork.frameOnly) {
                withContext(Dispatchers.IO) {
                    val images = StartTimes.part("image loader", loader)
                    load(context, images, hero, style)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "The first picture comes with the page", e)
        } finally {
            loaded.complete(Unit)
        }
    }

    private suspend fun load(context: Context, loader: ImageLoader, hero: HeroUi, style: HeroStyle) = coroutineScope {
        val screen = context.resources.displayMetrics
        val shown = shown(context, hero, style)
        if (shown != null) {
            val width = if (shown.wide) max(screen.widthPixels, screen.heightPixels) else min(screen.widthPixels, screen.heightPixels)
            launch { StartTimes.part("picture") { toMemory(loader, shown.picture, width) } }
            if (!readLook(context, shown)) launch { StartTimes.part("look") { measure(loader, shown) } }
        }
        hero.artwork.logoUrl?.let { logo ->
            launch { StartTimes.part("logo") { toMemory(loader, logo, min(screen.widthPixels, screen.heightPixels)) } }
        }
    }

    /** What Home opens on: its picture, how much of it shows (see [ArtTints]) and whether the hero is the wide one. */
    private class Shown(val picture: String, val tallest: Float, val wide: Boolean)

    private fun shown(context: Context, hero: HeroUi, style: HeroStyle): Shown? {
        val config = context.resources.configuration
        val wide = config.orientation == Configuration.ORIENTATION_LANDSCAPE || config.smallestScreenWidthDp >= TABLET_DP
        val upright = !wide && style == HeroStyle.BACKDROP
        val picture = heroPictures(hero.artwork, wide = !upright).firstOrNull() ?: return null
        return Shown(picture, if (upright) UPRIGHT_HERO else 1f, wide)
    }

    /** The file [url] was kept in when it was last shown; null when it has to be downloaded. */
    @OptIn(ExperimentalCoilApi::class)
    private fun <T> kept(loader: ImageLoader, url: String, read: (String) -> T?): T? =
        if (url.startsWith("http")) loader.diskCache?.openSnapshot(url)?.use { read(it.data.toString()) } else null

    /**
     * Puts [url]'s picture where Coil looks first. Not by asking Coil for it: its requests begin on
     * the main thread, which is making the screen just then, so the picture would come after it.
     * [width]: how wide it can be shown.
     */
    private fun toMemory(loader: ImageLoader, url: String, width: Int) {
        val memory = loader.memoryCache ?: return
        val key = MemoryCache.Key(url)
        if (memory[key] != null) return
        val smaller = kept(loader, url) { file ->
            val hardware = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) decode(file, width, Bitmap.Config.HARDWARE) else null
            hardware ?: decode(file, width, Bitmap.Config.ARGB_8888)
        } ?: return
        memory[key] = MemoryCache.Value(smaller.bitmap, mapOf("coil#is_sampled" to (smaller.by > 1)))
    }

    /** A decoded picture, [by] times smaller than its file. */
    private class Smaller(val bitmap: Bitmap, val by: Int)

    /** [file] decoded to at least [width] pixels across, or its own size when that is less. */
    private fun decode(file: String, width: Int, config: Bitmap.Config): Smaller? {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file, size)
        if (size.outWidth <= 0) return null
        var by = 1
        while (size.outWidth / (by * 2) >= width) by *= 2
        val options = BitmapFactory.Options().apply {
            inSampleSize = by
            inPreferredConfig = config
        }
        return BitmapFactory.decodeFile(file, options)?.let { Smaller(it, by) }
    }

    /** Works out the colour and the brightness of what Home opens on, unless they are known; false when the picture isn't kept. */
    private fun measure(loader: ImageLoader, shown: Shown): Boolean {
        if (ArtTints.of(shown.picture, shown.tallest) != null && knownTopBrightness(shown.picture) != null) return true
        val small = kept(loader, shown.picture) { decode(it, MEASURED_PX, Bitmap.Config.ARGB_8888)?.bitmap } ?: return false
        ArtTints.know(shown.picture, shown.tallest, ArtTints.foot(small, shown.tallest))
        averageLuminance(small, TOP_OF_PICTURE)?.let { knowTopBrightness(shown.picture, it) }
        return true
    }

    /**
     * Writes down the colour and the brightness of the picture the next start opens on, so that start
     * decodes it once, to show it, and not once more to measure it.
     */
    suspend fun keepLook(context: Context, loader: ImageLoader, hero: HeroUi?, style: HeroStyle) {
        if (hero == null || hero.artwork.frameOnly) return
        try {
            withContext(Dispatchers.IO) {
                val shown = shown(context, hero, style) ?: return@withContext
                if (!measure(loader, shown)) return@withContext
                val tint = ArtTints.of(shown.picture, shown.tallest) ?: return@withContext
                val brightness = knownTopBrightness(shown.picture) ?: return@withContext
                val look = "${shown.picture}\n${shown.tallest}\n${tint.toArgb()}\n$brightness"
                val file = File(context.filesDir, LOOK_FILE)
                if (!file.isFile || file.readText() != look) file.writeText(look)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "The next start measures its picture itself", e)
        }
    }

    /** Whether what [keepLook] wrote is about this picture; if so it is known from here on. */
    private fun readLook(context: Context, shown: Shown): Boolean {
        val lines = File(context.filesDir, LOOK_FILE).takeIf { it.isFile }?.readLines() ?: return false
        if (lines.size != 4 || lines[0] != shown.picture || lines[1].toFloatOrNull() != shown.tallest) return false
        val tint = lines[2].toIntOrNull() ?: return false
        val brightness = lines[3].toFloatOrNull() ?: return false
        ArtTints.know(shown.picture, shown.tallest, Color(tint))
        knowTopBrightness(shown.picture, brightness)
        return true
    }

    /** Wide enough to measure a picture's colours by. */
    private const val MEASURED_PX = 64
}

/** An upright hero's height for its width: a square under the status bar. */
internal const val UPRIGHT_HERO = 1.1f

/** The colours of the pictures' feet that pages fade into, kept so a page seen before opens in its colour. */
internal object ArtTints {
    private val known = LruCache<String, Color>(128)

    fun of(url: String?, tallest: Float): Color? = url?.let { known.get("$tallest $it") }

    fun know(url: String, tallest: Float, tint: Color) {
        known.put("$tallest $url", tint)
    }

    /**
     * The colour of the foot of [url]'s picture, made richer and kept dark; null when it doesn't
     * load. The foot is where the page cuts it: a page shows the top of a picture taller than
     * [tallest] times its width (1: any picture is shown whole, or cut at its sides).
     */
    suspend fun find(context: Context, loader: ImageLoader, url: String, tallest: Float): Color? {
        val key = "$tallest $url"
        known.get(key)?.let { return it }
        val bitmap = try {
            val request = ImageRequest.Builder(context).data(url).size(SAMPLE_PX).allowHardware(false).build()
            (loader.execute(request).drawable as? BitmapDrawable)?.bitmap
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        } ?: return null
        return withContext(Dispatchers.Default) { foot(bitmap, tallest) }.also { known.put(key, it) }
    }

    fun foot(bitmap: Bitmap, tallest: Float): Color = coverColors(shownPart(bitmap, tallest)).bottom

    private fun shownPart(bitmap: Bitmap, tallest: Float): Bitmap {
        val rows = (bitmap.width * tallest).roundToInt().coerceAtLeast(3)
        return if (tallest == 1f || rows >= bitmap.height) bitmap else Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, rows)
    }

    private const val SAMPLE_PX = 24
}
