package com.aakash.novafork.ui.phone

import android.graphics.drawable.BitmapDrawable
import android.os.SystemClock
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.imageLoader
import coil.request.ImageRequest
import com.aakash.novafork.R
import com.aakash.novafork.StartTimes
import com.aakash.novafork.data.HeroStyle
import com.aakash.novafork.ui.adaptive.LocalDeviceLayout
import com.aakash.novafork.ui.adaptive.LocalNovaDimens
import com.aakash.novafork.ui.audio.coverColors
import com.aakash.novafork.ui.common.fadeLastLine
import com.aakash.novafork.ui.common.ArtImage
import com.aakash.novafork.ui.common.ArtPlaceholder
import com.aakash.novafork.ui.common.BackdropArt
import com.aakash.novafork.ui.common.HeroTitle
import com.aakash.novafork.ui.common.HeroVideoPreview
import com.aakash.novafork.ui.common.IosButton
import com.aakash.novafork.ui.common.IosColors
import com.aakash.novafork.ui.common.IosIconButton
import com.aakash.novafork.ui.common.LocalGlassTint
import com.aakash.novafork.ui.common.LocalHeroStyle
import com.aakash.novafork.ui.common.Motion
import com.aakash.novafork.ui.common.NovaIcon
import com.aakash.novafork.ui.common.PosterArt
import com.aakash.novafork.ui.common.easedVerticalFade
import com.aakash.novafork.ui.common.glassRim
import com.aakash.novafork.ui.common.metaLine
import com.aakash.novafork.ui.common.popOnChange
import com.aakash.novafork.ui.common.pressScale
import com.aakash.novafork.ui.model.AppActions
import com.aakash.novafork.ui.model.Artwork
import com.aakash.novafork.ui.model.HeroTarget
import com.aakash.novafork.ui.model.HeroUi
import com.aakash.novafork.ui.theme.IosPalette
import com.aakash.novafork.ui.theme.NovaColors
import kotlinx.coroutines.delay
import java.util.Locale
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** A hero without a preview moves on after this long, like Apple TV's. */
internal const val HERO_AUTO_ADVANCE_MS = 3_500L

/** With a preview playing it stays longer, so there is time to watch. */
internal const val HERO_PREVIEW_DWELL_MS = 30_000L

/** The preview starts after the hero has been still for this long. */
internal const val HERO_PREVIEW_DELAY_MS = 2_500L

/** The dot row and the mute button sit this far above the hero's bottom edge. */
private val HeroDotsBottom = 0.dp
private val HeroContentBottom = 52.dp
private val DotsRowHeight = 44.dp

/**
 * The Home hero: from the very top of the screen (under a clear status bar) down to [height],
 * swiped page by page. On a phone each page follows Preferences › Appearance › Home hero
 * ([HeroStyle]): the full-bleed backdrop with the title over its foot, a large poster on a dimmed
 * wash of the backdrop, or the backdrop with the poster card inset beside the title; then the
 * Play pill, the star and the round "+" (watchlist). The dots are thin and quiet, the active one
 * white; the mute button for clips sits at the end of their row.
 *
 * [wide] (tablets, landscape phones): the backdrop fills the hero and the title, logo and
 * buttons sit at the lower left, as on the iPad.
 *
 * [previewEnabled]: the page shown may play a muted preview of its video ([HeroUi.previewUri])
 * once it has been still for a moment ([previewAllowed] = the hero is on screen and the app in
 * front). [muted] is the mute button's state.
 */
