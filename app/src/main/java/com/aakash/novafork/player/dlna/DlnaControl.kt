package com.aakash.novafork.player.dlna

import android.util.Xml
import java.io.IOException
import java.io.StringReader
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException

/** The TV said no to a command; [code] is its UPnP error number, 0 without one. */
internal class DlnaRefusedException(val code: Int) : IOException("The TV answered with error $code") {
    /** It can't play this kind of file: illegal MIME type, or a format it doesn't know. */
    val isFormat: Boolean get() = code == 704 || code == 714
}

/** The commands a DLNA TV takes (UPnP AVTransport, over HTTP on the Wi-Fi). */
internal class DlnaControl(client: OkHttpClient, private val device: DlnaDevice) {
    private val client = client.newBuilder()
        .cache(null)
        // Commands go to the TV itself and nowhere it points to.
        .followRedirects(false)
        .connectTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        // Some TVs only answer once they have looked at the file.
        .callTimeout(CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()

    data class Status(
        /** PLAYING, PAUSED_PLAYBACK, TRANSITIONING, STOPPED or NO_MEDIA_PRESENT. */
        val state: String,
        val failed: Boolean,
        /** -1 when the TV doesn't tell. */
        val positionMs: Long,
        val durationMs: Long,
    )

    suspend fun load(url: String, title: String, mimeType: String) {
        val item = "<DIDL-Lite xmlns=\"urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/\" xmlns:dc=\"http://purl.org/dc/elements/1.1/\"" +
            " xmlns:upnp=\"urn:schemas-upnp-org:metadata-1-0/upnp/\"><item id=\"1\" parentID=\"0\" restricted=\"1\">" +
            "<dc:title>${escape(title)}</dc:title><upnp:class>object.item.videoItem.movie</upnp:class>" +
            "<res protocolInfo=\"http-get:*:$mimeType:$CONTENT_FEATURES\">${escape(url)}</res></item></DIDL-Lite>"
        call("SetAVTransportURI", "CurrentURI" to url, "CurrentURIMetaData" to item)
    }

    suspend fun play() {
        call("Play", "Speed" to "1")
    }

    suspend fun pause() {
        call("Pause")
    }

    suspend fun stop() {
        call("Stop")
    }

    suspend fun seek(positionMs: Long) {
        call("Seek", "Unit" to "REL_TIME", "Target" to formatTime(positionMs))
    }

    suspend fun status(): Status {
        val transport = call("GetTransportInfo")
        val position = call("GetPositionInfo")
        return Status(
            state = transport["CurrentTransportState"].orEmpty(),
            failed = transport["CurrentTransportStatus"] == "ERROR_OCCURRED",
            positionMs = parseTime(position["RelTime"]),
            durationMs = parseTime(position["TrackDuration"]),
        )
    }

    private suspend fun call(action: String, vararg arguments: Pair<String, String>): Map<String, String> = withContext(Dispatchers.IO) {
        val body = buildString {
            append("<?xml version=\"1.0\" encoding=\"utf-8\"?>")
            append("<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\">")
            append("<s:Body><u:").append(action).append(" xmlns:u=\"").append(escape(device.serviceType)).append("\"><InstanceID>0</InstanceID>")
            for ((name, value) in arguments) append('<').append(name).append('>').append(escape(value)).append("</").append(name).append('>')
            append("</u:").append(action).append("></s:Body></s:Envelope>")
        }
        val request = Request.Builder()
            .url(device.controlUrl)
            .header("SOAPACTION", "\"${device.serviceType}#$action\"")
            .post(body.toByteArray().toRequestBody("text/xml; charset=\"utf-8\"".toMediaType()))
            .build()
        client.newCall(request).execute().use { response ->
            val source = response.body?.source()
            source?.request(MAX_ANSWER_BYTES)
            val text = source?.buffer?.let { it.readUtf8(minOf(it.size, MAX_ANSWER_BYTES)) }.orEmpty()
            val values = try {
                values(text)
            } catch (e: XmlPullParserException) {
                emptyMap()
            }
            if (!response.isSuccessful) throw DlnaRefusedException(values["errorCode"]?.toIntOrNull() ?: 0)
            values
        }
    }

    companion object {
        private const val TIMEOUT_SECONDS = 5L
        private const val CALL_TIMEOUT_SECONDS = 15L
        private const val MAX_ANSWER_BYTES = 64L * 1024

        /** Seeking by bytes works, nothing is converted; the flags say it streams. */
        const val CONTENT_FEATURES = "DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=01700000000000000000000000000000"

        /** The text of every element without elements inside. */
        private fun values(xml: String): Map<String, String> {
            if (xml.isBlank()) return emptyMap()
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
            parser.setInput(StringReader(xml))
            val found = HashMap<String, String>()
            var text = ""
            while (parser.next() != XmlPullParser.END_DOCUMENT) {
                when (parser.eventType) {
                    XmlPullParser.START_TAG -> text = ""
                    XmlPullParser.TEXT -> text += parser.text.orEmpty()
                    XmlPullParser.END_TAG -> {
                        found[parser.name] = text.trim()
                        text = ""
                    }
                }
            }
            return found
        }

        fun formatTime(ms: Long): String {
            val seconds = ms.coerceAtLeast(0L) / 1000
            return String.format(Locale.ROOT, "%02d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
        }

        /** "1:02:03.500" in ms; -1 for "NOT_IMPLEMENTED" and the like. */
        fun parseTime(text: String?): Long {
            val parts = text?.split(':') ?: return -1L
            if (parts.size != 3) return -1L
            val hours = parts[0].toLongOrNull() ?: return -1L
            val minutes = parts[1].toLongOrNull() ?: return -1L
            val seconds = parts[2].toDoubleOrNull()?.takeIf { it.isFinite() } ?: return -1L
            return (hours * 3600 + minutes * 60) * 1000 + (seconds * 1000).toLong()
        }

        fun escape(text: String): String = buildString {
            for (char in text) {
                when {
                    char == '&' -> append("&amp;")
                    char == '<' -> append("&lt;")
                    char == '>' -> append("&gt;")
                    char == '"' -> append("&quot;")
                    // Not allowed in XML at all.
                    char < ' ' && char != '\n' && char != '\t' -> Unit
                    else -> append(char)
                }
            }
        }
    }
}
