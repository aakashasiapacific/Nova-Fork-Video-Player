package com.aakash.novafork.ui.player

import androidx.annotation.DrawableRes
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aakash.novafork.R
import com.aakash.novafork.ui.adaptive.DeviceLayout
import com.aakash.novafork.ui.common.IosTextButton
import com.aakash.novafork.ui.model.PlayerActions
import com.aakash.novafork.ui.model.PlayerButton
import com.aakash.novafork.ui.model.PlayerUiState

private val TransportButtonSize = 64.dp
private val TransportIconSize = 40.dp

/**
 * Tablet controls: larger targets, title top-left with cast and queue on the right, transport in
 * the centre, a full-width seek bar and one row under it with every other action (nothing in a
 * ⋮ menu, owner). Track options open in the side [TrackPanel] via [onOpenPanel]; the queue and
 * cast devices via [onOpenSheet].
 */
@Composable
internal fun TabletPlayerControls(
    state: PlayerUiState,
    actions: PlayerActions,
    layout: DeviceLayout,
    showRemaining: Boolean,
    onToggleRemaining: () -> Unit,
    onOpenPanel: (PlayerPanel) -> Unit,
    onOpenSheet: (PlayerSheet) -> Unit,
    onBottomBarHeightChanged: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier.fillMaxSize()) {
        ControlScrims(top = 160.dp, bottom = 230.dp)
        Box(
            Modifier
                .fillMaxSize()
                .safeDrawingPadding(),
        ) {
            TabletTopBar(
                state = state,
                actions = actions,
                onOpenSheet = onOpenSheet,
                modifier = Modifier.align(Alignment.TopCenter),
            )
            if (state.error == null) {
                TabletTransportRow(state = state, actions = actions, modifier = Modifier.align(Alignment.Center))
            }
            TabletBottomBar(
                state = state,
                actions = actions,
                // Portrait tablets lack the width for seven labels: the secondary actions become icons.
                labelSecondary = layout.isExpanded,
                showRemaining = showRemaining,
                onToggleRemaining = onToggleRemaining,
                onOpenPanel = onOpenPanel,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .onSizeChanged { onBottomBarHeightChanged(it.height) },
            )
        }
    }
}

@Composable
private fun TabletTopBar(
    state: PlayerUiState,
    actions: PlayerActions,
    onOpenSheet: (PlayerSheet) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PlayerIconButton(
            icon = R.drawable.ic_arrow_back,
            contentDescription = "Back",
            onClick = actions::close,
            buttonSize = 56.dp,
            iconSize = 28.dp,
        )
        Spacer(Modifier.width(12.dp))
        PlayerTitle(state, Modifier.weight(1f), large = true)
        Spacer(Modifier.width(12.dp))
        if (PlayerButton.CAST.key !in state.hiddenButtons || state.castingTo != null) {
            CastButton(
                castingTo = state.castingTo,
                onClick = { onOpenSheet(PlayerSheet.CAST) },
                buttonSize = 56.dp,
                iconSize = 26.dp,
            )
        }
        if (state.queue.size > 1) {
            PlayerIconButton(
                icon = R.drawable.ic_player_queue,
                contentDescription = "Queue",
                onClick = { onOpenSheet(PlayerSheet.QUEUE) },
                buttonSize = 56.dp,
                iconSize = 26.dp,
            )
        }
        if (PlayerButton.BOOKMARKS.key !in state.hiddenButtons) {
            PlayerIconButton(
                icon = R.drawable.ic_bookmark,
                contentDescription = "Bookmarks",
                onClick = { onOpenSheet(PlayerSheet.BOOKMARKS) },
                buttonSize = 56.dp,
                iconSize = 26.dp,
            )
        }
        if (state.chapters.size > 1) {
            PlayerIconButton(
                icon = R.drawable.ic_player_chapters,
                contentDescription = "Chapters",
                onClick = { onOpenSheet(PlayerSheet.CHAPTERS) },
                buttonSize = 56.dp,
                iconSize = 26.dp,
            )
        }
        // No ⋮ menu any more (owner): aspect, play mode, shuffle, rotate and play in background
        // sit in the row under the seek bar with the rest.
    }
}

