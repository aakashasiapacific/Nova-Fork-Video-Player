package com.aakash.novafork.player.dlna

import java.io.Closeable
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import java.util.Collections
import kotlin.concurrent.thread

/** A DLNA TV on this machine: answers the search, describes itself, takes commands and fetches the video. */
class FakeTv(private val name: String = "Living Room TV") : Closeable {
    private val home = InetAddress.getByName("127.0.0.1")
    private val http = ServerSocket(0, 50, home)
    private val ssdp = DatagramSocket(0, home)
    val searchTarget = InetSocketAddress(home, ssdp.localPort)
    val location = "http://127.0.0.1:${http.localPort}/desc.xml"

    val actions: MutableList<String> = Collections.synchronizedList(mutableListOf())

    @Volatile var state = "NO_MEDIA_PRESENT"

    @Volatile var positionMs = 0L

    @Volatile var duration = "1:00:00"

    /** Error number for SetAVTransportURI. */
    @Volatile var refuses: Int? = null

    /** What it read of the last video. */
    @Volatile var fetched: ByteArray? = null

    @Volatile var contentType: String? = null

    @Volatile var metadata = ""
    private var uri = ""

    val description
        get() = """<?xml version="1.0"?><root xmlns="urn:schemas-upnp-org:device-1-0"><device>
            <deviceType>urn:schemas-upnp-org:device:MediaRenderer:1</deviceType><friendlyName>$name</friendlyName><UDN>uuid:tv-1</UDN>
            <serviceList><service><serviceType>urn:schemas-upnp-org:service:RenderingControl:1</serviceType><controlURL>/rc</controlURL></service>
            <service><serviceType>urn:schemas-upnp-org:service:AVTransport:1</serviceType><controlURL>/av</controlURL></service></serviceList>
            </device></root>"""

    init {
        thread(isDaemon = true) {
            val packet = DatagramPacket(ByteArray(2048), 2048)
            while (!ssdp.isClosed) {
                try {
                    ssdp.receive(packet)
                    for (location in listOf("http://10.9.9.9/desc.xml", location)) {
                        val answer = "HTTP/1.1 200 OK\r\nST: x\r\nLOCATION: $location\r\n\r\n".toByteArray()
                        ssdp.send(DatagramPacket(answer, answer.size, packet.socketAddress))
                    }
                } catch (e: IOException) {
                    return@thread
                }
            }
        }
        thread(isDaemon = true) {
            while (!http.isClosed) {
                val client = try {
                    http.accept()
                } catch (e: IOException) {
                    return@thread
                }
                try {
                    client.use(::answer)
                } catch (e: IOException) {
                    // The phone hung up.
                }
            }
        }
    }

    private fun answer(client: Socket) {
        val input = client.getInputStream()
        val head = StringBuilder()
        while (!head.endsWith("\r\n\r\n")) head.append(input.read().also { if (it < 0) return }.toChar())
        val length = Regex("(?i)content-length: (\\d+)").find(head)?.groupValues?.get(1)?.toInt() ?: 0
        val body = String(input.readNBytes(length))
        if (head.startsWith("GET /desc.xml")) return client.send("200 OK", description)
        if (!head.startsWith("POST /av")) return client.send("404 Not Found", "")
        val action = Regex("(?i)soapaction: \"urn:schemas-upnp-org:service:AVTransport:1#(\\w+)\"").find(head)?.groupValues?.get(1).orEmpty()
        if (!action.startsWith("Get")) actions += if (action == "Seek") "Seek " + body.tag("Target") else action
        var answer = ""
        when (action) {
            "SetAVTransportURI" -> {
                refuses?.let {
                    return client.send("500 Internal Server Error", "<s:Envelope xmlns:s=\"x\"><s:Body><s:Fault><detail><UPnPError><errorCode>$it</errorCode></UPnPError></detail></s:Fault></s:Body></s:Envelope>")
                }
                uri = body.tag("CurrentURI")
                metadata = body.tag("CurrentURIMetaData")
                state = "STOPPED"
            }
            "Play" -> {
                if (fetched == null) fetch()
                state = "PLAYING"
            }
            "Pause" -> state = "PAUSED_PLAYBACK"
            "Stop" -> state = "STOPPED"
            "Seek" -> positionMs = DlnaControl.parseTime(body.tag("Target"))
            "GetTransportInfo" -> answer = "<CurrentTransportState>$state</CurrentTransportState><CurrentTransportStatus>OK</CurrentTransportStatus>"
            "GetPositionInfo" -> answer = "<TrackDuration>$duration</TrackDuration><RelTime>${DlnaControl.formatTime(positionMs)}</RelTime>"
        }
        client.send("200 OK", "<s:Envelope xmlns:s=\"x\"><s:Body><u:${action}Response xmlns:u=\"y\">$answer</u:${action}Response></s:Body></s:Envelope>")
    }

    private fun fetch() {
        val connection = URL(uri).openConnection(Proxy.NO_PROXY) as HttpURLConnection
        connection.setRequestProperty("Range", "bytes=0-")
        fetched = connection.inputStream.readBytes()
        contentType = connection.contentType
    }

    private fun String.tag(name: String): String =
        substringAfter("<$name>", "").substringBefore("</$name>").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&amp;", "&")

    private fun Socket.send(status: String, body: String) {
        val bytes = body.toByteArray()
        getOutputStream().write("HTTP/1.1 $status\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray() + bytes)
    }

    override fun close() {
        http.close()
        ssdp.close()
    }
}
