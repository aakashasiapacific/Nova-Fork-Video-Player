package com.aakash.novafork.player.dlna

import android.util.Log
import java.io.IOException
import java.net.DatagramPacket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.xmlpull.v1.XmlPullParserException
import kotlin.coroutines.coroutineContext

/**
 * Finds DLNA TVs on the Wi-Fi: asks everyone (SSDP) every few seconds while the list of devices is
 * open, and reads each answerer's description. Main thread only.
 */
internal class DlnaDiscovery(
    private val scope: CoroutineScope,
    private val http: () -> OkHttpClient,
    private val lan: () -> LanNetwork?,
    private val target: InetSocketAddress = InetSocketAddress(InetAddress.getByName(SSDP_ADDRESS), SSDP_PORT),
    private val onChanged: () -> Unit,
) {
    private var job: Job? = null

    /** By description address, with the number of rounds since each last answered. */
    private val found = LinkedHashMap<String, Pair<DlnaDevice, Int>>()

    fun start() {
        if (job?.isActive == true) return
        job = scope.launch {
            while (true) {
                try {
                    round()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Looking for TVs failed: ${e.javaClass.simpleName}")
                }
                delay(PAUSE_MS)
            }
        }
    }

    /** Stops looking; what was found stays, and is there at once the next time. */
    fun stop() {
        job?.cancel()
        job = null
    }

    fun rescan() {
        stop()
        start()
    }

    val devices: List<DlnaDevice> get() = found.values.map { it.first }.distinctBy { it.id }

    fun find(id: String): DlnaDevice? = devices.firstOrNull { it.id == id }

    private suspend fun round() {
        val network = withContext(Dispatchers.IO) { lan() }
        if (network == null) {
            found.clear()
            onChanged()
            return
        }
        val client = network.client(http()).newBuilder().cache(null).followRedirects(false).callTimeout(DESCRIPTION_SECONDS, TimeUnit.SECONDS).build()
        val answered = HashSet<String>()
        search(network).collect { location ->
            if (answered.size >= MAX_DEVICES || !answered.add(location)) return@collect
            val device = found[location]?.first ?: withContext(Dispatchers.IO) { describe(client, location) } ?: return@collect
            found[location] = device to 0
            onChanged()
        }
        for ((location, entry) in found.toList()) {
            if (location in answered) continue
            // One lost packet doesn't make a TV disappear.
            if (entry.second + 1 >= MAX_MISSES) found.remove(location) else found[location] = entry.first to entry.second + 1
        }
        onChanged()
    }

    /** Asks once and reports the description addresses that come back in the next seconds. */
    private fun search(network: LanNetwork): Flow<String> = flow {
        MulticastSocket(null).use { socket ->
            network.bind(socket)
            socket.bind(InetSocketAddress(network.address, 0))
            socket.timeToLive = 2
            socket.soTimeout = READ_STEP_MS
            repeat(2) {
                for (type in SEARCH_TYPES) {
                    val question = "M-SEARCH * HTTP/1.1\r\nHOST: $SSDP_ADDRESS:$SSDP_PORT\r\nMAN: \"ssdp:discover\"\r\nMX: 2\r\nST: $type\r\n\r\n"
                    val bytes = question.toByteArray(Charsets.US_ASCII)
                    socket.send(DatagramPacket(bytes, bytes.size, target))
                }
            }
            val until = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(LISTEN_MS)
            val packet = DatagramPacket(ByteArray(PACKET_BYTES), PACKET_BYTES)
            while (System.nanoTime() < until) {
                coroutineContext.ensureActive()
                packet.length = PACKET_BYTES
                try {
                    socket.receive(packet)
                } catch (e: SocketTimeoutException) {
                    continue
                }
                val location = locationOf(String(packet.data, 0, packet.length, Charsets.ISO_8859_1)) ?: continue
                // A device speaks for itself only: never send this phone to another address.
                if (location.toHttpUrlOrNull()?.host == packet.address.hostAddress) emit(location)
            }
        }
    }.flowOn(Dispatchers.IO)

    private fun describe(client: OkHttpClient, location: String): DlnaDevice? = try {
        client.newCall(Request.Builder().url(location).build()).execute().use { response ->
            val source = response.body?.source()
            if (!response.isSuccessful || source == null) return null
            source.request(MAX_DESCRIPTION_BYTES)
            DlnaDevice.parse(source.buffer.readUtf8(minOf(source.buffer.size, MAX_DESCRIPTION_BYTES)), location)
        }
    } catch (e: IOException) {
        null
    } catch (e: XmlPullParserException) {
        null
    }

    companion object {
        private const val TAG = "DlnaDiscovery"
        private const val SSDP_ADDRESS = "239.255.255.250"
        private const val SSDP_PORT = 1900
        private const val LISTEN_MS = 3_500L
        private const val READ_STEP_MS = 300
        private const val PAUSE_MS = 4_000L
        private const val DESCRIPTION_SECONDS = 4L
        private const val PACKET_BYTES = 4096
        private const val MAX_DESCRIPTION_BYTES = 256L * 1024
        private const val MAX_MISSES = 3
        private const val MAX_DEVICES = 32
        private val SEARCH_TYPES = listOf("urn:schemas-upnp-org:device:MediaRenderer:1", "urn:schemas-upnp-org:service:AVTransport:1")

        fun locationOf(answer: String): String? {
            val lines = answer.split("\r\n")
            if (!lines.first().startsWith("HTTP/1.1 200")) return null
            return lines.firstOrNull { it.startsWith("location:", ignoreCase = true) }?.substringAfter(':')?.trim()
        }
    }
}
