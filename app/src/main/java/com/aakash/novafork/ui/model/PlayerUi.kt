package com.aakash.novafork.ui.model

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap
import com.aakash.novafork.data.AspectMode
import com.aakash.novafork.data.Settings

/** One audio or subtitle track as libVLC reports it. id -1 = "Disable". */
@Immutable
data class TrackUi(val id: Int, val name: String, val selected: Boolean)

/** Transient feedback drawn in the middle of the screen while a gesture runs. */
@Immutable
sealed interface GestureFeedback {
    /** Horizontal drag / double tap: where playback will land and how far that is. */
    data class Seek(val targetMs: Long, val deltaMs: Long, val durationMs: Long) : GestureFeedback
    /** Short label after a button press: "Fit Screen", "1.5×", "Subtitles off". */
    data class Label(val text: String) : GestureFeedback
}

@Immutable
data class UpNextUi(
    val videoId: Long,
    val title: String,
    val subtitle: String?,
    val artwork: Artwork,
    /** Seconds until it starts by itself; null = waits for a tap. */
    val countdownSeconds: Int?,
    /** Its length, for "Ends at 11:32 PM" on the card; null when not known. */
    val durationMs: Long? = null,
)

/** What happens when the playing item ends; next/previous buttons are never affected. */
enum class RepeatMode {
    /** Play on to the next item; stop after the last one. */
    OFF,

    /** After the last item, start again from the first (a single video loops). */
    ALL,

    /** Play the same item again. */
    ONE,
}

/** [PlayerActions.setSleepTimer]'s choice to stop at the end of the video playing. */
const val SLEEP_END_OF_VIDEO = -1

/** The video sleep timer while it runs (see [PlayerActions.setSleepTimer]). */
@Immutable
data class SleepTimerUi(
    /** What was chosen: minutes, or [SLEEP_END_OF_VIDEO]. */
    val choice: Int,
    /** Whole minutes to go, rounded up; null when it waits for the end of the video. */
    val minutesLeft: Int?,
)

/** One library video of the play queue, in play order (shuffled order while shuffle is on). */
@Immutable
data class QueueItemUi(
    val videoId: Long,
    val title: String,
    /** "S1 · E3 · Pilot", "2024 · 4K", folder name … */
    val subtitle: String?,
    val artwork: Artwork,
)

/** A device on the local network the video can be cast to (Chromecast), as libVLC found it. */
/** One version of a .m3u8 stream: "1080p · 5.2 Mbps". */
@Immutable
data class StreamQualityUi(
    val label: String,
    /** Bits a second, which also names it: see [PlayerActions.selectQuality]. */
    val bandwidth: Long,
)

@Immutable
data class CastDeviceUi(
    /** Pass to [PlayerActions.startCasting]; stays the same while the device is on the network. */
    val id: String,
    /** "Living Room TV" */
    val name: String,
)

/** One subtitle OpenSubtitles offers for the playing video. */
@Immutable
data class SubtitleResultUi(
    /** Pass to [PlayerActions.downloadSubtitle]. */
    val id: String,
    /** "English", "Portuguese (Brazil)". */
    val language: String,
    /** The release it was made for ("Dune.2021.1080p.WEBRip.x264-RARBG"); may be blank. */
    val release: String,
    /** Timed for exactly this file (OpenSubtitles knows its movie hash): "Matches this file". */
    val matchesFile: Boolean = false,
    val hearingImpaired: Boolean = false,
    val downloadCount: Int = 0,
    /** Translated by AI or a machine rather than by people. */
    val machineTranslated: Boolean = false,
    /** Already downloaded for this video: picking it again costs no download. */
    val downloaded: Boolean = false,
)

/** One chapter of the playing file, as its container names it ("Chapter 3" when it has no name). */
@Immutable
data class ChapterUi(
    val name: String,
    val startMs: Long,
    /** 0 when the file doesn't say; the next chapter's start (or the end) then ends it. */
    val durationMs: Long,
)

