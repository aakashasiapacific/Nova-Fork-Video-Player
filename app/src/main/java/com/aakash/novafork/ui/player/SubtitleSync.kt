package com.aakash.novafork.ui.player

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.aakash.novafork.R
import com.aakash.novafork.ui.common.playerGlass
import com.aakash.novafork.ui.model.PlayerUiState
import com.aakash.novafork.ui.theme.NovaColors

/**
 * Times subtitles by ear: one tap as a line is spoken and one as it shows on screen, in either
 * order, and they move by the time between the two. Both taps are as late as the other, so a slow
 * finger cancels out.
 */
internal class SubtitleTapSync {
    private var heardAt: Long? = null
    private var seenAt: Long? = null

    val waitingForSeen: Boolean get() = heardAt != null
    val waitingForHeard: Boolean get() = seenAt != null

    /** The new delay once both taps are in (then it starts over), or null while one is missing. */
    fun tap(heard: Boolean, nowMs: Long, rate: Float, delayMs: Long): Long? {
        if (heard) heardAt = nowMs else seenAt = nowMs
        val spoken = heardAt ?: return null
        val shown = seenAt ?: return null
        reset()
        return delayMs + ((spoken - shown) * rate).toLong()
    }

    fun reset() {
        heardAt = null
        seenAt = null
    }
}

/** The bar over the playing video while subtitles are timed by tapping. */
@Composable
internal fun SubtitleSyncBar(
    state: PlayerUiState,
    onDelay: (Long) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    clock: () -> Long = SystemClock::elapsedRealtime,
) {
    val sync = remember { SubtitleTapSync() }
    // What the last tap was, for the words; null = neither yet.
    var tapped by remember { mutableStateOf<Boolean?>(null) }
    // A pause or another speed between the two taps would stretch the time between them.
    LaunchedEffect(state.isPlaying, state.rate) {
        sync.reset()
        tapped = null
    }
    fun tap(heard: Boolean) {
        val delay = sync.tap(heard, clock(), state.rate, state.subtitleDelayMs)
        tapped = if (delay == null) heard else null
        if (delay != null) onDelay(delay)
    }
    Column(
        modifier
            .widthIn(max = 420.dp)
            .fillMaxWidth()
            .clip(SyncShape)
            .playerGlass(SyncShape)
            .background(Color.Black.copy(alpha = 0.35f))
            .padding(start = 16.dp, end = 6.dp, top = 2.dp, bottom = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = when (tapped) {
                    null -> "Tap when a line is spoken and when it shows"
                    true -> "Now tap when that line shows"
                    false -> "Now tap when that line is spoken"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White,
                modifier = Modifier.weight(1f),
            )
            PlayerIconButton(icon = R.drawable.ic_close, contentDescription = "Done", onClick = onDone, iconSize = 20.dp)
        }
        Row(
            Modifier.padding(end = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SyncButton("Spoken", on = tapped == true, enabled = state.isPlaying, modifier = Modifier.weight(1f)) { tap(heard = true) }
            Text(
                text = formatDelay(state.subtitleDelayMs),
                style = MaterialTheme.typography.titleSmall.merge(TextStyle(fontFeatureSettings = "tnum")),
                color = LocalContentColor.current.copy(alpha = 0.75f),
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier.widthIn(min = 68.dp),
            )
            SyncButton("Shown", on = tapped == false, enabled = state.isPlaying, modifier = Modifier.weight(1f)) { tap(heard = false) }
        }
    }
}

@Composable
private fun SyncButton(label: String, on: Boolean, enabled: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (on) NovaColors.IosBlue else Color.White.copy(alpha = 0.16f))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = Color.White.copy(alpha = if (enabled) 1f else 0.4f))
    }
}

private val SyncShape = RoundedCornerShape(20.dp)
