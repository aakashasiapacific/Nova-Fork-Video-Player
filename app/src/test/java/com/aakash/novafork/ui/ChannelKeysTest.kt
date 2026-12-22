package com.aakash.novafork.ui

import com.aakash.novafork.data.IptvPlaylist
import com.aakash.novafork.ui.phone.channelRowKey
import org.junit.Assert.assertEquals
import org.junit.Test

/** Every channel row has a key of its own: a repeated key crashes the list. */
class ChannelKeysTest {
    @Test
    fun aListThatRepeatsAChannelStillHasUniqueKeys() {
        val channels = IptvPlaylist.parse(
            """
            #EXTM3U
            #EXTINF:-1 group-title="News",BBC
            http://example.com/bbc
            #EXTINF:-1 group-title="News",BBC
            http://example.com/bbc
            #EXTINF:-1,BBC
            http://example.com/bbc
            #EXTINF:-1 group-title="News:0",BBC
            http://example.com/bbc
            """.trimIndent(),
        )
        assertEquals(4, channels.size)
        val keys = channels.groupBy { it.group ?: "" }.flatMap { (group, list) -> list.indices.map { channelRowKey(group, it) } }
        assertEquals(keys.size, keys.distinct().size)
    }
}
