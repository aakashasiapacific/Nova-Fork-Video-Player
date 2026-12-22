package com.aakash.novafork.data

import android.content.Context
import android.content.SharedPreferences
import android.os.LocaleList
import androidx.core.content.edit
import com.aakash.novafork.BuildConfig
import com.aakash.novafork.core.tmdb.TmdbLanguages
import com.aakash.novafork.data.backup.SettingType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * [SettingsStore] persisted in the "settings" SharedPreferences file. Enums are stored by name.
 *
 * Until the user picks a TMDB language, [Settings.tmdbLanguage] follows the device's languages
 * (see [TmdbLanguages]); picking one stores it for good. A value stored with another type than
 * [KEY_TYPES] says (a damaged or hand-edited file) reads as the default instead of failing.
 */
class PrefsSettingsStore(context: Context) : SettingsStore {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val writeLock = Any()

    /** True once the user picked the TMDB language. Guarded by [writeLock] after construction. */
    private var languageChosen: Boolean = readLanguageChosen(prefs)
    private val state = MutableStateFlow(read(prefs, languageChosen, deviceTmdbLanguage()))

    override val settings: StateFlow<Settings> = state.asStateFlow()

    override fun update(transform: (Settings) -> Settings) {
        synchronized(writeLock) {
            val current = state.value
            val next = transform(current)
            if (next == current) return
            if (next.tmdbLanguage != current.tmdbLanguage) languageChosen = true
            state.value = next
            write(next)
        }
    }

    override val effectiveTmdbKey: String
        get() = state.value.tmdbApiKey.trim().ifEmpty { BuildConfig.TMDB_API_KEY.trim() }

    override val hasBuiltInTmdbKey: Boolean
        get() = BuildConfig.TMDB_API_KEY.isNotBlank()