/** A bookmark the person saved inside the playing video. */
@Immutable
data class BookmarkUi(val positionMs: Long, val label: String)

/** The "Download subtitles" list over the player; see [PlayerActions.searchSubtitles]. */
@Immutable
data class SubtitleSearchUi(
    /** Looking for subtitles. */
    val loading: Boolean = false,
    /** Best first. Empty while loading, after an error, or when nothing was found. */
    val results: List<SubtitleResultUi> = emptyList(),
    /** What went wrong ("Download limit reached, resets at 13:03"); results may still be shown. */
    val error: String? = null,
    /** The result being downloaded; the others wait. */
    val downloadingId: String? = null,
    /** The languages searched, for the header ("English, French"). */
    val languages: String = "",
)

@Immutable
data class PlayerUiState(
    val title: String = "",
    /** "S1 · E3 · Pilot", "1080p · nas.local" … */
    val subtitle: String? = null,
    /** The title's synopsis (TMDB), shown over the picture after a while paused. */
    val overview: String? = null,
    /** Played to the end with nothing to follow: it stays on the last frame with Replay (Samsung). */
    val finished: Boolean = false,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    /** A network video's source ("Living Room NAS"), named under the buffering ring. */
    val sourceName: String? = null,
    /**
     * Where a picture of the player that isn't running is (tests, the music session). PlayerController
     * keeps the running position in its own flow, so a tick redraws the times and nothing else.
     */
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val seekable: Boolean = true,
    val audioTracks: List<TrackUi> = emptyList(),
    val subtitleTracks: List<TrackUi> = emptyList(),
    val aspect: AspectMode = AspectMode.BEST_FIT,
    /** 0.25 – 4.0 */
    val rate: Float = 1f,
    val subtitleDelayMs: Long = 0,
    /** The subtitle text size, percent of libVLC's own (Settings.subtitleSize). */
    val subtitleSize: Int = 100,
    /** The sound's delay for the output playing (a Bluetooth device's own), ms; later when positive. */
    val audioDelayMs: Long = 0,
    /** Lock: hides everything but an unlock button and ignores gestures. */
    val locked: Boolean = false,
    val inPictureInPicture: Boolean = false,
    val canEnterPictureInPicture: Boolean = true,
    /** False where the system ignores orientation requests (Android 16+ on screens ≥ 600dp). */
    val canRotate: Boolean = true,
    val feedback: GestureFeedback? = null,
    /** While the seek bar is dragged: the video's frame at that point (files on the phone only). */
    val scrubFrame: ImageBitmap? = null,
    /**
     * The media volume 0–1 while the player's own (iOS-style) volume indicator shows, after a
     * volume key; null while it is hidden. The system's volume panel stays away in the player.
     */
    val volumeHud: Float? = null,
    val upNext: UpNextUi? = null,
    val hasPrevious: Boolean = false,
    val hasNext: Boolean = false,
    val error: String? = null,
    /** Seek step for buttons/double tap, from Settings. */
    val seekStepMs: Long = 10_000,
    /** The share of the screen's width each side's double-tap seek zone takes (Settings). */
    val doubleTapZone: Float = 1f / 3f,
    /** Player buttons hidden in Preferences (PlayerButton keys). */
    val hiddenButtons: Set<String> = emptySet(),
    /** Current volume/brightness 0–1 (for the gesture overlay start value). */
    val volume: Float = 0.5f,
    val brightness: Float = 0.5f,
    /** The queue plays in a shuffled order ([queue] is listed in that order). */
    val shuffle: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    /**
     * The library videos queued, in play order, the playing one included. Empty for a link that
     * isn't in the library; one item for a single video (next/previous then follow the episodes).
     */
    val queue: List<QueueItemUi> = emptyList(),
    /** Index of the playing item in [queue]; 0 while [queue] is empty. */
    val queueIndex: Int = 0,
    /** The versions a .m3u8 stream comes in, best first; empty when there is no choice. */
    val qualities: List<StreamQualityUi> = emptyList(),
    /** The [StreamQualityUi.bandwidth] picked; null = automatic, by the connection's speed. */
    val quality: Long? = null,
    /** Cast devices on the local network; looked for while the player is shown or casting. */
    val castDevices: List<CastDeviceUi> = emptyList(),
    /**
     * Name of the device the video plays on; null = it plays here. While set, the screen shows
     * a casting placeholder instead of the video surface (nothing is drawn there).
     */
    val castingTo: String? = null,
    /** The subtitle download list while it is open; null = closed. */
    val subtitleSearch: SubtitleSearchUi? = null,
    /** The file's chapters in order; empty when it has none (most files). */
    val chapters: List<ChapterUi> = emptyList(),
    /** A file:// or content:// URI to grab chapter pictures from (files on the phone only, like [scrubFrame]); null = none. */
    val chapterFrameSource: String? = null,
    /** Night mode (Settings.nightMode): voices lifted, booms softened. */
    val nightMode: Boolean = false,
    /** The equaliser is on (a preset or the person's own bands). */
    val equalizerOn: Boolean = false,
    /** The sleep timer while it runs; null = off. */
    val sleepTimer: SleepTimerUi? = null,
    /** The playing video's bookmarks, earliest first. */
    val bookmarks: List<BookmarkUi> = emptyList(),
    /** Where the last jumps in this video started, newest first (at most five). */
    val leftPlaces: List<Long> = emptyList(),
    /** 0 to 1: how far the picture has dimmed as the sleep timer ran out; back to 0 on play. */
    val sleepDim: Float = 0f,
    /** "4.2 Mb/s · 0 dropped" while Preferences' Stream stats is on; null otherwise. */
    val streamStats: String? = null,
)

