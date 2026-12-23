package com.aakash.novafork.ui.player

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.getValue
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtMost
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aakash.novafork.R
import com.aakash.novafork.ui.common.playerGlass
import com.aakash.novafork.ui.common.RollingText
import com.aakash.novafork.ui.common.rememberEndsAt
import com.aakash.novafork.ui.model.PlayerActions
import com.aakash.novafork.ui.model.PlayerButton
import com.aakash.novafork.ui.model.PlayerUiState

/**
 * Phone controls drawn after Samsung's own video player: the whole picture dimmed; a bold title
 * with "Ends at" under it at the top; previous, play/pause and next on dark see-through discs in
 * the middle; the seek bar with a big white knob; and under it every action the player has, none
 * of them hidden in a menu (owner): fit, pop-up, a "1.0x" speed pill, rotate, lock, play mode,
 * subtitles, audio track, play on TV, the queue, shuffle and play in background. In portrait the
 * times sit above the bar and the icons spread over two rows; in landscape they take one row with
 * Capture at its left. Track pickers open via [onOpenPanel]; the queue and cast devices via
 * [onOpenSheet].
 */
@Composable
internal fun PhonePlayerControls(
    state: PlayerUiState,
    actions: PlayerActions,
    showRemaining: Boolean,
    onToggleRemaining: () -> Unit,
    onOpenPanel: (PlayerPanel) -> Unit,
    onOpenSheet: (PlayerSheet) -> Unit,
    onBottomBarHeightChanged: (Int) -> Unit,
    modifier: Modifier = Modifier,
    /** 0 hidden to 1 shown: the bars ride in from the edges with it. */
    shown: () -> Float = { 1f },
) {
    BoxWithConstraints(
        modifier
            .fillMaxSize()
            // Samsung only shades the picture lightly under its controls.
            .background(Color.Black.copy(alpha = 0.3f)),
    ) {
        val portrait = maxHeight > maxWidth
        val compact = isHalfScreen(maxWidth, maxHeight)
        Box(
            Modifier
                .fillMaxSize()
                .safeDrawingPadding(),
        ) {
            PhoneTopBar(
                state = state,
                compact = compact,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .graphicsLayer { translationY = -(1f - shown()) * ControlsSlide.toPx() },
            )
            if (state.error == null) {
                // While seeking the buttons step back so the picture and the time lead.
                val seeking = state.feedback is com.aakash.novafork.ui.model.GestureFeedback.Seek || state.scrubFrame != null
                val dim by androidx.compose.animation.core.animateFloatAsState(if (seeking) 0.35f else 1f, label = "transportDim")
                PhoneTransportRow(state = state, actions = actions, compact = compact, modifier = Modifier.align(Alignment.Center).graphicsLayer { alpha = dim })
            }
            // Portrait: Samsung's Capture sits under the title, on the left.
            if (portrait && !compact && state.castingTo == null && PlayerButton.CAPTURE.key !in state.hiddenButtons) {
                PlayerIconButton(
                    icon = R.drawable.ic_player_capture,
                    contentDescription = "Capture",
                    onClick = actions::captureFrame,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 8.dp, top = PortraitCaptureTop + if (state.subtitle?.let { EpisodeLine.containsMatchIn(it) } == true) EpisodeLineHeight else 0.dp)
                        .graphicsLayer { translationY = -(1f - shown()) * ControlsSlide.toPx() },
                )
            }
            PhoneBottomBar(
                state = state,
                actions = actions,
                portrait = portrait,
                compact = compact,
                showRemaining = showRemaining,
                onToggleRemaining = onToggleRemaining,
                onOpenPanel = onOpenPanel,
                onOpenSheet = onOpenSheet,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .onSizeChanged { onBottomBarHeightChanged(it.height) }
                    .graphicsLayer { translationY = (1f - shown()) * ControlsSlide.toPx() },
            )
        }
    }
}

/** How far the top and bottom bars travel as they come and go. */
private val ControlsSlide = 36.dp

/** Where Capture sits below the title in portrait, as in Samsung's player. */
private val PortraitCaptureTop = 76.dp
/** The episode line's height under the title, which moves Capture down by as much. */
private val EpisodeLineHeight = 20.dp

/** An episode's line from the player's titles: "S2 · E3…" (a movie's is its year and size instead). */
private val EpisodeLine = Regex("^S\\d+ · E")

