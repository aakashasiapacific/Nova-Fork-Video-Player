package com.aakash.novafork.ui.audio

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.aakash.novafork.R
import com.aakash.novafork.core.audio.AudioQuality
import com.aakash.novafork.core.format.Formats
import com.aakash.novafork.sources.music.OnlineMusicArt
import com.aakash.novafork.data.db.MusicPlaylistRow
import com.aakash.novafork.data.db.SongEntity
import com.aakash.novafork.data.music.Album
import com.aakash.novafork.data.music.Artist
import com.aakash.novafork.data.music.AutoPlaylist
import com.aakash.novafork.data.music.MusicFolders
import com.aakash.novafork.data.music.MusicLibrary
import com.aakash.novafork.data.music.MusicLibraryData
import com.aakash.novafork.data.music.MusicPicks
import com.aakash.novafork.data.music.MusicScanState
import com.aakash.novafork.data.music.SimilarSongs
import com.aakash.novafork.music.MusicPlayerState
import com.aakash.novafork.music.SongPulse
import com.aakash.novafork.music.SongPulses
import com.aakash.novafork.ui.common.ArtViewer
import com.aakash.novafork.ui.common.CollapsedTitleBar
import com.aakash.novafork.ui.common.ContextMenuLift
import com.aakash.novafork.ui.common.EndOfListGap
import com.aakash.novafork.ui.common.IosButton
import com.aakash.novafork.ui.common.IosColors
import com.aakash.novafork.ui.common.IosGrabber
import com.aakash.novafork.ui.common.IosIconButton
import com.aakash.novafork.ui.common.IosSheet
import com.aakash.novafork.ui.common.IosSheetShape
import com.aakash.novafork.ui.common.IosSpinner
import com.aakash.novafork.ui.common.IosSwitch
import com.aakash.novafork.ui.common.IosTextButton
import com.aakash.novafork.ui.common.LocalBottomBarSpace
import com.aakash.novafork.ui.common.LocalHud
import com.aakash.novafork.ui.common.LocalPagePull
import com.aakash.novafork.ui.common.Motion
import com.aakash.novafork.ui.common.NovaAlertDialog
import com.aakash.novafork.ui.common.NovaDropdownMenu
import com.aakash.novafork.ui.common.NovaIcon
import com.aakash.novafork.ui.common.NovaMenuItem
import com.aakash.novafork.ui.common.NovaTextField
import com.aakash.novafork.ui.common.OnTabReselect
import com.aakash.novafork.ui.common.iosScrollIndicator
import com.aakash.novafork.ui.common.rememberRowSnap
import com.aakash.novafork.ui.common.rightClick
import com.aakash.novafork.ui.common.stretchWithPull
import com.aakash.novafork.ui.settings.RowChevron
import com.aakash.novafork.ui.theme.AudioTheme
import com.aakash.novafork.ui.theme.NovaColors
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * The Audio tab, after Apple Music's Library (dark): a big "Library" title, Playlists / Artists /
 * Albums / Songs / Genres, then a Recently Added grid of covers; each opens its own page (album,
 * artist, genre, playlist pages with blue Play and Shuffle). The mini player and Now Playing live
 * in the app shell (see [MiniPlayerBar], [NowPlayingScreen]).
 */
@Composable
fun AudioScreen(modifier: Modifier = Modifier, viewModel: MusicViewModel = viewModel()) {
    val library by viewModel.library.collectAsStateWithLifecycle()
    val scan by viewModel.scan.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val player by viewModel.playerState.collectAsStateWithLifecycle()
    val hasAccess by viewModel.hasAccess.collectAsStateWithLifecycle()
    val openPlaylist by viewModel.openPlaylist.collectAsStateWithLifecycle()
    val favorites by viewModel.favorites.collectAsStateWithLifecycle()
    val pageRequest by viewModel.pageRequest.collectAsStateWithLifecycle()
    val extras by viewModel.extras.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onAccessChecked() }
    val access = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { viewModel.onAccessChecked() }
    AudioTheme {
        AudioContent(
            library = library,
            scan = scan,
            playlists = playlists,
            player = player,
            hasAccess = hasAccess,
            openPlaylist = openPlaylist,
            actions = viewModel,
            onRequestAccess = { access.launch(viewModel.permission) },
            modifier = modifier,
            favorites = favorites,
            pageRequest = pageRequest,
            onPageRequestHandled = viewModel::pageRequestHandled,
            extras = extras,
        )
    }
}

/** A page of the Audio tab: its route ("songs", "album:<key>" …) and its back-button label. */
private const val HOME = "home"
private const val PLAYLISTS = "playlists"
private const val FAVORITES = "favorites"
private const val RECENT = "recent"
private const val ARTISTS = "artists"
private const val ALBUMS = "albums"
private const val SONGS = "songs"
private const val GENRES = "genres"
private const val ALBUM = "album:"
private const val ARTIST = "artist:"
private const val GENRE = "genre:"
private const val AUTO = "auto:"
private const val TOP_SONGS_PAGE = "topsongs:"
private const val FOLDERS = "folders"
private const val FOLDER = "folder:"
private const val DUPLICATES = "duplicates"
internal const val RADIO = "radio"
internal const val ADD_STATION = "radio:add"
internal const val PODCASTS = "podcasts"
internal const val PODCAST = "podcast:"
private const val STACK_SEPARATOR = "\u0001"

/** How many songs the Recently Played page lists. */
private const val RECENTLY_PLAYED = 100

/** The album page's cover row, which its shrinking as it scrolls away is measured by. */
private const val ALBUM_COVER_KEY = "cover"

/** The artist page's header row, which its picture's drift is measured by. */
private const val ARTIST_HERO_KEY = "hero"

/** The Audio tab's page for an album or an artist, for [MusicViewModel.requestPage]. */
internal fun albumPage(albumKey: String): String = ALBUM + albumKey
internal fun artistPage(artistKey: String): String = ARTIST + artistKey

