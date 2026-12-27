package com.aakash.novafork

import android.app.Application
import android.util.Log
import coil.ImageLoader
import com.aakash.novafork.core.tmdb.TmdbClient
import com.aakash.novafork.core.tmdb.TmdbCredentials
import com.aakash.novafork.data.LibraryRepository
import com.aakash.novafork.data.LibraryRepositoryImpl
import com.aakash.novafork.data.Network
import com.aakash.novafork.data.NetworkBrowser
import com.aakash.novafork.data.NetworkWatch
import com.aakash.novafork.data.PlaybackOptions
import com.aakash.novafork.data.PrefsSettingsStore
import com.aakash.novafork.data.RemoteProgressReporter
import com.aakash.novafork.data.SettingsStore
import com.aakash.novafork.data.SmbBrowser
import com.aakash.novafork.data.SourceModule
import com.aakash.novafork.data.SourceScanner
import com.aakash.novafork.data.TitleExtras
import com.aakash.novafork.data.StreamTraitsStore
import com.aakash.novafork.data.TitleNotes
import com.aakash.novafork.data.TitleOverrides
import com.aakash.novafork.data.WifiOnly
import com.aakash.novafork.data.backup.PendingRestore
import com.aakash.novafork.data.db.NovaDatabase
import com.aakash.novafork.data.db.SourceType
import com.aakash.novafork.data.music.MusicPicks
import com.aakash.novafork.data.music.MusicRepository
import com.aakash.novafork.data.music.WebAudio
import com.aakash.novafork.music.MusicPlayer
import com.aakash.novafork.sources.DeviceScanner
import com.aakash.novafork.sources.FolderScanner
import com.aakash.novafork.sources.RemoteFiles
import com.aakash.novafork.sources.SmbBrowserImpl
import com.aakash.novafork.sources.SmbScanner
import com.aakash.novafork.sources.SourceImageAuthInterceptor
import com.aakash.novafork.sources.media.MediaServerSources
import com.aakash.novafork.sources.music.DeviceMusicScanner
import com.aakash.novafork.sources.music.FolderMusicScanner
import com.aakash.novafork.sources.net.FileServerSources
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient

