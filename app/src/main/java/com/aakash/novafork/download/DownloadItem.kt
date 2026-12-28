package com.aakash.novafork.download

import android.util.Log
import java.io.File
import java.io.IOException
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Where a download stands. Finished and cancelled ones leave the list. */
enum class DownloadState {
    WAITING,
    RUNNING,

    /** Paused by the user: stays so until resumed. */
    PAUSED,

    /** Stopped by a lost connection, by Android or with the app: goes on when the app is next opened. */
    INTERRUPTED,
}

/** One network video on its way into Movies/Nova Fork. */
data class DownloadItem(
    val videoId: Long,
    val title: String = "",
    /** The video's address when it was asked for: an id can come to mean another video (a restored library). */
    val uri: String = "",
    /** The unfinished file's MediaStore address, once there is one. */
    val target: String? = null,
    val copied: Long = 0L,
    /** The whole size, or 0 while it isn't known. */
    val total: Long = 0L,
    val validator: String? = null,
    val state: DownloadState = DownloadState.WAITING,
    /** Why it stopped, in a few words. */
    val note: String? = null,
) {
    /** 0 to 1, or null while the size isn't known. */
    val fraction: Float? get() = if (total > 0) (copied.toFloat() / total).coerceIn(0f, 1f) else null

    val active: Boolean get() = state == DownloadState.WAITING || state == DownloadState.RUNNING
}

/** The list of downloads on disk, so that they go on after the app was closed. */
internal class DownloadFile(private val file: File) {

    fun read(): List<DownloadItem> = try {
        if (!file.exists()) emptyList() else parse(file.readText())
    } catch (e: IOException) {
        Log.w(TAG, "Couldn't read the downloads", e)
        emptyList()
    }

    fun write(items: List<DownloadItem>) {
        try {
            if (items.isEmpty()) {
                file.delete()
                return
            }
            val fresh = File(file.path + ".new")
            fresh.writeText(format(items))
            if (!fresh.renameTo(file)) throw IOException("Couldn't replace ${file.name}")
        } catch (e: IOException) {
            Log.w(TAG, "Couldn't save the downloads", e)
        }
    }

    companion object {
        private const val TAG = "DownloadFile"

        fun format(items: List<DownloadItem>): String = JSONArray(
            items.map { item ->
                JSONObject()
                    .put("video", item.videoId)
                    .put("title", item.title)
                    .put("uri", item.uri)
                    .putOpt("target", item.target)
                    .put("copied", item.copied)
                    .put("total", item.total)
                    .putOpt("validator", item.validator)
                    .put("paused", item.state == DownloadState.PAUSED)
                    // A running one's note ("Reconnecting…") says nothing after a restart.
                    .putOpt("note", item.note.takeUnless { item.active })
            },
        ).toString()

        /** What was running or waiting when the app went away was interrupted. */
        fun parse(text: String): List<DownloadItem> = try {
            val array = JSONArray(text)
            (0 until array.length()).mapNotNull { index ->
                val json = array.optJSONObject(index) ?: return@mapNotNull null
                val id = json.optLong("video", -1L)
                if (id < 0) return@mapNotNull null
                DownloadItem(
                    videoId = id,
                    title = json.optString("title"),
                    uri = json.optString("uri"),
                    target = json.optString("target").ifEmpty { null },
                    copied = json.optLong("copied"),
                    total = json.optLong("total"),
                    validator = json.optString("validator").ifEmpty { null },
                    state = if (json.optBoolean("paused")) DownloadState.PAUSED else DownloadState.INTERRUPTED,
                    note = json.optString("note").ifEmpty { null },
                )
            }.distinctBy { it.videoId }
        } catch (e: JSONException) {
            Log.w(TAG, "The downloads file is damaged", e)
            emptyList()
        }
    }
}
