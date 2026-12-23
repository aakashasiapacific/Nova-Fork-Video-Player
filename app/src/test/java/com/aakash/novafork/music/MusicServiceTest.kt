package com.aakash.novafork.music

import com.aakash.novafork.download.DownloadService
import org.junit.Assert.assertEquals
import org.junit.Test

class MusicServiceTest {
    /** Android keeps one notification per number: with a shared one, each update replaced the other's. */
    @Test
    fun theSleepTimersNotificationIsNotTheDownloads() {
        val ids = listOf(MusicService.NOTIFICATION_ID, MusicService.SLEEP_NOTIFICATION_ID, DownloadService.NOTIFICATION_ID)
        assertEquals(ids, ids.distinct())
    }
}