/**
 * Everything the player UI can ask for. Implemented by PlayerController (player package).
 * Calls are cheap and main-thread safe.
 */
interface PlayerActions {
    /** Samsung's Capture: the frame on screen saved as a picture. */
    fun captureFrame() {}

    /** The Cast sheet opened or closed: devices are looked for only while it is open. */
    fun setCastSheetOpen(open: Boolean) {}

    fun togglePlay()
    fun play()
    fun pause()
    fun seekTo(positionMs: Long)
    fun seekBy(deltaMs: Long)

    /** Live preview during a horizontal drag; [commit] = finger lifted. */
    fun scrub(targetMs: Long, commit: Boolean)

    /** Ends a scrub gesture: lets the overlay fade. */
    fun endGesture()

    /** One step louder or quieter (a mouse's wheel), shown by the player's own indicator. */
    fun stepVolume(up: Boolean) {}

    fun selectAudioTrack(id: Int)
    fun selectSubtitleTrack(id: Int)

    /** Opens the system file picker for an external subtitle file. */
    fun pickSubtitleFile()
    fun setSubtitleDelay(delayMs: Long)
    fun setAudioDelay(delayMs: Long) {}

    /** One frame on ([forward]) or back, paused, for a still to capture. */
    fun stepFrame(forward: Boolean) {}

    /** Holding the picture: 2× while [on], back to the chosen speed when let go. */
    fun holdSpeed(on: Boolean) {}

    fun cycleAspect()
    fun setAspect(mode: AspectMode)
    fun setRate(rate: Float)

    fun toggleLock()
    fun rotate()
    fun enterPictureInPicture()

    fun playNext()
    fun playPrevious()
    fun cancelUpNext()

    /** Shuffle on/off. The playing item stays where it is; the rest of the queue is reordered. */
    fun toggleShuffle()

    /** OFF → ALL → ONE → OFF. */
    fun cycleRepeat()

    /** Plays [index] of [PlayerUiState.queue]. */
    fun playQueueItem(index: Int)

    /** Leaves the player screen and keeps the sound playing, with controls in a notification. */
    fun playInBackground()

    /**
     * Plays on [id] of [PlayerUiState.castDevices] from where it is now (libVLC converts what
     * the device can't play). Also switches from one cast device to another.
     */
    fun startCasting(id: String)