@Composable
private fun TabletTransportRow(state: PlayerUiState, actions: PlayerActions, modifier: Modifier = Modifier) {
    val jump = rememberChapterJump(state, actions)
    // Previous/next keep both slots when either exists so play/pause stays centred.
    val showSkips = state.hasPrevious || state.hasNext
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(32.dp),
    ) {
        if (showSkips) {
            if (state.hasPrevious) {
                PlayerIconButton(
                    icon = R.drawable.ic_player_previous,
                    contentDescription = "Previous",
                    onClick = actions::playPrevious,
                    onHold = jump?.let { { it(false) } },
                    buttonSize = TransportButtonSize,
                    iconSize = TransportIconSize,
                )
            } else {
                Spacer(Modifier.size(TransportButtonSize))
            }
        }
        SeekStepButton(
            forward = false,
            stepMs = state.seekStepMs,
            onClick = { actions.seekBy(-state.seekStepMs) },
            enabled = state.seekable,
            buttonSize = TransportButtonSize,
            iconSize = TransportIconSize,
        )
        PlayPauseButton(
            isPlaying = state.isPlaying,
            buffering = state.isBuffering,
            finished = state.finished,
            onClick = actions::togglePlay,
            size = 72.dp,
        )
        SeekStepButton(
            forward = true,
            stepMs = state.seekStepMs,
            onClick = { actions.seekBy(state.seekStepMs) },
            enabled = state.seekable,
            buttonSize = TransportButtonSize,
            iconSize = TransportIconSize,
        )
        if (showSkips) {
            if (state.hasNext) {
                PlayerIconButton(
                    icon = R.drawable.ic_player_next,
                    contentDescription = "Next",
                    onClick = actions::playNext,
                    onHold = jump?.let { { it(true) } },
                    buttonSize = TransportButtonSize,
                    iconSize = TransportIconSize,
                )
            } else {
                Spacer(Modifier.size(TransportButtonSize))
            }
        }
    }
}