@Composable
fun AudioContent(
    library: MusicLibraryData,
    scan: MusicScanState,
    playlists: List<MusicPlaylistRow>,
    player: MusicPlayerState,
    hasAccess: Boolean,
    openPlaylist: OpenPlaylist?,
    actions: AudioActions,
    onRequestAccess: () -> Unit,
    modifier: Modifier = Modifier,
    /** Starred song ids, most recently starred first. */
    favorites: List<Long> = emptyList(),
    /** A page asked for from outside the tab ([albumPage], [artistPage]); opened over Library. */
    pageRequest: String? = null,
    onPageRequestHandled: () -> Unit = {},
    extras: AudioExtras = AudioExtras(),
) {
    // The pages opened over Library, as one saveable string.
    var stackText by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(pageRequest) {
        if (pageRequest != null) {
            stackText = pageRequest
            onPageRequestHandled()
        }
    }
    val stack = if (stackText.isEmpty()) emptyList() else stackText.split(STACK_SEPARATOR)
    fun open(page: String) {
        stackText = (stack + page).joinToString(STACK_SEPARATOR)
    }
    fun back() {
        if (openPlaylist != null) actions.closePlaylist() else stackText = stack.dropLast(1).joinToString(STACK_SEPARATOR)
    }
    // Tapping Audio again: back to Library from a page opened over it (Library itself scrolls up).
    OnTabReselect {
        if (openPlaylist != null) actions.closePlaylist()
        stackText = ""
    }
    var addingSong by remember { mutableStateOf<SongEntity?>(null) }
    var infoSong by remember { mutableStateOf<SongEntity?>(null) }
    BackHandler(enabled = stack.isNotEmpty() || openPlaylist != null) { back() }

    // The playlist just left, for its page to keep showing while it slides away.
    val lastPlaylist = remember { mutableStateOf(openPlaylist) }
    if (openPlaylist != null) lastPlaylist.value = openPlaylist
    val page = if (openPlaylist != null) "playlist:${openPlaylist.id}" else stack.lastOrNull() ?: HOME
    val backLabel = when {
        openPlaylist != null -> pageTitle(stack.lastOrNull() ?: HOME, library)
        stack.size >= 2 -> pageTitle(stack[stack.size - 2], library)
        else -> "Library"
    }
    val nowPlayingId = player.nowPlaying?.songId
    val ctx = PageContext(
        library = library,
        actions = actions,
        nowPlayingId = nowPlayingId,
        backLabel = backLabel,
        onBack = ::back,
        onOpen = ::open,
        onAdd = { addingSong = it },
        onInfo = { infoSong = it },
        favorites = favorites.toSet(),
        favouriteOrder = favorites,
        isPlaying = player.isPlaying,
        extras = extras,
    )
    // On a page opened over Library a swipe right goes back, as on iOS (and is not taken for a
    // tab change).
    var backSwipe by remember { mutableFloatStateOf(0f) }
    val backPx = with(LocalDensity.current) { 90.dp.toPx() }
    val canGoBack = stack.isNotEmpty() || openPlaylist != null
    // The gesture outlives recompositions; this keeps it calling back() for the stack as it is now.
    val currentBack by rememberUpdatedState { back() }
    AnimatedContent(
        targetState = page,
        modifier = modifier
            .fillMaxSize()
            .pointerInput(canGoBack) {
                if (!canGoBack) return@pointerInput
                detectHorizontalDragGestures(
                    onDragEnd = {
                        if (backSwipe > backPx) currentBack()
                        backSwipe = 0f
                    },
                    onDragCancel = { backSwipe = 0f },
                ) { change, amount ->
                    change.consume()
                    backSwipe = (backSwipe + amount).coerceAtLeast(0f)
                }
            }
            .graphicsLayer { translationX = backSwipe * 0.6f },
        transitionSpec = {
            val forward = targetState != HOME && (initialState == HOME || targetState.length >= initialState.length)
            (slideInHorizontally(Motion.page(IntOffset.VisibilityThreshold)) { if (forward) it / 4 else -it / 4 } + fadeIn(Motion.page<Float>())) togetherWith
                (slideOutHorizontally(Motion.page(IntOffset.VisibilityThreshold)) { if (forward) -it / 4 else it / 4 } + fadeOut(Motion.press<Float>()))
        },
        label = "audioPage",
    ) { shown ->
        // The pages size their text by itself: the line height follows it, so a long title's two
        // lines never touch and a small caption's never drift apart.
        ProvideTextStyle(LocalTextStyle.current.copy(lineHeight = 1.29.em)) { when {
            shown == HOME -> LibraryHome(library, scan, hasAccess, onRequestAccess, ctx)
            shown.startsWith("playlist:") -> lastPlaylist.value?.let { PlaylistPage(it, ctx) } ?: Missing(ctx)
            shown == PLAYLISTS -> PlaylistsPage(playlists, ctx)
            shown == FAVORITES -> {
                val starred = remember(library, favorites) {
                    val byId = library.songs.associateBy { it.id }
                    favorites.mapNotNull { byId[it] }
                }
                FavoritesPage(starred, ctx)
            }
            shown == DUPLICATES -> DuplicatesPage(ctx)
            shown == RADIO -> RadioPage(ctx)
            shown == ADD_STATION -> AddStationPage(ctx)
            shown == PODCASTS -> PodcastsPage(ctx)
            shown.startsWith(PODCAST) -> extras.podcasts.firstOrNull { it.feedUrl == shown.removePrefix(PODCAST) }
                ?.let { PodcastPage(it, ctx) } ?: Missing(ctx)
            shown == FOLDERS -> FolderPage("", ctx)
            shown.startsWith(FOLDER) -> FolderPage(shown.removePrefix(FOLDER), ctx)
            shown == RECENT -> RecentlyPlayedPage(remember(library) { recentSongs(library) }, ctx)
            shown == ARTISTS -> ArtistsPage(library.artists, ctx)
            shown == ALBUMS -> AlbumsPage("Albums", library.albums, ctx)
            shown == SONGS -> SongsPage("Songs", library.songs, ctx)
            shown == GENRES -> GenresPage(ctx)
            shown.startsWith(ALBUM) -> library.albums.firstOrNull { it.key == shown.removePrefix(ALBUM) }
                ?.let { AlbumPage(it, ctx) } ?: Missing(ctx)
            shown.startsWith(ARTIST) -> library.artists.firstOrNull { it.key == shown.removePrefix(ARTIST) }
                ?.let { ArtistPage(it, ctx) } ?: Missing(ctx)
            shown.startsWith(AUTO) -> AutoPlaylist.entries.firstOrNull { it.name == shown.removePrefix(AUTO) }
                ?.let { AutoPlaylistPage(it, ctx) } ?: Missing(ctx)
            shown.startsWith(TOP_SONGS_PAGE) -> library.artists.firstOrNull { it.key == shown.removePrefix(TOP_SONGS_PAGE) }
                ?.let { SongsPage("Top Songs", it.songs.filter { song -> song.playCount > 0 }, ctx) } ?: Missing(ctx)
            shown.startsWith(GENRE) -> library.genres.firstOrNull { it.name == shown.removePrefix(GENRE) }
                ?.let { SongsPage(it.name, it.songs, ctx) } ?: Missing(ctx)
            else -> Missing(ctx)
        } }
    }

    infoSong?.let { song -> SongInfoSheet(song = song, onDismiss = { infoSong = null }) }
    addingSong?.let { song ->
        AddToPlaylistDialog(
            song = song,
            playlists = playlists,
            library = library,
            onPick = { id, name ->
                actions.addToPlaylist(song, id, name)
                addingSong = null
            },
            onDismiss = { addingSong = null },
        )
    }
}

/** What every page needs: the library, actions, navigation and the playing song. */
internal class PageContext(
    val library: MusicLibraryData,
    val actions: AudioActions,
    val nowPlayingId: Long?,
    val backLabel: String,
    val onBack: () -> Unit,
    val onOpen: (String) -> Unit,
    val onAdd: (SongEntity) -> Unit,
    /** A song's "Song Info" sheet. */
    val onInfo: (SongEntity) -> Unit,
    /** Starred songs: a small star in their rows, Favorite or Unfavorite in their menus. */
    val favorites: Set<Long> = emptySet(),
    /** The same ids, newest favourite first (the automatic Favourite Songs playlist). */
    val favouriteOrder: List<Long> = emptyList(),
    /** The playing song's bars move only while it plays. */
    val isPlaying: Boolean = false,
    val extras: AudioExtras = AudioExtras(),
)

private fun pageTitle(page: String, library: MusicLibraryData): String = when {
    page == HOME -> "Library"
    page == PLAYLISTS -> "Playlists"
    page == FAVORITES -> "Favorites"
    page == RECENT -> "Recently Played"
    page == FOLDERS -> "Folders"
    page == DUPLICATES -> "Duplicate Songs"
    page == RADIO -> "Radio"
    page == ADD_STATION -> "Add Station"
    page == PODCASTS -> "Podcasts"
    page.startsWith(FOLDER) -> page.removePrefix(FOLDER).substringAfterLast('/')
    page == ARTISTS -> "Artists"
    page == ALBUMS -> "Albums"
    page == SONGS -> "Songs"
    page == GENRES -> "Genres"
    page.startsWith(ALBUM) -> library.albums.firstOrNull { it.key == page.removePrefix(ALBUM) }?.title ?: "Back"
    page.startsWith(ARTIST) -> library.artists.firstOrNull { it.key == page.removePrefix(ARTIST) }?.name ?: "Back"
    page.startsWith(GENRE) -> page.removePrefix(GENRE)
    page.startsWith(TOP_SONGS_PAGE) -> "Top Songs"
    page.startsWith(AUTO) -> AutoPlaylist.entries.firstOrNull { it.name == page.removePrefix(AUTO) }?.title ?: "Back"
    else -> "Back"
}

// ---------------------------------------------------------------------------------------------
// Pages
// ---------------------------------------------------------------------------------------------

/**
 * Every page is one grid (2 columns of covers; rows span both), padded for the floating bars.
 * Once its big title has scrolled away, [title] shows small and centred in a bar at the top, as
 * iOS's large titles collapse.
 */
@Composable
internal fun AudioPage(title: String?, content: LazyGridScope.() -> Unit) {
    val gridState = rememberLazyGridState()
    OnTabReselect { gridState.animateScrollToItem(0) }
    val collapsed by remember { derivedStateOf { gridState.firstVisibleItemIndex > 1 } }
    Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalPageGrid provides gridState) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                state = gridState,
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .iosScrollIndicator(gridState),
                contentPadding = PaddingValues(start = Gutter, end = Gutter, bottom = EndOfListGap + LocalBottomBarSpace.current),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(0.dp),
                content = content,
            )
        }
        if (title != null) CollapsedTitleBar(visible = collapsed, title = title)
    }
}

/** The grid of the page being shown, for headers that move with its scrolling. */
private val LocalPageGrid = staticCompositionLocalOf<LazyGridState?> { null }

internal fun LazyGridScope.row(key: Any? = null, content: @Composable () -> Unit) {
    item(key = key, span = { GridItemSpan(maxLineSpan) }) { content() }
}

