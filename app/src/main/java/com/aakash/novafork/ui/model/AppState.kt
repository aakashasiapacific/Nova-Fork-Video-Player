package com.aakash.novafork.ui.model

import androidx.compose.runtime.Immutable
import com.aakash.novafork.data.Settings
import com.aakash.novafork.data.db.SourceType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The four tabs, in the Apple TV app's order (owner's decision): Video (the Home feed, with the
 * library behind its row headers and "Library" entry), Audio, Settings (with the sources) and
 * Search. Phone shows them in a bottom bar, tablet in a rail.
 */
enum class TopDestination(val label: String) {
    VIDEO("Video"),

    /** Music (a temporary test screen until the Apple Music-style design). */
    AUDIO("Audio"),
    /** Settings, called "Preferences" with a person icon (owner's choice). */
    SETTINGS("Preferences"),
    SEARCH("Search"),
}

@Immutable
sealed interface Route {
    data object Home : Route
    data object Library : Route
    data object Browse : Route
    data object Settings : Route
    data object Audio : Route
    data object Search : Route
    data class VideoDetails(val videoId: Long) : Route
    data class ShowDetails(val showKey: String) : Route
    data class BrowseDir(val sourceId: Long, val path: String) : Route
    data class Playlist(val playlistId: Long) : Route

    /** Everything left partway, from Home's "Continue Watching ›". */
    data object ContinueWatching : Route

    /** The next episode of each show being watched, from Home's "Up Next ›". */
    data object UpNext : Route

    /** Every video played, newest first, from Home's Library list. */
    data object History : Route

    /** One section of Preferences on its own page (phone), as iOS Settings opens its rows. */
    data class SettingsPage(val section: String) : Route

    /** An actor's or director's page: the library's movies and shows with [name] in their credits. */
    data class Person(val name: String) : Route

    /** The library's movies and shows of one genre, from its name on a title page. */
    data class Genre(val name: String) : Route

    /** Preferences › Hidden Videos: what was hidden from the library, each with "Unhide". */
    data object HiddenVideos : Route

    /** Coming Up: new episodes on the way for the library's shows. */
    data object Upcoming : Route

    /** The channels of an IPTV list (an .m3u link). */
    data class Channels(val url: String) : Route

    /** Preferences › Library Health: videos without artwork or details, episodes the names gave no number. */
    data object LibraryHealth : Route

    /** Library Health › Match Files: several unidentified films and shows at once. */
    data object MatchFiles : Route

    /** Preferences › Import Watched: a Letterboxd or Trakt export. */
    data object ImportWatched : Route

    /** Preferences › File Names: which names are read best. */
    data object NameHelp : Route

    /** Preferences › Watch Stats › Year in Review. */
    data object YearInReview : Route
}

/** The tab a route belongs to (for highlighting the nav bar / rail). */
val Route.top: TopDestination
    get() = when (this) {
        Route.Home, Route.Library, Route.ContinueWatching, Route.UpNext, Route.History, is Route.VideoDetails, is Route.ShowDetails, is Route.Playlist,
        is Route.Person, is Route.Genre, Route.Upcoming, is Route.Channels,
        -> TopDestination.VIDEO
        // Sources are under Settings.
        Route.Browse, is Route.BrowseDir, Route.Settings, is Route.SettingsPage, Route.HiddenVideos, Route.LibraryHealth, Route.MatchFiles,
        Route.ImportWatched, Route.NameHelp, Route.YearInReview,
        -> TopDestination.SETTINGS
        Route.Audio -> TopDestination.AUDIO
        Route.Search -> TopDestination.SEARCH
    }

@Immutable
data class SmbForm(
    val id: Long? = null,
    val name: String = "",
    val host: String = "",
    val port: String = "",
    val share: String = "",
    val path: String = "",
    val username: String = "",
    val password: String = "",
    val domain: String = "",
)

/**
 * What the add/edit dialog of an FTP, SFTP, NFS, WebDAV, DLNA/UPnP, Jellyfin, Emby or Plex source
 * holds, as typed (ui NetworkForms turns it into a data NetworkSourceInput).
 */
