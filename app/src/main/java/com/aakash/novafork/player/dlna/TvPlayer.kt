package com.aakash.novafork.player.dlna

import android.util.Log
import com.aakash.novafork.player.PlayerDiagnostics
import com.aakash.novafork.sources.LocalVideoServer
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Plays on a DLNA TV what [PlayerController][com.aakash.novafork.player.PlayerController] would
 * play here (owner's pick 30). The TV fetches the video from [server] on this phone and decodes it
 * by itself, so it has to know the format. Its state is asked for once a second, which also shows
 * what its own remote does. Main thread only.
 */
internal class TvPlayer(
    val device: DlnaDevice,
    private var control: DlnaControl,
    private var server: LocalVideoServer,
    private val scope: CoroutineScope,
    /** Outlives the player: the TV is told to stop even as the player closes. */
    private val stopScope: CoroutineScope,
    private val host: Host,
    private val now: () -> Long,
    /** New ones once the phone is on another Wi-Fi, or on the same one again; null while nothing changed. */
    private val renew: () -> Pair<DlnaControl, LocalVideoServer>? = { null },
) {
    interface Host {
        /** Where to start, asked when the TV begins to play; null = the beginning. */
        val startPositionMs: Long?
        fun onTvPlaying()
        fun onTvPaused()
        fun onTvBuffering()
        fun onTvTime(positionMs: Long, durationMs: Long)
        fun onTvEnded()
        fun onTvError(message: String)
    }

    var isPlaying = false
        private set

    /** -1 until the TV told. */
    var timeMs = -1L
        private set
    var durationMs = -1L
        private set

    private val commands = Mutex()
    private var job: Job? = null
    private var wanted = false
    private var loaded = false
    private var started = false

    /** Answers from just after a command may still tell of the time before it. */
    private var commandAt = 0L

    /** Hands [content] to the TV; it plays once [play] was called too. [knownDurationMs] is for a TV that doesn't tell. */
    fun load(content: TvContent, title: String, extension: String, knownDurationMs: Long = -1L) {
        unload()
        durationMs = knownDurationMs
        renew()?.let { (newControl, newServer) ->
            server.close()
            control = newControl
            server = newServer
        }
        job = scope.launch {
            try {
                val url = withContext(Dispatchers.IO) { server.serve(content, extension) }
                commands.withLock {
                    // Some TVs take a new video only once the last one is stopped.
                    quietly { control.stop() }
                    control.load(url, title, content.mimeType)
                    loaded = true
                    if (wanted) control.play()
                }
                watch(extension)
            } catch (e: CancellationException) {
                throw e
            } catch (e: DlnaRefusedException) {
                PlayerDiagnostics.record("tv: refused the video (${e.code})")
                fail(if (e.isFormat || e.code == 0 || e.code in 700..799) cantPlay(extension) else UNREACHABLE)
            } catch (e: IOException) {
                PlayerDiagnostics.record("tv: ${e.javaClass.simpleName}")
                fail(UNREACHABLE)
            }
        }
    }

    fun play() {
        wanted = true
        if (loaded) command("play") { control.play() }
    }

    fun pause() {
        wanted = false
        if (!started) return
        isPlaying = false
        command("pause") { control.pause() }
        host.onTvPaused()
    }

    fun seekTo(positionMs: Long) {
        if (started) command("seek") { control.seek(positionMs) }
    }

    /** The next video can't go to the TV: the one before doesn't play on meanwhile. */
    fun stop() {
        unload()
        command("stop") { control.stop() }
    }

    /** Forgets the video without telling the TV: another one follows, or [close]. */
    fun unload() {
        job?.cancel()
        job = null
        loaded = false
        started = false
        wanted = false
        isPlaying = false
        timeMs = -1L
        durationMs = -1L
    }

    /** Stops the TV, and then the server it reads from. */
    fun close() {
        unload()
        stopScope.launch {
            withTimeoutOrNull(STOP_TIMEOUT_MS) { quietly { control.stop() } }
            server.close()
        }
    }

    private fun command(name: String, send: suspend () -> Unit) {
        commandAt = now()
        scope.launch {
            commands.withLock { quietly(name, send) }
            commandAt = now()
        }
    }

    private suspend fun quietly(name: String = "", send: suspend () -> Unit): Boolean = try {
        send()
        true
    } catch (e: IOException) {
        if (name.isNotEmpty()) {
            PlayerDiagnostics.record("tv: $name failed, ${(e as? DlnaRefusedException)?.code ?: e.javaClass.simpleName}")
        }
        false
    }

    private suspend fun watch(extension: String) {
        var silent = 0
        var idleSince = now()
        var seekTries = 0
        while (true) {
            delay(POLL_MS)
            val status = try {
                control.status().also { silent = 0 }
            } catch (e: IOException) {
                Log.d(TAG, "No answer: ${e.javaClass.simpleName}")
                if (++silent >= MAX_SILENT) return fail(UNREACHABLE)
                continue
            }
            if (now() - commandAt < SETTLE_MS) continue
            if (status.durationMs > 0) durationMs = status.durationMs
            when (status.state) {
                "PLAYING" -> {
                    if (!started) {
                        val from = host.startPositionMs?.takeIf { it > 0 }
                        // Many TVs only take a seek once they play, and not always the first time.
                        if (from != null && seekTries < MAX_SEEK_TRIES) {
                            seekTries++
                            if (!commands.withLock { quietly("seek") { control.seek(from) } }) continue
                        }
                        started = true
                        commandAt = now()
                        if (!wanted) {
                            // Paused here while the TV was getting ready.
                            command("pause") { control.pause() }
                            host.onTvPaused()
                            continue
                        }
                    }
                    isPlaying = true
                    host.onTvPlaying()
                    tell(status)
                }
                "PAUSED_PLAYBACK" -> if (started) {
                    if (isPlaying) host.onTvPaused()
                    isPlaying = false
                    tell(status)
                }
                "TRANSITIONING" -> {
                    idleSince = now()
                    if (wanted) host.onTvBuffering()
                }
                "STOPPED", "NO_MEDIA_PRESENT" -> when {
                    !started -> {
                        if (!wanted) idleSince = now()
                        if (status.failed || now() - idleSince > START_TIMEOUT_MS) return fail(cantPlay(extension))
                    }
                    durationMs > 0 && timeMs >= durationMs - END_MS -> {
                        isPlaying = false
                        job = null
                        return host.onTvEnded()
                    }
                    status.failed -> return fail(cantPlay(extension))
                    // Stopped with the TV's own remote: Try Again loads it again and goes on from there.
                    else -> return fail("Stopped on ${device.name}")
                }
            }
        }
    }

    private fun tell(status: DlnaControl.Status) {
        if (status.positionMs < 0) return
        timeMs = status.positionMs
        host.onTvTime(status.positionMs, durationMs)
    }

    private fun fail(message: String) {
        loaded = false
        isPlaying = false
        host.onTvError(if (message == UNREACHABLE) "${device.name} doesn't answer. Check that it is on and on the same Wi-Fi" else message)
    }

    private fun cantPlay(extension: String): String =
        "${device.name} can't play this video (${extension.uppercase(Locale.ROOT)}). A TV only plays the formats it knows itself"

    private companion object {
        const val TAG = "TvPlayer"
        const val UNREACHABLE = ""
        const val POLL_MS = 1_000L
        const val SETTLE_MS = 1_200L
        const val MAX_SILENT = 5
        const val MAX_SEEK_TRIES = 4
        const val START_TIMEOUT_MS = 20_000L
        const val STOP_TIMEOUT_MS = 4_000L
        const val END_MS = 10_000L
    }
}