@Composable
private fun LibraryHome(
    library: MusicLibraryData,
    scan: MusicScanState,
    hasAccess: Boolean,
    onRequestAccess: () -> Unit,
    ctx: PageContext,
) {
    AudioPage("Library") {
        row("title") {
            Row(Modifier.padding(top = 16.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Library", fontSize = 34.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f).stretchWithPull())
                MoreButton("Library options") { close ->
                    NovaMenuItem(
                        text = { Text("Rescan Library") },
                        leadingIcon = { NovaIcon(R.drawable.ic_refresh, contentDescription = null) },
                        enabled = !scan.scanning,
                        onClick = {
                            close()
                            ctx.actions.rescan()
                        },
                    )
                    // Whole albums in a random order, each album's songs in its own order.
                    NovaMenuItem(
                        text = { Text("Shuffle Albums") },
                        leadingIcon = { NovaIcon(R.drawable.ic_shuffle, contentDescription = null) },
                        enabled = library.albums.size > 1,
                        onClick = {
                            close()
                            ctx.actions.play(library.albums.shuffled().flatMap { it.songs }, 0, false)
                        },
                    )
                    NovaMenuItem(
                        text = { Text("Duplicate Songs") },
                        leadingIcon = { NovaIcon(R.drawable.ic_music_notes, contentDescription = null) },
                        enabled = library.songs.isNotEmpty(),
                        onClick = {
                            close()
                            ctx.onOpen(DUPLICATES)
                        },
                    )
                }
            }
        }
        if (scan.scanning) {
            row("scanning") {
                Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    IosSpinner(Modifier.size(16.dp))
                    Text("Updating library…", fontSize = 13.sp, color = Color.White.copy(alpha = 0.55f), modifier = Modifier.padding(start = 8.dp))
                }
            }
        }
        // Without access the card below says it all; the scan's own error would only repeat it.
        if (hasAccess) scan.error?.let { error -> row("error") { Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) } }
        if (!hasAccess) row("access") { AccessCard(onRequestAccess) }
        // Apple Music's Library, cut down to what the owner uses: playlists, favorites, albums.
        row("playlists") { CategoryRow(R.drawable.ic_playlist_play, "Playlists") { ctx.onOpen(PLAYLISTS) } }
        row("favorites") { CategoryRow(R.drawable.ic_star, "Favorites") { ctx.onOpen(FAVORITES) } }
        // Under Favorites, a library of its own (owner), when something has been played.
        if (library.songs.any { it.lastPlayedAt != null }) {
            row("recent") { CategoryRow(R.drawable.ic_history, "Recently Played") { ctx.onOpen(RECENT) } }
        }
        // Still there with every folder left out, or none could be brought back.
        if (library.songs.isNotEmpty() || ctx.extras.leftOutFolders.isNotEmpty()) {
            row("folders") { CategoryRow(R.drawable.ic_folder, "Folders") { ctx.onOpen(FOLDERS) } }
        }
        row("podcasts") { CategoryRow(R.drawable.ic_mic, "Podcasts") { ctx.onOpen(PODCASTS) } }
        row("radio") { CategoryRow(R.drawable.ic_radio, "Radio", divider = false) { ctx.onOpen(RADIO) } }
        if (library.recentlyAdded.isNotEmpty()) {
            row("albumsTitle") { SectionTitle("Recently Added") }
            // Newest first.
            items(library.recentlyAdded, key = { "album:" + it.key }) { album ->
                AlbumTile(album, ctx) { ctx.onOpen(ALBUM + album.key) }
            }
        } else if (!scan.scanning && hasAccess) {
            row("empty") { Hint("No music found. Songs on this phone and in folders added under Preferences › Sources show up here.") }
        }
    }
}

@Composable
private fun PlaylistsPage(playlists: List<MusicPlaylistRow>, ctx: PageContext) {
    // The automatic playlists that have songs now; they follow the library.
    val automatic = remember(ctx.library, ctx.favouriteOrder) { AutoPlaylist.withSongs(ctx.library, ctx.favouriteOrder) }
    val songsById = remember(ctx.library) { ctx.library.songs.associateBy { it.id } }
    AudioPage("Playlists") {
        header("Playlists", ctx)
        // Apple Music's first row: a blue "+" tile and New Playlist….
        row("new") {
            var naming by rememberSaveable { mutableStateOf(false) }
            ListRow(
                title = "New Playlist…",
                titleColor = NovaColors.AppleMusicRed,
                art = {
                    Box(
                        Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF1C1C1E)),
                        contentAlignment = Alignment.Center,
                    ) {
                        NovaIcon(R.drawable.ic_add, contentDescription = null, tint = NovaColors.AppleMusicRed, modifier = Modifier.size(24.dp))
                    }
                },
                chevron = false,
                onClick = { naming = true },
            )
            if (naming) {
                NewPlaylistDialog(
                    onCreate = { name ->
                        naming = false
                        ctx.actions.createPlaylist(name)
                    },
                    onDismiss = { naming = false },
                )
            }
        }
        automatic.forEach { (kind, songs) ->
            row("auto:${kind.name}") {
                ListRow(
                    title = kind.title,
                    subtitle = if (songs.size == 1) "1 song" else "${songs.size} songs",
                    art = { Box(Modifier.size(56.dp).clip(RoundedCornerShape(6.dp))) { AutoPlaylistCover(kind, small = true) } },
                    onClick = { ctx.onOpen(AUTO + kind.name) },
                )
            }
        }
        if (playlists.isEmpty()) row("empty") { Hint("No playlists yet. Make one here, or use “Add to a Playlist…” in a song's menu.") }
        playlists.forEach { playlist ->
            row("p:${playlist.id}") {
                ListRow(
                    title = playlist.name,
                    subtitle = if (playlist.songCount == 1) "1 song" else "${playlist.songCount} songs",
                    art = {
                        // The same 2×2 grid of album covers as the playlist's own page, small.
                        val ids = playlist.coverSongIds?.split(',')?.mapNotNull { it.toLongOrNull() }
                            ?: listOfNotNull(playlist.coverSongId)
                        val songs = ids.mapNotNull(songsById::get)
                        Box(Modifier.size(56.dp).clip(RoundedCornerShape(6.dp))) { PlaylistArtwork(songs, corner = 6) }
                    },
                    onClick = { ctx.actions.showPlaylist(playlist) },
                )
            }
        }
    }
}

@Composable
private fun ArtistsPage(artists: List<Artist>, ctx: PageContext) {
    AudioPage("Artists") {
        header("Artists", ctx)
        artists.forEach { artist ->
            row("a:${artist.key}") {
                ListRow(
                    title = artist.name,
                    art = { Cover(artist.albums.firstOrNull()?.artUri, size = 48, round = true, fallback = OnlineMusicArt.artist(artist.name)) },
                    onClick = { ctx.onOpen(ARTIST + artist.key) },
                )
            }
        }
    }
}

@Composable
private fun AlbumsPage(title: String, albums: List<Album>, ctx: PageContext) {
    AudioPage(title) {
        header(title, ctx)
        items(albums, key = { it.key }) { album -> AlbumTile(album, ctx) { ctx.onOpen(ALBUM + album.key) } }
    }
}

@Composable
private fun GenresPage(ctx: PageContext) {
    AudioPage("Genres") {
        header("Genres", ctx)
        ctx.library.genres.forEach { genre ->
            row("g:${genre.name}") {
                ListRow(
                    title = genre.name,
                    subtitle = if (genre.songs.size == 1) "1 song" else "${genre.songs.size} songs",
                    onClick = { ctx.onOpen(GENRE + genre.name) },
                )
            }
        }
    }
}

/** Starred songs, most recently starred first; the star in Now Playing takes one out. */
@Composable
private fun FavoritesPage(songs: List<SongEntity>, ctx: PageContext) {
    val artists = remember(ctx.library, ctx.extras.artists) {
        val byKey = ctx.library.artists.associateBy { it.key }
        ctx.extras.artists.mapNotNull(byKey::get)
    }
    val albums = remember(ctx.library, ctx.extras.albums) {
        val byKey = ctx.library.albums.associateBy { it.key }
        ctx.extras.albums.mapNotNull(byKey::get)
    }
    AudioPage("Favorites") {
        header("Favorites", ctx)
        if (songs.isEmpty() && artists.isEmpty() && albums.isEmpty()) {
            row("empty") { Hint("No favorites yet. Tap the star in Now Playing to add a song, or choose Favourite in an album's or artist's “…” menu.") }
        }
        artists.forEach { artist ->
            row("fa:${artist.key}") {
                ListRow(
                    title = artist.name,
                    subtitle = "Artist",
                    art = { Cover(artist.albums.firstOrNull()?.artUri, size = 48, round = true, fallback = OnlineMusicArt.artist(artist.name)) },
                    onClick = { ctx.onOpen(ARTIST + artist.key) },
                )
            }
        }
        if (albums.isNotEmpty()) {
            row("albumsTitle") { SectionTitle("Albums") }
            row("albums") { AlbumShelf(albums, ctx) }
        }
        if (songs.isNotEmpty() && (artists.isNotEmpty() || albums.isNotEmpty())) row("songsTitle") { SectionTitle("Songs") }
        if (songs.isNotEmpty()) row("play") { PlayShuffle(songs, ctx.actions) }
        songs.forEachIndexed { index, song ->
            row("f:${song.id}") {
                SongRow(song = song, ctx = ctx, onClick = { ctx.actions.play(songs, index, false) })
            }
        }
    }
}

/** Folders: the folder at [path] ("" = the top level) with its subfolders as rows, Play and Shuffle, then its own songs. */
@Composable
private fun FolderPage(path: String, ctx: PageContext) {
    val listing = remember(ctx.library, path) { MusicFolders.list(ctx.library.songs, path) }
    val title = if (path.isEmpty()) "Folders" else path.substringAfterLast('/')
    AudioPage(title) {
        if (path.isEmpty()) {
            header(title, ctx)
        } else {
            row("back") {
                BackRow(ctx) { close ->
                    QueueItems(listing.all, ctx, close)
                    NovaMenuItem(
                        text = { Text("Leave Out of Music") },
                        leadingIcon = { NovaIcon(R.drawable.ic_remove_circle, contentDescription = null) },
                        onClick = {
                            close()
                            ctx.actions.toggleFolderLeftOut(path)
                            ctx.onBack()
                        },
                    )
                }
            }
            row("title") { PageTitle(title) }
        }
        if (listing.all.isEmpty()) row("empty") { Hint(if (path.isEmpty()) "Every folder with songs is left out." else "No songs in this folder.") }
        listing.folders.forEach { folder ->
            row("fo:${folder.path}") {
                ListRow(
                    title = folder.name,
                    subtitle = if (folder.songCount == 1) "1 song" else "${folder.songCount} songs",
                    art = {
                        Box(
                            Modifier.size(56.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF1C1C1E)),
                            contentAlignment = Alignment.Center,
                        ) {
                            NovaIcon(R.drawable.ic_folder, contentDescription = null, tint = NovaColors.AppleMusicRed, modifier = Modifier.size(26.dp))
                        }
                    },
                    onClick = { ctx.onOpen(FOLDER + folder.path) },
                )
            }
        }
        if (listing.all.isNotEmpty()) row("play") { PlayShuffle(listing.all, ctx.actions) }
        songRows(listing.songs, ctx)
        if (path.isEmpty() && ctx.extras.leftOutFolders.isNotEmpty()) {
            row("leftOutTitle") { SectionTitle("Left Out of Music") }
            ctx.extras.leftOutFolders.sorted().forEach { folder ->
                row("lo:$folder") {
                    ListRow(
                        title = folder.substringAfterLast('/'),
                        subtitle = folder,
                        chevron = false,
                        trailing = { IosSwitch(checked = false, onCheckedChange = { ctx.actions.toggleFolderLeftOut(folder) }) },
                        onClick = { ctx.actions.toggleFolderLeftOut(folder) },
                    )
                }
            }
        }
    }
}