@Immutable
data class NetworkSourceForm(
    /** The source being edited; null adds a new one. */
    val id: Long? = null,
    val type: SourceType,
    val name: String = "",
    /**
     * Server name, address or URL: "nas.local", "ftps://nas.local", "https://dav.example.com/remote.php/dav",
     * "http://192.168.1.5:8096"; for DLNA/UPnP the device's description URL or UDN.
     */
    val address: String = "",
    val port: String = "",
    /** Folder on the server (FTP, SFTP, NFS, WebDAV); "" = its root. */
    val path: String = "",
    val username: String = "",
    val password: String = "",
    /** Plex: a pasted X-Plex-Token. */
    val token: String = "",
    /** Jellyfin/Emby: ids of the libraries to scan; empty = all of them. */
    val libraryIds: List<String> = emptyList(),
)

/** A Jellyfin or Emby library, offered in the server dialog once a connection test listed them. */
@Immutable
data class ServerLibraryUi(val id: String, val name: String)

/** A Plex server the signed-in account can open. */
@Immutable
data class PlexServerUi(
    /** Its machine identifier ([AppActions.pickPlexServer] takes it). */
    val id: String,
    val name: String,
    /** "Your server · 192.168.1.5", "Shared with you · …". */
    val detail: String,
    /** False when plex.tv lists no address to reach it at. */
    val reachable: Boolean = true,
)

/** Signing in to Plex with a code, inside [DialogUi.NetworkServer]. */
@Immutable
data class PlexSignInUi(
    /** The code to enter at [linkUrl]; null while plex.tv is asked for one. */
    val code: String? = null,
    val linkUrl: String = "https://plex.tv/link",
    /** The account's servers once the code was entered (null = still waiting). */
    val servers: List<PlexServerUi>? = null,
    /** Signing in failed (or the code expired); [AppActions.startPlexSignIn] tries again. */
    val error: String? = null,
)

/** A DLNA/UPnP media server that answered on the local network. */
@Immutable
data class UpnpServerUi(
    val name: String,
    /** Its description URL or UDN: what the source is saved with. */
    val address: String,
    val iconUrl: String? = null,
)

@Immutable
sealed interface DialogUi {
    /** Save a stream URL to the library. */
    data object AddStream : DialogUi

    /** Play a URL once without saving ("Open Network Stream" in VLC). */
    data object OpenUrl : DialogUi

    data class SmbServer(
        val form: SmbForm = SmbForm(),
        val testing: Boolean = false,
        /** null = not tested, "" = OK, else the error. */
        val testResult: String? = null,
    ) : DialogUi

    data class Identify(
        val videoId: Long,
        val query: String,
        val tv: Boolean,
        val results: List<IdentifyResultUi> = emptyList(),
        val loading: Boolean = false,
        val error: String? = null,
    ) : DialogUi

    data class ConfirmRemoveSource(val source: SourceUi) : DialogUi

    /**
     * "Change artwork": TMDB's posters and backdrops for a movie or show ([metadataKey]), as TMDB
     * paths ("/abc.jpg"); [poster]/[backdrop] are the ones shown now. Picking one applies it.
     */
    data class ChangeArtwork(
        val metadataKey: String,
        val title: String,
        val loading: Boolean = true,
        val posters: List<String> = emptyList(),
        val backdrops: List<String> = emptyList(),
        val poster: String? = null,
        val backdrop: String? = null,
        /** The user picked artwork for it before: "Use TMDB's" undoes that. */
        val customised: Boolean = false,
        val error: String? = null,
    ) : DialogUi

    /** The sheet with the user's own stars and private note for a title. */
    data class TitleNote(val title: String, val personal: TitlePersonalUi) : DialogUi

    /** The sheet to pick the language of one title's details; [working] while TMDB is asked. */
    data class TitleLanguage(
        val title: String,
        val personal: TitlePersonalUi,
        /** The language in Preferences, what "Same as Preferences" means. */
        val general: String,
        val working: Boolean = false,
        val error: String? = null,
    ) : DialogUi

    /** "Add Network Source": picks the kind of server (SMB, FTP, SFTP, NFS, WebDAV, DLNA/UPnP, Jellyfin, Emby, Plex). */
    data object AddSource : DialogUi

    /** Add or edit an FTP, SFTP, NFS, WebDAV, DLNA/UPnP (by address), Jellyfin, Emby or Plex source. */
    data class NetworkServer(
        val form: NetworkSourceForm,
        val testing: Boolean = false,
        /** null = not tested, "" = OK, else the error (also a failed save). */
        val testResult: String? = null,
        /** Jellyfin/Emby: the server's libraries, listed by the last successful test; null = not listed yet. */
        val libraries: List<ServerLibraryUi>? = null,
        /** Plex: the sign-in with a code, once started; null = not started (or cancelled). */
        val plexSignIn: PlexSignInUi? = null,
    ) : DialogUi

