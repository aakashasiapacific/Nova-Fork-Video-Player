package com.aakash.novafork.ui.player

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aakash.novafork.data.Settings
import com.aakash.novafork.ui.adaptive.DeviceLayout
import com.aakash.novafork.ui.common.EqualizerSheet
import com.aakash.novafork.ui.common.Motion
import com.aakash.novafork.ui.model.PlayerActions
import com.aakash.novafork.ui.model.PlayerUiState
import kotlin.coroutines.resume
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine

private const val AUTO_HIDE_MS = 3_500L
private const val UNLOCK_HINT_MS = 2_000L

/** A tap on the same side within this time keeps a double-tap seek series going. */
private const val SEEK_SERIES_MS = 800L

/**
 * The video player screen. [surface] draws the video and fills the screen; everything else is
 * drawn from [state] and reports through [actions], so the screen renders the same from fake state.
 * Only presentation state (controls shown, which picker is open) lives here.
 */
@Composable
fun PlayerScreen(
    state: PlayerUiState,
    actions: PlayerActions,
    layout: DeviceLayout,
    modifier: Modifier = Modifier,
    /** Copies the frame on screen (the video draws where Compose can't read it); null where it can't. */
    copyFrame: ((onCopied: (Bitmap?) -> Unit) -> Unit)? = null,
    /** The app's settings, for the equaliser sheet. */
    settings: Settings = Settings(),
    /** Where playback is, while it runs; null = where [state] says. */
    position: (() -> Long)? = null,
    /** Told how far (px) the bar under the picture reaches up while it shows, 0 when it is gone, as it moves. */
    onControlsHeight: (Float) -> Unit = {},
    /** The TV or monitor on a cable the video plays on; this screen is its remote then. */
    secondScreen: String? = null,
    surface: @Composable () -> Unit,
) {
    // How far the video has been pulled down to close the player (iOS), px.
    val dismiss = remember { Animatable(0f) }
    // Into Pop-Up Play mid-pull (the home swipe): the picture fills the window.
    LaunchedEffect(state.inPictureInPicture) { dismiss.snapTo(0f) }
    Box(
        modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        // Always the first child so entering or leaving PiP never recreates the video view.
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { translationY = dismiss.value },
            contentAlignment = Alignment.Center,
        ) {
            surface()
            state.streamStats?.let { stats ->
                Text(
                    stats,
                    color = Color.White,
                    style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 16.dp, top = 40.dp)
                        .background(Color.Black.copy(alpha = 0.5f), androidx.compose.foundation.shape.RoundedCornerShape(6.dp))
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                )
            }
            // The sleep timer running out: the picture dims as the sound fades.
            if (state.sleepDim > 0f) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = SLEEP_DIM_MAX * state.sleepDim)),
                )
            }
        }
        val castingTo = state.castingTo
        if (castingTo != null) {
            CastingPlaceholder(
                deviceName = castingTo,
                title = state.title,
                compact = state.inPictureInPicture,
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (secondScreen != null && castingTo == null) {
            CastingPlaceholder(
                deviceName = secondScreen,
                title = state.title,
                compact = state.inPictureInPicture,
                modifier = Modifier.fillMaxSize(),
                byCable = true,
            )
        }
        if (state.inPictureInPicture) {
            if (state.isBuffering) BufferingIndicator(Modifier.align(Alignment.Center))
        } else {
            val still = state.positionMs
            val shownPosition = position ?: remember(still) { { still } }
            CompositionLocalProvider(LocalPlayerPosition provides shownPosition) {
                PlayerChrome(state = state, actions = actions, layout = layout, dismiss = dismiss, copyFrame = copyFrame, settings = settings, onControlsHeight = onControlsHeight)
            }
        }
    }
}

