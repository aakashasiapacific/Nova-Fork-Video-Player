package com.aakash.novafork

import android.app.ActivityManager
import android.app.ApplicationStartInfo
import android.content.Context
import android.os.Build
import android.os.Process
import android.os.SystemClock
import android.os.Trace
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.profileinstaller.ProfileVerifier
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * How long the app takes to open, on the phone it is used on: each start from nothing is timed as it
 * happens and the last ones are kept, for Preferences › About › Library Diagnostics. Nothing is sent
 * anywhere. Android 15 and later tell when the icon was tapped; before that the time runs from the
 * moment the app's process began, which leaves out what Android did before it.
 */
object StartTimes {
    /** One start, in ms from the tap (or from the process, see [fromTap]). */
    data class Start(
        val at: Long,
        val build: Int,
        /** The app's own code begins. */
        val appMs: Int,
        /** The screen begins to be made. */
        val screenMs: Int,
        /** Home is drawn. */
        val drawnMs: Int,
        /** Its big picture is there too; null when it never came (no pictures, another page). */
        val pictureMs: Int?,
        val fromTap: Boolean,
    )

    private const val FILE = "start_times.txt"
    private const val KEPT = 12
    private const val TAG = "NovaStart"

    /** A process older than this when the screen comes was started for something else (a widget, a scan). */
    private const val COLD_WITHIN_MS = 4_000L

    private val processAt by lazy { Process.getStartElapsedRealtime() }
    private var appAt = 0L
    private var screenAt = 0L
    private var drawnAt = 0L
    private var pictureAt = 0L
    private var cold = false

    /** Set once the first start of this process is written down (or there is none to write). */
    private var done = false

    /** Home has been on screen: what comes to it from here on may arrive with a movement. */
    val homeShown: Boolean get() = drawnAt != 0L

    fun onAppCreate() {
        appAt = SystemClock.elapsedRealtime()
    }

    fun onScreenCreate() {
        if (screenAt != 0L) return
        screenAt = SystemClock.elapsedRealtime()
        cold = screenAt - processAt < COLD_WITHIN_MS
    }

    fun onDrawn() {
        if (drawnAt == 0L) drawnAt = SystemClock.elapsedRealtime()
    }

    fun onPicture() {
        if (pictureAt == 0L) pictureAt = SystemClock.elapsedRealtime()
    }

    /** Names a part of the start for a system trace (tools/device); costs nothing while none is taken. */
    inline fun <T> part(name: String, block: () -> T): T {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || !Trace.isEnabled()) return block()
        Trace.beginAsyncSection("Opening: $name", name.hashCode())
        try {
            return block()
        } finally {
            Trace.endAsyncSection("Opening: $name", name.hashCode())
        }
    }

    /** A few seconds after the start: writes it down. Off the main thread. */
    suspend fun keep(context: Context) = withContext(Dispatchers.IO) {
        if (done || !cold || drawnAt == 0L) return@withContext
        done = true
        try {
            val tappedAt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) tappedAt(context) else null
            val from = tappedAt ?: processAt
            val start = Start(
                at = System.currentTimeMillis(),
                build = BuildConfig.VERSION_CODE,
                appMs = (appAt - from).toInt(),
                screenMs = (screenAt - from).toInt(),
                drawnMs = (drawnAt - from).toInt(),
                pictureMs = if (pictureAt == 0L) null else (pictureAt - from).toInt().coerceAtLeast((drawnAt - from).toInt()),
                fromTap = tappedAt != null,
            )
            Log.i(TAG, "drawn ${start.drawnMs} ms, picture ${start.pictureMs} ms, app ${start.appMs}, screen ${start.screenMs}, from ${if (start.fromTap) "tap" else "process"}")
            val file = File(context.filesDir, FILE)
            file.writeText((listOf(start) + read(file)).take(KEPT).joinToString("\n", transform = ::encode))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't keep how long the start took", e)
        }
    }

    /** When this start's icon was tapped, on the [SystemClock.elapsedRealtime] clock. */
    @RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
    private fun tappedAt(context: Context): Long? {
        val manager = context.getSystemService(ActivityManager::class.java) ?: return null
        val info = manager.getHistoricalProcessStartReasons(1).firstOrNull() ?: return null
        if (info.pid != Process.myPid()) return null
        val launch = info.startupTimestamps[ApplicationStartInfo.START_TIMESTAMP_LAUNCH] ?: return null
        // System.nanoTime, which stands still while the phone sleeps, as uptimeMillis does.
        val ago = System.nanoTime() - launch
        val at = SystemClock.elapsedRealtime() - ago / 1_000_000
        return at.takeIf { it in (processAt - 5_000)..processAt }
    }

    /** The starts kept, newest first. */
    fun recent(context: Context): List<Start> = try {
        read(File(context.filesDir, FILE))
    } catch (e: Exception) {
        emptyList()
    }

    private fun read(file: File): List<Start> = if (file.isFile) file.readLines().mapNotNull(::decode) else emptyList()

    internal fun encode(s: Start): String =
        listOf(s.at, s.build, s.appMs, s.screenMs, s.drawnMs, s.pictureMs ?: -1, if (s.fromTap) 1 else 0).joinToString(" ")

    internal fun decode(line: String): Start? {
        val n = line.trim().split(' ').map { it.toLongOrNull() ?: return null }
        if (n.size != 7) return null
        return Start(
            at = n[0],
            build = n[1].toInt(),
            appMs = n[2].toInt(),
            screenMs = n[3].toInt(),
            drawnMs = n[4].toInt(),
            pictureMs = n[5].toInt().takeIf { it >= 0 },
            fromTap = n[6] == 1L,
        )
    }

    /** Whether Android has turned the parts the start needs into machine code yet (it does so overnight after an install). */
    fun compiled(): String? = try {
        val status = ProfileVerifier.getCompilationStatusAsync().get(2, TimeUnit.SECONDS)
        when {
            status.isCompiledWithProfile -> "yes"
            status.hasProfileEnqueuedForCompilation() -> "not yet, Android does it while the phone charges unused"
            else -> "no (code ${status.profileInstallResultCode})"
        }
    } catch (e: Exception) {
        null
    }
}
