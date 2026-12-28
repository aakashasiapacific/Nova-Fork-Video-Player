package com.aakash.novafork.player

import com.aakash.novafork.data.LinkChange
import com.aakash.novafork.data.LinkTracker
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The playing network video carries on when the Wi-Fi returns (25). */
@OptIn(ExperimentalCoroutinesApi::class)
class NetworkRecoveryTest {
    private class FakeHost : NetworkRecovery.Host {
        override var playsNetworkVideo = true
        override var wantsToPlay = true
        override var failed = false
        override var positionMs = 60_000L
        override var blocked = false
        var blocks = 0
        override fun block() {
            blocks++
            fail(wantsToPlay)
        }
        var reopened = 0
        lateinit var recovery: NetworkRecovery

        /** What the player does: the failure is over, until it fails again. */
        var staysBroken = false
        override fun reopen() {
            reopened++
            recovery.onOpened()
            failed = staysBroken
            wantsToPlay = !staysBroken
            if (staysBroken) recovery.onFailed(true) else positionMs += 1
        }

        fun fail(wanted: Boolean = true) {
            failed = true
            wantsToPlay = false
            recovery.onFailed(wanted)
        }
    }

    private val changes = MutableSharedFlow<LinkChange>()
    private val wifiOnly = MutableStateFlow(false)

    private fun TestScope.host() = FakeHost().also {
        it.recovery = NetworkRecovery(backgroundScope, changes, it, now = { testScheduler.currentTime }, wifiOnly = wifiOnly)
        runCurrent()
    }

    @Test
    fun aFailedVideoOpensAgain() = runTest {
        val host = host()
        host.fail()
        changes.emit(LinkChange.LOST)
        advanceTimeBy(60_000)
        assertEquals(0, host.reopened)
        changes.emit(LinkChange.BACK)
        advanceTimeBy(2_500)
        assertEquals(1, host.reopened)
    }

    @Test
    fun triesAFewTimesWhileTheShareIsStillAway() = runTest {
        val host = host()
        host.staysBroken = true
        host.fail()
        changes.emit(LinkChange.BACK)
        advanceTimeBy(600_000)
        assertEquals(3, host.reopened)
    }

    @Test
    fun aStalledOneOpensAgainAndAPlayingOneIsLeftAlone() = runTest {
        val host = host()
        changes.emit(LinkChange.BACK)
        advanceTimeBy(2_500)
        assertEquals(1, host.reopened)

        val playing = host()
        changes.emit(LinkChange.BACK)
        repeat(30) {
            playing.positionMs += 1_000
            advanceTimeBy(1_000)
        }
        assertEquals(0, playing.reopened)
    }

    @Test
    fun pausedLocalAndLongForgottenOnesStay() = runTest {
        val paused = host().apply { wantsToPlay = false }
        val local = host().apply { playsNetworkVideo = false }
        val failedWhilePaused = host().apply { fail(wanted = false) }
        val old = host().apply { fail() }
        advanceTimeBy(6 * 60_000)
        changes.emit(LinkChange.BACK)
        advanceTimeBy(60_000)
        assertEquals(listOf(0, 0, 0, 0), listOf(paused, local, failedWhilePaused, old).map { it.reopened })
    }

    /** Wi-Fi only (26): mobile data stops it, the Wi-Fi carries it on. */
    @Test
    fun mobileDataStopsItUntilTheWifiIsBack() = runTest {
        val host = host().apply { blocked = true }
        changes.emit(LinkChange.BACK)
        advanceTimeBy(60_000)
        assertEquals(1 to 0, host.blocks to host.reopened)
        host.blocked = false
        changes.emit(LinkChange.BACK)
        advanceTimeBy(2_500)
        assertEquals(1, host.reopened)
    }

    /** Turned on while the video plays over mobile data (it goes on in a small window): it stops there too. */
    @Test
    fun turningWifiOnlyOnStopsItOnMobileData() = runTest {
        val host = host()
        val local = host().apply { playsNetworkVideo = false }
        wifiOnly.value = true
        runCurrent()
        assertEquals("on Wi-Fi it plays on", 0, host.blocks)
        wifiOnly.value = false
        runCurrent()
        listOf(host, local).forEach { it.blocked = true }
        wifiOnly.value = true
        runCurrent()
        assertEquals(1 to 0, host.blocks to local.blocks)
    }

    @Test
    fun onlyRealChangesOfTheNetworkCount() {
        val tracker = LinkTracker()
        assertNull("how it was at the start", tracker.onNetwork(1, mobile = false))
        assertNull(tracker.onNetwork(1, mobile = false))
        assertEquals(LinkChange.LOST, tracker.onLost(1))
        assertEquals(LinkChange.BACK, tracker.onNetwork(2, mobile = false))
        // Mobile data takes over before the Wi-Fi is reported lost.
        assertEquals(LinkChange.BACK, tracker.onNetwork(3, mobile = true))
        assertNull(tracker.onLost(2))
    }
}
