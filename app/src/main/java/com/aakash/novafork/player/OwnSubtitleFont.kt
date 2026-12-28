package com.aakash.novafork.player

import android.content.Context
import android.net.Uri
import android.util.Log
import com.aakash.novafork.core.subs.FontFile
import com.aakash.novafork.core.subs.OwnFontStyle
import com.aakash.novafork.core.subs.OwnFontSubtitles
import com.aakash.novafork.data.Settings
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The font file the person added for subtitles (Preferences › Subtitle style). It is copied into
 * the app, alone in its folder, which libVLC is told about; plain subtitle files are then handed
 * to it as .ass ones that name the font (see [OwnFontSubtitles]). Subtitles inside a video, and
 * .ass files with a look of their own, are drawn as before.
 */
class OwnSubtitleFont(context: Context) {
    private val appContext = context.applicationContext
    private val converted = File(appContext.cacheDir, "own-font-subtitles")

    @Volatile
    private var read: Pair<Long, FontFile?>? = null

    /** Copies the picked font in and returns its family name; null when it isn't a font libVLC can use. */
    suspend fun add(uri: Uri): String? = withContext(Dispatchers.IO) {
        try {
            val bytes = appContext.contentResolver.openInputStream(uri)?.use { input ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    out.write(buffer, 0, count)
                    if (out.size() > LARGEST_FONT) return@withContext null
                }
                out.toByteArray()
            } ?: return@withContext null
            val font = FontFile.read(bytes) ?: return@withContext null
            val file = file(appContext)
            file.parentFile?.mkdirs()
            val part = File(appContext.cacheDir, "own-font.part")
            part.writeBytes(bytes)
            if (!part.renameTo(file)) throw IOException("The font could not be stored")
            read = null
            font.family
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Adding a subtitle font failed", e)
            null
        }
    }

    /**
     * [subtitle] in the person's font and [settings]' style, or null when it is to be drawn as it
     * is: no font of their own, not a plain subtitle, or a language the font has no letters for.
     */
    suspend fun styled(subtitle: File, settings: Settings): File? {
        if (settings.subtitleFont != CHOSEN || !OwnFontSubtitles.canConvert(subtitle.name)) return null
        return withContext(Dispatchers.IO) {
            try {
                val font = font() ?: return@withContext null
                val style = OwnFontStyle(
                    family = font.family,
                    size = settings.subtitleSize,
                    color = settings.subtitleColor,
                    bold = settings.subtitleBold,
                    outline = settings.subtitleOutline,
                    box = settings.subtitleBackground,
                    margin = settings.subtitleMargin,
                )
                val key = listOf(CONVERSION, subtitle.absolutePath, subtitle.length(), subtitle.lastModified(), style, settings.subtitleEncoding).hashCode()
                // The name shows in the subtitle tracks, so it stays the file's own.
                val out = File(File(converted, key.toUInt().toString(16)), subtitle.nameWithoutExtension + ".ass")
                if (out.length() > 0) return@withContext out
                if (subtitle.length() > LARGEST_SUBTITLE) return@withContext null
                val text = OwnFontSubtitles.decode(subtitle.readBytes(), settings.subtitleEncoding)
                if (!font.covers(OwnFontSubtitles.letters(text))) {
                    PlayerDiagnostics.record("subtitles: your font lacks letters of this language, drawn in the usual one")
                    return@withContext null
                }
                val ass = OwnFontSubtitles.toAss(text, style) ?: return@withContext null
                makeRoom()
                out.parentFile?.mkdirs()
                out.writeText(ass)
                out
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "A subtitle could not be put in the person's font", e)
                null
            }
        }
    }

    private fun font(): FontFile? {
        val file = file(appContext)
        val stamp = file.lastModified()
        if (stamp == 0L) return null
        read?.let { (at, font) -> if (at == stamp) return font }
        return FontFile.read(file.readBytes()).also { read = stamp to it }
    }

    /** Only this class' own converted copies live in [converted]; the oldest go. */
    private fun makeRoom() {
        val kept = converted.listFiles().orEmpty()
        if (kept.size >= MOST_KEPT) kept.sortedBy { it.lastModified() }.take(MOST_KEPT / 2).forEach { it.deleteRecursively() }
    }

    companion object {
        /** [Settings.subtitleFont] when the person's own font is the one chosen. */
        const val CHOSEN = "own"
        private const val TAG = "OwnSubtitleFont"

        /** Raised when [OwnFontSubtitles] writes files differently, so older copies aren't shown. */
        private const val CONVERSION = 2
        private const val LARGEST_FONT = 40 * 1024 * 1024
        private const val LARGEST_SUBTITLE = 5L * 1024 * 1024
        private const val MOST_KEPT = 60

        private fun file(context: Context) = File(context.filesDir, "subtitle-font/font")

        /** The folder libVLC looks for the font in, or "" when it isn't the one chosen (or isn't there). */
        fun folder(context: Context, settings: Settings): String {
            if (settings.subtitleFont != CHOSEN) return ""
            val file = file(context)
            return if (file.length() > 0) file.parent.orEmpty() else ""
        }
    }
}