    /** DLNA/UPnP servers found on the local network; picking one adds it. */
    data class UpnpServers(
        val searching: Boolean = false,
        val servers: List<UpnpServerUi> = emptyList(),
        /** The search couldn't run. */
        val error: String? = null,
    ) : DialogUi

    /**
     * Picks the playlist [videoIds] go into, or starts a new one. [label] names what is added
     * ("Dune: Part Two", "Season 2"); empty = not named.
     */
    data class AddToPlaylist(val videoIds: List<Long>, val label: String = "") : DialogUi

    /** Names a new playlist; [videoIds] go into it once it exists. */
    data class NewPlaylist(val videoIds: List<Long> = emptyList()) : DialogUi

    data class RenamePlaylist(val playlistId: Long, val name: String) : DialogUi

    data class ConfirmDeletePlaylist(val playlistId: Long, val name: String) : DialogUi

    /**
     * Settings › About › Library diagnostics: a plain-text report to copy or share; [report] is
     * null while it is being put together.
     */
    data class LibraryDiagnostics(val report: String? = null) : DialogUi
}

/** Settings › Backup & restore. */
@Immutable
data class BackupUi(
    /** When the last backup was saved on this device (epoch ms); null = never. */
    val lastBackupAt: Long? = null,
    /** A backup is being written, read or restored. */
    val working: Boolean = false,
    /** A backup file read and checked, waiting for [AppActions.confirmRestore] or [AppActions.cancelRestore]. */
    val confirm: RestorePreviewUi? = null,
    /** Entries of a restore (watch history, matches, playlist items) still waiting for their videos to be scanned. */
    val waiting: Int = 0,
    /** Automatic backup: weekly into [autoFolderName]. */
    val autoWeekly: Boolean = false,
    /** Name of the folder automatic backups go to; null = none picked yet. */
    val autoFolderName: String? = null,
    /** When the last automatic backup was written (epoch ms); null = never. */
    val lastAutoAt: Long? = null,
)

/** What a backup file holds, shown before restoring it. */
@Immutable
data class RestorePreviewUi(
    /** Epoch ms. */
    val createdAt: Long,
    val appVersion: String,
    /** The file holds passwords, sign-ins and API keys. */
    val includesSecrets: Boolean,
    val settings: Int,
    val sources: Int,
    /** Videos with watch history. */
    val videos: Int,
    val matches: Int,
    val playlists: Int,
    /** Songs with plays. */
    val songs: Int = 0,
    /** Watchlist and favorites entries. */
    val saved: Int = 0,
)

private val IdleBackupState: StateFlow<BackupUi> = MutableStateFlow(BackupUi())
private val IdleImportState = MutableStateFlow(ImportWatchedUi())
private val IdleMatchState = MutableStateFlow(MatchFilesUi())

@Immutable
data class AppUiState(
    /** False until the library has been read once (the launch screen stays up until then). */
    val libraryLoaded: Boolean = false,
    val route: Route = Route.Home,
    /** The tab the current page was opened from (details opened from Library keep Library highlighted). */
    val tab: TopDestination = TopDestination.VIDEO,
    val canGoBack: Boolean = false,
    /** Pages on the back stack (1 on a tab's first page): deeper is a push, shallower a pop. */
    val stackDepth: Int = 1,
    /** The page back would return to (drawn under the current one while it is swiped away). */
    val previousRoute: Route? = null,
    val home: HomeUi = HomeUi(),
    val library: LibraryUi = LibraryUi(),
    val browse: BrowseUi = BrowseUi(),
    /** Set while route is BrowseDir. */
    val browseDir: BrowseDirUi? = null,
    /** The video being shown in details (route VideoDetails, or the tablet library preview pane). */
    val videoDetails: VideoDetailsUi? = null,
    /** The show being shown in details (route ShowDetails, or the tablet library preview pane). */
    val showDetails: ShowDetailsUi? = null,
    /** Key of the item in the tablet two-pane preview (LibraryItemUi.key), null = none. */
    val previewKey: String? = null,
    /** The playlist being shown (route Playlist); null while it loads or after it was deleted. */
    val playlist: PlaylistDetailsUi? = null,
    /** The History page (route History): played videos by day, newest first. */
    val history: List<HistoryDayUi> = emptyList(),
    /** Set while route is [Route.Upcoming]. */
    val upcoming: List<UpcomingUi> = emptyList(),
    /** Set while route is [Route.Channels]. */
    val channels: ChannelsUi? = null,
    /** An actor's or director's page (route Person): the library's movies and shows they are credited in, newest first. */
    val person: List<LibraryItemUi> = emptyList(),
    /** Set while route is [Route.Genre]: that genre's movies and shows, newest first. */
    val genre: List<LibraryItemUi> = emptyList(),
    /** Hidden Videos (route HiddenVideos): what was hidden from the library. */
    val hidden: List<HiddenItemUi> = emptyList(),
    /** Library Health (route LibraryHealth). */
    val health: LibraryHealthUi = LibraryHealthUi(),
    /** Set while route is [Route.YearInReview]: the years with something played, newest first. */
    val yearReviews: List<YearReviewUi> = emptyList(),
    val search: SearchUi = SearchUi(),
    val settings: SettingsUi = SettingsUi(),
    val scan: ScanUi = ScanUi(),
    val permission: PermissionUi = PermissionUi(),
    val dialog: DialogUi? = null,
    /** One-shot snackbar text; call AppActions.consumeMessage() after showing it. */
    val message: String? = null,
    /** Stack trace of the last crash (CrashReporter), shown once with Share / Dismiss. */
    val crashReport: String? = null,
)

