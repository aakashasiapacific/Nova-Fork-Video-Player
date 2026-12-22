package com.aakash.novafork.player.dlna

import android.util.Xml
import java.io.StringReader
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.xmlpull.v1.XmlPullParser

/** A smart TV (or other DLNA player) on the Wi-Fi that takes videos by their address. */
internal data class DlnaDevice(
    /** "dlna:" and the device's own unique name, so it is never taken for a Chromecast's. */
    val id: String,
    val name: String,
    /** Where its AVTransport service takes commands. */
    val controlUrl: String,
    /** The service's exact type, with the version the TV speaks. */
    val serviceType: String,
) {
    companion object {
        const val ID_PREFIX = "dlna:"
        private const val MAX_NAME = 60

        /**
         * Reads a device description fetched from [location]; null for a device that doesn't play
         * videos, or one that would send the commands to another machine.
         */
        fun parse(xml: String, location: String): DlnaDevice? {
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
            parser.setInput(StringReader(xml))
            var name: String? = null
            var udn: String? = null
            var base: String? = null
            var type: String? = null
            var control: String? = null
            var serviceType: String? = null
            var serviceControl: String? = null
            while (parser.next() != XmlPullParser.END_DOCUMENT) {
                if (parser.eventType == XmlPullParser.START_TAG) {
                    when (parser.name) {
                        // The first ones are the TV's own; parts inside it may repeat them.
                        "friendlyName" -> parser.nextText().trim().let { if (name == null) name = it }
                        "UDN" -> parser.nextText().trim().let { if (udn == null) udn = it }
                        "URLBase" -> base = parser.nextText().trim()
                        "serviceType" -> serviceType = parser.nextText().trim()
                        "controlURL" -> serviceControl = parser.nextText().trim()
                    }
                } else if (parser.eventType == XmlPullParser.END_TAG && parser.name == "service") {
                    if (type == null && serviceType?.contains(":service:AVTransport:") == true) {
                        type = serviceType
                        control = serviceControl
                    }
                    serviceType = null
                    serviceControl = null
                }
            }
            val from = location.toHttpUrlOrNull() ?: return null
            val url = (base?.toHttpUrlOrNull() ?: from).resolve(control ?: return null) ?: return null
            if (url.host != from.host || url.username.isNotEmpty()) return null
            val id = udn?.ifEmpty { null } ?: location
            return DlnaDevice(ID_PREFIX + id, name?.filterNot { it.isISOControl() }?.take(MAX_NAME)?.trim()?.ifEmpty { null } ?: "TV", url.toString(), type ?: return null)
        }
    }
}
