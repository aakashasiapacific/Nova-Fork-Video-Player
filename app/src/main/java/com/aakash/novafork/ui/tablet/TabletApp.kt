package com.aakash.novafork.ui.tablet

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aakash.novafork.ui.adaptive.DeviceLayout
import com.aakash.novafork.ui.adaptive.LocalDeviceLayout
import com.aakash.novafork.ui.adaptive.LocalNovaDimens
import com.aakash.novafork.ui.adaptive.dimensFor
import com.aakash.novafork.ui.audio.AudioScreen
import com.aakash.novafork.ui.audio.MiniPlayerBar
import com.aakash.novafork.ui.audio.MiniPlayerHeight
import com.aakash.novafork.ui.audio.ShellNowPlaying
import com.aakash.novafork.ui.audio.rememberMusicShell
import com.aakash.novafork.ui.common.LocalBottomBarSpace
import com.aakash.novafork.ui.common.LocalTabReselect
import com.aakash.novafork.ui.common.TabReselect
import com.aakash.novafork.ui.common.swipeBetweenTabs
import com.aakash.novafork.ui.common.Motion
import com.aakash.novafork.ui.common.Shown
import com.aakash.novafork.ui.common.rememberPageMemory
import com.aakash.novafork.ui.model.AppActions
import com.aakash.novafork.ui.model.AppUiState
import com.aakash.novafork.ui.model.Route
import com.aakash.novafork.ui.model.TopDestination
import com.aakash.novafork.ui.model.top
import com.aakash.novafork.ui.phone.LibraryToolPage
import com.aakash.novafork.ui.phone.PhoneContinueWatchingScreen
import com.aakash.novafork.ui.phone.PhoneHiddenVideosScreen
import com.aakash.novafork.ui.phone.PhoneLibraryHealthScreen
import com.aakash.novafork.ui.phone.PhoneHistoryScreen
import com.aakash.novafork.ui.phone.PhonePersonScreen
import com.aakash.novafork.ui.settings.SettingsScreen

/**
 * Tablet UI: a floating tab bar at the top centre over one page per route. Pages with artwork draw behind the status
 * bar; the others pad themselves. Dialogs, snackbars and system back belong to the app shell.
 */
@Composable
fun TabletApp(state: AppUiState, actions: AppActions, layout: DeviceLayout, modifier: Modifier = Modifier) {
    val tabReselect = remember { TabReselect() }
    CompositionLocalProvider(
        LocalDeviceLayout provides layout,
        LocalNovaDimens provides dimensFor(layout),
        LocalTabReselect provides tabReselect,
    ) {
        // Pages leave the composition when navigated away from; this keeps their scroll positions
        // for when the user comes back.
        val pageStates = rememberSaveableStateHolder()
        val pageMemory = rememberPageMemory(
            pageStates,
            state.route.pageKey().toString(),
            state.stackDepth,
            state.previousRoute?.pageKey()?.toString(),
        )
        // Music (the real app only): a floating mini player at the bottom, Now Playing over all.
        val music = rememberMusicShell()
        // A queue brought back after the app was closed shows only on the Audio tab.
        val miniPlayerShown = music?.second?.let { it.active && (!it.restored || state.route.top == TopDestination.AUDIO) } == true
        var nowPlayingOpen by rememberSaveable { mutableStateOf(false) }
        val navBar = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        // A Surface (not just a background) so text and icons get onBackground by default.
        Surface(modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box(Modifier.fillMaxSize()) {
                CompositionLocalProvider(
                    LocalBottomBarSpace provides if (miniPlayerShown) MiniPlayerHeight + 24.dp + navBar else 0.dp,
                ) {
                    // Keyed by page, so updates within a page recompose it in place while a page change
                    // crossfades and the outgoing page keeps the state it was built with.
                    AnimatedContent(
                        targetState = state,
                        modifier = Modifier
                            .fillMaxSize()
                            .swipeBetweenTabs(state.route.top, enabled = !state.canGoBack, onSelect = actions::selectTab, onBack = actions::back)
                            .windowInsetsPadding(
                                WindowInsets.systemBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal),
                            ),
                        transitionSpec = {
                            when {
                                // Another tab: there at once (Apple TV, Apple Music).
                                initialState.route.top != targetState.route.top -> Motion.instant()
                                // Within a tab: iOS's push going in, undone coming back.
                                targetState.stackDepth < initialState.stackDepth -> Motion.pop()
                                else -> Motion.push()
                            }
                        },
                        contentAlignment = Alignment.TopStart,
                        contentKey = { it.route.pageKey() },
                        label = "tabletPage",
                    ) { pageState ->
                        pageMemory.Shown(pageState.route.pageKey().toString())
                        pageStates.SaveableStateProvider(pageState.route.pageKey().toString()) {
                            // Pages with art at the top (Home's hero, details) run under the floating
                            // bar; the others start below it.
                            val underBar = pageState.route is Route.VideoDetails || pageState.route is Route.ShowDetails ||
                                (pageState.route == Route.Home && pageState.home.hero.isNotEmpty())
                            // The tab bar stands on the right (iPhone Duo): pages leave room there,
                            // except art at the top, which runs under it.
                            // Solid, so a page sliding over another never shows it through.
                            val solid = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
                            Box(if (underBar) solid else solid.padding(end = TabletSideBarSpace)) {
                                TabletPage(state = pageState, actions = actions, layout = layout)
                            }
                        }
                    }
                }
                TabletSideBar(
                    selected = state.route.top,
                    // The chosen tab tapped again (iOS): from a page opened on it, back to its first
                    // page; on its first page, up to the top.
                    onSelect = { tab -> if (tab != state.route.top || state.route !in TabRoots) actions.selectTab(tab) else tabReselect.fire() },
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.End)),
                )
                if (music != null) {
                    val (viewModel, player) = music
                    if (miniPlayerShown) {
                        MiniPlayerBar(
                            player = player,
                            actions = viewModel,
                            onOpen = { nowPlayingOpen = true },
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = navBar + 16.dp)
                                .widthIn(max = 520.dp),
                        )
                    }
                    ShellNowPlaying(
                        viewModel = viewModel,
                        player = player,
                        open = nowPlayingOpen,
                        onDismiss = { nowPlayingOpen = false },
                        onShowAudio = { actions.selectTab(TopDestination.AUDIO) },
                    )
                }
            }
        }
    }
}