/** The songs last listened to, newest first. */
private fun recentSongs(library: MusicLibraryData): List<SongEntity> =
    library.songs
        .filter { it.lastPlayedAt != null }
        .sortedByDescending { it.lastPlayedAt }
        .take(RECENTLY_PLAYED)

/** Recently Played: big title, Play and Shuffle, then the songs, the latest first. */
@Composable
private fun RecentlyPlayedPage(songs: List<SongEntity>, ctx: PageContext) {
    AudioPage("Recently Played") {
        header("Recently Played", ctx)
        if (songs.isEmpty()) row("empty") { Hint("Nothing played yet. Songs you listen to show up here.") }
        if (songs.isNotEmpty()) row("play") { PlayShuffle(songs, ctx.actions) }
        songRows(songs, ctx)
    }
}

/** Songs, a genre: big title, Play and Shuffle, then the songs with their covers. */
@Composable
private fun SongsPage(title: String, songs: List<SongEntity>, ctx: PageContext) {
    AudioPage(title) {
        header(title, ctx)
        if (songs.isNotEmpty()) row("play") { PlayShuffle(songs, ctx.actions) }
        songRows(songs, ctx)
    }
}

/** Apple Music's album page: big cover, title, blue artist, details, Play/Shuffle and the tracks. */
@Composable
private fun AlbumPage(album: Album, ctx: PageContext) {
    AudioPage(album.title) {
        row("back") {
            BackRow(ctx) { close ->
                QueueItems(album.songs, ctx, close)
                PlaySimilarItem(album, ctx, close)
                StarItem(album.key in ctx.extras.albums, close) { ctx.actions.toggleFavoriteAlbum(album.key) }
            }
        }
        row(ALBUM_COVER_KEY) {
            // A soft glow of the cover's own colours spreads behind it (owner), as the Home hero's.
            val coverTint = rememberCoverTint(album.artUri)
            val grid = LocalPageGrid.current
            val pull = LocalPagePull.current
            var coverLarge by remember { mutableStateOf(false) }
            Column(
                Modifier
                    .fillMaxWidth()
                    .drawBehind {
                        val glow = coverTint.value
                        val center = Offset(size.width / 2f, size.width * 0.4f)
                        val radius = size.width * 0.85f
                        drawCircle(
                            Brush.radialGradient(listOf(glow.copy(alpha = 0.55f * glow.alpha), Color.Transparent), center = center, radius = radius),
                            radius = radius,
                            center = center,
                        )
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier
                        .padding(top = 8.dp)
                        .fillMaxWidth(0.72f)
                        .aspectRatio(1f)
                        // Scrolling up, the cover sinks back smaller and fades as it goes under
                        // the top, leaving the bar's small title in charge; pulled down, it grows.
                        .graphicsLayer {
                            val row = grid?.layoutInfo?.visibleItemsInfo?.firstOrNull { it.key == ALBUM_COVER_KEY }
                            val gone = if (row == null) 0f else ((-row.offset.y) / size.height).coerceIn(0f, 1f)
                            val grow = 1f + (pull() / size.height).coerceIn(0f, 1f) * 0.3f
                            val scale = (1f - 0.25f * gone) * grow
                            scaleX = scale
                            scaleY = scale
                            alpha = 1f - gone
                            transformOrigin = TransformOrigin(0.5f, 1f)
                        }
                        .shadow(18.dp, RoundedCornerShape(10.dp))
                        .clip(RoundedCornerShape(10.dp))
                        // Held, the cover shows large over the blurred page.
                        .combinedClickable(onClick = {}, onLongClickLabel = "Show the cover large", onLongClick = { coverLarge = true }),
                ) {
                    Cover(album.artUri, size = 0, corner = 10, modifier = Modifier.fillMaxSize(), fallback = OnlineMusicArt.album(album.artist, album.title))
                }
                if (coverLarge) {
                    ArtViewer(onDismiss = { coverLarge = false }) { art ->
                        Cover(album.artUri, size = 0, corner = 14, modifier = art.fillMaxWidth().aspectRatio(1f), fallback = OnlineMusicArt.album(album.artist, album.title))
                    }
                }
                Text(
                    album.title,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 18.dp),
                )
                Text(
                    album.artist,
                    fontSize = 20.sp,
                    color = NovaColors.AppleMusicRed,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.clickable { ctx.onOpen(ARTIST + album.artistKey) },
                )
                val genre = album.songs.firstNotNullOfOrNull { it.genre }
                // Apple Music's caps line: "ROCK · 1975".
                val details = listOfNotNull(genre, album.year?.toString()).joinToString(" · ").uppercase()
                // Its songs all lossless (read lazily for m4a): Apple Music's grey "Lossless" tag beside it.
                val lossless = rememberAlbumLossless(album)
                if (details.isNotEmpty() || lossless) {
                    Row(
                        Modifier.padding(top = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (details.isNotEmpty()) {
                            Text(
                                details,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.2.sp,
                                color = Color.White.copy(alpha = 0.55f),
                            )
                        }
                        if (lossless) LosslessBadge("Lossless")
                    }
                }
            }
        }
        row("play") { PlayShuffle(album.songs, ctx.actions) }
        // Albums on more than one disc get Apple Music's "Disc 1", "Disc 2" over each disc's tracks.
        val discs = MusicLibrary.discHeadings(album.songs)
        album.songs.forEachIndexed { index, song ->
            discs[index]?.let { disc ->
                row("disc:$disc") {
                    Text(
                        "Disc $disc",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White.copy(alpha = 0.55f),
                        modifier = Modifier.padding(top = 18.dp, bottom = 4.dp),
                    )
                }
            }
            row("t:${song.id}") {
                TrackRow(song = song, ctx = ctx, onClick = { ctx.actions.play(album.songs, index, false) })
            }
        }
        row("footer") { Footer(album.songs) }
        // Apple Music ends an album with the artist's other albums.
        val more = ctx.library.artists.firstOrNull { it.key == album.artistKey }?.albums?.filter { it.key != album.key }.orEmpty()
        if (more.isNotEmpty()) {
            row("moreTitle") { SectionTitle("More by ${album.artist}") }
            row("more") {
                val rowState = rememberLazyListState()
                LazyRow(state = rowState, flingBehavior = rememberRowSnap(rowState), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(more, key = { it.key }) { other ->
                        AlbumTile(other, ctx, Modifier.width(150.dp)) { ctx.onOpen(ALBUM + other.key) }
                    }
                }
            }
        }
    }
}

/**
 * Apple Music's artist header: a big picture (their newest cover, as there are no artist photos)
 * fading into black, the name over it, and the round red Play button. As the page scrolls the
 * picture drifts at half speed inside its frame, and pulling the page down past its top makes the
 * whole header grow into the gap.
 */
@Composable
private fun ArtistHero(artist: Artist, ctx: PageContext) {
    val grid = LocalPageGrid.current
    val pull = LocalPagePull.current
    Box(
        Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 8.dp)
            .aspectRatio(1.15f)
            .graphicsLayer {
                val grow = 1f + (pull() / size.height).coerceIn(0f, 1f) * 0.5f
                scaleX = grow
                scaleY = grow
                transformOrigin = TransformOrigin(0.5f, 1f)
            }
            .clip(RoundedCornerShape(14.dp)),
    ) {
        Cover(
            artist.albums.firstOrNull()?.artUri,
            size = 0,
            corner = 0,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    // Once the header's top goes up under the top edge, the picture lags half
                    // of the way (so its own top edge is never in sight).
                    val hero = grid?.layoutInfo?.visibleItemsInfo?.firstOrNull { it.key == ARTIST_HERO_KEY }
                    val under = if (hero == null) 0f else (-hero.offset.y).toFloat().coerceAtLeast(0f)
                    translationY = under * 0.5f
                    // A little larger, so the drift never shows an edge.
                    scaleX = 1.08f
                    scaleY = 1.08f
                },
        )
        // With online pictures on, the artist's own photo covers the album picture once it loads.
        if (LocalOnlineMusicArt.current) {
            coil.compose.AsyncImage(
                model = OnlineMusicArt.artist(artist.name),
                contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val hero = grid?.layoutInfo?.visibleItemsInfo?.firstOrNull { it.key == ARTIST_HERO_KEY }
                        val under = if (hero == null) 0f else (-hero.offset.y).toFloat().coerceAtLeast(0f)
                        translationY = under * 0.5f
                        scaleX = 1.08f
                        scaleY = 1.08f
                    },
            )
        }
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.85f))),
        )
        Row(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                artist.name,
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Box(
                Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(NovaColors.AppleMusicRed)
                    .clickable(onClickLabel = "Play ${artist.name}", role = Role.Button) { ctx.actions.play(artist.songs, 0, false) },
                contentAlignment = Alignment.Center,
            ) {
                NovaIcon(R.drawable.ic_play_arrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
            }
        }
    }
}

