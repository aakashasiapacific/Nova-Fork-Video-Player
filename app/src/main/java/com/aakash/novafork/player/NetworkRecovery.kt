package com.aakash.novafork.player

import android.os.SystemClock
import com.aakash.novafork.data.LinkChange
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch

/**
 * Carries a network video on when the Wi-Fi returns (owner's pick 25): one that failed while it
 * was to play is opened again where it was, and so is one that stands still because its
 * connection went with the old network. Main thread only.
 */
internal class NetworkRecovery(
    private val scope: CoroutineScope,
    changes: Flow<LinkChange>,
    private val host: Host,
    private val now: () -> Long = SystemClock::elapsedRealtime,
    /** Wi-Fi Only, each time it is turned on or off. */
    wifiOnly: Flow<Boolean> = emptyFlow(),
) {
    interface Host {
        /** A network video is open on this device. */
        val playsNetworkVideo: Boolean

        /** It is to play: not paused by anyone. */
        val wantsToPlay: Boolean
        val failed: Boolean
        val positionMs: Long

        /** The video may not use the network there is now (mobile data, see [com.aakash.novafork.data.WifiOnly]). */
        val blocked: Boolean

        /** Stops the video and says why. */
        fun block()

        /** Opens the video again where it is, with the tracks chosen. */
        fun reopen()
    }

    /** When the video failed though it was to play; null once another is opened. */
    private var brokeAt: Long? = null
    private var job: Job? = null

    init {
        scope.launch {
            changes.collect { change ->
                job?.cancel()
                when {
                    change != LinkChange.BACK -> Unit
                    host.blocked -> stopIfBlocked()
                    else -> job = scope.launch { carryOn() }
                }
            }
        }
        scope.launch { wifiOnly.collect { on -> if (on) stopIfBlocked() } }
    }

    private fun stopIfBlocked() {
        if (host.blocked && host.playsNetworkVideo && !host.failed) host.block()
    }

    /** The video failed; [wanted] = it was playing or about to. */
    fun onFailed(wanted: Boolean) {
        if (wanted && host.playsNetworkVideo) brokeAt = now()
    }

    /** Another video, or this one by hand: what broke before no longer matters. */
    fun onOpened() {
        brokeAt = null
    }

    private suspend fun carryOn() {
        var place = host.positionMs
        // A share can take a few seconds to be found again.
        for (wait in CHECKS_MS) {
            delay(wait)
            if (!host.playsNetworkVideo) return
            val broke = brokeAt
            if (host.failed) {
                // Long forgotten: a video that starts by itself then would only startle.
                if (broke == null || now() - broke > FORGOTTEN_MS) return
                PlayerDiagnostics.record("network back: opening again")
                host.reopen()
            } else {
                if (!host.wantsToPlay) return
                val at = host.positionMs
                if (at == place) {
                    PlayerDiagnostics.record("network back: standing still, opening again")
                    host.reopen()
                }
                place = at
            }
        }
    }

    private companion object {
        val CHECKS_MS = listOf(2_000L, 6_000L, 10_000L)
        const val FORGOTTEN_MS = 5 * 60_000L
    }
}