/**
 * Everything the phone and tablet UIs can ask for. Implemented by MainViewModel/MainActivity.
 * All functions are safe to call from the UI thread and return immediately.
 */
interface AppActions {
    fun navigate(route: Route)
    fun back()
    /** Switches tab: clears the stack to that tab's root. */
    fun selectTab(tab: TopDestination)

    fun play(videoId: Long, startOver: Boolean = false)
    fun openVideo(videoId: Long) = navigate(Route.VideoDetails(videoId))
    fun openShow(showKey: String) = navigate(Route.ShowDetails(showKey))
    /** Tablet two-pane: load an item into the preview pane without navigating. */
    fun preview(item: LibraryItemUi)

    fun refresh()

    /** The library refresh with nothing shown for it (pulling a page down, coming back to the app). */
    fun refreshQuietly() = refresh()

    /** Looks through one source again (its row's "Scan Now"). */
    fun scanSource(sourceId: Long) {}
    fun requestPermission()
    /** Opens the system "All files access" screen (Android 11+). */
    fun requestAllFilesAccess()

    fun setLibraryFilter(filter: LibraryFilter)
    fun setLibrarySort(sort: LibrarySort)
    fun search(query: String)

    /** Keeps [query] in Search's recent searches (the keyboard's Search key, a result opened). */
    fun rememberSearch(query: String) {}

    fun clearRecentSearches() {}

    /** Takes a video off the History page only (files, resume and watched state stay); a later play brings it back. */
    fun hideFromHistory(videoId: Long, playedAt: Long) {}

    /** Takes one search out of the recent searches (swiped away). */
    fun forgetSearch(query: String) {}

    /** Opens the page of an actor or director: the library's titles with [name] in their credits. */
    fun openPerson(name: String) = navigate(Route.Person(name))
    fun openGenre(name: String) = navigate(Route.Genre(name))

    /** Hides a video from the library's screens (Browse still lists it); nothing is deleted. */
    fun hideVideo(videoId: Long) {}

    /** Keeps a title ("v:<id>" / "s:<showKey>") off Home; it stays in the library. */
    fun hideFromHome(itemKey: String) {}

    /** Pins a title to the front of Home's hero, or unpins it. */
    fun toggleHomePin(itemKey: String) {}

    fun isPinnedToHome(itemKey: String): Boolean = false

    /** Brings back every title kept off Home. */
    fun restoreHomeTitles() {}

    /** Whether a video is set to play with software decoding (its hold menu), whatever the setting. */
    fun isSoftwareDecoded(videoId: Long): Boolean = false

    /** Shares a picture of the title's poster with its name and [line] ("2024 · 2h 10m"). */
    fun sharePosterCard(title: String, line: String?, posterUrl: String?) {}

    fun toggleSoftwareDecoding(videoId: Long) {}

    /** Hides a show (all its episodes) from the library's screens. */
    fun hideShow(showKey: String) {}

    /** Brings hidden videos back into the library. */
    fun unhideVideos(videoIds: List<Long>) {}

