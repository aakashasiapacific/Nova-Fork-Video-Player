package com.aakash.novafork.data

import android.app.Application
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.test.core.app.ApplicationProvider
import com.aakash.novafork.data.db.SourceEntity
import com.aakash.novafork.data.db.SourceType
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetworkCapabilities

/** Network sources on Wi-Fi only (26). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WifiOnlyTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val settings = FakeSettingsStore(Settings())
    private val watch = NetworkWatch(app)
    private val rule = WifiOnly(settings) { watch.onMobileData }

    private fun network(vararg transports: Int) {
        val manager = app.getSystemService(ConnectivityManager::class.java)
        val capabilities = ShadowNetworkCapabilities.newInstance()
        transports.forEach { shadowOf(capabilities).addTransportType(it) }
        shadowOf(manager).setNetworkCapabilities(manager.activeNetwork, capabilities)
    }

    @Test
    fun blocksOnMobileDataOnlyAndOnlyWhenOn() {
        network(NetworkCapabilities.TRANSPORT_CELLULAR)
        assertFalse("off by default", rule.blocks)
        settings.update { it.copy(networkWifiOnly = true) }
        assertTrue(rule.blocks)
        network(NetworkCapabilities.TRANSPORT_CELLULAR, NetworkCapabilities.TRANSPORT_VPN)
        assertTrue(rule.blocks)
        network(NetworkCapabilities.TRANSPORT_WIFI)
        assertFalse(rule.blocks)
        network(NetworkCapabilities.TRANSPORT_WIFI, NetworkCapabilities.TRANSPORT_VPN)
        assertFalse(rule.blocks)
        network(NetworkCapabilities.TRANSPORT_ETHERNET)
        assertFalse(rule.blocks)
    }

    @Test
    fun aScanSaysWhyItDidNotRun() = runBlocking {
        network(NetworkCapabilities.TRANSPORT_CELLULAR)
        settings.update { it.copy(networkWifiOnly = true) }
        var scans = 0
        val scanner = object : SourceScanner {
            override suspend fun scan(source: SourceEntity, onProgress: (found: Int) -> Unit): List<ScannedVideo> {
                scans++
                return emptyList()
            }
        }
        val wrapped = rule.scanners(mapOf(SourceType.SMB to scanner)).getValue(SourceType.SMB)
        val source = SourceEntity(type = SourceType.SMB, name = "NAS", location = "smb://nas/tv")
        try {
            wrapped.scan(source)
            fail()
        } catch (e: WifiOnlyException) {
            assertEquals(WifiOnly.MESSAGE, e.message)
        }
        settings.update { it.copy(networkWifiOnly = false) }
        wrapped.scan(source)
        assertEquals(1, scans)
    }

    /** Opened without any network: Android reports nothing then, so the first one is the return. */
    @Test
    fun theFirstNetworkAfterAStartWithoutOneIsAReturn() = runBlocking {
        val manager = app.getSystemService(ConnectivityManager::class.java)
        val network = checkNotNull(manager.activeNetwork)
        val before = shadowOf(manager).networkCallbacks.toSet()
        @Suppress("DEPRECATION")
        shadowOf(manager).setActiveNetworkInfo(null)
        val offline = NetworkWatch(app)
        val change = async(start = CoroutineStart.UNDISPATCHED) { offline.changes.first() }
        val capabilities = ShadowNetworkCapabilities.newInstance()
        shadowOf(capabilities).addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
        (shadowOf(manager).networkCallbacks - before).forEach { it.onCapabilitiesChanged(network, capabilities) }
        assertEquals(LinkChange.BACK, withTimeout(2_000) { change.await() })
    }
}