@Composable
private fun PhoneTopBar(state: PlayerUiState, modifier: Modifier = Modifier, compact: Boolean = false) {
    // No back arrow, as in Samsung's player: the system back gesture closes it. What used to sit
    // beside the title (play mode, subtitles, cast) and in the ⋮ menu is under the seek bar now.
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = if (compact) 16.dp else 20.dp, end = if (compact) 16.dp else 20.dp, top = if (compact) 6.dp else 12.dp),
    ) {
        Text(
            text = state.title,
            style = if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        // An episode says which one, in grey under the show's name ("S2 · E3 · Who Is Alive?").
        state.subtitle?.takeIf { !compact && EpisodeLine.containsMatchIn(it) }?.let { episode ->
            Text(
                text = episode,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.78f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        EndsAt(state)
    }
}

/** Apple TV's "Ends at 10:42 PM", at the speed it is playing. */
@Composable
private fun EndsAt(state: PlayerUiState) {
    val positionMs = LocalPlayerPosition.current()
    val left = if (state.durationMs > 0L) ((state.durationMs - positionMs) / state.rate.coerceAtLeast(0.1f)).toLong() else null
    rememberEndsAt(left)?.let { endsAt ->
        // Its digits roll when the time moves (a seek, another speed).
        RollingText(endsAt, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.7f))
    }
}

@Composable
private fun PhoneTransportRow(state: PlayerUiState, actions: PlayerActions, modifier: Modifier = Modifier, compact: Boolean = false) {
    val jump = rememberChapterJump(state, actions)
    val disc = if (compact) 36.dp else 42.dp
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        // Samsung's sizes: small discs either side of a larger play disc, 96dp centre to centre.
        horizontalArrangement = Arrangement.spacedBy(if (compact) 28.dp else 40.dp),
    ) {
        // With nothing before it, previous goes back to the start, as Samsung's does.
        DiscButton(
            icon = R.drawable.ic_player_previous,
            description = if (state.hasPrevious) "Previous" else "Start over",
            onClick = { if (state.hasPrevious) actions.playPrevious() else actions.seekTo(0L) },
            onHold = jump?.let { { it(false) } },
            size = disc,
        )
        val haptics = LocalHapticFeedback.current
        PlayPauseButton(
            isPlaying = state.isPlaying,
            buffering = state.isBuffering,
            finished = state.finished,
            // A light tick with each play and pause.
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                actions.togglePlay()
            },
            size = if (compact) 46.dp else 58.dp,
        )
        DiscButton(
            icon = R.drawable.ic_player_next,
            description = "Next",
            onClick = actions::playNext,
            enabled = state.hasNext,
            onHold = jump?.let { { it(true) } },
            size = disc,
        )
    }
}

/**
 * A white glyph on a dark see-through disc: Samsung's previous and next, in iOS 27's tinted glass
 * so they hold up over bright scenes. Held, it goes by chapter ([onHold]) in a file that has them.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DiscButton(
    icon: Int,
    description: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    onHold: (() -> Unit)? = null,
    size: Dp = 42.dp,
) {
    Box(
        Modifier
            .size(size)
            .playerGlass(CircleShape)
            .combinedClickable(
                // With nothing to skip to, holding still works.
                enabled = enabled || onHold != null,
                onClickLabel = description,
                role = Role.Button,
                onLongClickLabel = if (onHold != null) "$description chapter" else null,
                onLongClick = onHold,
                onClick = { if (enabled) onClick() },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(icon),
            contentDescription = description,
            tint = Color.White.copy(alpha = if (enabled) 1f else 0.35f),
            modifier = Modifier.size(size * 0.48f),
        )
    }
}

@Composable
private fun PhoneBottomBar(
    state: PlayerUiState,
    actions: PlayerActions,
    portrait: Boolean,
    compact: Boolean,
    showRemaining: Boolean,
    onToggleRemaining: () -> Unit,
    onOpenPanel: (PlayerPanel) -> Unit,
    onOpenSheet: (PlayerSheet) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxWidth()
            .padding(start = if (compact) 12.dp else 16.dp, end = if (compact) 12.dp else 16.dp, bottom = if (compact) 2.dp else 8.dp),
    ) {
        PlayerSeekBar(
            state = state,
            actions = actions,
            showRemaining = showRemaining,
            onToggleRemaining = onToggleRemaining,
            stacked = portrait && !compact,
            modifier = Modifier.fillMaxWidth(),
        )
        if (!compact) Spacer(Modifier.height(if (portrait) 8.dp else 4.dp))
        PlayerOptionRows(
            options = playerOptions(state, actions, onOpenPanel, onOpenSheet),
            // Landscape: Samsung's Capture at the far left of the row (portrait puts it under the title).
            onCapture = if ((!portrait || compact) && state.castingTo == null && PlayerButton.CAPTURE.key !in state.hiddenButtons) actions::captureFrame else null,
            compact = compact,
        )
    }
}

/** One control of the rows under the seek bar: whatever it draws goes in a cell of the row. */
private class PlayerOption(val content: @Composable () -> Unit)