    private fun write(s: Settings) {
        prefs.edit {
            putString(KEY_TMDB_API_KEY, s.tmdbApiKey)
            // A language the user never picked is not stored, so it keeps following the device.
            putBoolean(KEY_TMDB_LANGUAGE_CHOSEN, languageChosen)
            if (languageChosen) putString(KEY_TMDB_LANGUAGE, s.tmdbLanguage) else remove(KEY_TMDB_LANGUAGE)
            putString(KEY_RATINGS_COUNTRY, s.ratingsCountry)
            putString(KEY_TMDB_HOST, s.tmdbHost.name)
            putBoolean(KEY_SECURE_DNS, s.secureDns)
            putBoolean(KEY_PREFER_LOCAL_ARTWORK, s.preferLocalArtwork)
            putBoolean(KEY_SCAN_DEVICE_STORAGE, s.scanDeviceStorage)
            putString(KEY_LAYOUT_MODE, s.layoutMode.name)
            putString(KEY_THEME_MODE, s.themeMode.name)
            putString(KEY_HARDWARE_DECODING, s.hardwareDecoding.name)
            putString(KEY_DEFAULT_ASPECT, s.defaultAspect.name)
            putBoolean(KEY_RESUME_PLAYBACK, s.resumePlayback)
            putBoolean(KEY_AUTO_LOAD_SUBTITLES, s.autoLoadSubtitles)
            putString(KEY_SUBTITLE_ENCODING, s.subtitleEncoding)
            putString(KEY_PREFERRED_AUDIO_LANGUAGE, s.preferredAudioLanguage)
            putString(KEY_PREFERRED_SUBTITLE_LANGUAGE, s.preferredSubtitleLanguage)
            putInt(KEY_SEEK_STEP_SECONDS, s.seekStepSeconds)
            putBoolean(KEY_AUTO_PLAY_NEXT, s.autoPlayNext)
            putBoolean(KEY_BACKGROUND_AUDIO, s.backgroundAudio)
            putString(KEY_OPENSUBTITLES_API_KEY, s.opensubtitlesApiKey)
            putString(KEY_OPENSUBTITLES_USERNAME, s.opensubtitlesUsername)
            putString(KEY_OPENSUBTITLES_PASSWORD, s.opensubtitlesPassword)
            putString(KEY_SUBTITLE_LANGUAGES, s.subtitleLanguages)
            putBoolean(KEY_AUTO_DOWNLOAD_SUBTITLES, s.autoDownloadSubtitles)
            putBoolean(KEY_FETCH_MISSING_SUBTITLES, s.fetchMissingSubtitles)
            putFloat(KEY_GLASS_TINT, s.glassTint)
            putInt(KEY_CROSSFADE_SECONDS, s.crossfadeSeconds)
            putInt(KEY_MIN_SONG_SECONDS, s.minSongSeconds)
            putBoolean(KEY_MUSIC_AUTOPLAY, s.musicAutoplay)
            putBoolean(KEY_AUTOPLAY_ALBUMS, s.autoplayAlbums)
            putBoolean(KEY_SOUND_CHECK, s.soundCheck)
            putString(KEY_EQUALIZER_PRESET, s.equalizerPreset)
            putString(KEY_EQUALIZER_BANDS, s.equalizerBands)
            putBoolean(KEY_NIGHT_MODE, s.nightMode)
            putInt(KEY_SUBTITLE_SIZE, s.subtitleSize)
            putBoolean(KEY_SUBTITLE_BACKGROUND, s.subtitleBackground)
            putInt(KEY_SUBTITLE_COLOR, s.subtitleColor)
            putBoolean(KEY_SUBTITLE_BOLD, s.subtitleBold)
            putBoolean(KEY_CAPTIONS_WHEN_MUTED, s.captionsWhenMuted)
            putString(KEY_WAKE_ON_LAN_MAC, s.wakeOnLanMac)
            putInt(KEY_SCAN_EVERY_HOURS, s.scanEveryHours)
            putBoolean(KEY_NEW_EPISODE_ALERTS, s.newEpisodeAlerts)
            putBoolean(KEY_SHOW_STREAM_STATS, s.showStreamStats)
            putInt(KEY_NETWORK_BUFFER_MS, s.networkBufferMs)
            putBoolean(KEY_NETWORK_WIFI_ONLY, s.networkWifiOnly)
            putInt(KEY_SUBTITLE_MARGIN, s.subtitleMargin)
            putBoolean(KEY_HAPTICS, s.haptics)
            putBoolean(KEY_PIP_ON_LEAVE, s.pipOnLeave)
            putBoolean(KEY_VIDEO_ALONE_ON_TV, s.videoAloneOnTv)
            putBoolean(KEY_REQUIRE_FINGERPRINT, s.requireFingerprint)
            putString(KEY_HERO_STYLE, s.heroStyle.name)
            putString(KEY_LIBRARY_LAYOUT, s.libraryLayout.name)
            putString(KEY_POSTER_COLUMNS, s.posterColumns.name)
            putString(KEY_DETAILS_HEADER_STYLE, s.detailsHeaderStyle.name)
            putString(KEY_SUBTITLE_FONT, s.subtitleFont)
            putString(KEY_OWN_SUBTITLE_FONT, s.ownSubtitleFont)
            putInt(KEY_SUBTITLE_OUTLINE, s.subtitleOutline)
            putBoolean(KEY_FORCED_SUBTITLES_ONLY, s.forcedSubtitlesOnly)
            putInt(KEY_DEINTERLACE, s.deinterlace)
            putInt(KEY_DOUBLE_TAP_ZONE, s.doubleTapZonePercent)
            putString(KEY_HIDDEN_PLAYER_BUTTONS, s.hiddenPlayerButtons)
            putString(KEY_HOME_ROW_ORDER, s.homeRowOrder)
            putString(KEY_HOME_HIDDEN_ROWS, s.homeHiddenRows)
            putBoolean(KEY_ONLINE_LYRICS, s.onlineLyrics)
            putBoolean(KEY_ONLINE_MUSIC_ART, s.onlineMusicArt)
            putString(KEY_START_TAB, s.startTab)
            putBoolean(KEY_SPOILER_SAFE, s.spoilerSafe)
            putBoolean(KEY_RESUME_ON_HEADPHONES, s.resumeOnHeadphones)
            putString(KEY_HIDDEN_FOLDERS, s.hiddenFolders)
            putBoolean(KEY_SOURCE_DOTS, s.sourceDots)
            putString(KEY_FAVORITE_ALBUMS, s.favoriteAlbums)
            putString(KEY_FAVORITE_ARTISTS, s.favoriteArtists)
            putString(KEY_HIDDEN_MUSIC_FOLDERS, s.hiddenMusicFolders)
            putString(KEY_LYRICS_SHIFTS, s.lyricsShifts)
            putString(KEY_RADIO_STATIONS, s.radioStations)
            putString(KEY_PODCASTS, s.podcasts)
        }
    }