@Composable
internal fun PhoneHeroPager(
    heroes: List<HeroUi>,
    height: Dp,
    pagerState: PagerState,
    previewEnabled: Boolean,
    previewAllowed: Boolean,
    muted: Boolean,
    onToggleMute: () -> Unit,
    actions: AppActions,
    wide: Boolean = false,
    contentStart: Dp = 24.dp,
    /**
     * Each page's own height (a reel is taller than a film's backdrop); the hero glides between
     * them as pages change. Null: always [height].
     */
    pageHeight: ((HeroUi) -> Dp)? = null,
    /** The page's list is moving: the hero neither turns nor drifts meanwhile. */
    scrolling: () -> Boolean = { false },
) {
    val dragged by pagerState.interactionSource.collectIsDraggedAsState()
    val settled = pagerState.settledPage
    val current = heroes.getOrNull(settled)
    val canPreview = previewEnabled && previewAllowed && current?.previewUri != null
    val dwell = if (canPreview) HERO_PREVIEW_DWELL_MS else HERO_AUTO_ADVANCE_MS
    // How much of the page's time has passed, 0 to 1. Plain memory: nothing draws it (the dots only
    // show which page it is), so it is a wait and not an animation that wakes the screen every frame.
    val spent = remember { floatArrayOf(0f) }
    val still = rememberMotionHeld(scrolling)
    // A finger resting on the hero holds it where it is (owner); letting go carries on.
    var held by remember { mutableStateOf(false) }
    var timedPage by remember { mutableIntStateOf(-1) }
    // Restarts on every settle, so a manual swipe also resets the timer. While held (or while the
    // list scrolls, the page is covered or the app is not in front) it stops, and then runs on for
    // what was left.
    LaunchedEffect(pagerState, dragged, settled, heroes.size, dwell, held) {
        if (timedPage != settled || dragged) {
            spent[0] = 0f
            timedPage = settled
        }
        if (dragged || held || heroes.size < 2) return@LaunchedEffect
        while (spent[0] < 1f) {
            snapshotFlow { still() }.first { !it }
            val started = SystemClock.uptimeMillis()
            var ranOut = false
            try {
                ranOut = withTimeoutOrNull(((1f - spent[0]) * dwell).toLong().coerceAtLeast(1L)) { snapshotFlow { still() }.first { it } } == null
            } finally {
                spent[0] = if (ranOut) 1f else (spent[0] + (SystemClock.uptimeMillis() - started).toFloat() / dwell).coerceAtMost(1f)
            }
        }
        pagerState.animateScrollToPage((pagerState.currentPage + 1) % heroes.size)
    }
    val targetHeight = pageHeight?.let { forPage -> heroes.getOrNull(pagerState.currentPage)?.let(forPage) } ?: height
    val shownHeight by animateDpAsState(targetHeight, Motion.content(), label = "heroHeight")
    Box(
        Modifier
            .fillMaxWidth()
            .height(shownHeight)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        held = event.changes.any { it.pressed }
                    }
                }
            },
    ) {
        HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
            val hero = heroes.getOrNull(page)
            if (hero != null) {
                CompositionLocalProvider(LocalMotionHeld provides still) {
                    PhoneHeroPage(
                        hero = hero,
                        preview = canPreview && page == settled && !dragged,
                        muted = muted,
                        actions = actions,
                        wide = wide,
                        contentStart = contentStart,
                    )
                }
            }
        }
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(start = 16.dp, end = 12.dp, bottom = HeroDotsBottom)
                // One fixed row height: the dots stay put whether or not the mute button shows.
                .height(DotsRowHeight),
        ) {
            if (heroes.size > 1) {
                PagerDots(
                    count = heroes.size,
                    current = pagerState.currentPage,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
            AnimatedVisibility(
                visible = previewEnabled && current?.previewUri != null,
                modifier = Modifier.align(Alignment.CenterEnd),
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                MuteButton(muted = muted, onClick = onToggleMute)
            }
        }
    }
}

@Composable
private fun PhoneHeroPage(hero: HeroUi, preview: Boolean, muted: Boolean, actions: AppActions, wide: Boolean, contentStart: Dp) {
    val openTarget: () -> Unit = {
        when (val target = hero.target) {
            is HeroTarget.Video -> actions.openVideo(target.id)
            is HeroTarget.Show -> actions.openShow(target.key)
        }
    }
    val play: () -> Unit = {
        val videoId = hero.playVideoId
        if (videoId != null) actions.play(videoId) else openTarget()
    }
    if (!wide) {
        DetailsStyleHeroPage(hero = hero, preview = preview, muted = muted, openTarget = openTarget, play = play, actions = actions)
        return
    }
    val background = MaterialTheme.colorScheme.background
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .clickable(onClickLabel = "Details", onClick = openTarget),
        ) {
            WideHeroArt(artwork = hero.artwork, modifier = Modifier.fillMaxSize())
            HeroClip(hero = hero, preview = preview, muted = muted)
            // The image meets the black page: clear at the top, black at the bottom. A layer of
            // its own, so it covers the preview's video view too.
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.45f to Color.Transparent,
                            0.78f to background.copy(alpha = 0.75f),
                            1f to background,
                        ),
                    ),
            )
            if (wide) {
                // The iPad's darker left side, where the title and buttons sit.
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                0f to background.copy(alpha = 0.7f),
                                0.45f to background.copy(alpha = 0.25f),
                                0.7f to Color.Transparent,
                            ),
                        ),
                )
            }
        }
        BoxWithConstraints(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                // On a tablet, clear of the tab bar standing on the right.
                .padding(start = contentStart, end = if (LocalDeviceLayout.current.isTablet) 112.dp else 32.dp, bottom = HeroContentBottom),
        ) {
            if (maxWidth < WideHeroOneLine) {
                // A narrow tablet held upright: the buttons go under the text.
                Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                    WideHeroText(hero, Modifier.widthIn(max = 480.dp))
                    HeroActions(hero = hero, play = play, actions = actions)
                }
            } else {
                // Tablets and landscape (owner): Play, star and "+" on the right, level with the title's
                // foot. The text takes only the room left of them, so they never cover it.
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    Box(Modifier.weight(1f)) { WideHeroText(hero, Modifier.widthIn(max = 480.dp)) }
                    HeroActions(hero = hero, play = play, actions = actions)
                }
            }
        }
    }
}

