package com.aakash.novafork.ui.tablet

import com.aakash.novafork.ui.common.HomeRow
import com.aakash.novafork.ui.common.LocalHomeRows
import com.aakash.novafork.ui.common.HomeSkeleton
import com.aakash.novafork.ui.common.LocalLibraryLoading
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.aakash.novafork.R
import com.aakash.novafork.ui.adaptive.DeviceLayout
import com.aakash.novafork.ui.adaptive.LocalNovaDimens
import com.aakash.novafork.ui.common.BackdropArt
import com.aakash.novafork.ui.common.DeviceAccessCard
import com.aakash.novafork.ui.common.HomeLibraryLinks
import com.aakash.novafork.ui.common.IosButton
import com.aakash.novafork.ui.common.IosFilledTonalButton
import com.aakash.novafork.ui.common.LandscapeArt
import com.aakash.novafork.ui.common.LocalHeroPreviewEnabled
import com.aakash.novafork.ui.common.OnTabReselect
import com.aakash.novafork.ui.common.RatingPill
import com.aakash.novafork.ui.common.RemoveFromContinueWatchingItem
import com.aakash.novafork.ui.common.ScanBanner
import com.aakash.novafork.ui.common.HomeHeaderGap
import com.aakash.novafork.ui.common.HomeSectionGap
import com.aakash.novafork.ui.common.HomeSectionHeader
import com.aakash.novafork.ui.common.ShowMenuBox
import com.aakash.novafork.ui.common.VideoMenuBox
import com.aakash.novafork.ui.common.bottomScrim
import com.aakash.novafork.ui.common.deviceAccessNotice
import com.aakash.novafork.ui.common.fadeEndEdge
import com.aakash.novafork.ui.common.startScrim
import com.aakash.novafork.ui.model.AppActions
import com.aakash.novafork.ui.model.Artwork
import com.aakash.novafork.ui.model.DialogUi
import com.aakash.novafork.ui.model.HeroTarget
import com.aakash.novafork.ui.model.HeroUi
import com.aakash.novafork.ui.model.HomeUi
import com.aakash.novafork.ui.model.LibraryFilter
import com.aakash.novafork.ui.model.LibraryItemUi
import com.aakash.novafork.ui.model.MediaKind
import com.aakash.novafork.ui.model.PermissionUi
import com.aakash.novafork.ui.model.Route
import com.aakash.novafork.ui.model.ScanUi
import com.aakash.novafork.ui.model.ShowCardUi
import com.aakash.novafork.ui.model.VideoCardUi
import com.aakash.novafork.ui.phone.PhoneHeroPager
import kotlinx.coroutines.delay

/** Scrolled this far, the hero is mostly off screen: its preview stops. */
private const val HERO_VISIBLE_SCROLL_PX = 600

