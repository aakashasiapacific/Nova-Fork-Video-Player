package com.aakash.novafork.player.dlna

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import okhttp3.OkHttpClient

/** The Wi-Fi (or cable) this phone is on, also when mobile data or a VPN is what Android prefers. */
internal data class LanNetwork(val address: InetAddress, private val network: Network?) {
    fun bind(socket: DatagramSocket) {
        network?.bindSocket(socket)
    }

    fun client(base: OkHttpClient): OkHttpClient =
        if (network == null) base else base.newBuilder().socketFactory(network.socketFactory).build()

    companion object {
        /** Null without a Wi-Fi. */
        @Suppress("DEPRECATION")
        fun find(context: Context): LanNetwork? {
            val manager = context.getSystemService(ConnectivityManager::class.java) ?: return null
            for (network in manager.allNetworks) {
                val capabilities = manager.getNetworkCapabilities(network) ?: continue
                val local = capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                    capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
                if (!local || capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue
                val address = manager.getLinkProperties(network)?.linkAddresses
                    ?.map { it.address }
                    ?.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
                    ?: continue
                return LanNetwork(address, network)
            }
            return null
        }
    }
}
