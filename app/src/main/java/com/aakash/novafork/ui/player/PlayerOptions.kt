package com.aakash.novafork.ui.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aakash.novafork.R
import com.aakash.novafork.data.AspectMode
import com.aakash.novafork.ui.common.IosIconButton
import com.aakash.novafork.ui.common.IosTextButton
import com.aakash.novafork.ui.common.NovaChip
import com.aakash.novafork.ui.common.NovaIcon
import com.aakash.novafork.ui.model.TrackUi
import com.aakash.novafork.ui.settings.IosSlider
import kotlin.math.roundToInt

// Option rows shared by the phone track sheet and the tablet side panel.

private const val SUBTITLE_DELAY_STEP_MS = 100L

@Composable
internal fun OptionHeader(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 6.dp),
    )
}

/** Radio list of audio or subtitle tracks. */
@Composable
internal fun TrackOptions(
    tracks: List<TrackUi>,
    emptyText: String,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (tracks.isEmpty()) {
        Text(
            text = emptyText,
            style = MaterialTheme.typography.bodyMedium,
            color = LocalContentColor.current.copy(alpha = 0.7f),
            modifier = modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        )
    } else {
        Column(modifier.selectableGroup()) {
            tracks.forEach { track ->
                key(track.id) {
                    OptionRow(
                        selected = track.selected,
                        label = trackLabel(track),
                        onClick = { onSelect(track.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun OptionRow(selected: Boolean, label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .padding(horizontal = 8.dp)
            .clip(RoundedCornerShape(12.dp))
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            Spacer(Modifier.width(14.dp))
            NovaIcon(R.drawable.ic_check, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
internal fun AddSubtitleRow(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .padding(horizontal = 8.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_add),
            contentDescription = null,
            modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.width(14.dp))
        Text(text = "Add Subtitle File…", style = MaterialTheme.typography.bodyLarge)
    }
}

/** Opens [SubtitleSyncBar] over the video. */
@Composable
internal fun SubtitleSyncRow() {
    val host = LocalPlayerAudioHost.current ?: return
    Box(Modifier.padding(horizontal = 4.dp)) {
        IosTextButton(onClick = host.openSubtitleSync) { Text("Sync by Tapping") }
    }
}

/** "Subtitle Delay" with −/+ 100 ms steps; positive shows subtitles later. */
@Composable
internal fun SubtitleDelayRow(
    delayMs: Long,
    onChange: (Long) -> Unit,
    modifier: Modifier = Modifier,
    title: String = "Subtitle Delay",
    what: String = "subtitles",
) {
    Column(modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(text = title, style = MaterialTheme.typography.bodyLarge)
        Row(
            // The buttons' touch room hangs out, so the − lines up with the text above it.
            modifier = Modifier.padding(top = 2.dp).offset(x = (-4).dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StepButton(plus = false, contentDescription = "Play $what 100 ms earlier") { onChange(delayMs - SUBTITLE_DELAY_STEP_MS) }
            Text(
                text = formatDelay(delayMs),
                style = MaterialTheme.typography.titleMedium.merge(TextStyle(fontFeatureSettings = "tnum")),
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(min = 104.dp),
            )
            StepButton(plus = true, contentDescription = "Play $what 100 ms later") { onChange(delayMs + SUBTITLE_DELAY_STEP_MS) }
            Spacer(Modifier.width(8.dp))
            IosTextButton(onClick = { onChange(0L) }, enabled = delayMs != 0L) { Text("Reset") }
        }
    }
}

/** A round − or + button: iOS's grey circle with a thin sign, 40 dp to see and 48 dp to touch. */
@Composable
private fun StepButton(plus: Boolean, contentDescription: String, onClick: () -> Unit) {
    val ink = LocalContentColor.current
    IosIconButton(
        onClick = onClick,
        modifier = Modifier
            .size(48.dp)
            .semantics { this.contentDescription = contentDescription },
    ) {
        Canvas(Modifier.size(40.dp)) {
            drawCircle(ink.copy(alpha = 0.14f))
            val arm = 7.5.dp.toPx()
            val stroke = 2.dp.toPx()
            drawLine(ink, center - Offset(arm, 0f), center + Offset(arm, 0f), stroke, StrokeCap.Round)
            if (plus) drawLine(ink, center - Offset(0f, arm), center + Offset(0f, arm), stroke, StrokeCap.Round)
        }
    }
}

/**
 * "Subtitle Size" slider, 50 to 200 percent in steps of 10. The text changes as the slider is
 * let go (the video is reopened at the same place for it); the value is the app's setting.
 */
@Composable
internal fun SubtitleSizeRow(sizePercent: Int, onChange: (Int) -> Unit, modifier: Modifier = Modifier) {
    var dragging by remember { mutableStateOf<Float?>(null) }
    val shown = dragging?.let { (it / 10f).roundToInt() * 10 } ?: sizePercent
    Column(modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(text = "Subtitle Size", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(
                text = "$shown%",
                style = MaterialTheme.typography.titleMedium.merge(TextStyle(fontFeatureSettings = "tnum")),
            )
        }
        IosSlider(
            value = ((dragging ?: sizePercent.toFloat()) - SIZE_MIN) / (SIZE_MAX - SIZE_MIN),
            onValueChange = { dragging = SIZE_MIN + it * (SIZE_MAX - SIZE_MIN) },
            onValueChangeFinished = {
                dragging?.let { onChange((it / 10f).roundToInt() * 10) }
                dragging = null
            },
            description = "Subtitle Size",
            valueText = "$shown%",
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private const val SIZE_MIN = 50f
private const val SIZE_MAX = 200f

@Composable
internal fun SpeedChips(rate: Float, onSelect: (Float) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier) {
        ChoiceChips(
            options = SpeedPresets,
            isSelected = { isRate(rate, it) },
            label = { formatRate(it) },
            onSelect = onSelect,
        )
        // A fine slider under the presets: 0.25× to 3×, in steps of 0.05, heard as it moves.
        Row(
            Modifier.padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IosSlider(
                value = (rate.coerceIn(SPEED_MIN, SPEED_MAX) - SPEED_MIN) / (SPEED_MAX - SPEED_MIN),
                onValueChange = { at ->
                    val picked = SPEED_MIN + at * (SPEED_MAX - SPEED_MIN)
                    onSelect((picked / SPEED_STEP).roundToInt() * SPEED_STEP)
                },
                onValueChangeFinished = {},
                description = "Playback Speed",
                valueText = formatRate(rate),
                modifier = Modifier.weight(1f),
            )
            Text(
                text = formatRate(rate),
                style = MaterialTheme.typography.titleMedium.merge(TextStyle(fontFeatureSettings = "tnum")),
                textAlign = TextAlign.End,
                modifier = Modifier.widthIn(min = 56.dp),
            )
        }
    }
}

private const val SPEED_MIN = 0.25f
private const val SPEED_MAX = 3f
private const val SPEED_STEP = 0.05f

@Composable
internal fun AspectChips(aspect: AspectMode, onSelect: (AspectMode) -> Unit, modifier: Modifier = Modifier) {
    ChoiceChips(
        options = AspectMode.entries,
        isSelected = { it == aspect },
        label = { it.label },
        onSelect = onSelect,
        modifier = modifier,
    )
}

@Composable
private fun <T> ChoiceChips(
    options: List<T>,
    isSelected: (T) -> Boolean,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    FlowRow(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEach { option ->
            val selected = isSelected(option)
            NovaChip(
                selected = selected,
                onClick = { onSelect(option) },
                label = { Text(label(option)) },
            )
        }
    }
}
