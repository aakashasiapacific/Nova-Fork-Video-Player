package com.aakash.novafork

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StartTimesTest {
    private val start = StartTimes.Start(
        at = 1_798_000_000_000, build = 307, appMs = 90, screenMs = 150, drawnMs = 420, pictureMs = 460, fromTap = true,
    )

    @Test
    fun `a start is read back as it was written`() {
        assertEquals(start, StartTimes.decode(StartTimes.encode(start)))
        val noPicture = start.copy(pictureMs = null, fromTap = false)
        assertEquals(noPicture, StartTimes.decode(StartTimes.encode(noPicture)))
    }

    @Test
    fun `a damaged line is passed over`() {
        assertNull(StartTimes.decode(""))
        assertNull(StartTimes.decode("1 2 3"))
        assertNull(StartTimes.decode("a b c d e f g"))
    }
}