    /** Opens the library (under the Video tab) showing [filter]. */
    fun openLibrary(filter: LibraryFilter) {
        navigate(Route.Library)
        setLibraryFilter(filter)
    }

    /** Opens "Change artwork" for the movie or show [videoId] belongs to. */
    fun changeArtwork(videoId: Long) {}

    /** Uses this poster and/or backdrop (TMDB paths) for [metadataKey]; null leaves that one as it is. */
    fun chooseArtwork(metadataKey: String, posterPath: String?, backdropPath: String?) {}

    /** Back to TMDB's own poster and backdrop for [metadataKey]. */
    fun resetArtwork(metadataKey: String) {}

    /** Saves the user's own stars (1 to 5, null = none) and private note for a title. */
    fun saveTitleNote(personal: TitlePersonalUi, rating: Int?, note: String) {}

    /** Shows one title's details in [language] ("hi-IN"; null = as in Preferences), fetching them from TMDB. */
    fun setTitleLanguage(personal: TitlePersonalUi, language: String?) {}

    /** Opens the language sheet for a title. */
    fun chooseTitleLanguage(title: String, personal: TitlePersonalUi) {}

    /** The hero's "+": adds the item ([HeroUi.itemKey]) to the watchlist, or takes it off. */
    fun toggleWatchlist(itemKey: String) {}

    /** The hero's star: adds the item to Favorites, or takes it out. */
    fun toggleFavorite(itemKey: String) {}

    /**
     * The watchlist/favorites key a video's long-press menu saves: its show for an episode (the
     * library lists shows, not episodes), the video itself otherwise; null when it can't be saved.
     */
    fun saveKeyFor(videoId: Long): String? = null

    /** Whether [itemKey] is in Favorites right now (read as a menu opens). */
    fun isFavorite(itemKey: String): Boolean = false

    /** Whether [itemKey] is on the watchlist right now (read as a menu opens). */
    fun isOnWatchlist(itemKey: String): Boolean = false

    /** Plays songs from search results (see [MusicResultUi]). */
    fun playMusic(songIds: List<Long>, startIndex: Int) {}

    fun openSource(sourceId: Long) = navigate(Route.BrowseDir(sourceId, ""))
    fun openFolder(folder: FolderUi) = navigate(Route.BrowseDir(folder.sourceId, folder.path))
    fun rescanSource(sourceId: Long)

    /** Launches the system folder picker (SAF). */
    fun addFolder()
    fun showDialog(dialog: DialogUi?)
    fun dismissDialog() = showDialog(null)
    fun addStream(title: String, url: String)
    fun playUrl(url: String)
    fun saveSmb(form: SmbForm)
    fun testSmb(form: SmbForm)
    fun editSource(source: SourceUi)
    fun removeSource(sourceId: Long)

    /** Opens the Identify dialog prefilled with the parsed title. */
    fun identify(videoId: Long)
    fun identifySearch(query: String, tv: Boolean)
    fun identifyPick(videoId: Long, result: IdentifyResultUi)
    fun setWatched(videoId: Long, watched: Boolean)

    /** Marks a whole season, show or selection in one go. */
    fun setWatched(videoIds: List<Long>, watched: Boolean) = videoIds.forEach { setWatched(it, watched) }

    /**
     * "Rename in Library": shows [title] for the movie, show or video stored under [key]
     * ([VideoDetailsUi.titleKey]) from now on; null or blank goes back to the original title.
     * Only the name in the app changes; no file is renamed.
     */
    fun setTitleOverride(key: String, title: String?) {}

    fun updateSettings(transform: (Settings) -> Settings)
    fun checkTmdbKey()
    fun clearMetadata()

    fun consumeMessage()

    /** A short notice at the top of the screen. */
    fun showMessage(text: String) {}

    /** Shares the crash report text (Android share sheet). */
    fun shareCrashReport()

    /** Shares a short report for a bug: the app and Android versions, the device, the player's recent events. */
    fun shareDiagnostics() {}
    /** Forgets the crash report. */
    fun dismissCrashReport()

    // Storage access and diagnostics. Default bodies keep other implementations (previews, tests) compiling.

    /** Opens this app's page in system settings (Permissions › Photos and videos). */
    fun openAppSettings() {}

    /** Puts together the library diagnostics report and shows it ([DialogUi.LibraryDiagnostics]). */
    fun openLibraryDiagnostics() {}

