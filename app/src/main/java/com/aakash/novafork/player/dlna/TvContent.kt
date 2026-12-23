package com.aakash.novafork.player.dlna

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.aakash.novafork.AppGraph
import com.aakash.novafork.data.db.SourceType
import com.aakash.novafork.player.StreamQuality
import com.aakash.novafork.sources.LocalVideoServer
import com.aakash.novafork.sources.RemoteFiles
import com.aakash.novafork.sources.RemoteRead
import com.aakash.novafork.sources.RemoteRefusedException
import com.aakash.novafork.sources.openOnIo
import java.io.File
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Can't be handed to a TV; the message says why, in words for the screen. */
internal class NotForTvException(message: String) : IOException(message)

/** A video as this phone hands it to a TV: files of the device, and network videos passed on with their login kept here. */
internal class TvContent(
    override val total: Long,
    extension: String,
    private val read: suspend (from: Long) -> RemoteRead,
) : LocalVideoServer.Content {
    override val mimeType: String = mimeTypeOf(extension)
    override val headers = mapOf("transferMode.dlna.org" to "Streaming", "contentFeatures.dlna.org" to DlnaControl.CONTENT_FEATURES)
    override suspend fun open(from: Long): RemoteRead = read(from)

    companion object {
        fun mimeTypeOf(extension: String): String = when (extension.lowercase(Locale.ROOT)) {
            "mkv" -> "video/x-matroska"
            "webm" -> "video/webm"
            "avi", "divx" -> "video/x-msvideo"
            "mov" -> "video/quicktime"
            "ts", "mts", "m2ts" -> "video/mp2t"
            "mpg", "mpeg", "vob" -> "video/mpeg"
            "wmv", "asf" -> "video/x-ms-wmv"
            "flv" -> "video/x-flv"
            "3gp" -> "video/3gpp"
            else -> "video/mp4"
        }

        /** Opens [uri] once to see that it can be read and how long it is. */
        suspend fun of(context: Context, graph: AppGraph, uri: String, extension: String): TvContent = withContext(Dispatchers.IO) {
            if (uri.startsWith("content:") || uri.startsWith("file:") || uri.startsWith("/")) {
                return@withContext ofFile(context, uri, extension)
            }
            if (StreamQuality.isPlaylist(uri)) throw NotForTvException(LIVE)
            val source = graph.library.sourceForUri(uri)
            val open: suspend (Long, String?) -> RemoteRead = when {
                source != null && RemoteFiles.canRead(source.type) -> { from, validator -> graph.remoteFiles.open(source, uri, from, validator) }
                (source == null || source.type == SourceType.STREAM) && uri.startsWith("http", ignoreCase = true) -> { from, validator ->
                    openOnIo { RemoteFiles.openUrl(graph.http, uri, emptyList(), from, validator) }
                }
                else -> throw NotForTvException("Videos from FTP, SFTP and NFS can't be sent to a TV")
            }
            val (length, validator) = try {
                open(0L, null).let { first ->
                    first.abort()
                    first.close()
                    first.total to first.validator
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: RemoteRefusedException) {
                throw NotForTvException(e.message.orEmpty())
            }
            if (length <= 0) throw NotForTvException(LIVE)
            TvContent(length, extension) { from -> open(from, validator) }
        }

        fun ofFile(context: Context, uri: String, extension: String): TvContent {
            val length = openLocal(context, uri).use { it.statSize }
            if (length <= 0) throw NotForTvException("This file can't be sent to a TV")
            return TvContent(length, extension) { from ->
                val stream = ParcelFileDescriptor.AutoCloseInputStream(openLocal(context, uri))
                stream.channel.position(from)
                RemoteRead(stream, from, length)
            }
        }

        private const val LIVE = "Live streams can't be sent to a TV, only whole videos"

        private fun openLocal(context: Context, uri: String): ParcelFileDescriptor {
            val parsed = Uri.parse(uri)
            return if (parsed.scheme == "content") {
                context.contentResolver.openFileDescriptor(parsed, "r") ?: throw IOException("Can't open the file")
            } else {
                ParcelFileDescriptor.open(File(parsed.path ?: uri), ParcelFileDescriptor.MODE_READ_ONLY)
            }
        }
    }
}