@Composable
private fun TabletBottomBar(
    state: PlayerUiState,
    actions: PlayerActions,
    labelSecondary: Boolean,
    showRemaining: Boolean,
    onToggleRemaining: () -> Unit,
    onOpenPanel: (PlayerPanel) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, bottom = 12.dp),
    ) {
        PlayerSeekBar(
            state = state,
            actions = actions,
            showRemaining = showRemaining,
            onToggleRemaining = onToggleRemaining,
            large = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // The option buttons scroll rather than squeeze if a large font makes them too wide.
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LabelledButton(
                    icon = R.drawable.ic_player_audio,
                    label = "Audio",
                    onClick = { onOpenPanel(PlayerPanel.AUDIO) },
                )
                LabelledButton(
                    icon = R.drawable.ic_player_subtitles,
                    label = "Subtitles",
                    onClick = { onOpenPanel(PlayerPanel.SUBTITLES) },
                    dim = !subtitlesOn(state.subtitleTracks),
                )
                LabelledButton(
                    icon = R.drawable.ic_speed,
                    label = "Speed ${formatRate(state.rate)}",
                    onClick = { onOpenPanel(PlayerPanel.SPEED) },
                )
                // What the ⋮ menu held, as icons beside them (owner: nothing hidden in a menu).
                PlayerIconButton(
                    icon = state.aspect.iconRes(),
                    contentDescription = "Aspect Ratio: ${state.aspect.label}",
                    onClick = { onOpenPanel(PlayerPanel.ASPECT) },
                    buttonSize = 56.dp,
                    iconSize = 26.dp,
                )
                if (state.castingTo == null && PlayerButton.CAPTURE.key !in state.hiddenButtons) {
                    PlayerIconButton(
                        icon = R.drawable.ic_player_capture,
                        contentDescription = "Capture",
                        onClick = actions::captureFrame,
                        buttonSize = 56.dp,
                        iconSize = 26.dp,
                    )
                }
                if (PlayerButton.REPEAT.key !in state.hiddenButtons) PlayerIconButton(
                    icon = state.repeatMode.iconRes(),
                    contentDescription = state.repeatMode.label,
                    onClick = actions::cycleRepeat,
                    buttonSize = 56.dp,
                    iconSize = 26.dp,
                )
                if (state.canShuffle) {
                    PlayerToggleButton(
                        icon = R.drawable.ic_player_shuffle,
                        contentDescription = if (state.shuffle) "Shuffle On" else "Shuffle Off",
                        checked = state.shuffle,
                        onClick = actions::toggleShuffle,
                        buttonSize = 56.dp,
                        iconSize = 26.dp,
                    )
                }
                if (state.canRotate && PlayerButton.ROTATE.key !in state.hiddenButtons) {
                    PlayerIconButton(
                        icon = R.drawable.ic_player_rotate,
                        contentDescription = "Rotate",
                        onClick = actions::rotate,
                        buttonSize = 56.dp,
                        iconSize = 26.dp,
                    )
                }
                if (PlayerButton.BACKGROUND.key !in state.hiddenButtons) PlayerIconButton(
                    icon = R.drawable.ic_player_headphones,
                    contentDescription = "Play in Background",
                    onClick = actions::playInBackground,
                    buttonSize = 56.dp,
                    iconSize = 26.dp,
                )
                // The sound: the equaliser, night mode and the sleep timer.
                if (PlayerButton.EQUALIZER.key !in state.hiddenButtons) EqualizerButton(on = state.equalizerOn, buttonSize = 56.dp, iconSize = 26.dp)
                if (PlayerButton.NIGHT.key !in state.hiddenButtons) NightModeButton(on = state.nightMode, onClick = actions::toggleNightMode, buttonSize = 56.dp, iconSize = 26.dp)
                if (PlayerButton.SLEEP.key !in state.hiddenButtons) SleepTimerButton(sleep = state.sleepTimer, onSet = actions::setSleepTimer, buttonSize = 56.dp, iconSize = 26.dp)
            }
            Spacer(Modifier.width(8.dp))
            if (PlayerButton.LOCK.key !in state.hiddenButtons) {
                LabelledButton(
                    icon = R.drawable.ic_player_lock,
                    label = "Lock",
                    onClick = actions::toggleLock,
                    showLabel = labelSecondary,
                )
            }
            if (state.canEnterPictureInPicture && PlayerButton.POPUP.key !in state.hiddenButtons) {
                LabelledButton(
                    icon = R.drawable.ic_player_popup,
                    label = "Picture-in-picture",
                    onClick = actions::enterPictureInPicture,
                    showLabel = labelSecondary,
                )
            }
        }
    }
}

@Composable
private fun LabelledButton(
    @DrawableRes icon: Int,
    label: String,
    onClick: () -> Unit,
    showLabel: Boolean = true,
    /** Something that is off (no subtitles on) shows dimmer. */
    dim: Boolean = false,
) {
    val glyph = Color.White.copy(alpha = if (dim) 0.6f else 1f)
    if (showLabel) {
        IosTextButton(
            onClick = onClick,
            modifier = Modifier.heightIn(min = 52.dp),
            colors = ButtonDefaults.textButtonColors(contentColor = Color.White),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Icon(painter = painterResource(icon), contentDescription = null, modifier = Modifier.size(24.dp), tint = glyph)
            Spacer(Modifier.width(8.dp))
            Text(text = label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    } else {
        PlayerIconButton(icon = icon, contentDescription = label, onClick = onClick, buttonSize = 56.dp, iconSize = 26.dp, tint = glyph)
    }
}
