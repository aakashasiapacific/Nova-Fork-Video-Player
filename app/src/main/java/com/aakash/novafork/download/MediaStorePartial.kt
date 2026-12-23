package com.aakash.novafork.download

import android.content.ContentResolver
import android.content.ContentValues
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.util.Log
import android.webkit.MimeTypeMap
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.util.Locale

/** A download's file in MediaStore: pending, so hidden from every other app, until [publish]. */
internal class MediaStorePartial(private val resolver: ContentResolver, val uri: Uri) : PartialFile {

    override fun size(): Long = try {
        resolver.openFileDescriptor(uri, "r")?.use { it.statSize.coerceAtLeast(0L) } ?: 0L
    } catch (e: IOException) {
        0L
    }

    override fun append(keep: Long): OutputStream {
        val descriptor = resolver.openFileDescriptor(uri, "rw") ?: throw IOException("Couldn't write to Movies")
        val out = ParcelFileDescriptor.AutoCloseOutputStream(descriptor)
        try {
            (out as FileOutputStream).channel.apply {
                truncate(keep)
                position(keep)
            }
        } catch (e: IOException) {
            out.close()
            throw e
        }
        return out
    }

    /** Whether the file is still there; Android then keeps it for another week. */
    fun renew(): Boolean = try {
        setPending(true)
        resolver.openFileDescriptor(uri, "r")?.use { true } ?: false
    } catch (e: IOException) {
        false
    } catch (e: RuntimeException) {
        // SecurityException or IllegalStateException: not ours any more.
        false
    }

    /** Whole: every app may see it now. */
    fun publish() {
        val there = try {
            setPending(false)
        } catch (e: RuntimeException) {
            throw CopyWriteException(IOException("Couldn't finish the file in Movies", e))
        }
        // Removed while it downloaded: writing to it goes on without an error.
        if (!there) throw CopyWriteException(IOException("The file is gone from Movies"))
    }

    /** False when the file is no longer there. */
    private fun setPending(pending: Boolean): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return true
        return resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, if (pending) 1 else 0) }, null, null) > 0
    }

    fun delete() {
        try {
            resolver.delete(uri, null, null)
        } catch (e: RuntimeException) {
            Log.w("MediaStorePartial", "Couldn't remove a partial download", e)
        }
    }

    companion object {
        /** A new, empty file called [name] in Movies/[folder]. */
        fun create(resolver: ContentResolver, name: String, folder: String): MediaStorePartial {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType(name))
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/" + folder)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
            }
            // Android 9 and older want storage access for this, which the app doesn't ask for: the
            // insert then fails and the download says so.
            val uri = try {
                resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            } catch (e: SecurityException) {
                throw NoAccessException("No access to the phone's Movies folder", e)
            }
            return MediaStorePartial(resolver, uri ?: throw NoAccessException("Couldn't create the file in Movies", null))
        }

        private fun mimeType(name: String): String {
            val extension = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
            return MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension)?.takeIf { it.startsWith("video/") } ?: "video/x-matroska"
        }
    }
}

internal class NoAccessException(message: String, cause: Throwable?) : IOException(message, cause)