/** The first page of each tab. */
private val TabRoots = setOf(Route.Home, Route.Audio, Route.Settings, Route.Search)

/** Browse, its folders and playlists share one page so the sources pane stays put while they change. */
private fun Route.pageKey(): Any = when (this) {
    Route.Browse, is Route.BrowseDir, is Route.Playlist -> Route.Browse
    else -> this
}

@Composable
private fun TabletPage(state: AppUiState, actions: AppActions, layout: DeviceLayout) {
    val pageModifier = Modifier.fillMaxSize()
    when (val route = state.route) {
        Route.Home -> TabletHomeScreen(
            home = state.home,
            scan = state.scan,
            permission = state.permission,
            layout = layout,
            actions = actions,
            modifier = pageModifier,
        )
        Route.Library -> TabletLibraryScreen(
            state = state,
            layout = layout,
            actions = actions,
            modifier = pageModifier,
        )
        Route.ContinueWatching -> PhoneContinueWatchingScreen(
            cards = state.home.continueWatching,
            actions = actions,
            modifier = pageModifier,
        )
        is Route.Channels -> com.aakash.novafork.ui.phone.PhoneChannelsScreen(
            channels = state.channels,
            actions = actions,
            modifier = pageModifier,
        )
        Route.Upcoming -> com.aakash.novafork.ui.phone.PhoneUpcomingScreen(
            items = state.upcoming,
            actions = actions,
            modifier = pageModifier,
        )
        Route.UpNext -> PhoneContinueWatchingScreen(
            cards = state.home.upNext,
            actions = actions,
            modifier = pageModifier,
            title = "Up Next",
            emptyText = "Nothing up next",
            swipeToRemove = false,
        )
        Route.History -> PhoneHistoryScreen(
            entries = state.history,
            actions = actions,
            modifier = pageModifier,
        )
        is Route.Person -> PhonePersonScreen(
            name = route.name,
            items = state.person,
            actions = actions,
            modifier = pageModifier,
        )
        // The same page as a person's: a name over the library's posters.
        is Route.Genre -> PhonePersonScreen(
            name = route.name,
            items = state.genre,
            actions = actions,
            modifier = pageModifier,
        )
        Route.HiddenVideos -> PhoneHiddenVideosScreen(
            items = state.hidden,
            actions = actions,
            modifier = pageModifier,
            requireFingerprint = state.settings.settings.requireFingerprint,
        )
        Route.LibraryHealth -> PhoneLibraryHealthScreen(
            health = state.health,
            actions = actions,
            modifier = pageModifier,
        )
        Route.MatchFiles, Route.ImportWatched, Route.NameHelp, Route.YearInReview ->
            LibraryToolPage(state = state, actions = actions, modifier = pageModifier)
        Route.Browse, is Route.BrowseDir, is Route.Playlist -> TabletBrowseScreen(
            state = state,
            layout = layout,
            actions = actions,
            modifier = pageModifier,
        )
        is Route.VideoDetails -> {
            // Never show the previous video while the new one loads.
            val details = state.videoDetails?.takeIf { it.id == route.videoId }
            if (details == null) {
                TabletDetailsLoading(onBack = actions::back, modifier = pageModifier)
            } else {
                TabletVideoDetailsScreen(details = details, layout = layout, actions = actions, modifier = pageModifier)
            }
        }
        is Route.ShowDetails -> {
            val details = state.showDetails?.takeIf { it.key == route.showKey }
            if (details == null) {
                TabletDetailsLoading(onBack = actions::back, modifier = pageModifier)
            } else {
                TabletShowDetailsScreen(details = details, layout = layout, actions = actions, modifier = pageModifier)
            }
        }
        Route.Search -> TabletSearchScreen(
            search = state.search,
            canGoBack = state.canGoBack,
            actions = actions,
            modifier = pageModifier,
        )
        Route.Audio -> AudioScreen(modifier = pageModifier)
        // A tablet shows every section beside the list on the one page.
        Route.Settings, is Route.SettingsPage -> SettingsScreen(
            state = state.settings,
            actions = actions,
            layout = layout,
            modifier = pageModifier.statusBarsPadding(),
            contentPadding = PaddingValues(bottom = navigationBarBottom() + 16.dp),
        )
    }
}

@Composable
private fun TabletDetailsLoading(onBack: () -> Unit, modifier: Modifier = Modifier) {
    Box(modifier) {
        TabletLoading(Modifier.fillMaxSize())
        TabletBackButton(
            onClick = onBack,
            modifier = Modifier
                .statusBarsPadding()
                .padding(start = LocalNovaDimens.current.gutter, top = 12.dp),
        )
    }
}
