package com.aakash.novafork.data

import com.aakash.novafork.data.db.SourceEntity
import com.aakash.novafork.data.db.SourceType
import java.io.IOException

/**
 * Preferences › Library › "Network Sources on Wi-Fi Only" (owner's pick 26): with it on, nothing
 * is played, listed, scanned or downloaded from a share, a server or a stream link while the
 * phone is on mobile data.
 */
class WifiOnly(private val settings: SettingsStore, private val onMobileData: () -> Boolean) {
    val blocks: Boolean get() = settings.settings.value.networkWifiOnly && onMobileData()

    /** Throws when the network may not be used now. */
    fun check() {
        if (blocks) throw WifiOnlyException()
    }

    /** [scanners] of network sources, which then only scan on Wi-Fi. */
    fun scanners(scanners: Map<SourceType, SourceScanner>): Map<SourceType, SourceScanner> =
        scanners.mapValues { (_, scanner) ->
            object : SourceScanner by scanner {
                override suspend fun scan(source: SourceEntity, onProgress: (found: Int) -> Unit): List<ScannedVideo> {
                    check()
                    return scanner.scan(source, onProgress)
                }
            }
        }

    companion object {
        const val MESSAGE = "Waiting for Wi-Fi: network sources are off on mobile data"
    }
}

class WifiOnlyException : IOException(WifiOnly.MESSAGE)