/**
 * Everything the player can do besides play, pause and skip, in the order they sit under the
 * seek bar: how the picture is shown, then what is played and where. Nothing is left out of
 * sight in a menu (owner); queue and shuffle only show when there is a queue.
 */
private fun playerOptions(
    state: PlayerUiState,
    actions: PlayerActions,
    onOpenPanel: (PlayerPanel) -> Unit,
    onOpenSheet: (PlayerSheet) -> Unit,
): List<PlayerOption> = buildList {
    add(PlayerOption { PlayerIconButton(state.aspect.iconRes(), "Fit or fill: ${state.aspect.label}", actions::cycleAspect, iconSize = OptionIcon) })
    val hidden = state.hiddenButtons
    if (state.canEnterPictureInPicture && PlayerButton.POPUP.key !in hidden) {
        add(PlayerOption { PlayerIconButton(R.drawable.ic_player_popup, "Pop-Up Play", actions::enterPictureInPicture, iconSize = OptionIcon) })
    }
    add(PlayerOption { SpeedPill(rate = state.rate, onClick = { onOpenPanel(PlayerPanel.SPEED) }) })
    if (state.canRotate && PlayerButton.ROTATE.key !in hidden) {
        add(PlayerOption { PlayerIconButton(R.drawable.ic_player_rotate, "Rotate", actions::rotate, iconSize = OptionIcon) })
    }
    if (PlayerButton.LOCK.key !in hidden) add(PlayerOption { PlayerIconButton(R.drawable.ic_player_lock, "Lock Screen", actions::toggleLock, iconSize = OptionIcon) })
    if (PlayerButton.REPEAT.key !in hidden) add(PlayerOption { PlayerIconButton(state.repeatMode.iconRes(), state.repeatMode.label, actions::cycleRepeat, iconSize = OptionIcon) })
    add(
        PlayerOption {
            PlayerIconButton(
                R.drawable.ic_player_subtitles,
                "Subtitles",
                { onOpenPanel(PlayerPanel.SUBTITLES) },
                tint = Color.White.copy(alpha = if (subtitlesOn(state.subtitleTracks)) 1f else 0.6f),
                iconSize = OptionIcon,
            )
        },
    )
    add(PlayerOption { PlayerIconButton(R.drawable.ic_player_audio, "Audio Track", { onOpenPanel(PlayerPanel.AUDIO) }, iconSize = OptionIcon) })
    // The sound: the equaliser, night mode and the sleep timer.
    if (PlayerButton.EQUALIZER.key !in hidden) add(PlayerOption { EqualizerButton(on = state.equalizerOn, iconSize = OptionIcon) })
    if (PlayerButton.NIGHT.key !in hidden) add(PlayerOption { NightModeButton(on = state.nightMode, onClick = actions::toggleNightMode, iconSize = OptionIcon) })
    if (PlayerButton.SLEEP.key !in hidden) add(PlayerOption { SleepTimerButton(sleep = state.sleepTimer, onSet = actions::setSleepTimer, iconSize = OptionIcon) })
    if (PlayerButton.CAST.key !in hidden || state.castingTo != null) add(PlayerOption { CastButton(castingTo = state.castingTo, onClick = { onOpenSheet(PlayerSheet.CAST) }, iconSize = OptionIcon) })
    if (state.queue.size > 1) {
        add(PlayerOption { PlayerIconButton(R.drawable.ic_player_queue, "Queue", { onOpenSheet(PlayerSheet.QUEUE) }, iconSize = OptionIcon) })
    }
    // A file with chapters: their list (the seek bar marks where each starts).
    if (state.chapters.size > 1) {
        add(PlayerOption { PlayerIconButton(R.drawable.ic_player_chapters, "Chapters", { onOpenSheet(PlayerSheet.CHAPTERS) }, iconSize = OptionIcon) })
    }
    if (PlayerButton.BOOKMARKS.key !in hidden) add(PlayerOption { PlayerIconButton(R.drawable.ic_bookmark, "Bookmarks", { onOpenSheet(PlayerSheet.BOOKMARKS) }, iconSize = OptionIcon) })
    if (state.canShuffle) {
        add(
            PlayerOption {
                PlayerToggleButton(
                    icon = R.drawable.ic_player_shuffle,
                    contentDescription = if (state.shuffle) "Shuffle On" else "Shuffle Off",
                    checked = state.shuffle,
                    onClick = actions::toggleShuffle,
                    iconSize = OptionIcon,
                )
            },
        )
    }
    if (PlayerButton.BACKGROUND.key !in hidden) add(PlayerOption { PlayerIconButton(R.drawable.ic_player_headphones, "Play in Background", actions::playInBackground, iconSize = OptionIcon) })
}