@Composable
private fun PlayerChrome(
    state: PlayerUiState,
    actions: PlayerActions,
    layout: DeviceLayout,
    dismiss: Animatable<Float, AnimationVector1D>,
    copyFrame: ((onCopied: (Bitmap?) -> Unit) -> Unit)?,
    settings: Settings,
    onControlsHeight: (Float) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    // The finger's pull, added up here: several moves can arrive before one is drawn.
    val pulled = remember { floatArrayOf(0f) }
    var controlsRequested by rememberSaveable { mutableStateOf(true) }
    var panel by rememberSaveable { mutableStateOf<PlayerPanel?>(null) }
    var sheet by rememberSaveable { mutableStateOf<PlayerSheet?>(null) }
    var equalizerOpen by rememberSaveable { mutableStateOf(false) }
    var syncingSubtitles by rememberSaveable { mutableStateOf(false) }
    val audioHost = remember {
        PlayerAudioHost(
            openEqualizer = { equalizerOpen = true },
            openSubtitleSync = {
                panel = null
                sheet = null
                syncingSubtitles = true
            },
        )
    }
    // The full length, as Samsung's player shows it; a tap on it switches to the time left.
    var showRemaining by rememberSaveable { mutableStateOf(false) }
    var touching by remember { mutableStateOf(false) }
    var unlockHintRequests by remember { mutableIntStateOf(0) }
    var unlockHintVisible by remember { mutableStateOf(false) }
    var seekBubble by remember { mutableStateOf<SeekBubble?>(null) }
    var bottomBarHeightPx by remember { mutableIntStateOf(0) }

    // Paused, failed or with options open, the controls stay up whatever was tapped.
    val searchOpen = state.subtitleSearch != null
    val forcedVisible = !state.isPlaying || state.error != null || panel != null || sheet != null || searchOpen ||
        equalizerOpen || audioHost.holds > 0

    // Left paused a while, Netflix's way (owner): the picture drains to black and white and dims,
    // the controls go, and what is playing shows over it; any touch brings the controls back.
    var pausedInfo by remember { mutableStateOf(false) }
    var pausedFrame by remember { mutableStateOf<ImageBitmap?>(null) }
    val canShowInfo = !state.isPlaying && !state.isBuffering && !state.finished && state.error == null &&
        !state.locked && panel == null && sheet == null && !searchOpen && state.castingTo == null && state.durationMs > 0
    LaunchedEffect(canShowInfo, touching) {
        pausedInfo = false
        if (!canShowInfo || touching) return@LaunchedEffect
        delay(PAUSED_INFO_DELAY_MS)
        val bitmap = copyFrame?.let { copy -> suspendCancellableCoroutine<Bitmap?> { done -> copy { done.resume(it) } } }
        pausedFrame = bitmap?.asImageBitmap()
        pausedInfo = true
    }
    val controlsVisible = !state.locked && !pausedInfo && (controlsRequested || forcedVisible)

    // Keep them requested across a pause so resuming doesn't make them vanish under the finger.
    LaunchedEffect(state.isPlaying) {
        if (!state.isPlaying) controlsRequested = true
    }
    LaunchedEffect(state.locked) {
        if (state.locked) {
            panel = null
            sheet = null
            equalizerOpen = false
            syncingSubtitles = false
            if (state.subtitleSearch != null) actions.dismissSubtitleSearch()
            unlockHintRequests += 1
        } else {
            controlsRequested = true
        }
    }
    LaunchedEffect(unlockHintRequests) {
        if (unlockHintRequests > 0) {
            unlockHintVisible = true
            delay(UNLOCK_HINT_MS)
            unlockHintVisible = false
        }
    }
    // Any touch restarts the countdown: the key flips while a finger is down and again when it lifts.
    val autoHide = controlsVisible && !forcedVisible && !touching
    LaunchedEffect(autoHide) {
        if (autoHide) {
            delay(AUTO_HIDE_MS)
            controlsRequested = false
        }
    }
    LaunchedEffect(seekBubble) {
        if (seekBubble != null) {
            delay(SEEK_SERIES_MS)
            seekBubble = null
        }
    }

    fun seekStep(forward: Boolean) {
        if (!state.seekable) return
        val step = state.seekStepMs
        actions.seekBy(if (forward) step else -step)
        val previous = seekBubble
        seekBubble = if (previous != null && previous.forward == forward) {
            previous.copy(totalMs = previous.totalMs + step)
        } else {
            SeekBubble(forward = forward, totalMs = step)
        }
    }

    val onTap: (TapZone) -> Unit = { zone ->
        val series = seekBubble
        val sameSide = series != null && zone != TapZone.CENTER && series.forward == (zone == TapZone.RIGHT)
        if (series != null && sameSide) {
            seekStep(series.forward)
        } else {
            controlsRequested = forcedVisible || !controlsRequested
        }
    }
    val onDoubleTap: (TapZone) -> Unit = { zone ->
        when (zone) {
            TapZone.CENTER -> actions.togglePlay()
            else -> {
                val forward = zone == TapZone.RIGHT
                // In a series every tap is a step, however quickly two of them come.
                if (seekBubble?.forward == forward) seekStep(forward)
                seekStep(forward)
            }
        }
    }
    val openPanel: (PlayerPanel) -> Unit = {
        sheet = null
        panel = it
    }
    val openSheet: (PlayerSheet) -> Unit = {
        panel = null
        sheet = it
    }

    val density = LocalDensity.current
    val bannerLift by animateDpAsState(
        targetValue = if (controlsVisible) with(density) { bottomBarHeightPx.toDp() } else 0.dp,
        label = "bannerLift",
    )
    // Subtitles ride up over the controls and settle back as they go.
    val currentControlsHeight by rememberUpdatedState(onControlsHeight)
    val controlsHeight = remember { Animatable(0f) }
    LaunchedEffect(controlsVisible, bottomBarHeightPx) {
        controlsHeight.animateTo(if (controlsVisible) bottomBarHeightPx.toFloat() else 0f, Motion.content()) { currentControlsHeight(value) }
        currentControlsHeight(controlsHeight.value)
    }
    // With the controls up, feedback moves above the play button instead of covering it.
    val feedbackBias by animateFloatAsState(if (controlsVisible) -0.5f else 0f, label = "feedbackBias")

    CompositionLocalProvider(LocalContentColor provides Color.White, LocalPlayerAudioHost provides audioHost) {
        Box(
            Modifier
                .fillMaxSize()
                .observeTouches { touching = it }
                .playerWheel(
                    enabled = !state.locked,
                    seekBarHeight = { if (controlsVisible) bottomBarHeightPx else 0 },
                    onVolume = actions::stepVolume,
                    onSeek = { forward -> seekStep(forward) },
                )
                // While the video is pulled down to close, everything over it fades away.
                .graphicsLayer {
                    val height = size.height.coerceAtLeast(1f)
                    alpha = (1f - dismiss.value / (height * 0.25f)).coerceIn(0f, 1f)
                },
        ) {
            PlayerGestureLayer(
                state = state,
                actions = actions,
                onTap = onTap,
                onDoubleTap = onDoubleTap,
                onLockedTap = { unlockHintRequests += 1 },
                onPullDown = { dy ->
                    pulled[0] = (pulled[0] + dy).coerceAtLeast(0f)
                    val to = pulled[0]
                    scope.launch { dismiss.snapTo(to) }
                },
                onPullDownEnd = { velocity, height ->
                    pulled[0] = 0f
                    scope.launch {
                        if (velocity != null && (dismiss.value > height * DISMISS_FRACTION || velocity > DISMISS_VELOCITY)) {
                            // What back would close first goes along, or the player would only come back.
                            panel = null
                            sheet = null
                            syncingSubtitles = false
                            // Off the bottom, then the player closes (fading out, see PlayerActivity).
                            dismiss.animateTo(height, Motion.page(), initialVelocity = velocity)
                            backDispatcher?.onBackPressed()
                            // Still here (casting, or locked): the video comes back.
                            delay(400)
                            dismiss.snapTo(0f)
                        } else {
                            dismiss.animateTo(0f, Motion.page(), initialVelocity = velocity ?: 0f)
                        }
                    }
                },
            )
            SeekBubbles(seekBubble)
            if (state.isBuffering && state.error == null && !controlsVisible) {
                BufferingIndicator(Modifier.align(Alignment.Center))
                state.sourceName?.let { name ->
                    androidx.compose.material3.Text(
                        "From $name",
                        style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                        color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.7f),
                        modifier = Modifier.align(Alignment.Center).padding(top = 76.dp),
                    )
                }
            }
            FeedbackOverlay(
                feedback = state.feedback,
                frame = state.scrubFrame,
                // Scrubbing into the last minute: what plays after this, by name.
                next = state.queue.getOrNull(state.queueIndex + 1)?.let { item ->
                    listOfNotNull(item.title, item.subtitle).joinToString(" · ")
                },
                durationMs = state.durationMs,
                modifier = Modifier
                    .align(BiasAlignment(horizontalBias = 0f, verticalBias = feedbackBias))
                    .padding(horizontal = 24.dp),
            )
            VolumeHud(
                level = state.volumeHud,
                modifier = Modifier
                    .fillMaxSize()
                    .safeDrawingPadding()
                    .padding(12.dp),
            )
            AnimatedVisibility(
                visible = controlsVisible,
                modifier = Modifier.fillMaxSize(),
                enter = fadeIn(Motion.content()),
                exit = fadeOut(Motion.press()),
            ) {
                if (layout.isTablet) {
                    TabletPlayerControls(
                        state = state,
                        actions = actions,
                        layout = layout,
                        showRemaining = showRemaining,
                        onToggleRemaining = { showRemaining = !showRemaining },
                        onOpenPanel = openPanel,
                        onOpenSheet = openSheet,
                        onBottomBarHeightChanged = { bottomBarHeightPx = it },
                    )
                } else {
                    // The bars slide in from the top and bottom edges as they fade in, and back out.
                    val shown by transition.animateFloat(
                        transitionSpec = { if (targetState == EnterExitState.Visible) Motion.content() else Motion.page() },
                        label = "controlsSlide",
                    ) { if (it == EnterExitState.Visible) 1f else 0f }
                    PhonePlayerControls(
                        state = state,
                        actions = actions,
                        showRemaining = showRemaining,
                        onToggleRemaining = { showRemaining = !showRemaining },
                        onOpenPanel = openPanel,
                        onOpenSheet = openSheet,
                        onBottomBarHeightChanged = { bottomBarHeightPx = it },
                        shown = { shown },
                    )
                }
            }
            AnimatedVisibility(
                visible = pausedInfo,
                modifier = Modifier.fillMaxSize(),
                enter = fadeIn(tween(PAUSED_INFO_FADE_IN_MS)),
                exit = fadeOut(Motion.press()),
            ) {
                PausedInfo(state = state, frame = pausedFrame)
            }
            if (!state.locked) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .safeDrawingPadding()
                        .padding(start = 16.dp, end = 16.dp, bottom = 16.dp + bannerLift),
                ) {
                    UpNextCard(
                        upNext = state.upNext,
                        onPlayNow = actions::playNext,
                        onCancel = actions::cancelUpNext,
                        large = layout.isTablet,
                        modifier = Modifier.align(Alignment.BottomEnd),
                    )
                    // Netflix's Skip Intro / Skip Credits, where Up Next would sit (never both).
                    ChapterSkipButton(
                        state = state,
                        actions = actions,
                        controlsVisible = controlsVisible,
                        modifier = Modifier.align(Alignment.BottomEnd),
                    )
                }
            }
            if (syncingSubtitles && state.error == null) {
                SubtitleSyncBar(
                    state = state,
                    onDelay = actions::setSubtitleDelay,
                    onDone = { syncingSubtitles = false },
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .safeDrawingPadding()
                        .padding(start = 16.dp, end = 16.dp, top = if (controlsVisible) 84.dp else 16.dp),
                )
            }
            val error = state.error
            if (error != null) {
                ErrorCard(
                    message = error,
                    onRetry = actions::play,
                    onClose = actions::close,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
            UnlockButton(
                visible = state.locked && unlockHintVisible,
                onClick = actions::toggleLock,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .safeDrawingPadding()
                    .padding(start = 24.dp),
            )
            if (layout.isTablet) {
                TrackPanel(
                    section = panel,
                    state = state,
                    actions = actions,
                    onDismiss = { panel = null },
                )
                PlayerSheetPanel(
                    sheet = sheet,
                    state = state,
                    actions = actions,
                    onDismiss = { sheet = null },
                )
                SubtitleSearchPanel(search = state.subtitleSearch, actions = actions)
            }
        }

        val trackSheet = panel
        if (!layout.isTablet && trackSheet != null) {
            TrackSheet(
                initial = trackSheet,
                state = state,
                actions = actions,
                onDismiss = { panel = null },
            )
        }
        val listSheet = sheet
        if (!layout.isTablet && listSheet != null) {
            PlayerListSheet(
                sheet = listSheet,
                state = state,
                actions = actions,
                onDismiss = { sheet = null },
            )
        }
        val subtitleSearch = state.subtitleSearch
        if (!layout.isTablet && subtitleSearch != null) {
            SubtitleSearchSheet(search = subtitleSearch, actions = actions)
        }
        if (equalizerOpen) {
            EqualizerSheet(settings = settings, onUpdate = actions::updateSettings, onDismiss = { equalizerOpen = false })
        }
    }

    // The phone sheets handle back themselves; this closes the tablet panels before back leaves the player.
    BackHandler(enabled = syncingSubtitles) { syncingSubtitles = false }
    BackHandler(enabled = panel != null || sheet != null || (layout.isTablet && searchOpen)) {
        if (layout.isTablet && searchOpen) actions.dismissSubtitleSearch()
        panel = null
        sheet = null
    }
}

