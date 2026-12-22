package com.aakash.novafork.player

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.aakash.novafork.data.PrefsSettingsStore
import com.aakash.novafork.data.Settings
import com.aakash.novafork.data.backup.SettingsBackup
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OwnSubtitleFontTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val chosen = Settings(subtitleFont = OwnSubtitleFont.CHOSEN, ownSubtitleFont = "Inter")

    private fun subtitle(name: String, text: String) = File(context.cacheDir, name).apply { writeText("1\n00:00:01,000 --> 00:00:02,000\n$text\n") }

    @Test
    fun plainSubtitlesAreDrawnInTheAddedFont() = runBlocking {
        val fonts = OwnSubtitleFont(context)
        val file = subtitle("Dune.en.srt", "Hello")
        assertNull("nothing added yet", fonts.styled(file, chosen))
        assertEquals("", OwnSubtitleFont.folder(context, chosen))
        assertNull("not a font", fonts.add(Uri.fromFile(file)))

        val family = fonts.add(Uri.fromFile(File("src/main/res/font/inter_regular.ttf")))
        assertTrue(family.orEmpty().startsWith("Inter"))
        val drawn = requireNotNull(fonts.styled(file, chosen))
        assertEquals("the name in the subtitle tracks", "Dune.en.ass", drawn.name)
        assertTrue(drawn.readText().contains("Style: Own,$family,"))
        assertNotEquals("another size is another file", drawn, fonts.styled(file, chosen.copy(subtitleSize = 150)))

        assertNull("letters it hasn't got", fonts.styled(subtitle("Dune.hi.srt", "नमस्ते दुनिया"), chosen))
        assertNull("another font chosen", fonts.styled(file, chosen.copy(subtitleFont = "serif")))
        assertNull("its own look stays", fonts.styled(File(context.cacheDir, "Dune.ass"), chosen))

        val style = VlcEngine.SubtitleStyle.of(context, chosen)
        assertTrue(style.options.any { it.startsWith("--ssa-fontsdir=") && it.endsWith("subtitle-font") })
        assertFalse(style.options.any { it.startsWith("--freetype-font") })
        assertEquals(listOf("--freetype-font=serif"), VlcEngine.SubtitleStyle.of(context, Settings(subtitleFont = "serif")).options)
        assertEquals(emptyList<String>(), VlcEngine.SubtitleStyle().options)
        assertEquals(listOf("--sub-text-scale=130"), VlcEngine.SubtitleStyle(130).options)
    }

    @Test
    fun aBackupDoesNotPromiseAFontItDoesNotHold() {
        val prefs = context.getSharedPreferences("own", Context.MODE_PRIVATE)
        prefs.edit().putString(PrefsSettingsStore.KEY_OWN_SUBTITLE_FONT, "Inter").putString(PrefsSettingsStore.KEY_SUBTITLE_FONT, "own").commit()
        assertEquals(listOf(PrefsSettingsStore.KEY_SUBTITLE_FONT), SettingsBackup.export(prefs, includeSecrets = true).map { it.key })
    }
}