    /** Plays on this device again, from where the cast was. */
    fun stopCasting()

    /** Keeps a .m3u8 stream to the version of [bandwidth]; null picks by the connection's speed again. */
    fun selectQuality(bandwidth: Long?) {}

    /** Looks for cast devices again; [PlayerUiState.castDevices] refills within a few seconds. */
    fun scanForCastDevices()

    fun close()

    // Subtitle downloads (OpenSubtitles). Default bodies keep other implementations compiling.

    /**
     * Opens [PlayerUiState.subtitleSearch] and looks for subtitles for the playing video (its
     * library details, and the file's movie hash when it is on this device). Also "try again".
     */
    fun searchSubtitles() {}

    /** Downloads [id] of [SubtitleSearchUi.results], turns it on and closes the list. */
    fun downloadSubtitle(id: String) {}

    /** Closes the list; a download already running still finishes and turns its subtitle on. */
    fun dismissSubtitleSearch() {}

    // Sound and sleep. Default bodies keep other implementations compiling.

    /** Night mode on or off; it stays so for every video (Settings.nightMode). */
    fun toggleNightMode() {}

    /** Changes the app's settings from the player (the equaliser sheet). */
    fun updateSettings(transform: (Settings) -> Settings) {}

    /**
     * The sleep timer: in [minutes] the picture dims and the sound fades, then the video pauses;
     * [SLEEP_END_OF_VIDEO] pauses at the end of this video instead of going on; 0 turns it off.
     */
    fun setSleepTimer(minutes: Int) {}

    // Bookmarks and subtitle size. Default bodies keep other implementations compiling.

    /** Saves the current position as a bookmark of this video ([PlayerUiState.bookmarks]). */
    fun addBookmark() {}

    /** Deletes the bookmark at [positionMs]. */
    fun removeBookmark(positionMs: Long) {}

    /** The subtitle text size, percent (50 to 200), changed live and kept as the app's setting. */
    fun setSubtitleSize(percent: Int) {}
}

open class NoOpPlayerActions : PlayerActions {
    override fun togglePlay() {}
    override fun play() {}
    override fun pause() {}
    override fun seekTo(positionMs: Long) {}
    override fun seekBy(deltaMs: Long) {}
    override fun scrub(targetMs: Long, commit: Boolean) {}
    override fun endGesture() {}
    override fun selectAudioTrack(id: Int) {}
    override fun selectSubtitleTrack(id: Int) {}
    override fun pickSubtitleFile() {}
    override fun setSubtitleDelay(delayMs: Long) {}
    override fun cycleAspect() {}
    override fun setAspect(mode: AspectMode) {}
    override fun setRate(rate: Float) {}
    override fun toggleLock() {}
    override fun rotate() {}
    override fun enterPictureInPicture() {}
    override fun playNext() {}
    override fun playPrevious() {}
    override fun cancelUpNext() {}
    override fun toggleShuffle() {}
    override fun cycleRepeat() {}
    override fun playQueueItem(index: Int) {}
    override fun playInBackground() {}
    override fun startCasting(id: String) {}
    override fun stopCasting() {}
    override fun scanForCastDevices() {}
    override fun close() {}
    override fun searchSubtitles() {}
    override fun downloadSubtitle(id: String) {}
    override fun dismissSubtitleSearch() {}
}

/** The player buttons Preferences › Player can hide, by key, with the name its tick box shows. */
enum class PlayerButton(val key: String, val label: String) {
    POPUP("popup", "Pop-Up Play"),
    ROTATE("rotate", "Rotate"),
    LOCK("lock", "Lock Screen"),
    REPEAT("repeat", "Repeat"),
    EQUALIZER("equalizer", "Equaliser"),
    NIGHT("night", "Night Mode"),
    SLEEP("sleep", "Sleep Timer"),
    CAST("cast", "Cast"),
    BOOKMARKS("bookmarks", "Bookmarks"),
    BACKGROUND("background", "Play in Background"),
    CAPTURE("capture", "Capture"),
}