/** From this much room, a wide hero has its buttons beside the text; with less, under it. */
private val WideHeroOneLine = 560.dp

/** A wide hero's title or logo, meta line, highlight and two lines of the overview. */
@Composable
private fun WideHeroText(hero: HeroUi, modifier: Modifier = Modifier) {
    Column(modifier) {
        HeroTitle(
            title = hero.title,
            logoUrl = hero.artwork.logoUrl,
            textStyle = MaterialTheme.typography.displaySmall,
            textAlign = TextAlign.Start,
            logoAlignment = Alignment.BottomStart,
            maxWidthFraction = 0.8f,
            logoHeight = 110.dp,
        )
        heroMeta(hero)?.let { meta ->
            Text(
                text = meta,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.72f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 10.dp),
            )
        }
        highlightOf(hero)?.let { highlight ->
            Text(
                text = highlight,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        val overview = hero.overview
        if (!overview.isNullOrBlank()) {
            var overviewCut by remember { mutableStateOf(false) }
            Text(
                text = overview,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.82f),
                maxLines = 2,
                overflow = TextOverflow.Clip,
                onTextLayout = { overviewCut = it.hasVisualOverflow },
                modifier = Modifier.padding(top = 10.dp).fadeLastLine(2) { overviewCut },
            )
        }
    }
}

/**
 * The phone hero, by Preferences › Appearance › Home hero: [HeroStyle.BACKDROP] (Apple TV: the
 * backdrop full-bleed, title and meta over its foot), [HeroStyle.POSTER] (a large poster on a
 * dimmed wash of the backdrop) or [HeroStyle.BOTH] (the title page's header: backdrop, then the
 * poster on the left with the title beside it). The Play pill and "+" sit below in all three.
 */
@Composable
private fun DetailsStyleHeroPage(
    hero: HeroUi,
    preview: Boolean,
    muted: Boolean,
    openTarget: () -> Unit,
    play: () -> Unit,
    actions: AppActions,
) {
    val dims = LocalNovaDimens.current
    if (hero.artwork.frameOnly) {
        FrameHeroPage(hero = hero, openTarget = openTarget, play = play, actions = actions)
        return
    }
    val style = LocalHeroStyle.current
    // The page behind the hero carries on the backdrop's own colour (owner: the poster's clashed
    // with the backdrop): the shade of the backdrop's foot, fading into black above Continue
    // Watching, so the picture flows into it.
    val tint = rememberArtTint(hero.artwork.backdropUrl ?: hero.artwork.stillUrl ?: hero.artwork.posterUrl)
    // Read only while drawing: it eases in as the hero turns, and read here it built this page again every frame.
    val eased = animateColorAsState(tint, tween(600), label = "heroTint")
    Column(
        Modifier
            .fillMaxSize()
            .drawBehind {
                val shown = eased.value
                drawRect(
                    Brush.verticalGradient(
                        // Strongest where the backdrop fades out, so the two meet without a seam.
                        0f to shown.copy(alpha = 0.85f),
                        0.4f to shown.copy(alpha = 0.7f),
                        0.75f to shown.copy(alpha = 0.32f),
                        0.9f to shown.copy(alpha = 0.12f),
                        1f to Color.Transparent,
                    ),
                )
            }
            .clickable(onClickLabel = "Details", onClick = openTarget),
    ) {
        when (style) {
            HeroStyle.BACKDROP -> BackdropHeroHeader(hero)
            HeroStyle.POSTER -> PosterHeroHeader(hero)
            HeroStyle.BOTH -> BothHeroHeader(hero)
        }
        HeroActions(
            hero = hero,
            play = play,
            actions = actions,
            fillPlay = true,
            modifier = Modifier.padding(start = dims.gutter, end = dims.gutter, top = HeroActionsGap),
        )
    }
}