/**
 * The [options] under the seek bar, each in an equal cell. One wide row when every cell can keep
 * at least [OptionCellMin] (landscape), Capture ([onCapture]) at its left; otherwise two balanced
 * rows, centred (portrait), or three when two would be too tight. A cell never grows past [OptionCellMax], so nothing clips or spreads
 * thin, whatever number of options there are.
 */
@Composable
private fun PlayerOptionRows(options: List<PlayerOption>, onCapture: (() -> Unit)?, modifier: Modifier = Modifier, compact: Boolean = false) {
    val cellMin = if (compact) CompactCellMin else OptionCellMin
    val height = if (compact) CompactOptionHeight else OptionHeight
    val capture = onCapture?.let { onClick ->
        PlayerOption { PlayerIconButton(R.drawable.ic_player_capture, "Capture", onClick, iconSize = OptionIcon) }
    }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val total = options.size + if (capture != null) 1 else 0
        if (maxWidth / total >= cellMin) {
            val capped = (maxWidth / total).coerceAtMost(OptionCellMax)
            // Capture stands apart at the left only when there is real room to set it apart; a
            // sliver of spare width would read as one uneven gap, so then every cell shares it.
            val apart = capture != null && maxWidth - capped * total >= capped
            val cell = if (apart) capped else maxWidth / total
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (capture != null) {
                    OptionCell(capture, cell, height)
                    if (apart) Spacer(Modifier.weight(1f))
                }
                options.forEach { OptionCell(it, cell, height) }
            }
        } else {
            val all = listOfNotNull(capture) + options
            // Two rows, or three when two would squeeze the cells under OptionCellMin.
            val fit = (maxWidth / cellMin).toInt().coerceAtLeast(1)
            val rows = maxOf(2, (all.size + fit - 1) / fit)
            val perRow = (all.size + rows - 1) / rows
            val cell = (maxWidth / perRow).coerceAtMost(OptionCellMax)
            Column(Modifier.fillMaxWidth()) {
                all.chunked(perRow).forEach { rowOptions ->
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        rowOptions.forEach { OptionCell(it, cell, height) }
                    }
                }
            }
        }
    }
}

@Composable
private fun OptionCell(option: PlayerOption, width: Dp, height: Dp) {
    Box(Modifier.width(width).height(height), contentAlignment = Alignment.Center) { option.content() }
}

private val OptionCellMin = 44.dp
private val OptionCellMax = 56.dp
/** One glyph size for every control under the seek bar (owner: 28dp, evenly spaced). */
private val OptionIcon = 28.dp
private val OptionHeight = 48.dp

/**
 * The player has about half the screen (split screen): the same controls, smaller and closer, so
 * the picture is still seen between them. A phone held sideways is never this low.
 */
internal fun isHalfScreen(width: Dp, height: Dp): Boolean = height < HalfScreenLow || (height < HalfScreenTall && width < HalfScreenTall)

private val HalfScreenLow = 320.dp
private val HalfScreenTall = 480.dp
private val CompactCellMin = 38.dp
private val CompactOptionHeight = 40.dp

/** Goes a chapter on or back with a tick, for holding Next and Previous; null in a file without chapters. */
@Composable
internal fun rememberChapterJump(state: PlayerUiState, actions: PlayerActions): ((forward: Boolean) -> Unit)? {
    val haptics = LocalHapticFeedback.current
    val position = LocalPlayerPosition.current
    if (state.chapters.size < 2 || !state.seekable) return null
    return { forward ->
        chapterJump(state.chapters, position(), forward)?.let { target ->
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            actions.seekTo(target)
        }
    }
}

/** Samsung's speed button: the rate, "1.0x" or "1.25x", small in a low grey pill, in a full-size touch target. */
@Composable
private fun SpeedPill(rate: Float, onClick: () -> Unit) {
    Box(
        Modifier
            // A narrow cell lets it spill over its sides rather than squeeze the label.
            .wrapContentWidth(Alignment.CenterHorizontally, unbounded = true)
            .height(48.dp)
            .clip(RoundedCornerShape(percent = 50))
            .clickable(onClickLabel = "Playback Speed", role = Role.Button, onClick = onClick)
            .padding(horizontal = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .height(28.dp)
                .playerGlass(RoundedCornerShape(percent = 50))
                .padding(horizontal = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            // Blue while the video plays at any speed other than normal, so it is never missed.
            val changed = kotlin.math.abs(rate - 1f) >= 0.01f
            Text(
                formatRate(rate).replace('×', 'x'),
                fontSize = 13.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (changed) com.aakash.novafork.ui.theme.NovaColors.IosBlue else Color.White,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}