    internal companion object {
        const val PREFS_NAME = "settings"

        const val KEY_TMDB_API_KEY = "tmdb_api_key"
        const val KEY_TMDB_LANGUAGE = "tmdb_language"
        const val KEY_TMDB_LANGUAGE_CHOSEN = "tmdb_language_chosen"
        const val KEY_RATINGS_COUNTRY = "ratings_country"
        const val KEY_TMDB_HOST = "tmdb_host"
        const val KEY_SECURE_DNS = "secure_dns"
        const val KEY_PREFER_LOCAL_ARTWORK = "prefer_local_artwork"
        const val KEY_SCAN_DEVICE_STORAGE = "scan_device_storage"
        const val KEY_LAYOUT_MODE = "layout_mode"
        const val KEY_THEME_MODE = "theme_mode"
        const val KEY_HARDWARE_DECODING = "hardware_decoding"
        const val KEY_DEFAULT_ASPECT = "default_aspect"
        const val KEY_RESUME_PLAYBACK = "resume_playback"
        const val KEY_AUTO_LOAD_SUBTITLES = "auto_load_subtitles"
        const val KEY_SUBTITLE_ENCODING = "subtitle_encoding"
        const val KEY_PREFERRED_AUDIO_LANGUAGE = "preferred_audio_language"
        const val KEY_PREFERRED_SUBTITLE_LANGUAGE = "preferred_subtitle_language"
        const val KEY_SEEK_STEP_SECONDS = "seek_step_seconds"
        const val KEY_AUTO_PLAY_NEXT = "auto_play_next"
        /**
         * "background_audio" until it became off by default: a new key, so the old stored "on"
         * doesn't carry over and every install starts with it off.
         */
        const val KEY_BACKGROUND_AUDIO = "background_play_video"
        const val KEY_OPENSUBTITLES_API_KEY = "opensubtitles_api_key"
        const val KEY_OPENSUBTITLES_USERNAME = "opensubtitles_username"
        const val KEY_OPENSUBTITLES_PASSWORD = "opensubtitles_password"
        const val KEY_SUBTITLE_LANGUAGES = "subtitle_languages"
        const val KEY_AUTO_DOWNLOAD_SUBTITLES = "auto_download_subtitles"
        const val KEY_FETCH_MISSING_SUBTITLES = "fetch_missing_subtitles"
        /** "_v2": the default moved to Tinted (owner), so a value saved under the old default is dropped. */
        const val KEY_GLASS_TINT = "glass_tint_v2"
        const val KEY_CROSSFADE_SECONDS = "crossfade_seconds"
        const val KEY_MIN_SONG_SECONDS = "min_song_seconds"
        const val KEY_MUSIC_AUTOPLAY = "music_autoplay"
        const val KEY_AUTOPLAY_ALBUMS = "autoplay_albums"
        const val KEY_SOUND_CHECK = "sound_check"
        const val KEY_EQUALIZER_PRESET = "equalizer_preset"
        const val KEY_EQUALIZER_BANDS = "equalizer_bands"
        const val KEY_NIGHT_MODE = "night_mode"
        const val KEY_SUBTITLE_SIZE = "subtitle_size"
        const val KEY_SUBTITLE_BACKGROUND = "subtitle_background"
        const val KEY_SUBTITLE_COLOR = "subtitle_color"
        const val KEY_SUBTITLE_BOLD = "subtitle_bold"
        const val KEY_CAPTIONS_WHEN_MUTED = "captions_when_muted"
        const val KEY_WAKE_ON_LAN_MAC = "wake_on_lan_mac"
        const val KEY_SCAN_EVERY_HOURS = "scan_every_hours"
        const val KEY_NEW_EPISODE_ALERTS = "new_episode_alerts"
        const val KEY_SHOW_STREAM_STATS = "show_stream_stats"
        const val KEY_NETWORK_BUFFER_MS = "network_buffer_ms"
        const val KEY_NETWORK_WIFI_ONLY = "network_wifi_only"
        const val KEY_SUBTITLE_MARGIN = "subtitle_margin"
        const val KEY_HAPTICS = "haptics"
        const val KEY_PIP_ON_LEAVE = "pip_on_leave"
        const val KEY_REQUIRE_FINGERPRINT = "require_fingerprint"
        const val KEY_HERO_STYLE = "hero_style"
        const val KEY_LIBRARY_LAYOUT = "library_layout"
        const val KEY_POSTER_COLUMNS = "poster_columns"
        const val KEY_DETAILS_HEADER_STYLE = "details_header_style"
        const val KEY_SUBTITLE_FONT = "subtitle_font"
        const val KEY_VIDEO_ALONE_ON_TV = "video_alone_on_tv"
        const val KEY_OWN_SUBTITLE_FONT = "own_subtitle_font"
        const val KEY_SUBTITLE_OUTLINE = "subtitle_outline"
        const val KEY_FORCED_SUBTITLES_ONLY = "forced_subtitles_only"
        const val KEY_DEINTERLACE = "deinterlace"
        const val KEY_DOUBLE_TAP_ZONE = "double_tap_zone"
        const val KEY_HIDDEN_PLAYER_BUTTONS = "hidden_player_buttons"
        const val KEY_HOME_ROW_ORDER = "home_row_order"
        const val KEY_HOME_HIDDEN_ROWS = "home_hidden_rows"
        const val KEY_ONLINE_LYRICS = "online_lyrics"
        const val KEY_ONLINE_MUSIC_ART = "online_music_art"
        const val KEY_START_TAB = "start_tab"
        const val KEY_SPOILER_SAFE = "spoiler_safe"
        const val KEY_RESUME_ON_HEADPHONES = "resume_on_headphones"
        const val KEY_HIDDEN_FOLDERS = "hidden_folders"
        const val KEY_FAVORITE_ALBUMS = "favorite_albums"
        const val KEY_FAVORITE_ARTISTS = "favorite_artists"
        const val KEY_HIDDEN_MUSIC_FOLDERS = "hidden_music_folders"
        const val KEY_LYRICS_SHIFTS = "lyrics_shifts"
        const val KEY_RADIO_STATIONS = "radio_stations"
        const val KEY_PODCASTS = "podcasts"
        const val KEY_SOURCE_DOTS = "source_dots"

        /**
         * The type [write] stores each key with. A restored backup's entry of another type is
         * not written (see com.aakash.novafork.data.backup.SettingsBackup.restore).
         */
        val KEY_TYPES: Map<String, SettingType> = mapOf(
            KEY_TMDB_API_KEY to SettingType.STRING,
            KEY_TMDB_LANGUAGE to SettingType.STRING,
            KEY_TMDB_LANGUAGE_CHOSEN to SettingType.BOOLEAN,
            KEY_RATINGS_COUNTRY to SettingType.STRING,
            KEY_TMDB_HOST to SettingType.STRING,
            KEY_SECURE_DNS to SettingType.BOOLEAN,
            KEY_PREFER_LOCAL_ARTWORK to SettingType.BOOLEAN,
            KEY_SCAN_DEVICE_STORAGE to SettingType.BOOLEAN,
            KEY_LAYOUT_MODE to SettingType.STRING,
            KEY_THEME_MODE to SettingType.STRING,
            KEY_HARDWARE_DECODING to SettingType.STRING,
            KEY_DEFAULT_ASPECT to SettingType.STRING,
            KEY_RESUME_PLAYBACK to SettingType.BOOLEAN,
            KEY_AUTO_LOAD_SUBTITLES to SettingType.BOOLEAN,
            KEY_SUBTITLE_ENCODING to SettingType.STRING,
            KEY_PREFERRED_AUDIO_LANGUAGE to SettingType.STRING,
            KEY_PREFERRED_SUBTITLE_LANGUAGE to SettingType.STRING,
            KEY_SEEK_STEP_SECONDS to SettingType.INT,
            KEY_AUTO_PLAY_NEXT to SettingType.BOOLEAN,
            KEY_BACKGROUND_AUDIO to SettingType.BOOLEAN,
            KEY_OPENSUBTITLES_API_KEY to SettingType.STRING,
            KEY_OPENSUBTITLES_USERNAME to SettingType.STRING,
            KEY_OPENSUBTITLES_PASSWORD to SettingType.STRING,
            KEY_SUBTITLE_LANGUAGES to SettingType.STRING,
            KEY_AUTO_DOWNLOAD_SUBTITLES to SettingType.BOOLEAN,
            KEY_FETCH_MISSING_SUBTITLES to SettingType.BOOLEAN,
            KEY_GLASS_TINT to SettingType.FLOAT,
            KEY_CROSSFADE_SECONDS to SettingType.INT,
            KEY_MIN_SONG_SECONDS to SettingType.INT,
            KEY_MUSIC_AUTOPLAY to SettingType.BOOLEAN,
            KEY_AUTOPLAY_ALBUMS to SettingType.BOOLEAN,
            KEY_SOUND_CHECK to SettingType.BOOLEAN,
            KEY_EQUALIZER_PRESET to SettingType.STRING,
            KEY_EQUALIZER_BANDS to SettingType.STRING,
            KEY_NIGHT_MODE to SettingType.BOOLEAN,
            KEY_SUBTITLE_SIZE to SettingType.INT,
            KEY_SUBTITLE_BACKGROUND to SettingType.BOOLEAN,
            KEY_SUBTITLE_COLOR to SettingType.INT,
            KEY_SUBTITLE_BOLD to SettingType.BOOLEAN,
            KEY_CAPTIONS_WHEN_MUTED to SettingType.BOOLEAN,
            KEY_WAKE_ON_LAN_MAC to SettingType.STRING,
            KEY_SCAN_EVERY_HOURS to SettingType.INT,
            KEY_NEW_EPISODE_ALERTS to SettingType.BOOLEAN,
            KEY_SHOW_STREAM_STATS to SettingType.BOOLEAN,
            KEY_NETWORK_BUFFER_MS to SettingType.INT,
            KEY_NETWORK_WIFI_ONLY to SettingType.BOOLEAN,
            KEY_SUBTITLE_MARGIN to SettingType.INT,
            KEY_HAPTICS to SettingType.BOOLEAN,
            KEY_PIP_ON_LEAVE to SettingType.BOOLEAN,
            KEY_REQUIRE_FINGERPRINT to SettingType.BOOLEAN,
            KEY_HERO_STYLE to SettingType.STRING,
            KEY_LIBRARY_LAYOUT to SettingType.STRING,
            KEY_POSTER_COLUMNS to SettingType.STRING,
            KEY_DETAILS_HEADER_STYLE to SettingType.STRING,
            KEY_SUBTITLE_FONT to SettingType.STRING,
            KEY_VIDEO_ALONE_ON_TV to SettingType.BOOLEAN,
            KEY_SUBTITLE_OUTLINE to SettingType.INT,
            KEY_FORCED_SUBTITLES_ONLY to SettingType.BOOLEAN,
            KEY_DEINTERLACE to SettingType.INT,
            KEY_DOUBLE_TAP_ZONE to SettingType.INT,
            KEY_HIDDEN_PLAYER_BUTTONS to SettingType.STRING,
            KEY_HOME_ROW_ORDER to SettingType.STRING,
            KEY_HOME_HIDDEN_ROWS to SettingType.STRING,
            KEY_ONLINE_LYRICS to SettingType.BOOLEAN,
            KEY_ONLINE_MUSIC_ART to SettingType.BOOLEAN,
            KEY_START_TAB to SettingType.STRING,
            KEY_SPOILER_SAFE to SettingType.BOOLEAN,
            KEY_RESUME_ON_HEADPHONES to SettingType.BOOLEAN,
            KEY_HIDDEN_FOLDERS to SettingType.STRING,
            KEY_SOURCE_DOTS to SettingType.BOOLEAN,
            KEY_FAVORITE_ALBUMS to SettingType.STRING,
            KEY_FAVORITE_ARTISTS to SettingType.STRING,
            KEY_HIDDEN_MUSIC_FOLDERS to SettingType.STRING,
            KEY_LYRICS_SHIFTS to SettingType.STRING,
            KEY_RADIO_STATIONS to SettingType.STRING,
            KEY_PODCASTS to SettingType.STRING,
        )

        /**
         * Whether the stored TMDB language is the user's pick. Settings saved before the flag
         * existed always stored a language; the library's metadata is in it, so it is kept.
         */
        fun readLanguageChosen(prefs: SharedPreferences): Boolean =
            if (prefs.contains(KEY_TMDB_LANGUAGE_CHOSEN)) {
                prefs.boolean(KEY_TMDB_LANGUAGE_CHOSEN, false)
            } else {
                !prefs.string(KEY_TMDB_LANGUAGE).isNullOrBlank()
            }

        /** The TMDB tag for the device's languages, most preferred first ("hi-IN", "en-GB", else "en-US"). */
        fun deviceTmdbLanguage(): String {
            val locales = LocaleList.getDefault()
            return TmdbLanguages.forLocales((0 until locales.size()).mapNotNull { locales.get(it) })
        }

        fun read(prefs: SharedPreferences, languageChosen: Boolean, deviceLanguage: String): Settings {
            val defaults = Settings()
            val storedLanguage = prefs.string(KEY_TMDB_LANGUAGE)?.takeIf { it.isNotBlank() }
            return Settings(
                tmdbApiKey = prefs.string(KEY_TMDB_API_KEY) ?: defaults.tmdbApiKey,
                tmdbLanguage = storedLanguage?.takeIf { languageChosen } ?: deviceLanguage,
                ratingsCountry = prefs.string(KEY_RATINGS_COUNTRY) ?: defaults.ratingsCountry,
                tmdbHost = enumOrDefault(prefs.string(KEY_TMDB_HOST), defaults.tmdbHost),
                secureDns = prefs.boolean(KEY_SECURE_DNS, defaults.secureDns),
                preferLocalArtwork = prefs.boolean(KEY_PREFER_LOCAL_ARTWORK, defaults.preferLocalArtwork),
                scanDeviceStorage = prefs.boolean(KEY_SCAN_DEVICE_STORAGE, defaults.scanDeviceStorage),
                layoutMode = enumOrDefault(prefs.string(KEY_LAYOUT_MODE), defaults.layoutMode),
                themeMode = enumOrDefault(prefs.string(KEY_THEME_MODE), defaults.themeMode),
                hardwareDecoding = enumOrDefault(prefs.string(KEY_HARDWARE_DECODING), defaults.hardwareDecoding),
                defaultAspect = enumOrDefault(prefs.string(KEY_DEFAULT_ASPECT), defaults.defaultAspect),
                resumePlayback = prefs.boolean(KEY_RESUME_PLAYBACK, defaults.resumePlayback),
                autoLoadSubtitles = prefs.boolean(KEY_AUTO_LOAD_SUBTITLES, defaults.autoLoadSubtitles),
                subtitleEncoding = prefs.string(KEY_SUBTITLE_ENCODING) ?: defaults.subtitleEncoding,
                preferredAudioLanguage = prefs.string(KEY_PREFERRED_AUDIO_LANGUAGE)
                    ?: defaults.preferredAudioLanguage,
                preferredSubtitleLanguage = prefs.string(KEY_PREFERRED_SUBTITLE_LANGUAGE)
                    ?: defaults.preferredSubtitleLanguage,
                seekStepSeconds = prefs.int(KEY_SEEK_STEP_SECONDS, defaults.seekStepSeconds),
                autoPlayNext = prefs.boolean(KEY_AUTO_PLAY_NEXT, defaults.autoPlayNext),
                backgroundAudio = prefs.boolean(KEY_BACKGROUND_AUDIO, defaults.backgroundAudio),
                opensubtitlesApiKey = prefs.string(KEY_OPENSUBTITLES_API_KEY) ?: defaults.opensubtitlesApiKey,
                opensubtitlesUsername = prefs.string(KEY_OPENSUBTITLES_USERNAME) ?: defaults.opensubtitlesUsername,
                opensubtitlesPassword = prefs.string(KEY_OPENSUBTITLES_PASSWORD) ?: defaults.opensubtitlesPassword,
                subtitleLanguages = prefs.string(KEY_SUBTITLE_LANGUAGES) ?: defaults.subtitleLanguages,
                autoDownloadSubtitles = prefs.boolean(KEY_AUTO_DOWNLOAD_SUBTITLES, defaults.autoDownloadSubtitles),
                fetchMissingSubtitles = prefs.boolean(KEY_FETCH_MISSING_SUBTITLES, defaults.fetchMissingSubtitles),
                glassTint = prefs.float(KEY_GLASS_TINT, defaults.glassTint).coerceIn(0f, 1f),
                crossfadeSeconds = prefs.int(KEY_CROSSFADE_SECONDS, defaults.crossfadeSeconds).coerceIn(0, 8),
                minSongSeconds = prefs.int(KEY_MIN_SONG_SECONDS, defaults.minSongSeconds).coerceIn(0, 120),
                musicAutoplay = prefs.boolean(KEY_MUSIC_AUTOPLAY, defaults.musicAutoplay),
                autoplayAlbums = prefs.boolean(KEY_AUTOPLAY_ALBUMS, defaults.autoplayAlbums),
                soundCheck = prefs.boolean(KEY_SOUND_CHECK, defaults.soundCheck),
                equalizerPreset = prefs.string(KEY_EQUALIZER_PRESET) ?: defaults.equalizerPreset,
                equalizerBands = prefs.string(KEY_EQUALIZER_BANDS) ?: defaults.equalizerBands,
                nightMode = prefs.boolean(KEY_NIGHT_MODE, defaults.nightMode),
                subtitleSize = prefs.int(KEY_SUBTITLE_SIZE, defaults.subtitleSize).coerceIn(50, 200),
                subtitleBackground = prefs.boolean(KEY_SUBTITLE_BACKGROUND, defaults.subtitleBackground),
                subtitleColor = prefs.int(KEY_SUBTITLE_COLOR, defaults.subtitleColor),
                subtitleBold = prefs.boolean(KEY_SUBTITLE_BOLD, defaults.subtitleBold),
                captionsWhenMuted = prefs.boolean(KEY_CAPTIONS_WHEN_MUTED, defaults.captionsWhenMuted),
                wakeOnLanMac = prefs.string(KEY_WAKE_ON_LAN_MAC) ?: defaults.wakeOnLanMac,
                scanEveryHours = prefs.int(KEY_SCAN_EVERY_HOURS, defaults.scanEveryHours).coerceIn(0, 48),
                newEpisodeAlerts = prefs.boolean(KEY_NEW_EPISODE_ALERTS, defaults.newEpisodeAlerts),
                showStreamStats = prefs.boolean(KEY_SHOW_STREAM_STATS, defaults.showStreamStats),
                networkBufferMs = prefs.int(KEY_NETWORK_BUFFER_MS, defaults.networkBufferMs).coerceIn(500, 30_000),
                networkWifiOnly = prefs.boolean(KEY_NETWORK_WIFI_ONLY, defaults.networkWifiOnly),
                subtitleMargin = prefs.int(KEY_SUBTITLE_MARGIN, defaults.subtitleMargin).coerceIn(0, 300),
                haptics = prefs.boolean(KEY_HAPTICS, defaults.haptics),
                pipOnLeave = prefs.boolean(KEY_PIP_ON_LEAVE, defaults.pipOnLeave),
                videoAloneOnTv = prefs.boolean(KEY_VIDEO_ALONE_ON_TV, defaults.videoAloneOnTv),
                requireFingerprint = prefs.boolean(KEY_REQUIRE_FINGERPRINT, defaults.requireFingerprint),
                heroStyle = enumOrDefault(prefs.string(KEY_HERO_STYLE), defaults.heroStyle),
                libraryLayout = enumOrDefault(prefs.string(KEY_LIBRARY_LAYOUT), defaults.libraryLayout),
                posterColumns = enumOrDefault(prefs.string(KEY_POSTER_COLUMNS), defaults.posterColumns),
                detailsHeaderStyle = enumOrDefault(prefs.string(KEY_DETAILS_HEADER_STYLE), defaults.detailsHeaderStyle),
                subtitleFont = prefs.string(KEY_SUBTITLE_FONT) ?: defaults.subtitleFont,
                ownSubtitleFont = prefs.string(KEY_OWN_SUBTITLE_FONT) ?: defaults.ownSubtitleFont,
                subtitleOutline = prefs.int(KEY_SUBTITLE_OUTLINE, defaults.subtitleOutline).coerceIn(0, 6),
                forcedSubtitlesOnly = prefs.boolean(KEY_FORCED_SUBTITLES_ONLY, defaults.forcedSubtitlesOnly),
                deinterlace = prefs.int(KEY_DEINTERLACE, defaults.deinterlace).coerceIn(-1, 1),
                doubleTapZonePercent = prefs.int(KEY_DOUBLE_TAP_ZONE, defaults.doubleTapZonePercent).coerceIn(20, 50),
                hiddenPlayerButtons = prefs.string(KEY_HIDDEN_PLAYER_BUTTONS) ?: defaults.hiddenPlayerButtons,
                homeRowOrder = prefs.string(KEY_HOME_ROW_ORDER) ?: defaults.homeRowOrder,
                homeHiddenRows = prefs.string(KEY_HOME_HIDDEN_ROWS) ?: defaults.homeHiddenRows,
                onlineLyrics = prefs.boolean(KEY_ONLINE_LYRICS, defaults.onlineLyrics),
                onlineMusicArt = prefs.boolean(KEY_ONLINE_MUSIC_ART, defaults.onlineMusicArt),
                startTab = prefs.string(KEY_START_TAB) ?: defaults.startTab,
                spoilerSafe = prefs.boolean(KEY_SPOILER_SAFE, defaults.spoilerSafe),
                resumeOnHeadphones = prefs.boolean(KEY_RESUME_ON_HEADPHONES, defaults.resumeOnHeadphones),
                hiddenFolders = prefs.string(KEY_HIDDEN_FOLDERS) ?: defaults.hiddenFolders,
                sourceDots = prefs.boolean(KEY_SOURCE_DOTS, defaults.sourceDots),
                favoriteAlbums = prefs.string(KEY_FAVORITE_ALBUMS) ?: defaults.favoriteAlbums,
                favoriteArtists = prefs.string(KEY_FAVORITE_ARTISTS) ?: defaults.favoriteArtists,
                hiddenMusicFolders = prefs.string(KEY_HIDDEN_MUSIC_FOLDERS) ?: defaults.hiddenMusicFolders,
                lyricsShifts = prefs.string(KEY_LYRICS_SHIFTS) ?: defaults.lyricsShifts,
                radioStations = prefs.string(KEY_RADIO_STATIONS) ?: defaults.radioStations,
                podcasts = prefs.string(KEY_PODCASTS) ?: defaults.podcasts,
            )
        }

        inline fun <reified E : Enum<E>> enumOrDefault(name: String?, default: E): E =
            enumValues<E>().firstOrNull { it.name == name } ?: default

        // SharedPreferences casts what it holds to the type asked for: a key of another type throws.
        private fun SharedPreferences.string(key: String): String? =
            try {
                getString(key, null)
            } catch (e: ClassCastException) {
                null
            }

        private fun SharedPreferences.boolean(key: String, default: Boolean): Boolean =
            try {
                getBoolean(key, default)
            } catch (e: ClassCastException) {
                default
            }

        private fun SharedPreferences.int(key: String, default: Int): Int =
            try {
                getInt(key, default)
            } catch (e: ClassCastException) {
                default
            }

        private fun SharedPreferences.float(key: String, default: Float): Float =
            try {
                getFloat(key, default)
            } catch (e: ClassCastException) {
                default
            }
    }
}
