package com.aakash.novafork.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.util.Log
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * The device's network as it comes and goes. Unlike [Connectivity] it doesn't ask for the
 * internet: a share at home is there on a Wi-Fi without any.
 */
class NetworkWatch(context: Context) {
    private val manager: ConnectivityManager? =
        context.applicationContext.getSystemService(ConnectivityManager::class.java)
    // Without a network now the first one to come is a return: Android reports nothing until then.
    private val tracker = LinkTracker(connected = isConnected)
    private val _changes = MutableSharedFlow<LinkChange>(extraBufferCapacity = 8, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** Emits when the network goes, comes back, or gives way to another one. */
    val changes: SharedFlow<LinkChange> = _changes.asSharedFlow()

    init {
        try {
            manager?.registerDefaultNetworkCallback(
                object : ConnectivityManager.NetworkCallback() {
                    // Comes after onAvailable for every network, and tells what kind it is.
                    override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                        tracker.onNetwork(network.hashCode(), networkCapabilities.isMobileOnly())?.let(_changes::tryEmit)
                    }

                    override fun onLost(network: Network) {
                        tracker.onLost(network.hashCode())?.let(_changes::tryEmit)
                    }
                },
            )
        } catch (e: RuntimeException) {
            // SecurityException, or too many callbacks for this app: Try Again and Refresh still work.
            Log.w("NetworkWatch", "Can't watch the network", e)
        }
    }

    /** Whether there is a network at all; true when the system can't tell. */
    val isConnected: Boolean
        get() = try {
            manager == null || manager.activeNetwork != null
        } catch (e: SecurityException) {
            true
        }

    /** Whether everything goes over mobile data now: no Wi-Fi and no cable. */
    val onMobileData: Boolean
        get() = try {
            manager?.activeNetwork?.let { manager.getNetworkCapabilities(it) }?.isMobileOnly() == true
        } catch (e: SecurityException) {
            false
        }

    // A VPN has the transports of what it runs over as well.
    private fun NetworkCapabilities.isMobileOnly(): Boolean =
        hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) &&
            !hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
            !hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
}

enum class LinkChange { LOST, BACK }

/**
 * Tells real changes of the network from the many reports about the same one.
 * [connected]: whether there is a network at the start, which then isn't a change.
 */
internal class LinkTracker(connected: Boolean = true) {
    private var current: Int? = null
    private var mobile = false
    private var seenAny = !connected

    /** [LinkChange.BACK] when [id] is another network than before; null for the first one (how it was at the start). */
    @Synchronized
    fun onNetwork(id: Int, mobile: Boolean): LinkChange? {
        val same = current == id && this.mobile == mobile
        current = id
        this.mobile = mobile
        val first = !seenAny
        seenAny = true
        return if (same || first) null else LinkChange.BACK
    }

    /** Null when another network has taken over already. */
    @Synchronized
    fun onLost(id: Int): LinkChange? {
        seenAny = true
        if (current != id) return null
        current = null
        return LinkChange.LOST
    }
}