/** An artist: their picture with Play, their five most played songs, then their albums. */
@Composable
private fun ArtistPage(artist: Artist, ctx: PageContext) {
    // Most played first (the artist's songs are already in that order); never-played ones don't count.
    val topSongs = remember(artist) { artist.songs.filter { it.playCount > 0 } }
    AudioPage(artist.name) {
        row("back") {
            BackRow(ctx) { close ->
                QueueItems(artist.songs, ctx, close)
                StarItem(artist.key in ctx.extras.artists, close) { ctx.actions.toggleFavoriteArtist(artist.key) }
            }
        }
        row(ARTIST_HERO_KEY) { ArtistHero(artist, ctx) }
        if (topSongs.isNotEmpty()) {
            row("songsTitle") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { SectionTitle("Top Songs") }
                    if (topSongs.size > TOP_SONGS) {
                        Text(
                            "See All",
                            color = NovaColors.AppleMusicRed,
                            fontSize = 17.sp,
                            modifier = Modifier
                                .clickable(onClickLabel = "See all top songs", role = Role.Button) { ctx.onOpen(TOP_SONGS_PAGE + artist.key) }
                                .padding(vertical = 8.dp),
                        )
                    }
                }
            }
            songRows(topSongs.take(TOP_SONGS), ctx)
        }
        // Apple Music's two shelves.
        val (singles, albums) = artist.albums.partition { it.isSingleOrEp }
        if (albums.isNotEmpty()) {
            row("albumsTitle") { SectionTitle("Albums") }
            row("albums") { AlbumShelf(albums, ctx) }
        }
        if (singles.isNotEmpty()) {
            row("singlesTitle") { SectionTitle("Singles & EPs") }
            row("singles") { AlbumShelf(singles, ctx) }
        }
    }
}

/** Albums side by side, sliding sideways. */
@Composable
private fun AlbumShelf(albums: List<Album>, ctx: PageContext) {
    val rowState = rememberLazyListState()
    LazyRow(state = rowState, flingBehavior = rememberRowSnap(rowState), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        items(albums, key = { it.key }) { album ->
            AlbumTile(album, ctx, Modifier.width(150.dp)) { ctx.onOpen(ALBUM + album.key) }
        }
    }
}

/** Songs there more than once, each copy with where it is and how good it is. Nothing is ever deleted here. */
@Composable
private fun DuplicatesPage(ctx: PageContext) {
    val groups by produceState<List<List<SongEntity>>?>(null, ctx.library) {
        value = withContext(Dispatchers.Default) { MusicPicks.duplicates(ctx.library.songs) }
    }
    AudioPage("Duplicate Songs") {
        header("Duplicate Songs", ctx)
        val found = groups ?: return@AudioPage
        if (found.isEmpty()) row("empty") { Hint("No song is in your library twice.") }
        found.forEach { copies ->
            val first = copies.first()
            row("dt:${first.id}") { SectionTitle(first.title) }
            copies.forEach { song ->
                row("d:${song.id}") {
                    ListRow(
                        title = song.folder.ifBlank { song.fileName },
                        subtitle = listOfNotNull(song.artist, AudioQuality.formatName(song.fileName, null), song.sizeBytes?.let(Formats::size)).joinToString(" · "),
                        art = { Cover(MusicLibrary.artUri(song), size = 48, corner = 6) },
                        titleColor = if (song.id == ctx.nowPlayingId) NovaColors.AppleMusicRed else Color.White,
                        onClick = { ctx.onInfo(song) },
                    )
                }
            }
        }
    }
}

@Composable
private fun PlaylistPage(playlist: OpenPlaylist, ctx: PageContext) {
    AudioPage(playlist.name) {
        row("back") {
            BackRow(ctx) { close ->
                QueueItems(playlist.songs, ctx, close)
                NovaMenuItem(
                    text = { Text("Delete Playlist") },
                    destructive = true,
                    leadingIcon = { NovaIcon(R.drawable.ic_delete, contentDescription = null) },
                    onClick = {
                        close()
                        ctx.actions.deletePlaylist(playlist.id)
                    },
                )
            }
        }
        row("cover") {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier
                        .padding(top = 8.dp)
                        .fillMaxWidth(0.72f)
                        .aspectRatio(1f)
                        .shadow(18.dp, RoundedCornerShape(10.dp))
                        .clip(RoundedCornerShape(10.dp)),
                ) {
                    PlaylistArtwork(playlist.songs)
                }
                Text(playlist.name, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 18.dp))
            }
        }
        if (playlist.songs.isEmpty()) {
            row("empty") { Hint("This playlist is empty. Use “Add to a Playlist…” in a song's menu or in Now Playing.") }
        } else {
            row("play") { PlayShuffle(playlist.songs, ctx.actions) }
        }
        playlist.songs.forEachIndexed { index, song ->
            row("s:${song.id}") {
                // As in Apple Music, a swipe left takes it out of the playlist too (SongRow).
                SongRow(
                    song = song,
                    ctx = ctx,
                    onClick = { ctx.actions.play(playlist.songs, index, false) },
                    onRemove = { ctx.actions.removeFromPlaylist(song) },
                )
            }
        }
        // As on an album, Apple Music ends a playlist with its length.
        if (playlist.songs.isNotEmpty()) row("footer") { Footer(playlist.songs) }
    }
}

/**
 * An automatic playlist ([AutoPlaylist]): like a playlist's page but with nothing to edit or delete,
 * its songs picked by the library itself.
 */
@Composable
private fun AutoPlaylistPage(kind: AutoPlaylist, ctx: PageContext) {
    val songs = remember(ctx.library, ctx.favouriteOrder, kind) { kind.songs(ctx.library, ctx.favouriteOrder) }
    AudioPage(kind.title) {
        row("back") { BackRow(ctx) { close -> QueueItems(songs, ctx, close) } }
        row("cover") {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier
                        .padding(top = 8.dp)
                        .fillMaxWidth(0.72f)
                        .aspectRatio(1f)
                        .shadow(18.dp, RoundedCornerShape(10.dp))
                        .clip(RoundedCornerShape(10.dp)),
                ) {
                    AutoPlaylistCover(kind, small = false)
                }
                Text(kind.title, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 18.dp))
            }
        }
        if (songs.isEmpty()) {
            row("empty") { Hint("Nothing here yet. This playlist fills itself as you listen.") }
        } else {
            row("play") { PlayShuffle(songs, ctx.actions) }
        }
        songRows(songs, ctx)
        if (songs.isNotEmpty()) row("footer") { Footer(songs) }
    }
}

/** An automatic playlist's generated cover: a gradient tile with its name, [small] for list rows. */
@Composable
private fun AutoPlaylistCover(kind: AutoPlaylist, small: Boolean) {
    val colors = when (kind) {
        AutoPlaylist.FAVOURITES -> listOf(Color(0xFFFF375F), Color(0xFF8E1230))
        AutoPlaylist.TOP_PLAYED -> listOf(NovaColors.AppleMusicRed, Color(0xFF7A1C3A))
        AutoPlaylist.RECENTLY_ADDED -> listOf(Color(0xFF5E5CE6), Color(0xFF2A2A72))
        AutoPlaylist.RECENTLY_PLAYED -> listOf(Color(0xFF30B0C7), Color(0xFF1B5E6E))
    }
    val size: TextUnit = if (small) 10.sp else 24.sp
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.linearGradient(colors))
            .padding(if (small) 5.dp else 16.dp),
        contentAlignment = Alignment.BottomStart,
    ) {
        Text(
            kind.title,
            fontSize = size,
            lineHeight = size * 1.1f,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            maxLines = if (small) 3 else 4,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * A playlist's artwork as Apple Music draws it: the covers of its first four albums in a 2×2
 * grid, or the first song's cover while it holds fewer than four albums.
 */
@Composable
private fun PlaylistArtwork(songs: List<SongEntity>, corner: Int = 10) {
    val albums = songs.distinctBy { it.albumKey }
    if (albums.size < 4) {
        Cover(songs.firstOrNull()?.let(MusicLibrary::artUri), size = 0, corner = corner, modifier = Modifier.fillMaxSize())
        return
    }
    Column(Modifier.fillMaxSize()) {
        albums.take(4).chunked(2).forEach { pair ->
            Row(Modifier.weight(1f)) {
                pair.forEach { song ->
                    Cover(MusicLibrary.artUri(song), size = 0, corner = 0, modifier = Modifier.weight(1f).fillMaxHeight())
                }
            }
        }
    }
}

@Composable
private fun Missing(ctx: PageContext) {
    AudioPage(null) {
        row("back") { BackRow(ctx) }
        row("hint") { Hint("This is no longer in your library.") }
    }
}

// ---------------------------------------------------------------------------------------------
// Pieces
// ---------------------------------------------------------------------------------------------

/** A page's back link ("‹ Library", in red) and its big title. */
internal fun LazyGridScope.header(title: String, ctx: PageContext) {
    row("back") { BackRow(ctx) }
    row("title") { PageTitle(title) }
}

@Composable
internal fun PageTitle(title: String) {
    Text(
        title,
        fontSize = 34.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(bottom = 4.dp).stretchWithPull(),
    )
}

/** "‹ Library" in the accent blue; with [menu], a blue "…" circle on the right. */
@Composable
internal fun BackRow(ctx: PageContext, menu: (@Composable ColumnScope.(close: () -> Unit) -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { Row(
            Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClickLabel = "Back", onClick = ctx.onBack)
                .padding(vertical = 8.dp, horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NovaIcon(R.drawable.ic_arrow_back, contentDescription = null, tint = NovaColors.AppleMusicRed, modifier = Modifier.size(20.dp))
            Text(
                ctx.backLabel,
                color = NovaColors.AppleMusicRed,
                fontSize = 17.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 6.dp),
            )
        } }
        if (menu != null) {
            MoreButton("More", content = menu)
        }
    }
}

/** Apple Music's "…": a red ellipsis on a grey circle that opens a menu. */
@Composable
private fun MoreButton(label: String, content: @Composable ColumnScope.(close: () -> Unit) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Box(
            Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(Color(0xFF1C1C1E))
                .clickable(onClickLabel = label, role = Role.Button) { open = true },
            contentAlignment = Alignment.Center,
        ) {
            NovaIcon(R.drawable.ic_more_vert, contentDescription = label, tint = NovaColors.AppleMusicRed, modifier = Modifier.size(18.dp))
        }
        NovaDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            content { open = false }
        }
    }
}

