package com.aakash.novafork.ui.audio

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aakash.novafork.core.audio.LyricLine
import com.aakash.novafork.ui.common.IosSheet
import com.aakash.novafork.ui.common.IosTextButton
import com.aakash.novafork.ui.theme.NovaColors
import java.util.Locale
import kotlin.math.abs

/**
 * Apple Music's three dots while nobody sings: they breathe, and light up one after another as the
 * wait passes, the last as the singing comes back. Still and dim outside their moment.
 */
@Composable
internal fun PauseDots(line: LyricLine, endMs: Long?, playingNow: Boolean, onSeek: (Long) -> Unit, positionMs: () -> Long) {
    val start = line.timeMs ?: return
    val length = ((endMs ?: start) - start).coerceAtLeast(1L)
    val breath: State<Float> = if (playingNow) {
        rememberInfiniteTransition(label = "dots").animateFloat(
            0.88f,
            1.06f,
            infiniteRepeatable(tween(1_100), RepeatMode.Reverse),
            label = "breath",
        )
    } else {
        remember { mutableFloatStateOf(0.8f) }
    }
    Row(
        Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable { onSeek(start) }
            .clearAndSetSemantics { contentDescription = "Instrumental" }
            // Room for the dots at their largest, inside the clip.
            .padding(top = 14.dp, bottom = 14.dp, end = 10.dp)
            .graphicsLayer {
                scaleX = breath.value
                scaleY = breath.value
                transformOrigin = TransformOrigin(0f, 0.5f)
            },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        repeat(3) { dot ->
            Box(
                Modifier
                    .size(13.dp)
                    .graphicsLayer {
                        // Read while drawing, so the song's position moves nothing else.
                        val passed = if (playingNow) (positionMs() - start).toFloat() / length * 3f - dot else 0f
                        alpha = 0.25f + 0.75f * passed.coerceIn(0f, 1f)
                    }
                    .background(Color.White, CircleShape),
            )
        }
    }
}

/** A live station has no end to scrub to: Apple Music's plain line with LIVE in its middle. */
@Composable
internal fun LiveLine() {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        val line = Modifier.weight(1f).height(6.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.25f))
        Box(line)
        Text("LIVE", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.7f))
        Box(line)
    }
}

/** "0.5 s later", "1 s sooner", "As in the file". */
internal fun lyricsShiftLabel(shiftMs: Long): String {
    if (shiftMs == 0L) return "As in the file"
    val seconds = String.format(Locale.US, "%.2f", abs(shiftMs) / 1000f).trimEnd('0').trimEnd('.')
    return "$seconds s " + if (shiftMs > 0) "later" else "sooner"
}

/** Now Playing › Lyrics Timing: moves this song's lyrics by a quarter second at a time, heard at once. */
@Composable
internal fun LyricsTimingSheet(shiftMs: Long, onShift: (Long) -> Unit, onDismiss: () -> Unit) {
    IosSheet(onDismissRequest = onDismiss, title = "Lyrics Timing", subtitle = lyricsShiftLabel(shiftMs)) {
        LyricsTimingControls(shiftMs, onShift)
    }
}

@Composable
internal fun LyricsTimingControls(shiftMs: Long, onShift: (Long) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            ShiftButton("Sooner", Modifier.weight(1f)) { onShift((shiftMs - SHIFT_STEP_MS).coerceAtLeast(-SHIFT_MOST_MS)) }
            ShiftButton("Later", Modifier.weight(1f)) { onShift((shiftMs + SHIFT_STEP_MS).coerceAtMost(SHIFT_MOST_MS)) }
        }
        IosTextButton(onClick = { onShift(0) }, enabled = shiftMs != 0L, modifier = Modifier.padding(top = 8.dp)) { Text("Reset") }
    }
}

@Composable
private fun ShiftButton(label: String, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.height(48.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF2C2C2E)).clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = NovaColors.AppleMusicRed, fontSize = 17.sp, fontWeight = FontWeight.SemiBold) }
}

private const val SHIFT_STEP_MS = 250L
private const val SHIFT_MOST_MS = 15_000L