@Composable
internal fun TabletHomeScreen(
    home: HomeUi,
    scan: ScanUi,
    permission: PermissionUi,
    layout: DeviceLayout,
    actions: AppActions,
    modifier: Modifier = Modifier,
) {
    TabletPullToRefresh(
        onRefresh = actions::refreshQuietly,
        modifier = modifier.fillMaxSize(),
    ) {
        if (home.isEmpty && (LocalLibraryLoading.current || scan.running)) {
            HomeSkeleton()
        } else if (home.isEmpty) {
            HomeOnboarding(scan = scan, permission = permission, layout = layout, actions = actions)
        } else {
            HomeFeed(home = home, scan = scan, permission = permission, layout = layout, actions = actions)
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Feed
// ---------------------------------------------------------------------------------------------

@Composable
private fun HomeFeed(home: HomeUi, scan: ScanUi, permission: PermissionUi, layout: DeviceLayout, actions: AppActions) {
    val dims = LocalNovaDimens.current
    val listState = rememberLazyListState()
    OnTabReselect { listState.animateScrollToItem(0) }
    val scrolling = remember(listState) { { listState.isScrollInProgress } }
    val pagerState = rememberPagerState { home.hero.size }
    // Short clips play with sound; the hero's mute button silences them.
    var muted by rememberSaveable { mutableStateOf(false) }
    val previewEnabled = LocalHeroPreviewEnabled.current
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val heroOnScreen by remember(listState) {
        derivedStateOf { listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset < HERO_VISIBLE_SCROLL_PX }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // The iPad's hero: most of the screen, leaving the top of the first row in view.
        val heroHeight = if (constraints.hasBoundedHeight) (maxHeight * 0.72f).coerceIn(420.dp, 760.dp) else 560.dp
        val homeRows = LocalHomeRows.current
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = navigationBarBottom() + dims.sectionSpacing),
        ) {
            if (home.hero.isNotEmpty()) {
                item(key = "hero", contentType = "hero") {
                    PhoneHeroPager(
                        heroes = home.hero,
                        height = heroHeight,
                        pagerState = pagerState,
                        previewEnabled = previewEnabled,
                        previewAllowed = heroOnScreen && lifecycleState.isAtLeast(Lifecycle.State.RESUMED),
                        muted = muted,
                        onToggleMute = { muted = !muted },
                        actions = actions,
                        wide = true,
                        contentStart = dims.gutter,
                        scrolling = scrolling,
                    )
                }
            } else {
                item(key = "header", contentType = "header") {
                    Column(Modifier.statusBarsPadding()) {
                        Text(
                            text = "Home",
                            style = MaterialTheme.typography.headlineMedium,
                            modifier = Modifier.padding(start = dims.gutter, end = dims.gutter, top = 24.dp),
                        )
                    }
                }
            }
            val deviceNotice = deviceAccessNotice(permission)
            if (deviceNotice != null) {
                // Shown above folders' and shares' posters too: device videos missing must never be silent.
                item(key = "deviceAccess", contentType = "deviceAccess") {
                    DeviceAccessCard(
                        notice = deviceNotice,
                        onAllow = actions::requestPermission,
                        onOpenSettings = actions::openAppSettings,
                        modifier = Modifier
                            .padding(start = dims.gutter, end = dims.gutter, top = 24.dp)
                            .widthIn(max = 720.dp),
                    )
                }
            }
            // The rows in the person's order (Preferences › Appearance › Home Rows).
            for (row in homeRows) {
                when (row) {
                    HomeRow.CONTINUE -> if (home.continueWatching.isNotEmpty()) {
                        item(key = "continue", contentType = "landscapeRow") {
                            HomeSection(title = "Continue Watching", onOpen = { actions.navigate(Route.ContinueWatching) }) {
                                ContinueWatchingRow(home.continueWatching, actions)
                            }
                        }
                    }
                    HomeRow.UP_NEXT -> if (home.upNext.isNotEmpty()) {
                        item(key = "upNext", contentType = "landscapeRow") {
                            HomeSection(title = "Up Next", onOpen = { actions.navigate(Route.UpNext) }) {
                                UpNextRow(home.upNext, actions)
                            }
                        }
                    }
                    HomeRow.WATCHLIST -> if (home.watchlist.isNotEmpty()) {
                        item(key = "watchlist", contentType = "landscapeRow") {
                            HomeSection(title = "Watchlist", onOpen = { actions.openLibrary(LibraryFilter.WATCHLIST) }) {
                                WatchlistRow(home.watchlist, actions)
                            }
                        }
                    }
                }
            }
            item(key = "library", contentType = "library") {
                HomeLibraryLinks(actions, Modifier.widthIn(max = 720.dp), counts = home.libraryCounts)
            }
        }
    }
}

@Composable
private fun HomeSection(title: String, onOpen: (() -> Unit)? = null, content: @Composable () -> Unit) {
    Column(Modifier.padding(top = HomeSectionGap)) {
        // The rows keep 6dp of their own above their cards, so the gap is that much shorter.
        HomeSectionHeader(title = title, onOpen = onOpen, gapBelow = HomeHeaderGap - 6.dp)
        content()
    }
}

/** What the hero's "+" saved: 16:9 backdrop cards that open the title. */
@Composable
private fun WatchlistRow(items: List<LibraryItemUi>, actions: AppActions) {
    val dims = LocalNovaDimens.current
    val rowState = rememberLazyListState()
    LazyRow(
        state = rowState,
        // The card peeking in at the end fades into the page (iOS 27).
        modifier = Modifier.fadeEndEdge(rowState),
        contentPadding = PaddingValues(horizontal = dims.gutter, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(dims.rowSpacing),
    ) {
        items(items, key = { it.key }) { item ->
            // Press and hold: the title's menu (saved lists, Pin to Top of Home, Hide from Home), as on every other card.
            when (item) {
                is LibraryItemUi.Video -> VideoMenuBox(videoId = item.card.id, title = item.card.primaryLine(), actions = actions) { openMenu ->
                    WatchlistCard(item.card.artwork, item.title, onClick = { actions.openVideo(item.card.id) }, onLongClick = openMenu)
                }
                is LibraryItemUi.Show -> ShowMenuBox(showKey = item.card.key, actions = actions) { openMenu ->
                    WatchlistCard(item.card.artwork, item.title, onClick = { actions.openShow(item.card.key) }, onLongClick = openMenu)
                }
            }
        }
    }
}

@Composable
private fun WatchlistCard(artwork: Artwork, title: String, onClick: () -> Unit, onLongClick: () -> Unit) {
    TabletStillCard(
        artwork = artwork,
        title = title,
        onClick = onClick,
        onLongClick = onLongClick,
        onClickLabel = "Details",
        modifier = Modifier.width(LocalNovaDimens.current.landscapeCardWidth),
    )
}

@Composable
private fun ContinueWatchingRow(cards: List<VideoCardUi>, actions: AppActions) {
    val dims = LocalNovaDimens.current
    val rowState = rememberLazyListState()
    LazyRow(
        state = rowState,
        // The card peeking in at the end fades into the page (iOS 27).
        modifier = Modifier.fadeEndEdge(rowState),
        contentPadding = PaddingValues(horizontal = dims.gutter, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(dims.rowSpacing),
    ) {
        items(cards, key = { it.id }) { card ->
            VideoMenuBox(
                videoId = card.id,
                title = card.primaryLine(),
                actions = actions,
                extraItems = { close -> RemoveFromContinueWatchingItem(card.id, actions, close) },
            ) { openMenu ->
                TabletLandscapeCard(
                    card = card,
                    onClick = { actions.play(card.id) },
                    onLongClick = openMenu,
                    modifier = Modifier.width(dims.landscapeCardWidth),
                )
            }
        }
    }
}

/** The next episode of each show being watched; a tap plays it. */
@Composable
private fun UpNextRow(cards: List<VideoCardUi>, actions: AppActions) {
    val dims = LocalNovaDimens.current
    val rowState = rememberLazyListState()
    LazyRow(
        state = rowState,
        // The card peeking in at the end fades into the page (iOS 27).
        modifier = Modifier.fadeEndEdge(rowState),
        contentPadding = PaddingValues(horizontal = dims.gutter, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(dims.rowSpacing),
    ) {
        items(cards, key = { it.id }) { card ->
            VideoMenuBox(videoId = card.id, title = card.primaryLine(), actions = actions) { openMenu ->
                TabletLandscapeCard(
                    card = card,
                    onClick = { actions.play(card.id) },
                    onLongClick = openMenu,
                    modifier = Modifier.width(dims.landscapeCardWidth),
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Empty library
// ---------------------------------------------------------------------------------------------

@Composable
private fun HomeOnboarding(scan: ScanUi, permission: PermissionUi, layout: DeviceLayout, actions: AppActions) {
    val dims = LocalNovaDimens.current
    // Scrollable so pull-to-refresh works, centred while it fits.
    CenteredScrollColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = dims.gutter,
            end = dims.gutter,
            top = statusBarTop() + 24.dp,
            bottom = navigationBarBottom() + 24.dp,
        ),
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = 1040.dp)
                .fillMaxWidth(),
            shape = RoundedCornerShape(32.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            if (layout.isExpanded) {
                Row(Modifier.padding(48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { PosterCollage() }
                    Spacer(Modifier.width(48.dp))
                    OnboardingText(scan, permission, actions, Modifier.weight(1f))
                }
            } else {
                Column(Modifier.padding(40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    PosterCollage()
                    Spacer(Modifier.height(36.dp))
                    OnboardingText(scan, permission, actions, Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun OnboardingText(scan: ScanUi, permission: PermissionUi, actions: AppActions, modifier: Modifier = Modifier) {
    val title: String
    val body: String
    when {
        !permission.granted -> {
            title = "Your videos, beautifully organized"
            body = "Nova finds the movies, shows and clips on this tablet, in folders you pick and on " +
                "network shares, then dresses them up with posters and details."
        }
        scan.running -> {
            title = "Looking for videos…"
            body = scan.label ?: "This can take a moment the first time."
        }
        permission.partial -> {
            title = "No videos yet"
            body = "Nova can only see the videos you picked. Allow access to all of them, add a folder, " +
                "connect to a network share or open a stream."
        }
        else -> {
            title = "No videos yet"
            body = "Nothing turned up on this tablet. Add a folder, connect to a network share or open a stream."
        }
    }
    Column(modifier) {
        Text(title, style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(12.dp))
        Text(body, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (scan.running) {
            Spacer(Modifier.height(20.dp))
            ScanBanner(scan.copy(label = null), Modifier.widthIn(max = 360.dp))
        }
        Spacer(Modifier.height(28.dp))
        Column(
            Modifier
                .widthIn(max = 360.dp)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!permission.granted || permission.partial) {
                IosButton(onClick = actions::requestPermission, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                    ButtonLabel(
                        R.drawable.ic_video_library,
                        if (permission.partial) "Allow Access to All Videos" else "Allow Access to Videos",
                    )
                }
            }
            IosFilledTonalButton(onClick = actions::addFolder, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                ButtonLabel(R.drawable.ic_create_new_folder, "Add a Folder")
            }
            IosFilledTonalButton(
                onClick = actions::addNetworkSource,
                modifier = Modifier.fillMaxWidth().height(48.dp),
            ) {
                ButtonLabel(R.drawable.ic_lan, "Add a Network Source")
            }
            IosFilledTonalButton(
                onClick = { actions.showDialog(DialogUi.OpenUrl) },
                modifier = Modifier.fillMaxWidth().height(48.dp),
            ) {
                ButtonLabel(R.drawable.ic_link, "Open a Network Stream")
            }
        }
    }
}
