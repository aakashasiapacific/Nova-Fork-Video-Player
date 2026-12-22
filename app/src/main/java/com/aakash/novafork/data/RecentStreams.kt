package com.aakash.novafork.data

import android.content.Context
import android.content.SharedPreferences
import com.aakash.novafork.data.backup.UriSecrets
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** A link opened with "Open Network Stream". [shown] has its password or token masked. */
data class RecentStream(val url: String, val openedAt: Long) {
    val shown: String get() = UriSecrets.redact(url)
}

/**
 * The stream links opened last (owner's pick 28), newest first, to open again. They are kept with
 * the settings, so they travel with a backup; links with a password or token sit under a key of
 * their own that says "secret", which a backup without secrets leaves out, as it leaves out
 * saved streams with one.
 */
class RecentStreams(private val prefs: SharedPreferences) {
    constructor(context: Context) :
        this(context.applicationContext.getSharedPreferences(PrefsSettingsStore.PREFS_NAME, Context.MODE_PRIVATE))

    fun list(): List<RecentStream> =
        (read(KEY) + read(KEY_SECRET)).distinctBy { it.url }.sortedByDescending { it.openedAt }.take(MAX)

    fun opened(url: String, at: Long = System.currentTimeMillis()) =
        write((listOf(RecentStream(url, at)) + list().filter { it.url != url }).take(MAX))

    fun remove(url: String) = write(list().filter { it.url != url })

    private fun read(key: String): List<RecentStream> = try {
        // Any type may sit in a hand-edited backup.
        val array = JSONArray(prefs.all[key] as? String ?: "[]")
        (0 until array.length()).mapNotNull { index ->
            val entry = array.optJSONObject(index) ?: return@mapNotNull null
            entry.optString("url").takeIf { it.isNotBlank() }?.let { RecentStream(it, entry.optLong("at")) }
        }
    } catch (e: JSONException) {
        emptyList()
    }

    private fun write(streams: List<RecentStream>) {
        val (secret, plain) = streams.partition { UriSecrets.hasSecret(it.url) }
        prefs.edit().put(KEY, plain).put(KEY_SECRET, secret).apply()
    }

    private fun SharedPreferences.Editor.put(key: String, streams: List<RecentStream>) =
        if (streams.isEmpty()) {
            remove(key)
        } else {
            putString(key, JSONArray(streams.map { JSONObject().put("url", it.url).put("at", it.openedAt) }).toString())
        }

    companion object {
        const val MAX = 8
        internal const val KEY = "recent_streams"
        internal const val KEY_SECRET = "recent_streams_secret"
    }
}
