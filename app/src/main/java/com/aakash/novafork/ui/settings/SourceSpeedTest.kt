package com.aakash.novafork.ui.settings

import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.aakash.novafork.AppGraph
import com.aakash.novafork.NovaApp
import com.aakash.novafork.sources.RemoteFiles
import com.aakash.novafork.sources.SpeedTest
import com.aakash.novafork.ui.common.IosColors
import com.aakash.novafork.ui.common.IosSpinner
import com.aakash.novafork.ui.common.IosTextButton
import com.aakash.novafork.ui.model.SourceUi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** A source's speed test, under its row in Preferences: running, or its result. Leaving the page stops it. */
@Stable
internal class SourceSpeedTest(private val graph: AppGraph, private val sourceId: Long, private val scope: CoroutineScope) {
    var running by mutableStateOf(false)
        internal set
    var mbps by mutableStateOf<Double?>(null)
        internal set
    var error by mutableStateOf<String?>(null)
        internal set
    private var job: Job? = null

    fun start() {
        job?.cancel()
        running = true
        mbps = null
        error = null
        job = scope.launch {
            try {
                val source = graph.library.source(sourceId) ?: return@launch
                val video = SpeedTest.pick(graph.library, sourceId)
                if (video == null) {
                    error = "Scan this source first: the test reads one of its videos"
                } else {
                    val test = SpeedTest({ from, uri, at -> graph.remoteFiles.open(from, uri, at) })
                    mbps = test.run(source, video) { mbps = it }
                }
            } catch (e: CancellationException) {
                mbps = null
                throw e
            } catch (e: Exception) {
                Log.w("SourceSpeedTest", "The speed test failed", e)
                mbps = null
                error = e.message ?: "The test failed"
            } finally {
                running = false
            }
        }
    }

    fun stop() {
        job?.cancel()
        running = false
    }
}

/** Null for sources only libVLC's own modules can read (FTP, SFTP, NFS) and for those on the device. */
@Composable
internal fun rememberSourceSpeedTest(source: SourceUi): SourceSpeedTest? {
    if (!RemoteFiles.canRead(source.type)) return null
    val graph = (LocalContext.current.applicationContext as? NovaApp)?.graph ?: return null
    val scope = rememberCoroutineScope()
    return remember(source.id) { SourceSpeedTest(graph, source.id, scope) }
}

@Composable
internal fun SpeedTestLine(test: SourceSpeedTest) {
    val mbps = test.mbps
    val error = test.error
    if (!test.running && mbps == null && error == null) return
    Row(
        // One height while it runs and after, so the list below never jumps.
        Modifier.fillMaxWidth().padding(start = SpeedTestInset, end = 16.dp, bottom = 10.dp).heightIn(min = SpeedTestHeight),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (test.running) IosSpinner(Modifier.size(16.dp), strokeWidth = 2.dp)
        Column(Modifier.weight(1f)) {
            Text(
                text = when {
                    error != null -> error
                    mbps != null -> SpeedTest.label(mbps)
                    else -> "Testing the speed…"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (mbps != null && !test.running) {
                Text(SpeedTest.enoughFor(mbps), style = MaterialTheme.typography.bodySmall, color = IosColors.SecondaryLabel)
            }
        }
        if (test.running) IosTextButton(onClick = test::stop, modifier = Modifier.height(SpeedTestHeight), contentPadding = PaddingValues(horizontal = 12.dp)) { Text("Stop") }
    }
}

/** Under the row's name, past its icon. */
private val SpeedTestInset = 58.dp
private val SpeedTestHeight = 40.dp