/** The one meta line: "★ 8.2 · 2024 · 2h 47m · Drama" (the rating as plain text); null when empty. */
private fun heroMeta(hero: HeroUi): String? {
    val rating = hero.rating?.takeIf { it > 0f }?.let { String.format(Locale.US, "★ %.1f", it) }
    return metaLine(rating, hero.metaLine).ifEmpty { null }
}

/** Fades the picture drawn in this layer out towards its foot (a mask), so it melts into the tint below. */
private fun Modifier.fadeOutFoot(from: Float): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        drawRect(easedVerticalFade(Color.Black, start = from, fromAlpha = 1f, toAlpha = 0f), blendMode = BlendMode.DstIn)
    }

/** Apple TV's hero: the backdrop fills the width and a square below the status bar; the title and meta sit over its foot. */
@Composable
private fun BackdropHeroHeader(hero: HeroUi) {
    val dims = LocalNovaDimens.current
    val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(backdropHeaderHeight(statusBar, maxWidth))) {
            Box(Modifier.fillMaxSize().fadeOutFoot(from = 0.7f)) {
                PortraitHeroArt(artwork = hero.artwork, modifier = Modifier.fillMaxSize().slowZoom())
                // Under the text: darker towards the foot.
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Transparent,
                                0.45f to Color.Transparent,
                                0.9f to Color.Black.copy(alpha = 0.7f),
                            ),
                        ),
                )
            }
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(start = dims.gutter, end = dims.gutter, bottom = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                HeroTitle(
                    title = hero.title,
                    logoUrl = hero.artwork.logoUrl,
                    textStyle = MaterialTheme.typography.headlineMedium,
                    textAlign = TextAlign.Center,
                    logoAlignment = Alignment.BottomCenter,
                    maxWidthFraction = 0.7f,
                    logoHeight = 84.dp,
                )
                heroMeta(hero)?.let { meta ->
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.78f),
                        // Two only with large text, where one would lose the genres.
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        }
    }
}

