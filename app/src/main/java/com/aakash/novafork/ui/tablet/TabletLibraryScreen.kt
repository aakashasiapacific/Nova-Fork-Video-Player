package com.aakash.novafork.ui.tablet

import androidx.activity.compose.BackHandler
import com.aakash.novafork.data.LibraryLayout
import com.aakash.novafork.ui.common.IosCheckCircle
import com.aakash.novafork.ui.common.LocalBottomBarSpace
import com.aakash.novafork.ui.common.LocalLibraryLayout
import com.aakash.novafork.ui.common.NovaMenuDivider
import com.aakash.novafork.ui.common.PosterSkeletonGrid
import com.aakash.novafork.ui.phone.LocalVideoSelection
import com.aakash.novafork.ui.phone.MenuHeading
import com.aakash.novafork.ui.phone.PhoneLibraryListRow
import com.aakash.novafork.ui.phone.SelectionBar
import com.aakash.novafork.ui.phone.SourceMenuItems
import com.aakash.novafork.ui.phone.VideoSelection
import com.aakash.novafork.ui.phone.infoLine
import com.aakash.novafork.ui.phone.libraryColumns
import com.aakash.novafork.ui.phone.pinchColumns
import com.aakash.novafork.ui.common.LocalLibraryLoading
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.aakash.novafork.R
import com.aakash.novafork.ui.adaptive.DeviceLayout
import com.aakash.novafork.ui.adaptive.LocalNovaDimens
import com.aakash.novafork.ui.common.EmptyState
import com.aakash.novafork.ui.common.IosSegmentedControl
import com.aakash.novafork.ui.common.IosTextButton
import com.aakash.novafork.ui.common.NovaDropdownMenu
import com.aakash.novafork.ui.common.NovaIcon
import com.aakash.novafork.ui.common.NovaMenuItem
import com.aakash.novafork.ui.common.ScanBanner
import com.aakash.novafork.ui.common.ShowMenuBox
import com.aakash.novafork.ui.common.VideoMenuBox
import com.aakash.novafork.ui.model.AppActions
import com.aakash.novafork.ui.model.AppUiState
import com.aakash.novafork.ui.model.LibraryFilter
import com.aakash.novafork.ui.model.LibraryItemUi
import com.aakash.novafork.ui.model.LibrarySort
import com.aakash.novafork.ui.model.LibraryUi
import com.aakash.novafork.ui.model.Route

/**
 * Library. Landscape: list-detail (poster grid + preview pane driven by [AppActions.preview]).
 * Portrait: the grid alone, cells open the details page.
 */
@Composable
internal fun TabletLibraryScreen(
    state: AppUiState,
    layout: DeviceLayout,
    actions: AppActions,
    modifier: Modifier = Modifier,
) {
    val dims = LocalNovaDimens.current
    val library = state.library
    // All videos sorted by Recently added: every video newest first, one gapless grid.
    val items = remember(library.timeline, library.items) {
        if (library.timeline.isNotEmpty()) library.timeline.map { LibraryItemUi.Video(it) } else library.items
    }
    val previewKey = state.previewKey
    val listDetail = layout.isExpanded
    // Select Videos: tick several, then act on them all; another filter starts over.
    var selection by remember(library.filter) { mutableStateOf<VideoSelection?>(null) }
    // Added only now, so it comes before the shell's own Back.
    if (selection != null) BackHandler { selection = null }
    // A new filter or sort is a different list: start it from the top (not on coming back to the page).
    val gridState = rememberLazyGridState()
    var shownListKey by rememberSaveable { mutableStateOf("${library.filter.name}/${library.sort.name}") }
    LaunchedEffect(library.filter, library.sort) {
        val key = "${library.filter.name}/${library.sort.name}"
        if (key != shownListKey) {
            shownListKey = key
            gridState.scrollToItem(0)
        }
    }

    if (listDetail) {
        // Keep something in the pane: the first item initially, and again when a filter change
        // removes the previewed one from the list.
        LaunchedEffect(items, previewKey) {
            if (items.isNotEmpty() && items.none { it.key == previewKey }) actions.preview(items.first())
        }
    }

    Column(modifier.fillMaxSize()) {
        LibraryHeader(
            library = library,
            onBack = if (state.canGoBack) actions::back else null,
            actions = actions,
            selecting = selection != null,
            onSelect = if (library.filter.isChip && items.any { it is LibraryItemUi.Video }) ({ selection = VideoSelection() }) else null,
            onDone = { selection = null },
            // Portrait is too narrow for title, chips and sort on one line.
            stacked = !listDetail,
            modifier = Modifier
                .statusBarsPadding()
                .padding(start = dims.gutter, end = dims.gutter - 8.dp, top = 20.dp, bottom = 12.dp),
        )
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            CompositionLocalProvider(LocalVideoSelection provides selection) {
                LibraryContent(state, items, listDetail, gridState, actions)
            }
            selection?.let { picked ->
                SelectionBar(
                    picked = picked,
                    actions = actions,
                    onDone = { selection = null },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        // The mini player's space already counts the navigation bar.
                        .padding(bottom = (navigationBarBottom() - LocalBottomBarSpace.current).coerceAtLeast(0.dp))
                        .widthIn(max = SelectionBarMaxWidth),
                )
            }
        }
    }
}