/** Hand-wired dependencies, one per process (see NovaApp). */
class AppGraph(val app: Application) {
    /**
     * Lives as long as the process: scans, metadata lookups and saves run here. A failure in one
     * of them is logged and the rest keeps going; it never takes the process down.
     */
    val appScope: CoroutineScope = CoroutineScope(
        SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, error ->
            Log.e(TAG, "Background work failed", error)
            CrashReporter.log("Background work failed", error)
        },
    )

    /** How many of the app's screens are started: 0 once the whole app has been left (NovaApp counts them). */
    val startedActivities = MutableStateFlow(0)

    private val opened = CompletableDeferred<Unit>()

    /** The main screen has been drawn and has had a moment to itself (MainActivity). */
    fun onOpened() {
        opened.complete(Unit)
    }

    /**
     * Waits until the app is open: scans, backups and other work nobody is waiting for start after
     * the first screen is there, not in its way. Never long, for the starts that show no main
     * screen (a widget, a video opened from another app).
     */
    suspend fun awaitOpened() {
        withTimeoutOrNull(OPENING_MS) { opened.await() }
    }

    val settings: SettingsStore by lazy { PrefsSettingsStore(app) }

    val database: NovaDatabase by lazy { NovaDatabase.create(app) }

    val http: OkHttpClient by lazy { Network.createOkHttp(app, settings) }

    /** Radio stations and podcasts of the Audio tab. */
    val webAudio: WebAudio by lazy { WebAudio(app, settings, http) }

    val tmdb: TmdbClient by lazy {
        TmdbClient(
            http = http,
            // The user's key when set, else the one built into the APK (see PrefsSettingsStore).
            credentials = { settings.effectiveTmdbKey.takeIf { it.isNotBlank() }?.let { TmdbCredentials(it) } },
            baseUrl = { settings.settings.value.tmdbHost.baseUrl },
            language = { settings.settings.value.tmdbLanguage },
            titleLanguage = { key -> database.titleNoteDao().language(key) },
        )
    }

    /** Age ratings and next episode dates from TMDB, cached for the details pages. */
    val titleExtras: TitleExtras by lazy { TitleExtras(app, tmdb, appScope, ratingsCountry = { settings.settings.value.ratingsCountry }) }

    /** Audio channels each video turned out to have when played (the "5.1" badge). */
    val streamTraits: StreamTraitsStore by lazy { StreamTraitsStore(app) }

    /** Titles the user typed with "Rename in Library"; only the app's display name changes. */
    val titleOverrides: TitleOverrides by lazy { TitleOverrides(app) }

    /** The user's own ratings, private notes and details languages, title by title. */
    val titleNotes: TitleNotes by lazy {
        TitleNotes(database, tmdb, appScope, defaultLanguage = { settings.settings.value.tmdbLanguage })
    }

    val smb: SmbBrowser by lazy {
        SmbBrowserImpl(credentialsFor = { host, share -> library.smbCredentials(host, share) })
    }

    /** The network coming and going. */
    val network: NetworkWatch by lazy { NetworkWatch(app) }
    val wifiOnly: WifiOnly by lazy { WifiOnly(settings) { network.onMobileData } }

    /**
     * FTP, SFTP, NFS, UPnP and WebDAV (sources/net), and Jellyfin, Emby and Plex (sources/media):
     * each family registers its scanners, browsers and playback hooks in its own file. Their
     * factories must not read [library] while being created (it is built from [scanners]); a
     * lambda reading it later is fine.
     */
    private val fileServers: SourceModule by lazy { FileServerSources.create(this) }
    private val mediaServers: SourceModule by lazy { MediaServerSources.create(this) }

    /** A source type without a scanner is saved but not scanned. */
    val scanners: Map<SourceType, SourceScanner> by lazy {
        mapOf<SourceType, SourceScanner>(
            SourceType.DEVICE to DeviceScanner(app),
            SourceType.FOLDER to FolderScanner(app),
        ) + wifiOnly.scanners(mapOf(SourceType.SMB to SmbScanner(smb)) + fileServers.scanners + mediaServers.scanners)
    }

    /** Folder listings and connection tests for the network types (SMB has [smb]). */
    val browsers: Map<SourceType, NetworkBrowser> by lazy { fileServers.browsers + mediaServers.browsers }

    /** What the player adds to a network video of these types (SMB credentials come from [smb]'s source). */
    val playbackOptions: Map<SourceType, PlaybackOptions> by lazy {
        fileServers.playbackOptions + mediaServers.playbackOptions
    }

    /** Reads network videos as files: downloads, the speed test, and what the app serves to the player and to TVs. */
    internal val remoteFiles: RemoteFiles by lazy { RemoteFiles(http = { http }, smb = { smb }, playbackOptions = { playbackOptions }, mayRead = { wifiOnly.check() }) }

    /** Media servers told about playback progress; the library calls them after each save. */
    val progressReporters: Map<SourceType, RemoteProgressReporter> by lazy {
        fileServers.progressReporters + mediaServers.progressReporters
    }

    private val repository: Lazy<LibraryRepositoryImpl> = lazy {
        LibraryRepositoryImpl(
            context = app,
            database = database,
            scanners = scanners,
            tmdb = tmdb,
            settings = settings,
            scope = appScope,
            progressReporters = progressReporters,
        ).also { it.watchDeviceStorage() }
    }

    val library: LibraryRepository by repository

    /**
     * NovaApp calls this when the main screen is created: the library refresh it starts is an app
     * launch's. A repository created right then counts its first refresh as a launch's anyway.
     */
    internal fun onMainScreenCreated() {
        if (repository.isInitialized()) repository.value.markLaunch()
    }

    /** Music of the local sources (the device and picked folders); scans follow those sources. */
    val music: MusicRepository by lazy {
        MusicRepository(
            context = app,
            database = database,
            scanners = mapOf(
                SourceType.DEVICE to DeviceMusicScanner(app),
                SourceType.FOLDER to FolderMusicScanner(app),
            ),
            scope = appScope,
            // A restored backup's song plays and playlist songs wait for the songs to be scanned.
            afterScan = {
                val pending = PendingRestore(app, database)
                if (pending.exists()) pending.apply(library, identify = false)
            },
            minSongMs = settings.settings.map { it.minSongSeconds * 1000L }.distinctUntilChanged(),
            leftOutFolders = settings.settings.map { it.hiddenMusicFolders }.distinctUntilChanged().map(MusicPicks::lines),
            web = webAudio,
        ).also { music ->
            appScope.launch {
                awaitOpened()
                music.watchSources()
            }
        }
    }

    /** The music player; main thread only, so first used from there (it creates libVLC's player lazily). */
    val musicPlayer: MusicPlayer by lazy {
        MusicPlayer(app, music, CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate), settings = { settings.settings.value })
    }

    val imageLoader: ImageLoader by lazy {
        // Artwork on WebDAV and Plex servers needs that source's login or token, which stored URLs never carry.
        val imageAuth = SourceImageAuthInterceptor(appScope) { library.observeSources() }
        Network.createImageLoader(app, { http.newBuilder().addNetworkInterceptor(imageAuth).build() }, smb, appScope)
    }

    private companion object {
        const val TAG = "AppGraph"
        const val OPENING_MS = 4_000L
    }
}