/** How dark the picture gets as the sleep timer runs out. */
private const val SLEEP_DIM_MAX = 0.85f

/** Pulled down past this share of the height (or flicked), the player closes. */
private const val DISMISS_FRACTION = 0.22f
private const val DISMISS_VELOCITY = 1_500f

/**
 * What shows over a picture left paused (Netflix): the frame drains from colour to black and white
 * and dims, and the title, what it is and its synopsis rise in at the left.
 */
@Composable
private fun PausedInfo(state: PlayerUiState, frame: ImageBitmap?) {
    val drain = remember { Animatable(0f) }
    LaunchedEffect(Unit) { drain.animateTo(1f, tween(PAUSED_DRAIN_MS, easing = LinearOutSlowInEasing)) }
    Box(Modifier.fillMaxSize()) {
        if (frame != null) {
            Image(
                bitmap = frame,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                colorFilter = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(1f - drain.value) }),
                modifier = Modifier.fillMaxSize(),
            )
        }
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        0f to Color.Black.copy(alpha = 0.75f * drain.value),
                        0.6f to Color.Black.copy(alpha = 0.45f * drain.value),
                        1f to Color.Black.copy(alpha = 0.3f * drain.value),
                    ),
                ),
        )
        Column(
            Modifier
                .align(Alignment.CenterStart)
                .safeDrawingPadding()
                .padding(start = 40.dp, end = 40.dp)
                .widthIn(max = 520.dp)
                .graphicsLayer {
                    alpha = drain.value
                    translationY = (1f - drain.value) * 16.dp.toPx()
                },
        ) {
            Text("You're watching", style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = 0.65f))
            Text(
                state.title,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp),
            )
            state.subtitle?.let {
                Text(it, style = MaterialTheme.typography.titleSmall, color = Color.White.copy(alpha = 0.75f), maxLines = 1, modifier = Modifier.padding(top = 4.dp))
            }
            state.overview?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.85f),
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        }
    }
}

/** How long the picture stays paused before the info shows, and how it comes in. */
private const val PAUSED_INFO_DELAY_MS = 5_000L
private const val PAUSED_INFO_FADE_IN_MS = 500
private const val PAUSED_DRAIN_MS = 1_600