/** A large centred poster on a dark, blurred wash of the backdrop, with the title and meta under it. */
@Composable
private fun PosterHeroHeader(hero: HeroUi) {
    val dims = LocalNovaDimens.current
    val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val posterShape = RoundedCornerShape(dims.cardRadius)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val posterWidth = heroPosterWidth(maxWidth)
        Box(Modifier.fillMaxWidth().height(posterHeaderHeight(statusBar, maxWidth))) {
            Box(Modifier.fillMaxSize().fadeOutFoot(from = 0.75f)) {
                WideHeroArt(artwork = hero.artwork, modifier = Modifier.fillMaxSize().blur(40.dp))
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)))
            }
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(Modifier.height(statusBar + PosterTop))
                Box(
                    Modifier
                        .width(posterWidth)
                        .aspectRatio(2f / 3f)
                        .shadow(16.dp, posterShape)
                        .clip(posterShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .border(1.dp, Color.White.copy(alpha = 0.12f), posterShape),
                ) {
                    PosterArt(artwork = hero.artwork, title = hero.title, modifier = Modifier.fillMaxSize())
                }
                Column(
                    Modifier
                        .padding(top = PosterTitleGap)
                        .height(PosterTitleBlock)
                        .padding(horizontal = dims.gutter),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    HeroTitle(
                        title = hero.title,
                        logoUrl = hero.artwork.logoUrl,
                        textStyle = MaterialTheme.typography.headlineSmall,
                        textAlign = TextAlign.Center,
                        logoAlignment = Alignment.BottomCenter,
                        maxWidthFraction = 0.7f,
                        logoHeight = 52.dp,
                    )
                    heroMeta(hero)?.let { meta ->
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.72f),
                            // Two only with large text, where one would lose the genres.
                        maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

/** Today's layout: the backdrop, then the poster card on the left with the title and meta beside it. */
@Composable
private fun BothHeroHeader(hero: HeroUi) {
    BackdropPosterHeader(
        artwork = hero.artwork,
        title = hero.title,
        drift = true,
        fadeTo = Color.Transparent,
    ) {
        HeroTitle(
            title = hero.title,
            logoUrl = hero.artwork.logoUrl,
            textStyle = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Start,
            logoAlignment = Alignment.BottomStart,
            maxWidthFraction = 1f,
            logoHeight = 48.dp,
        )
        heroMeta(hero)?.let { meta ->
            Text(
                text = meta,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.72f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

/** Portrait key art when TMDB has it, else the backdrop, cropped from the top: what fills a square hero. */
@Composable
private fun PortraitHeroArt(artwork: Artwork, modifier: Modifier = Modifier) {
    val candidates = listOfNotNull(artwork.tallUrl, artwork.backdropUrl, artwork.stillUrl, artwork.frameSource, artwork.posterUrl).distinct()
    ArtImage(
        candidates = candidates,
        contentDescription = null,
        modifier = modifier,
        frameSource = artwork.frameSource,
        alignment = Alignment.TopCenter,
        onShown = StartTimes::onPicture,
    ) {
        ArtPlaceholder(seed = artwork.seed, title = null, modifier = Modifier.fillMaxSize())
    }
}

/**
 * A camera-roll or saved video in the hero: its frame (in its own shape) takes all the room the
 * title pages give their poster, then the title, the buttons and the dots, so it fills the same
 * hero height without an empty band.
 */
@Composable
private fun FrameHeroPage(hero: HeroUi, openTarget: () -> Unit, play: () -> Unit, actions: AppActions) {
    val dims = LocalNovaDimens.current
    Column(
        Modifier
            .fillMaxSize()
            .clickable(onClickLabel = "Details", onClick = openTarget),
    ) {
        FramePicture(artwork = hero.artwork, modifier = Modifier.weight(1f))
        Text(
            text = hero.title,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = dims.gutter, end = dims.gutter, top = 4.dp),
        )
        val meta = hero.metaLine
        if (!meta.isNullOrBlank()) {
            Text(
                text = meta,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.72f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = dims.gutter, end = dims.gutter, top = 2.dp),
            )
        }
        HeroActions(
            hero = hero,
            play = play,
            actions = actions,
            fillPlay = true,
            modifier = Modifier.padding(start = dims.gutter, end = dims.gutter, top = 14.dp),
        )
        Spacer(Modifier.height(HeroDotsGap + DotsRowHeight / 2 + HeroDotsBottom))
    }
}

/** After a short still moment, the hero's short clip ([HeroUi.previewUri]) plays over its art. */
@Composable
private fun HeroClip(hero: HeroUi, preview: Boolean, muted: Boolean) {
    val uri = hero.previewUri
    if (preview && uri != null) {
        var started by remember(uri) { mutableStateOf(false) }
        LaunchedEffect(uri) {
            delay(HERO_PREVIEW_DELAY_MS)
            started = true
        }
        if (started) HeroVideoPreview(uri = uri, startMs = hero.previewStartMs, muted = muted, modifier = Modifier.fillMaxSize())
    }
}

private val HeroActionsGap = 18.dp
private val HeroButtonHeight = 50.dp

/** The dots sit this far under the Play row (owner: no empty band under the hero). */
private val HeroDotsGap = 16.dp

/** The Play row, then the dots (centred in their row, which ends [HeroDotsBottom] above the hero's bottom). */
private val HeroFoot = HeroActionsGap + HeroButtonHeight + HeroDotsGap + DotsRowHeight / 2 + HeroDotsBottom

private val PosterTop = 12.dp
private val PosterTitleGap = 14.dp
private val PosterTitleBlock = 84.dp

/** The Backdrop hero's picture: a square below the status bar's top (it runs under the bar). */
private fun backdropHeaderHeight(statusBar: Dp, width: Dp): Dp = statusBar + width

private fun heroPosterWidth(width: Dp): Dp = minOf(width * 0.56f, 260.dp)

private fun posterHeaderHeight(statusBar: Dp, width: Dp): Dp =
    statusBar + PosterTop + heroPosterWidth(width) * 1.5f + PosterTitleGap + PosterTitleBlock

/**
 * How tall the phone hero is in portrait, sized to what is in it and no more: with
 * [HeroStyle.BOTH] the status bar plus the 16:9 backdrop plus the poster's part under it
 * ([heroBelowBackdrop]); the other styles their own header; then the Play row and the dots.
 */
internal fun heroHeightFor(style: HeroStyle, statusBar: Dp, width: Dp, posterWidth: Dp): Dp = when (style) {
    HeroStyle.BOTH -> statusBar + width * 9f / 16f + heroBelowBackdrop(posterWidth)
    HeroStyle.BACKDROP -> backdropHeaderHeight(statusBar, width) + HeroFoot
    HeroStyle.POSTER -> posterHeaderHeight(statusBar, width) + HeroFoot
}

/** What [HeroStyle.BOTH] needs below its 16:9 backdrop: the poster's part under it, the Play row, the dots. */
internal fun heroBelowBackdrop(posterWidth: Dp): Dp = posterWidth * 1.5f - PosterOverlap + HeroFoot

/**
 * The hero's buttons: the blue Play pill, a round star (Favorites) and a round "+" (Watchlist).
 * [fillPlay] (phone): Play stretches across the row up to the round buttons at its right end, so
 * the row is full (owner: no empty space beside them); otherwise it has a set width.
 */
@Composable
private fun HeroActions(
    hero: HeroUi,
    play: () -> Unit,
    actions: AppActions,
    modifier: Modifier = Modifier,
    fillPlay: Boolean = false,
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        val playPress = remember { MutableInteractionSource() }
        IosButton(
            onClick = play,
            interactionSource = playPress,
            modifier = (if (fillPlay) Modifier.weight(1f) else Modifier.widthIn(min = 160.dp, max = 240.dp))
                .height(50.dp)
                .pressScale(playPress),
            colors = ButtonDefaults.buttonColors(containerColor = NovaColors.IosBlue, contentColor = Color.White),
            contentPadding = PaddingValues(horizontal = 16.dp),
        ) {
            NovaIcon(R.drawable.ic_play_arrow, contentDescription = null, modifier = Modifier.size(24.dp))
            Text(
                text = hero.playLabel,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 6.dp),
            )
        }
        // The buttons themselves show what was done (owner: no pop-up): Apple Music's favourite
        // star fills white on red; the Watchlist "+" turns into a bookmark on blue (a tick would
        // read as "watched").
        RoundHeroButton(
            icon = if (hero.favorite) R.drawable.ic_star else R.drawable.ic_star_outline,
            description = if (hero.favorite) "Remove from Favorites" else "Add to Favorites",
            onClick = { actions.toggleFavorite(hero.itemKey) },
            fill = if (hero.favorite) IosPalette.Red else null,
        )
        RoundHeroButton(
            icon = if (hero.onWatchlist) R.drawable.ic_bookmark_fill else R.drawable.ic_add,
            description = if (hero.onWatchlist) "Remove from Watchlist" else "Add to Watchlist",
            onClick = { actions.toggleWatchlist(hero.itemKey) },
            fill = if (hero.onWatchlist) NovaColors.IosBlue else null,
            turn = true,
        )
    }
}

/**
 * A round hero button that ticks under the finger. When its [icon] changes (star filled, "+" to
 * bookmark) the new glyph pops in with a little overshoot, with [turn] turning a quarter round
 * as it does; [fill], when set, colours the whole button in (an "on" state).
 */
@Composable
private fun RoundHeroButton(
    @DrawableRes icon: Int,
    description: String,
    onClick: () -> Unit,
    tint: Color = Color.White,
    turn: Boolean = false,
    fill: Color? = null,
) {
    val press = remember { MutableInteractionSource() }
    val haptics = LocalHapticFeedback.current
    // iOS 27's glass buttons: a pale see-through disc, as clear as Preferences' Glass slider
    // says, with the bright-topped iOS 27 rim; a colour fill (an "on" state) hides the rim.
    val glassTint = LocalGlassTint.current.coerceIn(0f, 1f)
    val container by animateColorAsState(fill ?: Color.White.copy(alpha = 0.08f + 0.16f * glassTint), Motion.press(), label = "heroButtonFill")
    val rim by animateFloatAsState(if (fill == null) 1f else 0f, Motion.press(), label = "heroButtonRim")
    IosIconButton(
        onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        interactionSource = press,
        modifier = Modifier
            .size(50.dp)
            // SF Symbols' bounce: turned on or off, the whole button pops and springs back.
            .popOnChange(fill != null)
            .pressScale(press, pressed = 0.9f)
            .glassRim(CircleShape, strength = rim)
            .semantics { contentDescription = description },
        colors = IconButtonDefaults.iconButtonColors(
            containerColor = container,
            contentColor = tint,
        ),
    ) {
        AnimatedContent(
            targetState = icon,
            transitionSpec = {
                (scaleIn(Motion.content(), initialScale = 0.85f) + fadeIn(Motion.press())) togetherWith
                    (scaleOut(Motion.press(), targetScale = 0.85f) + fadeOut(Motion.press()))
            },
            label = "heroButtonIcon",
        ) { shownIcon ->
            val angle by transition.animateFloat(
                transitionSpec = { Motion.content() },
                label = "heroButtonTurn",
            ) { if (turn && it != EnterExitState.Visible) -90f else 0f }
            NovaIcon(shownIcon, contentDescription = null, modifier = Modifier.size(22.dp).graphicsLayer { rotationZ = angle })
        }
    }
}

/**
 * A wide hero's picture: the landscape backdrop (or still, or a frame of the video) fills it,
 * as on the iPad; the portrait key art is the last resort.
 */
@Composable
private fun WideHeroArt(artwork: Artwork, modifier: Modifier = Modifier, alignment: Alignment = Alignment.TopCenter) {
    val candidates = listOfNotNull(artwork.backdropUrl, artwork.stillUrl, artwork.frameSource, artwork.tallUrl, artwork.posterUrl).distinct()
    ArtImage(
        candidates = candidates,
        contentDescription = null,
        modifier = modifier,
        frameSource = artwork.frameSource,
        alignment = alignment,
        onShown = StartTimes::onPicture,
    ) {
        ArtPlaceholder(seed = artwork.seed, title = null, modifier = Modifier.fillMaxSize())
    }
}

/** The bold line under the meta line on a wide hero: Apple TV's "#1 in Comedy"; ours says it is on your Watchlist. */
private fun highlightOf(hero: HeroUi): String? = if (hero.onWatchlist) "On your Watchlist" else null

/** Thin iOS page dots: the current one a white capsule, the rest 30% white dots. */
@Composable
private fun PagerDots(count: Int, current: Int, modifier: Modifier = Modifier) {
    Row(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(count) { index ->
            val color by animateColorAsState(
                if (index == current) Color.White else Color.White.copy(alpha = 0.3f),
                Motion.press(),
                label = "pagerDot",
            )
            // The current one stretches into a short capsule, so where you are reads at a glance.
            val width by animateDpAsState(if (index == current) 16.dp else 5.dp, Motion.press(), label = "pagerDotWidth")
            Box(
                Modifier
                    .size(width = width, height = 5.dp)
                    .clip(CircleShape)
                    .background(color),
            )
        }
    }
}

/** Apple TV's mute button (owner's reference): a solid dark-grey circle with a white speaker, level with the dots. */
@Composable
private fun MuteButton(muted: Boolean, onClick: () -> Unit) {
    IosIconButton(
        onClick = onClick,
        modifier = Modifier.size(42.dp),
        colors = IconButtonDefaults.iconButtonColors(
            containerColor = Color(0xE62C2C2E),
            contentColor = Color.White,
        ),
    ) {
        NovaIcon(
            if (muted) R.drawable.ic_volume_off else R.drawable.ic_volume_up,
            contentDescription = if (muted) "Unmute preview" else "Mute preview",
            modifier = Modifier.size(22.dp),
        )
    }
}

/** The colour of the bottom of [url]'s picture, made richer and kept dark; clear until it is known. */
@Composable
internal fun rememberArtTint(url: String?): Color {
    val context = LocalContext.current
    val tint by produceState(Color.Transparent, url) {
        value = url?.let {
            runCatching {
                val request = ImageRequest.Builder(context).data(it).size(24).allowHardware(false).build()
                (context.imageLoader.execute(request).drawable as? BitmapDrawable)?.bitmap?.let { bitmap -> coverColors(bitmap).bottom }
            }.getOrNull()
        } ?: Color.Transparent
    }
    return tint
}
