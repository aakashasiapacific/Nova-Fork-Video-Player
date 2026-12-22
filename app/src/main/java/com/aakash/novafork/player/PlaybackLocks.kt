package com.aakash.novafork.player

import android.content.Context
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log

/**
 * Keeps the processor (and the Wi-Fi, for what comes over it) awake with the screen off while a
 * cast or background play needs them: Android only does so by itself while sound comes out of
 * this phone, which it doesn't during a cast or while the next video loads. Taken for
 * [TIMEOUT_MS] at a time and renewed as playback goes on, so nothing is ever held for long by
 * mistake. Main thread only.
 */
internal class PlaybackLocks(context: Context) {
    private val handler = Handler(Looper.getMainLooper())
    private val wakeLock: PowerManager.WakeLock? = context.getSystemService(PowerManager::class.java)
        ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "$TAG:playback")
        ?.apply { setReferenceCounted(false) }

    // High performance, as media players use: the low-latency mode only works with the screen on.
    @Suppress("DEPRECATION")
    private val wifiLock: WifiManager.WifiLock? = context.applicationContext.getSystemService(WifiManager::class.java)
        ?.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "$TAG:playback")
        ?.apply { setReferenceCounted(false) }

    private var held = false
    private var heldWifi = false
    private var takenAt = 0L
    private val timeout = Runnable { release() }

    /** [awake] = playback needs the phone awake now (see [PlaybackRules.keepsAwake]); [network] = and its Wi-Fi. */
    fun update(awake: Boolean, network: Boolean) {
        if (!awake) {
            release()
            return
        }
        val now = SystemClock.elapsedRealtime()
        if (held && heldWifi == network && now - takenAt < RENEW_MS) return
        if (!held) PlayerDiagnostics.record("awake: held${if (network) " with Wi-Fi" else ""}")
        held = true
        heldWifi = network
        takenAt = now
        handler.removeCallbacks(timeout)
        handler.postDelayed(timeout, TIMEOUT_MS)
        try {
            wakeLock?.acquire(TIMEOUT_MS)
            if (network) wifiLock?.acquire() else letGoOfWifi()
        } catch (e: RuntimeException) {
            Log.w(TAG, "Couldn't keep the phone awake", e)
        }
    }

    fun release() {
        if (!held) return
        held = false
        handler.removeCallbacks(timeout)
        try {
            if (wakeLock?.isHeld == true) wakeLock.release()
        } catch (e: RuntimeException) {
            // It timed out in the same moment.
            Log.w(TAG, "The wake lock was gone already", e)
        }
        letGoOfWifi()
        PlayerDiagnostics.record("awake: let go")
    }

    private fun letGoOfWifi() {
        heldWifi = false
        try {
            if (wifiLock?.isHeld == true) wifiLock.release()
        } catch (e: RuntimeException) {
            Log.w(TAG, "The Wi-Fi lock was gone already", e)
        }
    }

    private companion object {
        const val TAG = "NovaFork"
        const val TIMEOUT_MS = 10 * 60_000L
        const val RENEW_MS = 60_000L
    }
}