    /** Shares plain [text] through the Android share sheet. */
    fun shareText(subject: String, text: String) {}

    // Queues and playlists. Default bodies keep other implementations (previews, tests) compiling.

    /** Plays library videos one after the other from [startIndex]; [shuffle] plays the rest in random order. */
    fun playQueue(videoIds: List<Long>, startIndex: Int = 0, shuffle: Boolean = false) {}

    /** Plays the videos directly in a Browse folder ([path] as in [Route.BrowseDir], "" = the source root). */
    fun playFolder(sourceId: Long, path: String, shuffle: Boolean = false) {}

    /** Plays a show's episodes in order: one season, or the whole show for a null [season]. */
    fun playSeason(showKey: String, season: Int?, shuffle: Boolean = false) {}

    /** Plays a playlist from its [startIndex]th video. */
    fun playPlaylist(playlistId: Long, startIndex: Int = 0, shuffle: Boolean = false) {}

    fun openPlaylist(playlistId: Long) = navigate(Route.Playlist(playlistId))

    /** Opens the "Add to Playlist" sheet for [videoIds]; [label] names them in the sheet's title. */
    fun addToPlaylist(videoIds: List<Long>, label: String = "") = showDialog(DialogUi.AddToPlaylist(videoIds, label))

    /** Appends [videoIds] to the playlist (videos already in it are skipped). */
    fun addVideosToPlaylist(playlistId: Long, videoIds: List<Long>) {}

    /** Creates a playlist named [name], then adds [videoIds] to it. */
    fun createPlaylist(name: String, videoIds: List<Long> = emptyList()) {}

    fun renamePlaylist(playlistId: Long, name: String) {}

    fun deletePlaylist(playlistId: Long) {}

    fun removeFromPlaylist(playlistId: Long, videoId: Long) {}

    /** Moves the playlist's video at index [from] to index [to] (indices of [PlaylistDetailsUi.videos]). */
    fun movePlaylistItem(playlistId: Long, from: Int, to: Int) {}

    // Network sources: FTP, SFTP, NFS, WebDAV, DLNA/UPnP, Jellyfin, Emby and Plex (SMB keeps saveSmb/testSmb).

    /** Opens the "Add Network Source" type picker ([DialogUi.AddSource]). */
    fun addNetworkSource() = showDialog(DialogUi.AddSource)

    /**
     * Goes on from the type picker: SMB opens [DialogUi.SmbServer], DLNA/UPnP searches the network
     * ([discoverUpnpServers]), the other network types open [DialogUi.NetworkServer].
     */
    fun chooseSourceType(type: SourceType) {}

    /** Connects with what [form] holds (Jellyfin and Emby also list their libraries); reported in [DialogUi.NetworkServer]. */
    fun testNetworkSource(form: NetworkSourceForm) {}

    /** Adds ([NetworkSourceForm.id] null) or updates the source [form] describes, then scans it. */
    fun saveNetworkSource(form: NetworkSourceForm) {}

    /** Searches the local network for DLNA/UPnP servers ([DialogUi.UpnpServers]). */
    fun discoverUpnpServers() {}

    /** Adds a DLNA/UPnP server [discoverUpnpServers] found, then scans it. */
    fun addUpnpServer(server: UpnpServerUi) {}

    /** Plex: asks plex.tv for a code to enter at plex.tv/link and waits until it is ([DialogUi.NetworkServer.plexSignIn]). */
    fun startPlexSignIn() {}

    /** Plex: stops waiting for the code and forgets the sign-in. */
    fun cancelPlexSignIn() {}

    /** Plex: adds (or, editing [form], updates) the signed-in account's server [serverId] ([PlexServerUi.id]). */
    fun pickPlexServer(serverId: String, form: NetworkSourceForm) {}

    /** Plays a video of a live folder listing that the library doesn't hold (yet): [uri] as the library would store it. */
    fun playRemote(uri: String, title: String) {}

    /**
     * Renames the real file of [videoId] (a device or SMB video) to [newBaseName] plus its current
     * extension, then updates the library. The outcome comes as a message; nothing is deleted.
     */
    fun renameVideoFile(videoId: Long, newBaseName: String) {}

    /** Opens [url] in the browser (plex.tv/link). */
    fun openWebPage(url: String) {}

    // Backup & restore

    /** Settings › Backup & restore; an idle state where nothing implements it (previews, tests). */
    fun backupState(): StateFlow<BackupUi> = IdleBackupState