/** Play Next and Play Last for a list of songs (an album, a playlist). */
@Composable
private fun QueueItems(songs: List<SongEntity>, ctx: PageContext, close: () -> Unit) {
    NovaMenuItem(
        text = { Text("Play Next") },
        leadingIcon = { NovaIcon(R.drawable.ic_play_next, contentDescription = null) },
        enabled = songs.isNotEmpty(),
        onClick = {
            close()
            ctx.actions.enqueue(songs, next = true)
        },
    )
    NovaMenuItem(
        text = { Text("Play Last") },
        leadingIcon = { NovaIcon(R.drawable.ic_play_last, contentDescription = null) },
        enabled = songs.isNotEmpty(),
        onClick = {
            close()
            ctx.actions.enqueue(songs, next = false)
        },
    )
}

/** Favourite or Remove from Favourites, for an album or an artist. */
@Composable
private fun StarItem(starred: Boolean, close: () -> Unit, onToggle: () -> Unit) {
    NovaMenuItem(
        text = { Text(if (starred) "Remove from Favourites" else "Favourite") },
        leadingIcon = { NovaIcon(if (starred) R.drawable.ic_star_slash else R.drawable.ic_star_outline, contentDescription = null) },
        onClick = {
            close()
            onToggle()
        },
    )
}

/** "Play Similar": a station of the library's own songs close to [album], shuffled. */
@Composable
private fun PlaySimilarItem(album: Album, ctx: PageContext, close: () -> Unit) {
    val similar = remember(album, ctx.library) { similarSongs(album, ctx.library) }
    NovaMenuItem(
        text = { Text("Play Similar") },
        leadingIcon = { NovaIcon(R.drawable.ic_shuffle, contentDescription = null) },
        enabled = similar.isNotEmpty(),
        onClick = {
            close()
            ctx.actions.play(similar, 0, false)
        },
    )
}

/**
 * Songs like [album]'s from the library itself (owner): other albums by the same artist, then the
 * same genre, then songs from within five years of it, each scored and shuffled a little; never
 * the album's own songs, at most [SIMILAR_SONGS]. See [SimilarSongs].
 */
private fun similarSongs(album: Album, library: MusicLibraryData): List<SongEntity> =
    SimilarSongs.pick(album.songs, library.songs, exclude = album.songs.map { it.id }.toSet(), limit = SIMILAR_SONGS)

private const val SIMILAR_SONGS = 50

/** A Library link (Playlists, Favorites): its glyph in Apple Music's red, the name, and a chevron. */
@Composable
internal fun CategoryRow(@DrawableRes icon: Int, label: String, divider: Boolean = true, onClick: () -> Unit) {
    Column(Modifier.clickable(onClick = onClick)) {
        Row(Modifier.padding(vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
            NovaIcon(icon, contentDescription = null, tint = NovaColors.AppleMusicRed, modifier = Modifier.size(26.dp))
            Text(label, fontSize = 21.sp, modifier = Modifier.padding(start = 16.dp).weight(1f))
            RowChevron()
        }
        if (divider) HorizontalDivider(Modifier.padding(start = 42.dp), thickness = 0.5.dp, color = Color.White.copy(alpha = 0.15f))
    }
}

@Composable
internal fun SectionTitle(text: String) {
    Text(text, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 28.dp, bottom = 12.dp))
}

/** Square cover, title and artist below: Recently Added, Albums, an artist's albums. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AlbumTile(album: Album, ctx: PageContext, modifier: Modifier = Modifier, onClick: () -> Unit) {
    // Long press: the cover lifts over the blurred page with the album's menu (owner).
    var menuOpen by remember { mutableStateOf(false) }
    Box(modifier) {
        ContextMenuLift(open = menuOpen) { _ ->
            AlbumTileContent(album, onClick = onClick, onLongClick = { menuOpen = true })
        }
        NovaDropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            val close = { menuOpen = false }
            NovaMenuItem(
                text = { Text("Play") },
                leadingIcon = { NovaIcon(R.drawable.ic_play_arrow, contentDescription = null) },
                onClick = {
                    close()
                    ctx.actions.play(album.songs, 0, false)
                },
            )
            NovaMenuItem(
                text = { Text("Shuffle") },
                leadingIcon = { NovaIcon(R.drawable.ic_shuffle, contentDescription = null) },
                onClick = {
                    close()
                    ctx.actions.shuffle(album.songs)
                },
            )
            QueueItems(album.songs, ctx, close)
            PlaySimilarItem(album, ctx, close)
            StarItem(album.key in ctx.extras.albums, close) { ctx.actions.toggleFavoriteAlbum(album.key) }
            NovaMenuItem(
                text = { Text("Go to Artist") },
                leadingIcon = { NovaIcon(R.drawable.ic_artist, contentDescription = null) },
                onClick = {
                    close()
                    ctx.onOpen(ARTIST + album.artistKey)
                },
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AlbumTileContent(album: Album, onClick: () -> Unit, onLongClick: () -> Unit) {
    val press = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val pressed by press.collectIsPressedAsState()
    Column(
        Modifier
            .padding(bottom = 18.dp)
            .rightClick(onLongClick)
            .combinedClickable(interactionSource = press, indication = null, onClick = onClick, onLongClickLabel = "More", onLongClick = onLongClick),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(8.dp)),
        ) {
            Cover(album.artUri, size = 0, modifier = Modifier.fillMaxSize(), fallback = OnlineMusicArt.album(album.artist, album.title))
            // Held, the cover dims and Apple Music's round play mark rises in its corner.
            androidx.compose.animation.AnimatedVisibility(
                visible = pressed,
                enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.scaleIn(initialScale = 0.6f),
                exit = androidx.compose.animation.fadeOut(),
                modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp),
            ) {
                Box(
                    Modifier
                        .size(34.dp)
                        .background(Color.Black.copy(alpha = 0.55f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    NovaIcon(R.drawable.ic_play_arrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                }
            }
            if (pressed) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.18f)))
        }
        Text(
            album.title,
            fontSize = 14.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp),
        )
        Text(album.artist, fontSize = 13.sp, color = Color.White.copy(alpha = 0.55f), maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** Apple Music's Play and Shuffle: two grey pills with red icon and label, side by side. */
@Composable
private fun PlayShuffle(songs: List<SongEntity>, actions: AudioActions) {
    Row(Modifier.padding(vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        GreyPill(R.drawable.ic_play_arrow, "Play", Modifier.weight(1f)) { actions.play(songs, 0, false) }
        GreyPill(R.drawable.ic_shuffle, "Shuffle", Modifier.weight(1f)) { actions.shuffle(songs) }
    }
}

@Composable
private fun GreyPill(@DrawableRes icon: Int, label: String, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier
            .height(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF1C1C1E))
            .clickable(onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NovaIcon(icon, contentDescription = null, tint = NovaColors.AppleMusicRed, modifier = Modifier.size(22.dp))
        Text(label, color = NovaColors.AppleMusicRed, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 6.dp))
    }
}

private fun LazyGridScope.songRows(songs: List<SongEntity>, ctx: PageContext) {
    itemsIndexed(songs, key = { _, song -> "song:${song.id}" }, span = { _, _ -> GridItemSpan(maxLineSpan) }) { index, song ->
        SongRow(song = song, ctx = ctx, onClick = { ctx.actions.play(songs, index, false) })
    }
}

/**
 * A song with its cover, as in Apple Music's lists: the playing one in red, a small star
 * when it is a favorite, and "…" (or a long press) for its menu.
 * [onRemove] adds Remove from Playlist to the menu.
 */