@Composable
private fun LibraryContent(
    state: AppUiState,
    items: List<LibraryItemUi>,
    listDetail: Boolean,
    gridState: LazyGridState,
    actions: AppActions,
) {
    val dims = LocalNovaDimens.current
    val previewKey = state.previewKey
    when {
        items.isEmpty() && (LocalLibraryLoading.current || state.scan.running) -> PosterSkeletonGrid(Modifier.fillMaxSize())
        items.isEmpty() -> LibraryEmpty(filter = state.library.filter, actions = actions, modifier = Modifier.fillMaxSize())
        listDetail -> Row(Modifier.fillMaxSize()) {
            LibraryGrid(
                items = items,
                selectedKey = previewKey,
                // A second tap on the previewed title opens it.
                onClick = { item -> if (item.key == previewKey) actions.openItem(item) else actions.preview(item) },
                state = gridState,
                end = 24.dp,
                actions = actions,
                modifier = Modifier
                    .weight(0.58f)
                    .fillMaxHeight(),
            )
            // A hairline between the grid and the preview, as iPad's split views have.
            Box(
                Modifier
                    .fillMaxHeight()
                    .width(0.5.dp)
                    .background(Color.White.copy(alpha = 0.14f)),
            )
            TabletPreviewPane(
                previewKey = previewKey,
                item = items.firstOrNull { it.key == previewKey },
                video = state.videoDetails?.takeIf { previewKey == "v:${it.id}" },
                show = state.showDetails?.takeIf { previewKey == "s:${it.key}" },
                actions = actions,
                modifier = Modifier
                    .weight(0.42f)
                    .fillMaxHeight(),
            )
        }
        else -> LibraryGrid(
            items = items,
            selectedKey = null,
            onClick = { item -> actions.openItem(item) },
            state = gridState,
            end = dims.gutter,
            actions = actions,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

internal fun AppActions.openItem(item: LibraryItemUi) {
    when (item) {
        is LibraryItemUi.Video -> openVideo(item.card.id)
        is LibraryItemUi.Show -> openShow(item.card.key)
    }
}

@Composable
private fun LibraryHeader(
    library: LibraryUi,
    onBack: (() -> Unit)?,
    actions: AppActions,
    selecting: Boolean,
    onSelect: (() -> Unit)?,
    onDone: () -> Unit,
    stacked: Boolean,
    modifier: Modifier = Modifier,
) {
    // Watchlist, Favorites and Duplicates are pages of their own: their name, and no filter.
    val filtered = library.filter.isChip
    Column(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) {
                TabletBackButton(onClick = onBack)
                Spacer(Modifier.width(16.dp))
            }
            Text(if (filtered) "Library" else library.filter.label, style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.width(28.dp))
            if (filtered && !stacked) {
                FilterChipRow(library = library, onFilter = actions::setLibraryFilter, modifier = Modifier.weight(1f))
            } else {
                Spacer(Modifier.weight(1f))
            }
            Spacer(Modifier.width(12.dp))
            if (selecting) {
                IosTextButton(onClick = onDone) { Text("Done", fontWeight = FontWeight.SemiBold) }
            } else {
                SortMenu(library = library, actions = actions, onSelect = onSelect)
            }
        }
        if (filtered && stacked) {
            Spacer(Modifier.height(12.dp))
            FilterChipRow(library = library, onFilter = actions::setLibraryFilter)
        }
    }
}

@Composable
private fun FilterChipRow(library: LibraryUi, onFilter: (LibraryFilter) -> Unit, modifier: Modifier = Modifier) {
    // iOS's segmented control; "Videos" left the library (owner): unidentified files are in All
    // videos' timeline.
    val filters = LibraryFilter.entries.filter { it.isChip }
    Box(modifier) {
        IosSegmentedControl(
            options = filters.map { it.label },
            selectedIndex = filters.indexOf(library.filter),
            onSelect = { onFilter(filters[it]) },
            modifier = Modifier.width(420.dp),
        )
    }
}

/** Select Videos, the order and the source: the phone's menu, without Show (the filter stands beside it). */
@Composable
private fun SortMenu(library: LibraryUi, actions: AppActions, onSelect: (() -> Unit)?) {
    var open by remember { mutableStateOf(false) }
    Box {
        IosTextButton(onClick = { open = true }) {
            NovaIcon(R.drawable.ic_sort, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(library.sort.label)
            Spacer(Modifier.width(4.dp))
            NovaIcon(R.drawable.ic_expand_more, contentDescription = null, modifier = Modifier.size(18.dp))
        }
        NovaDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (onSelect != null) {
                NovaMenuItem(
                    text = { Text("Select Videos") },
                    leadingIcon = { NovaIcon(R.drawable.ic_check_circle, contentDescription = null) },
                    onClick = {
                        open = false
                        onSelect()
                    },
                )
                NovaMenuDivider()
            }
            MenuHeading("Sort By")
            LibrarySort.entries.forEach { option ->
                NovaMenuItem(
                    text = { Text(option.label) },
                    onClick = {
                        open = false
                        actions.setLibrarySort(option)
                    },
                    checked = option == library.sort,
                )
            }
            SourceMenuItems(library.sources, library.sourceFilter, close = { open = false }, onSource = actions::setLibrarySource)
        }
    }
}

/**
 * The library's titles as Preferences › Library asks: posters (as many per row as chosen there, or
 * pinched to) or one title per row.
 */
@Composable
private fun LibraryGrid(
    items: List<LibraryItemUi>,
    selectedKey: String?,
    onClick: (LibraryItemUi) -> Unit,
    state: LazyGridState,
    end: Dp,
    actions: AppActions,
    modifier: Modifier = Modifier,
) {
    val dims = LocalNovaDimens.current
    val asList = LocalLibraryLayout.current == LibraryLayout.LIST
    // A row's highlight reaches past its poster and text, which stay in line with the page's title.
    val inset = if (asList) ListRowInset else 0.dp
    val barSpace = if (LocalVideoSelection.current != null) SelectionBarSpace else 0.dp
    LazyVerticalGrid(
        columns = libraryColumns(dims.gridMinCell),
        modifier = modifier.pinchColumns(state),
        state = state,
        contentPadding = PaddingValues(
            start = dims.gutter - inset,
            end = end - inset,
            top = 8.dp,
            bottom = maxOf(navigationBarBottom(), LocalBottomBarSpace.current) + barSpace + 24.dp,
        ),
        horizontalArrangement = Arrangement.spacedBy(dims.rowSpacing),
        verticalArrangement = Arrangement.spacedBy(if (asList) 4.dp else 24.dp),
    ) {
        items(items, key = { it.key }, contentType = { if (asList) "row" else "poster" }) { item ->
            LibraryEntry(item, asList, selected = item.key == selectedKey, onClick = { onClick(item) }, actions = actions)
        }
    }
}

/** A title of the grid with its press-and-hold menu; while selecting, a tap or a hold ticks a video instead. */
@Composable
private fun LibraryEntry(item: LibraryItemUi, asList: Boolean, selected: Boolean, onClick: () -> Unit, actions: AppActions) {
    val selection = LocalVideoSelection.current
    when (item) {
        is LibraryItemUi.Video -> VideoMenuBox(
            videoId = item.card.id,
            title = item.card.primaryLine(),
            actions = actions,
            info = item.card.infoLine(),
        ) { openMenu ->
            val toggle = selection?.let { { it.toggle(item.card.id) } }
            LibraryEntryCard(
                item = item,
                asList = asList,
                selected = selected && selection == null,
                checked = selection?.let { item.card.id in it.selected },
                onClick = toggle ?: onClick,
                onLongClick = toggle ?: openMenu,
            )
        }
        is LibraryItemUi.Show -> ShowMenuBox(showKey = item.card.key, actions = actions) { openMenu ->
            LibraryEntryCard(item, asList, selected && selection == null, checked = null, onClick = onClick, onLongClick = openMenu)
        }
    }
}

/** [checked] is a video's tick while selecting; null draws none. */
@Composable
private fun LibraryEntryCard(
    item: LibraryItemUi,
    asList: Boolean,
    selected: Boolean,
    checked: Boolean?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    if (asList) {
        Row(
            Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(if (selected) Color.White.copy(alpha = 0.14f) else Color.Transparent)
                .padding(horizontal = ListRowInset),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (checked != null) {
                IosCheckCircle(checked)
                Spacer(Modifier.width(14.dp))
            }
            when (item) {
                is LibraryItemUi.Video -> PhoneLibraryListRow(
                    title = item.card.primaryLine(),
                    subtitle = item.card.secondaryLine(),
                    artwork = item.card.artwork,
                    onClick = onClick,
                    onLongClick = onLongClick,
                    progress = item.card.progress,
                    watched = item.card.watched,
                )
                is LibraryItemUi.Show -> PhoneLibraryListRow(
                    title = item.card.title,
                    subtitle = item.card.subtitleLine(),
                    artwork = item.card.artwork,
                    onClick = onClick,
                    onLongClick = onLongClick,
                )
            }
        }
        return
    }
    Box {
        TabletLibraryItemCard(
            item = item,
            onClick = onClick,
            onLongClick = onLongClick,
            onLongClickLabel = if (checked == null) "More options" else null,
            selected = selected,
        )
        if (checked != null) {
            // On the left, clear of the watched tick on the right.
            IosCheckCircle(
                checked = checked,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
                    .background(Color.Black.copy(alpha = if (checked) 0f else 0.35f), CircleShape),
            )
        }
    }
}

private val ListRowInset = 8.dp

/** The selection bar over the grid's foot, and the room the grid's last row leaves for it. */
private val SelectionBarMaxWidth = 520.dp
private val SelectionBarSpace = 64.dp

@Composable
private fun LibraryEmpty(filter: LibraryFilter, actions: AppActions, modifier: Modifier = Modifier) {
    Box(modifier, contentAlignment = Alignment.Center) {
        if (filter == LibraryFilter.ALL) {
            EmptyState(
                icon = R.drawable.ic_video_library,
                title = "Your library is empty",
                body = "Add a folder or a network share, or allow access to the videos on this tablet.",
                actionLabel = "Add a Folder",
                onAction = actions::addFolder,
                secondaryLabel = "Browse Sources",
                onSecondary = { actions.navigate(Route.Browse) },
            )
        } else {
            val title = when (filter) {
                LibraryFilter.MOVIES -> "No movies yet"
                LibraryFilter.SHOWS -> "No TV shows yet"
                LibraryFilter.VIDEOS, LibraryFilter.ALL -> "No videos yet"
                LibraryFilter.WATCHLIST -> "Your Watchlist is empty"
                LibraryFilter.FAVORITES -> "No favorites yet"
                LibraryFilter.DUPLICATES -> "No duplicates found"
            }
            EmptyState(
                icon = R.drawable.ic_filter_list,
                title = title,
                body = "Nothing in your library falls into this group yet.",
                actionLabel = "Show Everything",
                onAction = { actions.setLibraryFilter(LibraryFilter.ALL) },
            )
        }
    }
}