    /**
     * Saves a backup to a file the user picks (system "create document" picker). [includeSecrets]
     * puts passwords, sign-in tokens and API keys into it, in plain text.
     */
    fun exportBackup(includeSecrets: Boolean) {}

    /** Saves the watch history as a CSV file the person picks (History's "Export"). */
    fun exportHistory() {}

    /** Saves a CSV list of every title in the library. */
    fun exportLibrary() {}

    /** Import Watched's page. */
    fun importWatchedState(): StateFlow<ImportWatchedUi> = IdleImportState

    /** Picks a Letterboxd or Trakt export (system picker) and marks what it lists as watched. */
    fun importWatched() {}

    /** Match Files' page. */
    fun matchFilesState(): StateFlow<MatchFilesUi> = IdleMatchState

    /** Lists the unidentified films and shows and asks TMDB about each. */
    fun openMatchFiles() {}
    fun toggleMatch(key: String) {}
    fun selectAllMatches(selected: Boolean) {}
    fun chooseMatch(key: String, choice: IdentifyResultUi) {}

    /** Matches every ticked row to its choice. */
    fun matchSelected() {}

    /** Home › Library › Surprise Me: plays a movie picked at random, one not watched yet when there are any. */
    fun surpriseMe() {}

    /** Shows only one source's titles in the library (null = every source). */
    fun setLibrarySource(sourceId: Long?) {}

    /** Picks a font file (system picker) for subtitles and chooses it. */
    fun pickSubtitleFont() {}

    /** Picks a backup file (system picker) and reads it; [BackupUi.confirm] then asks before restoring. */
    fun importBackup() {}

    /**
     * Restores the backup [BackupUi.confirm] describes; the outcome comes as a message. With
     * [progressOnly] only the videos' resume points, watched marks and plays.
     */
    fun confirmRestore(progressOnly: Boolean = false) {}

    /** Forgets the backup waiting in [BackupUi.confirm]. */
    fun cancelRestore() {}

    /** Automatic backup: Off or Weekly (it needs a folder, see [pickBackupFolder]). */
    fun setAutoBackup(weekly: Boolean) {}

    /** Picks the folder automatic backups are written to (system folder picker). */
    fun pickBackupFolder() {}
}

/** No-op actions for previews and screenshot tests. */
open class NoOpAppActions : AppActions {
    override fun navigate(route: Route) {}
    override fun back() {}
    override fun selectTab(tab: TopDestination) {}
    override fun play(videoId: Long, startOver: Boolean) {}
    override fun preview(item: LibraryItemUi) {}
    override fun refresh() {}
    override fun requestPermission() {}
    override fun requestAllFilesAccess() {}
    override fun setLibraryFilter(filter: LibraryFilter) {}
    override fun setLibrarySort(sort: LibrarySort) {}
    override fun search(query: String) {}
    override fun rescanSource(sourceId: Long) {}
    override fun addFolder() {}
    override fun showDialog(dialog: DialogUi?) {}
    override fun addStream(title: String, url: String) {}
    override fun playUrl(url: String) {}
    override fun saveSmb(form: SmbForm) {}
    override fun testSmb(form: SmbForm) {}
    override fun editSource(source: SourceUi) {}
    override fun removeSource(sourceId: Long) {}
    override fun identify(videoId: Long) {}
    override fun identifySearch(query: String, tv: Boolean) {}
    override fun identifyPick(videoId: Long, result: IdentifyResultUi) {}
    override fun setWatched(videoId: Long, watched: Boolean) {}
    override fun updateSettings(transform: (Settings) -> Settings) {}
    override fun checkTmdbKey() {}
    override fun clearMetadata() {}
    override fun consumeMessage() {}
    override fun shareCrashReport() {}
    override fun dismissCrashReport() {}
}


/** A show of Coming Up: the day its next episode airs. */
@Immutable
data class UpcomingUi(
    val showKey: String,
    val title: String,
    val artwork: Artwork,
    /** "Today", "Tomorrow", "Friday" or "14 Nov". */
    val dayLabel: String,
    /** The full date, "Friday 14 November 2026". */
    val dateLabel: String,
)

/** An IPTV list being read, or its channels. */
@Immutable
data class ChannelsUi(
    val url: String,
    val loading: Boolean = true,
    val error: String? = null,
    val channels: List<com.aakash.novafork.data.IptvChannel> = emptyList(),
)