@Composable
private fun SongRow(song: SongEntity, ctx: PageContext, onClick: () -> Unit, onRemove: (() -> Unit)? = null) {
    val click by rememberUpdatedState(onClick)
    val remove by rememberUpdatedState(onRemove)
    SongRowContent(
        song = song,
        playing = song.id == ctx.nowPlayingId,
        favorite = song.id in ctx.favorites,
        ctx = rememberUpdatedState(ctx),
        onClick = remember { { click() } },
        onRemove = if (onRemove != null) remember { { remove?.invoke() } } else null,
    )
}

/**
 * [SongRow]'s drawing, handed only what it shows: the page around it is a new [PageContext] with every
 * change of the player, so that is read here only on a tap or by an open menu.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SongRowContent(
    song: SongEntity,
    playing: Boolean,
    favorite: Boolean,
    ctx: State<PageContext>,
    onClick: () -> Unit,
    onRemove: (() -> Unit)?,
) {
    var menuOpen by remember { mutableStateOf(false) }
    // A long press opens the menu iOS's way (the row lifted over the blurred page); "…" plainly.
    var pressed by remember { mutableStateOf(false) }
    // Held, the row lights up from edge to edge of the screen, past the page's gutters, as iOS's do.
    val touch = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val touched by touch.collectIsPressedAsState()
    val hud = LocalHud.current
    Box {
        ContextMenuLift(open = menuOpen && pressed, grow = 1.03f, copyBackground = RowLiftColor) { _ ->
            // Swiped right: Play Next; in a playlist, swiped left: out of the playlist, as its menu does.
            SwipeActionsRow(
                onPlayNext = {
                    ctx.value.actions.enqueue(listOf(song), next = true)
                    hud?.show(R.drawable.ic_play_next, "Playing Next")
                },
                onRemove = onRemove,
            ) {
                Column(
                    Modifier
                        .drawBehind {
                            if (touched) {
                                val edge = Gutter.toPx()
                                drawRect(
                                    color = Color.White.copy(alpha = 0.08f),
                                    topLeft = Offset(-edge, 0f),
                                    size = Size(size.width + edge * 2, size.height),
                                )
                            }
                        }
                        .rightClick {
                            pressed = true
                            menuOpen = true
                        }
                        .combinedClickable(
                            interactionSource = touch,
                            indication = null,
                            onClick = onClick,
                            onLongClickLabel = "More",
                            onLongClick = {
                                pressed = true
                                menuOpen = true
                            },
                        ),
                ) {
                    Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Cover(MusicLibrary.artUri(song), size = 48, corner = 6)
                        Column(
                            Modifier
                                .weight(1f)
                                .padding(start = 12.dp),
                        ) {
                            Text(
                                song.title,
                                fontSize = 16.sp,
                                color = if (playing) NovaColors.AppleMusicRed else Color.White,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                song.artist ?: song.albumArtist ?: "Unknown artist",
                                fontSize = 13.sp,
                                color = Color.White.copy(alpha = 0.55f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        FavoriteStar(favorite)
                        RowMoreButton { menuOpen = true }
                    }
                    HorizontalDivider(Modifier.padding(start = 60.dp), thickness = 0.5.dp, color = Color.White.copy(alpha = 0.12f))
                }
            }
        }
        SongMenu(
            song,
            favorite,
            ctx,
            expanded = menuOpen,
            onDismiss = {
                menuOpen = false
                pressed = false
            },
            showAlbum = true,
            onRemove = onRemove,
        )
    }
}

/** An album's track: its number (blue while playing, with the title), title, star, "…". */
@Composable
private fun TrackRow(song: SongEntity, ctx: PageContext, onClick: () -> Unit) {
    val click by rememberUpdatedState(onClick)
    TrackRowContent(
        song = song,
        playing = song.id == ctx.nowPlayingId,
        favorite = song.id in ctx.favorites,
        ctx = rememberUpdatedState(ctx),
        onClick = remember { { click() } },
    )
}

/** [TrackRow]'s drawing, handed only what it shows (see [SongRowContent]). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TrackRowContent(song: SongEntity, playing: Boolean, favorite: Boolean, ctx: State<PageContext>, onClick: () -> Unit) {
    var menuOpen by remember { mutableStateOf(false) }
    // A long press opens the menu iOS's way (the row lifted over the blurred page); "…" plainly.
    var pressed by remember { mutableStateOf(false) }
    val hud = LocalHud.current
    Box {
        ContextMenuLift(open = menuOpen && pressed, grow = 1.03f, copyBackground = RowLiftColor) { _ ->
            // Swiped right: Play Next.
            SwipeActionsRow(
                onPlayNext = {
                    ctx.value.actions.enqueue(listOf(song), next = true)
                    hud?.show(R.drawable.ic_play_next, "Playing Next")
                },
            ) {
                Column(
                    Modifier.rightClick {
                        pressed = true
                        menuOpen = true
                    }.combinedClickable(
                        onClick = onClick,
                        onLongClickLabel = "More",
                        onLongClick = {
                            pressed = true
                            menuOpen = true
                        },
                    ),
                ) {
                    Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.width(32.dp)) {
                            // The playing song's number turns blue with its title (owner: no bars here).
                            Text(
                                song.trackNumber?.toString() ?: "",
                                fontSize = 16.sp,
                                color = if (playing) NovaColors.AppleMusicRed else Color.White.copy(alpha = 0.55f),
                            )
                        }
                        Text(
                            song.title,
                            fontSize = 16.sp,
                            color = if (playing) NovaColors.AppleMusicRed else Color.White,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        FavoriteStar(favorite)
                        RowMoreButton { menuOpen = true }
                    }
                    HorizontalDivider(Modifier.padding(start = 32.dp), thickness = 0.5.dp, color = Color.White.copy(alpha = 0.12f))
                }
            }
        }
        SongMenu(
            song,
            favorite,
            ctx,
            expanded = menuOpen,
            onDismiss = {
                menuOpen = false
                pressed = false
            },
            showAlbum = false,
        )
    }
}

/** Behind a lifted row's copy: iOS's raised dark grey. */
private val RowLiftColor = Color(0xFF1C1C1E)

/** Apple Music's small star beside a favorite song. */
@Composable
private fun FavoriteStar(favorite: Boolean) {
    if (favorite) {
        NovaIcon(
            R.drawable.ic_star,
            contentDescription = "Favourite",
            tint = Color.White.copy(alpha = 0.55f),
            modifier = Modifier.padding(start = 8.dp).size(13.dp),
        )
    }
}

@Composable
internal fun RowMoreButton(onClick: () -> Unit) {
    IosIconButton(onClick = onClick) {
        NovaIcon(R.drawable.ic_more_vert, contentDescription = "More", tint = Color.White, modifier = Modifier.size(20.dp))
    }
}

/** A song's menu, as Apple Music's: queue it, add it to a playlist, star it, go to its album or artist. */
@Composable
private fun SongMenu(
    song: SongEntity,
    favorite: Boolean,
    ctx: State<PageContext>,
    expanded: Boolean,
    onDismiss: () -> Unit,
    showAlbum: Boolean,
    onRemove: (() -> Unit)? = null,
) {
    NovaDropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        QueueItems(listOf(song), ctx.value, onDismiss)
        NovaMenuItem(
            text = { Text("Add to a Playlist…") },
            leadingIcon = { NovaIcon(R.drawable.ic_playlist_add, contentDescription = null) },
            onClick = {
                onDismiss()
                ctx.value.onAdd(song)
            },
        )
        NovaMenuItem(
            text = { Text(if (favorite) "Remove from Favourites" else "Favourite") },
            leadingIcon = { NovaIcon(if (favorite) R.drawable.ic_star_slash else R.drawable.ic_star_outline, contentDescription = null) },
            onClick = {
                onDismiss()
                ctx.value.actions.toggleFavorite(song.id)
            },
        )
        if (showAlbum) {
            NovaMenuItem(
                text = { Text("Go to Album") },
                leadingIcon = { NovaIcon(R.drawable.ic_album, contentDescription = null) },
                onClick = {
                    onDismiss()
                    ctx.value.onOpen(ALBUM + song.albumKey)
                },
            )
        }
        NovaMenuItem(
            text = { Text("Go to Artist") },
            leadingIcon = { NovaIcon(R.drawable.ic_artist, contentDescription = null) },
            onClick = {
                onDismiss()
                ctx.value.onOpen(ARTIST + song.artistKey)
            },
        )
        NovaMenuItem(
            text = { Text("Song Info") },
            leadingIcon = { NovaIcon(R.drawable.ic_info, contentDescription = null) },
            onClick = {
                onDismiss()
                ctx.value.onInfo(song)
            },
        )
        if (onRemove != null) {
            NovaMenuItem(
                text = { Text("Remove from Playlist") },
                destructive = true,
                leadingIcon = { NovaIcon(R.drawable.ic_remove_circle, contentDescription = null) },
                onClick = {
                    onDismiss()
                    onRemove()
                },
            )
        }
    }
}

/**
 * Apple Music's "now playing" bars, shown only as the Audio tab's icon while a song plays (owner):
 * four thin bars that move with the song (in time with it), each following one band of its
 * sound, bass to treble, as read from the file ([SongPulses]); until that is read, or when it
 * can't be, they bounce on their own. They rest low while it is paused.
 */
