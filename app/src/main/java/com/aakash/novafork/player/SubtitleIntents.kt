package com.aakash.novafork.player

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns

/** Subtitle files other apps open with Nova (the Files app's "Open with"). */
internal object SubtitleIntents {
    private val Extensions = setOf("srt", "vtt", "ass", "ssa", "sub", "smi", "ttml", "sup")
    private val Types = setOf(
        "application/x-subrip", "application/srt", "text/srt", "text/x-srt",
        "text/vtt", "text/x-ssa", "text/x-ass", "application/x-ass", "application/x-ssa",
    )

    /** Whether a file with this [name] and MIME [type] is a subtitle; its name decides where there is one. */
    fun isSubtitle(name: String?, type: String?): Boolean {
        val extension = name?.substringAfterLast('.', "")?.lowercase().orEmpty()
        if (extension in Extensions) return true
        return type?.lowercase() in Types
    }

    /** The subtitle file [intent] opens, or null when it opens something else. */
    fun subtitleOf(context: Context, intent: Intent): Uri? {
        if (intent.action != Intent.ACTION_VIEW) return null
        val uri = intent.data ?: return null
        val name = when (uri.scheme) {
            ContentResolver.SCHEME_CONTENT -> displayName(context, uri) ?: uri.lastPathSegment
            ContentResolver.SCHEME_FILE -> uri.lastPathSegment
            else -> return null
        }
        return uri.takeIf { isSubtitle(name, intent.type) }
    }

    private fun displayName(context: Context, uri: Uri): String? = try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    } catch (e: RuntimeException) {
        // The other app's provider can refuse or fail; the file's type still says what it is.
        null
    }
}
