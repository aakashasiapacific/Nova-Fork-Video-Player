package com.aakash.novafork.sources

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SubtitleCopiesTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()

    /** Subtitles copied from shares piled up in the cache for good, up to 150 MB a film. */
    @Test
    fun copiesOfOtherVideosGoAfterADayAndPickedOnesStay() {
        val subs = File(app.cacheDir, "subs")
        val twoDaysAgo = System.currentTimeMillis() - 48 * 60 * 60_000L
        fun copy(folder: String, old: Boolean): File {
            val file = File(subs, "$folder/film.srt").apply { parentFile!!.mkdirs() }
            file.writeText("1")
            if (old) file.parentFile!!.setLastModified(twoDaysAgo)
            return file
        }
        val old = copy("aaa", old = true)
        val recent = copy("bbb", old = false)
        val picked = copy("picked", old = true)
        val current = copy("ccc", old = true)

        SubtitleFinder(app, SmbBrowserImpl { _, _ -> null }) { _, _ -> null }.dropOldCopies(current.parentFile!!)

        assertFalse(old.exists())
        assertTrue(recent.exists())
        assertTrue(picked.exists())
        assertTrue(current.exists())
    }
}
