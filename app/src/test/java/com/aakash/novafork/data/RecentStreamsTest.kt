package com.aakash.novafork.data

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.aakash.novafork.data.backup.SettingsBackup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Recent stream links (28). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RecentStreamsTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val prefs = app.getSharedPreferences(PrefsSettingsStore.PREFS_NAME, Context.MODE_PRIVATE)
    private val recent = RecentStreams(app)
    private val plain = "https://example.com/live.m3u8"
    private val login = "https://me:hunter2@example.com/cam"
    private val token = "https://example.com/v.mp4?token=abcdef"

    @Test
    fun newestFirstOnceEachAndRemovable() {
        recent.opened(plain, 1)
        recent.opened(login, 2)
        recent.opened(plain, 3)
        assertEquals(listOf(plain, login), recent.list().map { it.url })
        recent.remove(plain)
        assertEquals(listOf(login), RecentStreams(app).list().map { it.url })
        repeat(20) { recent.opened("$plain?n=$it", 10L + it) }
        assertEquals(RecentStreams.MAX, recent.list().size)
        assertEquals("$plain?n=19", recent.list().first().url)
    }

    @Test
    fun secretsAreMaskedAndStayOutOfABackupWithoutThem() {
        listOf(plain, login, token).forEachIndexed { index, url -> recent.opened(url, index.toLong()) }
        assertFalse(recent.list().any { "hunter2" in it.shown || "abcdef" in it.shown })
        val without = SettingsBackup.export(prefs, includeSecrets = false)
        assertFalse("hunter2" in without.toString() || "abcdef" in without.toString())
        assertTrue("live.m3u8" in without.toString())
        val whole = SettingsBackup.export(prefs, includeSecrets = true)
        prefs.edit().clear().commit()
        SettingsBackup.restore(prefs, whole)
        assertEquals(listOf(token, login, plain), recent.list().map { it.url })
    }
}