@Composable
internal fun PlayingBars(playing: Boolean, color: Color, modifier: Modifier = Modifier, barWidth: Dp = 3.dp) {
    // The song's rhythm is read only while there are bars to show it.
    LifecycleStartEffect(playing) {
        if (playing) SongPulses.watch()
        onStopOrDispose { if (playing) SongPulses.unwatch() }
    }
    val pulse by SongPulses.current.collectAsState()
    val shown = pulse
    val heights = when {
        !playing -> RestingBars
        shown != null -> pulsingBars(shown)
        else -> bouncingBars()
    }
    BarsRow(heights, color, modifier.height(14.dp), barWidth)
}

/**
 * The bars' heights (parts of the whole) following [pulse], stepped about thirty times a second (the
 * pulse itself changes every 40 ms) by as much as they would move over that time frame by frame.
 */
@Composable
private fun pulsingBars(pulse: SongPulse): (Int) -> Float {
    val heights = remember { FloatArray(SongPulse.BANDS) { BarRest } }
    val step = remember { mutableIntStateOf(0) }
    val view = LocalView.current
    LaunchedEffect(pulse) {
        val levels = FloatArray(SongPulse.BANDS)
        var last = withFrameMillis { it }
        while (true) {
            delay(BAR_STEP_MS)
            // Off screen no frame comes, and the bars wait with it.
            val now = withFrameMillis { it }
            val frames = (now - last) / 1000f * (view.display?.refreshRate ?: 60f)
            last = now
            SongPulses.levelsNow(pulse, levels)
            // Up at once with a beat, down a little slower, as a level meter falls.
            val rise = 1f - (1f - 0.7f).pow(frames)
            val fall = 1f - (1f - 0.22f).pow(frames)
            for (bar in 0 until SongPulse.BANDS) {
                val target = BarRest + (1f - BarRest) * levels[BarBands[bar]]
                val current = heights[bar]
                heights[bar] = current + (target - current) * if (target > current) rise else fall
            }
            step.intValue++
        }
    }
    return remember {
        { bar ->
            // Read while drawing, so a step redraws the bars and nothing else.
            step.intValue
            heights[bar]
        }
    }
}

/** The bars bouncing on their own. */
@Composable
private fun bouncingBars(): (Int) -> Float {
    val transition = rememberInfiniteTransition(label = "bars")
    val bounces = listOf(0, 180, 90, 270).mapIndexed { index, phase ->
        transition.animateFloat(
            initialValue = BarRest,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                tween(durationMillis = 420 + index * 70, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
                initialStartOffset = StartOffset(phase),
            ),
            label = "bar$index",
        )
    }
    return { bar -> bounces[bar].value }
}

/** Four thin bars standing on the bottom edge, [heights] read as they are drawn. */
@Composable
internal fun BarsRow(heights: (Int) -> Float, color: Color, modifier: Modifier, barWidth: Dp) {
    Spacer(
        modifier
            .layout { measurable, constraints ->
                val width = barWidth.roundToPx() * SongPulse.BANDS + (barWidth * 2 / 3).roundToPx() * (SongPulse.BANDS - 1)
                val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
                layout(width, placeable.height) { placeable.place(0, 0) }
            }
            .drawBehind {
                val width = barWidth.roundToPx().toFloat()
                val step = width + (barWidth * 2 / 3).roundToPx()
                for (bar in 0 until SongPulse.BANDS) {
                    val height = (size.height * heights(bar).coerceIn(BarRest, 1f)).roundToInt().toFloat()
                    drawRoundRect(color, Offset(step * bar, size.height - height), Size(width, height), CornerRadius(1.dp.toPx()))
                }
            },
    )
}

private val RestingBars: (Int) -> Float = { BarRest }

/** How long the bars rest between two steps; the next frame after it draws them. */
private const val BAR_STEP_MS = 25L

/** A bar at rest (paused, or a quiet moment). */
private const val BarRest = 0.25f

/** Which band each bar follows, left to right: low mids, bass, treble, high mids. */
private val BarBands = intArrayOf(1, 0, 3, 2)

/** "12 songs, 48 minutes" under an album. */
@Composable
private fun Footer(songs: List<SongEntity>) {
    val minutes = (songs.sumOf { it.durationMs ?: 0L } / 60_000L).toInt()
    val count = if (songs.size == 1) "1 song" else "${songs.size} songs"
    Text(
        if (minutes > 0) "$count, $minutes minutes" else count,
        fontSize = 13.sp,
        color = Color.White.copy(alpha = 0.55f),
        modifier = Modifier.padding(top = 14.dp),
    )
}

@Composable
internal fun ListRow(
    title: String,
    onClick: () -> Unit,
    subtitle: String? = null,
    art: (@Composable () -> Unit)? = null,
    titleColor: Color = Color.White,
    chevron: Boolean = true,
    trailing: (@Composable () -> Unit)? = null,
) {
    // Where the title starts, past artwork of any size: the line below starts there, as in the song lists.
    var textStart by remember { mutableFloatStateOf(0f) }
    Column(
        Modifier
            .clickable(onClick = onClick)
            .drawBehind {
                val line = 0.5.dp.toPx()
                drawRect(Color.White.copy(alpha = 0.12f), topLeft = Offset(textStart, size.height - line), size = Size(size.width - textStart, line))
            },
    ) {
        Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (art != null) {
                art()
                Spacer(Modifier.width(14.dp))
            }
            Column(Modifier.weight(1f).onPlaced { textStart = it.positionInParent().x }) {
                Text(title, fontSize = 17.sp, color = titleColor, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (subtitle != null) Text(subtitle, fontSize = 13.sp, color = Color.White.copy(alpha = 0.55f))
            }
            trailing?.invoke()
            if (chevron) {
                Spacer(Modifier.width(8.dp))
                RowChevron()
            }
        }
    }
}

@Composable
private fun AccessCard(onRequestAccess: () -> Unit) {
    Column(
        Modifier
            .padding(vertical = 12.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF1C1C1E))
            .padding(16.dp),
    ) {
        Text("Allow access to music", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        Text(
            "Nova Fork needs permission to see the songs on this phone.",
            fontSize = 14.sp,
            color = Color.White.copy(alpha = 0.6f),
            modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
        )
        IosButton(onClick = onRequestAccess) { Text("Allow") }
    }
}

@Composable
internal fun Hint(text: String) {
    Text(text, fontSize = 15.sp, color = Color.White.copy(alpha = 0.55f), modifier = Modifier.padding(vertical = 24.dp))
}

/** iOS's naming alert for a new playlist. */
@Composable
private fun NewPlaylistDialog(onCreate: (String) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    NovaAlertDialog(
        form = true,
        onDismissRequest = onDismiss,
        title = { Text("New Playlist") },
        text = {
            NovaTextField(
                value = name,
                onValueChange = { name = it },
                placeholder = { Text("Playlist name") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (name.isNotBlank()) onCreate(name.trim()) }),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = { IosTextButton(onClick = { onCreate(name.trim()) }, enabled = name.isNotBlank()) { Text("Create") } },
        dismissButton = { IosTextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/**
 * Apple Music's Add to Playlist sheet: New Playlist… first (it opens a name field in place),
 * then every playlist with its cover and size.
 */
@Composable
internal fun AddToPlaylistDialog(
    song: SongEntity,
    playlists: List<MusicPlaylistRow>,
    library: MusicLibraryData,
    onPick: (playlistId: Long?, newName: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var naming by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    val songsById = remember(library) { library.songs.associateBy { it.id } }
    // Picking a playlist (or swiping the sheet away) closes it, so no tick.
    IosSheet(onDismissRequest = onDismiss, title = "Add to Playlist", subtitle = song.title, done = false) {
        Column(Modifier.padding(horizontal = Gutter).padding(top = 4.dp, bottom = 24.dp)) {
            if (naming) {
                Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    NovaTextField(
                        value = name,
                        onValueChange = { name = it },
                        placeholder = { Text("Playlist name") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { if (name.isNotBlank()) onPick(null, name.trim()) }),
                        modifier = Modifier.weight(1f),
                    )
                    IosTextButton(onClick = { onPick(null, name.trim()) }, enabled = name.isNotBlank()) {
                        Text("Create", color = if (name.isNotBlank()) NovaColors.AppleMusicRed else Color.White.copy(alpha = 0.3f))
                    }
                }
            } else {
                ListRow(
                    title = "New Playlist…",
                    titleColor = NovaColors.AppleMusicRed,
                    art = {
                        Box(
                            Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0xFF2C2C2E)),
                            contentAlignment = Alignment.Center,
                        ) {
                            NovaIcon(R.drawable.ic_add, contentDescription = null, tint = NovaColors.AppleMusicRed, modifier = Modifier.size(22.dp))
                        }
                    },
                    chevron = false,
                    onClick = { naming = true },
                )
            }
            Column(Modifier.verticalScroll(rememberScrollState())) {
                playlists.forEach { row ->
                    ListRow(
                        title = row.name,
                        subtitle = if (row.songCount == 1) "1 song" else "${row.songCount} songs",
                        art = { Cover(row.coverSongId?.let(songsById::get)?.let(MusicLibrary::artUri), size = 48, corner = 6) },
                        chevron = false,
                        onClick = { onPick(row.id, row.name) },
                    )
                }
            }
        }
    }
}

private val Gutter = 20.dp
private const val TOP_SONGS = 5
