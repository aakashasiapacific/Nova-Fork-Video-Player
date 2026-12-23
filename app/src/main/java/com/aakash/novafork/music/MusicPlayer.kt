package com.aakash.novafork.music

import android.content.Context
import android.media.AudioAttributes
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import com.aakash.novafork.core.audio.LyricPauses
import com.aakash.novafork.core.audio.Lyrics
import com.aakash.novafork.core.audio.MusicKeys
import com.aakash.novafork.data.Settings
import com.aakash.novafork.data.db.SongEntity
import com.aakash.novafork.data.music.MusicLibrary
import com.aakash.novafork.data.music.MusicPicks
import com.aakash.novafork.data.music.MusicRepository
import com.aakash.novafork.data.music.OnlineLyrics
import com.aakash.novafork.data.music.SimilarSongs
import com.aakash.novafork.data.music.WebAudio
import com.aakash.novafork.player.AudioEffects
import com.aakash.novafork.player.OpenedMedia
import com.aakash.novafork.player.PlayQueue
import com.aakash.novafork.player.PlaybackAudio
import com.aakash.novafork.player.SilentRuns
import com.aakash.novafork.player.VlcEngine
import com.aakash.novafork.player.closeQuietly
import com.aakash.novafork.ui.model.RepeatMode
import java.io.FileNotFoundException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.interfaces.IMedia

/** The song playing (or paused), as the Audio tab and the notification show it. */
data class NowPlaying(
    val songId: Long,
    val title: String,
    val artist: String,
    val album: String?,
    /** Cover file or embedded picture (see [MusicLibrary.artUri]). */
    val artUri: String,
)

/** When the sleep timer stops the music (owner): at a time, or when the playing song ends. */
sealed interface SleepTimer {
    companion object {
        /** How long the music takes to fade out at the end. */
        const val SLEEP_FADE_MS = 6_000L
    }

    /** [endsAt] on the elapsed-realtime clock; [minutes] as it was set. */
    data class At(val endsAt: Long, val minutes: Int) : SleepTimer {
        /** The last seconds, in which the song fades out. */
        fun isFading(now: Long): Boolean = endsAt - now <= SLEEP_FADE_MS
    }

    data object EndOfSong : SleepTimer

    /** Stops once the album playing ends (the next song is from another album, or none). */
    data object EndOfAlbum : SleepTimer
}

data class MusicPlayerState(
    /** A queue is open (its first song may still be loading); false once closed. */
    val active: Boolean = false,
    /** Null while nothing is queued, and while the first song loads. */
    val nowPlaying: NowPlaying? = null,
    /** Set while the sleep timer runs. */
    val sleep: SleepTimer? = null,
    val isPlaying: Boolean = false,
    /**
     * The user wants sound: set by play, cleared only by pause, close, a permanent loss of audio
     * focus and the end of the queue. Unlike [isPlaying] it stays on between songs and while a
     * failed song is skipped, so the service keeps its foreground through them.
     */
    val playRequested: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val shuffle: Boolean = false,
    val repeat: RepeatMode = RepeatMode.OFF,
    val hasNext: Boolean = false,
    val hasPrevious: Boolean = false,
    /** Position in the play order and the queue's size, for "3 of 12". */
    val queueIndex: Int = 0,
    val queueSize: Int = 0,
    /** Why the current song doesn't play; null while it does. */
    val error: String? = null,
    /** The song's .lrc lyrics, once loaded; null when it has none. */
    val lyrics: Lyrics? = null,
    /** The owner's own timing for these lyrics, in ms (later when positive); already in [lyrics]. */
    val lyricsShiftMs: Long = 0,
    /**
     * The queue came back after the app was closed (cleared from recents) and hasn't played
     * since: paused at its song and position, shown only on the Audio tab.
     */
    val restored: Boolean = false,
    /** The songs queued after this one, in play order (the first [UP_NEXT_LIMIT]); Now Playing's queue. */
    val upNext: List<Long> = emptyList(),
    /** Where in [upNext] the songs Autoplay added begin (they sit under an "Autoplay" heading); -1 for none. */
    val autoplayFrom: Int = -1,
)

/**
 * Plays songs from the music library, one queue at a time, on its own libVLC player (the video
 * player has another). It lives as long as the process (see AppGraph); [MusicService] keeps the
 * process in the foreground with a notification while it plays. Video and music take audio focus
 * from each other, so starting one pauses the other. With a crossfade set, the next song starts
 * on a second player before this one ends and the two fade into each other; without one, the
 * next song is opened ahead so it follows with no gap. Main thread only.
 */
class MusicPlayer(
    context: Context,
    private val music: MusicRepository,
    private val scope: CoroutineScope,
    /** The settings as they are now: the crossfade's length and the equaliser. */
    private val settings: () -> Settings = { Settings() },
) {
    private val appContext = context.applicationContext
    private val _state = MutableStateFlow(MusicPlayerState())
    val state: StateFlow<MusicPlayerState> = _state.asStateFlow()

    /** Each queued song's artist, for smart shuffle (see [PlayQueue.groupOf]). */
    private val artistOf = HashMap<Long, String>()
    /** Each queued song's album, so an album played in order is never crossfaded (gapless albums). */
    private val albumOf = HashMap<Long, String>()
    private val queue = PlayQueue().also { it.groupOf = { id -> artistOf[id] } }

    /** The songs Autoplay added to this queue (Apple Music's infinity button), so Up Next can set them apart. */
    private val autoplayIds = HashSet<Long>()

    /** Autoplay choosing songs for the end of this song; set once per song, so it looks once. */
    private var autoplayJob: Job? = null
    private var mediaPlayer: MediaPlayer? = null
    private var descriptor: ParcelFileDescriptor? = null
    private var loadJob: Job? = null
    private var lyricsJob: Job? = null
    private var skipJob: Job? = null

    /** Sound Check's tag reader, and the volume (percent) the playing song's tag sets; 100 when off or untagged. */
    private val soundCheck = SoundCheck(appContext)
    private var songVolume = FULL_VOLUME

    private val silentRuns = SilentRuns()

    /** The current song played to its end; play() opens it again. */
    private var ended = false

    /** Where a restored song resumes once it plays (0 = from the start). */
    private var pendingSeekMs = 0L
    private var lastSavedAt = 0L
    private val resumePrefs = appContext.getSharedPreferences(RESUME_PREFS, Context.MODE_PRIVATE)
    private var pausedByFocusLoss = false
    private var durationSaved = false

    /** The next song, opened ahead of its turn so it starts with no gap (no crossfade set). */
    private var preloaded: Pair<Long, OpenedMedia>? = null
    private var preloadJob: Job? = null

    /** The song fading in over this one (a crossfade), on its own player until it takes over. */
    private class Incoming(val position: Int, val song: SongEntity, val player: MediaPlayer, val descriptor: ParcelFileDescriptor?, val volume: Int)

    private var incoming: Incoming? = null

    /** Stops and releases finished players one after another, off the main thread ([letGo]). */
    private val releaser = Executors.newSingleThreadExecutor { task -> Thread(task, "music-release") }

    /** The crossfade into the next song; set from its start until the song changes, so it runs once. */
    private var crossfadeJob: Job? = null

    private val eventListener = object : MediaPlayer.EventListener {
        override fun onEvent(event: MediaPlayer.Event) = this@MusicPlayer.onEvent(event)
    }

    private val audio = PlaybackAudio(
        appContext,
        object : PlaybackAudio.Listener {
            override fun onFocusLost(transient: Boolean) {
                // Something else plays for good (a video): headphones coming back are for that.
                if (!transient) pausedByUnplugAt = 0L
                // Loading, or about to skip a song that failed, is as good as playing: what starts
                // later must not play over the call.
                if (mediaPlayer?.isPlaying != true && !_state.value.playRequested) return
                pausedByFocusLoss = transient
                if (!transient) {
                    skipJob?.cancel()
                    _state.update { it.copy(playRequested = false) }
                }
                // With a crossfade under way the song coming in goes too, or it would play on alone.
                silence()
            }

            override fun onFocusRegained() {
                if (!pausedByFocusLoss) return
                pausedByFocusLoss = false
                // Still loading, or about to skip a song that failed: that goes on by itself.
                if (loading || skipJob?.isActive == true) return
                mediaPlayer?.play()
            }

            override fun onDuck(ducked: Boolean) {
                mediaPlayer?.setVolume(if (ducked) DUCKED_VOLUME * songVolume / FULL_VOLUME else songVolume)
            }

            override fun onBecomingNoisy() {
                // Android also says so to an app that is paused but still holds audio focus.
                val wasPlaying = mediaPlayer?.isPlaying == true
                pause()
                if (wasPlaying) pausedByUnplugAt = SystemClock.elapsedRealtime()
            }
        },
        contentType = AudioAttributes.CONTENT_TYPE_MUSIC,
    )

    /** When headphones going away paused the music; 0 = they didn't. */
    private var pausedByUnplugAt = 0L

    /**
     * Preferences › Player › Music › Resume on Headphones: Bluetooth headphones (or a wired pair)
     * coming back within half an hour of being taken away carry on the music they paused.
     */
    private val headphonesBack = object : android.media.AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out android.media.AudioDeviceInfo>) {
            val headphones = added.any {
                it.isSink && it.type in HEADPHONE_TYPES
            }
            val pausedAt = pausedByUnplugAt
            if (!headphones || pausedAt == 0L || !settings().resumeOnHeadphones) return
            pausedByUnplugAt = 0L
            if (SystemClock.elapsedRealtime() - pausedAt <= RESUME_WINDOW_MS && !_state.value.isPlaying && _state.value.active) play()
        }
    }

    init {
        try {
            (appContext.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager)
                .registerAudioDeviceCallback(headphonesBack, android.os.Handler(android.os.Looper.getMainLooper()))
        } catch (e: Exception) {
            // No callback: headphones simply don't resume the music.
        }
    }

    val hasContent: Boolean get() = _state.value.active

    /** Reads the queue kept from last time. */
    private var restoreJob: Job = scope.launch { restore() }

    /** The queue kept from last time is still being read: what is asked for now waits for it ([awaitRestored]). */
    val restoring: Boolean get() = restoreJob.isActive

    suspend fun awaitRestored() = restoreJob.join()

    init {
        // The equaliser follows the setting as it changes, on whichever player is current.
        AudioEffects.follow(appContext, scope) { mediaPlayer }
    }

    /** Brings back the queue saved when the app was last closed, paused (see [MusicPlayerState.restored]). */
    private suspend fun restore() {
        if (_state.value.active) return
        val ids = resumePrefs.getString(KEY_QUEUE, null)?.split(',')?.mapNotNull { it.toLongOrNull() }.orEmpty()
        if (ids.isEmpty()) return
        val position = resumePrefs.getInt(KEY_POSITION, 0).coerceIn(0, ids.lastIndex)
        val song = try {
            music.song(ids[position])
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't restore the queue", e)
            null
        } ?: return
        if (_state.value.active) return
        autoplayIds.clear()
        queue.set(ids, position, shuffle = false)
        pendingSeekMs = resumePrefs.getLong(KEY_POSITION_MS, 0L).coerceAtLeast(0L)
        val repeat = resumePrefs.getString(KEY_REPEAT, null)?.let { runCatching { RepeatMode.valueOf(it) }.getOrNull() } ?: RepeatMode.OFF
        _state.value = MusicPlayerState(
            active = true,
            nowPlaying = nowPlaying(song),
            positionMs = pendingSeekMs,
            durationMs = song.durationMs ?: 0,
            repeat = repeat,
            restored = true,
        ).withQueue()
        loadLyrics(song)
        learnAlbums(ids)
    }

    /** The albums and artists of queued [ids] that came without them (End of Album, gapless albums and smart shuffle need them). */
    private fun learnAlbums(ids: List<Long>) {
        val unknown = ids.filter { it !in albumOf }
        if (unknown.isEmpty()) return
        scope.launch {
            runCatchingLogged {
                for (song in music.songs(unknown)) {
                    albumOf[song.id] = song.albumKey
                    artistOf[song.id] = song.artistKey
                }
            }
        }
    }

    /** [song]'s own .lrc lyrics, else LRCLIB's when that setting is on; shown if it is still the song by then. */
    private fun loadLyrics(song: SongEntity) {
        lyricsJob?.cancel()
        rawLyrics = null
        if (WebAudio.isWeb(song.id)) return
        lyricsJob = scope.launch {
            val lyrics = music.lyrics(song) ?: if (settings().onlineLyrics) OnlineLyrics.lyrics(appContext, song) else null
            val marked = lyrics?.let { withContext(Dispatchers.Default) { LyricPauses.mark(it) } }
            if (_state.value.nowPlaying?.songId != song.id) return@launch
            rawLyrics = marked
            showLyrics(MusicPicks.lyricsShift(settings().lyricsShifts, song))
        }
    }

    /** The playing song's lyrics as they are timed, before the owner's own shift. */
    private var rawLyrics: Lyrics? = null

    /** Shows the playing song's lyrics [shiftMs] later (sooner when negative). */
    fun showLyrics(shiftMs: Long) {
        val shifted = rawLyrics?.let { LyricPauses.shift(it, shiftMs) }
        _state.update { it.copy(lyrics = shifted, lyricsShiftMs = shiftMs) }
    }

    /** Remembers the queue, song and position for after the app is closed. */
    private fun saveResume() {
        val state = _state.value
        if (!state.active || queue.isEmpty) {
            forgetQueue()
            return
        }
        lastSavedAt = System.currentTimeMillis()
        resumePrefs.edit()
            .putString(KEY_QUEUE, queue.playOrder.joinToString(","))
            .putInt(KEY_POSITION, queue.position)
            .putLong(KEY_POSITION_MS, state.positionMs)
            .putString(KEY_REPEAT, state.repeat.name)
            .apply()
    }

    /** Forgets the saved queue, never the places kept in long files ([LONG_AUDIO_KEY]). */
    private fun forgetQueue() {
        resumePrefs.edit().remove(KEY_QUEUE).remove(KEY_POSITION).remove(KEY_POSITION_MS).remove(KEY_REPEAT).apply()
    }

    /**
     * Plays [songIds] (in library order) starting with [startIndex]; with [shuffle] the rest
     * follow in random order. Replaces what was queued.
     */
    fun playSongs(
        songIds: List<Long>,
        startIndex: Int = 0,
        shuffle: Boolean = false,
        artists: Map<Long, String> = emptyMap(),
        albums: Map<Long, String> = emptyMap(),
    ) {
        artistOf.putAll(artists)
        albumOf.putAll(albums)
        if (songIds.isEmpty()) return
        autoplayIds.clear()
        queue.set(songIds, startIndex, shuffle)
        silentRuns.reset()
        learnAlbums(songIds)
        pendingSeekMs = 0L
        catchUpSleepTimer()
        _state.update { it.copy(active = true, isBuffering = true, playRequested = true, shuffle = shuffle, restored = false) }
        MusicService.start(appContext)
        startCurrent()
    }

    fun play() {
        if (!hasContent) return
        pausedByUnplugAt = 0L
        catchUpSleepTimer()
        if (loading) {
            // Paused while the song was loading, and now played after all: it starts once loaded.
            holdNextStart = false
            pausedByFocusLoss = false
            _state.update { it.copy(playRequested = true) }
            MusicService.start(appContext)
            return
        }
        if (_state.value.nowPlaying == null) return
        _state.update { it.copy(playRequested = true, restored = false) }
        // The service may have stopped while paused (Android ends idle ones); this brings back
        // its notification and media session.
        MusicService.start(appContext)
        val player = mediaPlayer
        if (ended || player == null || !player.hasMedia() || _state.value.error != null) {
            startCurrent()
            return
        }
        pausedByFocusLoss = false
        audio.requestFocus()
        audio.registerNoisyReceiver()
        player.volume = songVolume
        player.play()
    }

    fun pause() {
        pausedByFocusLoss = false
        pausedByUnplugAt = 0L
        // A song that failed is no longer skipped, and one still loading waits (see startCurrent).
        skipJob?.cancel()
        _state.update { it.copy(playRequested = false) }
        silence()
        saveResume()
    }

    /**
     * Pauses the sound. A crossfade under way is dropped: the song playing now plays on alone when
     * resumed. A volume turned down by a fade comes back only once libVLC says it has paused, so the
     * end of the sleep timer's fade is never followed by a blip at full volume.
     */
    private fun silence() {
        dropIncoming()
        val player = mediaPlayer ?: return
        if (player.isPlaying) player.pause() else player.volume = songVolume
    }

    fun togglePlay() {
        val state = _state.value
        if (state.isPlaying || (loading && state.playRequested)) pause() else play()
    }

    /** The current song is being opened; nothing of it plays yet. */
    private val loading: Boolean get() = loadJob?.isActive == true

    private var sleepJob: Job? = null

    /** The next song to load waits, paused, instead of playing (the sleep timer ran out with a song). */
    private var holdNextStart = false

    /**
     * The sleep timer: the music fades out and pauses [minutes] from now, or at the end of the
     * playing song when [minutes] is negative; 0 turns it off.
     */
    fun setSleepTimer(minutes: Int) {
        sleepJob?.cancel()
        cancelCrossfade()
        mediaPlayer?.volume = songVolume
        when {
            minutes == 0 -> _state.update { it.copy(sleep = null) }
            minutes == SLEEP_END_OF_ALBUM -> _state.update { it.copy(sleep = SleepTimer.EndOfAlbum) }
            minutes < 0 -> _state.update { it.copy(sleep = SleepTimer.EndOfSong) }
            else -> {
                val length = minutes * 60_000L
                _state.update { it.copy(sleep = SleepTimer.At(SystemClock.elapsedRealtime() + length, minutes)) }
                sleepIn(length)
            }
        }
    }

    private fun sleepIn(leftMs: Long) {
        sleepJob?.cancel()
        sleepJob = scope.launch {
            delay((leftMs - SleepTimer.SLEEP_FADE_MS).coerceAtLeast(0L))
            fallAsleep()
        }
    }

    /**
     * The music is about to play after a pause, in which the phone may have slept, and the timer's
     * wait with it: it waits only for what is left by the clock, and is over if its time has passed
     * (else last night's timer would stop the music this morning).
     */
    private fun catchUpSleepTimer() {
        val sleep = _state.value.sleep as? SleepTimer.At ?: return
        if (_state.value.playRequested) return
        val leftMs = sleep.endsAt - SystemClock.elapsedRealtime()
        if (leftMs > 0L) sleepIn(leftMs) else setSleepTimer(0)
    }

    /** The timer is up: the music fades out over a few seconds, then pauses. */
    private suspend fun fallAsleep() {
        cancelCrossfade()
        val player = mediaPlayer
        if (player != null && _state.value.isPlaying) {
            for (step in SLEEP_FADE_STEPS downTo 0) {
                player.volume = songVolume * step / SLEEP_FADE_STEPS
                delay(SleepTimer.SLEEP_FADE_MS / SLEEP_FADE_STEPS)
            }
        }
        pause()
        _state.update { it.copy(sleep = null) }
    }

    /** The next song; at the end of the queue only with repeat on. */
    fun next() {
        val position = queue.nextPosition(wrap = _state.value.repeat != RepeatMode.OFF) ?: return
        moveByHand(position)
    }

    /** Back to the start of the song after its first seconds, else the song before. */
    fun previous() {
        val state = _state.value
        if (state.positionMs > RESTART_AFTER_MS && !ended) {
            seekTo(0)
            return
        }
        val position = queue.previousPosition(wrap = state.repeat == RepeatMode.ALL)
        if (position == null) seekTo(0) else moveByHand(position)
    }

    /**
     * Apple Music's Play Next ([next]) and Play Last: queues [songIds] after the playing song or
     * after the whole queue. With nothing queued they simply play.
     */
    fun enqueue(songIds: List<Long>, next: Boolean) {
        if (songIds.isEmpty()) return
        if (!hasContent || queue.isEmpty) {
            playSongs(songIds)
            return
        }
        // What comes next may have changed: a crossfade or a song opened ahead starts again.
        cancelCrossfade()
        dropPreloaded()
        // Autoplay's songs stay last: what the person queues goes before them, and Autoplay
        // chooses again at the end.
        val upcoming = queue.upNext(Int.MAX_VALUE).filter { it in autoplayIds }.toSet()
        if (upcoming.isNotEmpty()) {
            queue.remove(upcoming)
            autoplayIds.removeAll(upcoming)
        }
        queue.insert(songIds, next)
        learnAlbums(songIds)
        _state.update { it.withQueue() }
        saveResume()
    }

    /** Up Next reordered: the song [from] places after this one goes to [to] places after it. */
    fun moveUpNext(from: Int, to: Int) {
        cancelCrossfade()
        dropPreloaded()
        queue.move(queue.position + from, queue.position + to)
        _state.update { it.withQueue() }
        saveResume()
    }

    /** Apple Music's Clear Up Next: the songs queued after the playing one go; it keeps playing. */
    fun clearUpNext() {
        if (queue.upNext(1).isEmpty()) return
        cancelCrossfade()
        dropPreloaded()
        autoplayJob?.cancel()
        autoplayJob = null
        queue.clearUpcoming()
        autoplayIds.clear()
        _state.update { it.withQueue() }
        saveResume()
    }

    /** The playing song and every one queued after it, for Now Playing's Save. */
    fun queuedIds(): List<Long> = listOfNotNull(queue.currentId) + queue.upNext(Int.MAX_VALUE)

    /** The song's name was fixed in the app: shown here, in the notification and on the widget if it is playing. */
    fun onRenamed(songId: Long) {
        if (_state.value.nowPlaying?.songId != songId) return
        scope.launch {
            val song = findSong(songId) ?: return@launch
            _state.update { if (it.nowPlaying?.songId == songId) it.copy(nowPlaying = nowPlaying(song)) else it }
        }
    }

    /** Plays the song at [position] of the play order. */
    fun skipTo(position: Int) {
        if (position in 0 until queue.size) moveByHand(position)
    }

    fun seekTo(positionMs: Long) {
        val target = positionMs.coerceIn(0L, _state.value.durationMs.takeIf { it > 0 } ?: Long.MAX_VALUE)
        val player = mediaPlayer
        if (player == null) {
            // A restored song that hasn't played yet: it starts from there.
            val id = _state.value.nowPlaying?.songId ?: return
            pendingSeekMs = target
            if (target == 0L) resumePrefs.edit().remove(LONG_AUDIO_KEY + id).apply()
            _state.update { it.copy(positionMs = target) }
            saveResume()
            return
        }
        if (!player.isSeekable) return
        // Back from the last seconds: the song coming in goes again; it starts over nearer the end.
        cancelCrossfade()
        player.setTime(target)
        _state.update { it.copy(positionMs = target) }
    }

    fun setShuffle(on: Boolean) {
        cancelCrossfade()
        dropPreloaded()
        queue.setShuffled(on)
        _state.update { it.copy(shuffle = on).withQueue() }
    }

    /** Off → all → one → off, like Apple Music's repeat button. */
    fun cycleRepeat() {
        val next = when (_state.value.repeat) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        }
        _state.update { it.copy(repeat = next).withQueue() }
    }

    /**
     * Stops the player; the notification goes. [forget] drops the queue for good; without it
     * (the app cleared from recents) the queue is kept for the next start, paused.
     */
    fun close(forget: Boolean = true) {
        if (forget) forgetQueue() else saveResume()
        sleepJob?.cancel()
        holdNextStart = false
        cancelCrossfade()
        dropPreloaded()
        loadJob?.cancel()
        lyricsJob?.cancel()
        skipJob?.cancel()
        mediaPlayer?.let { letGo(it, descriptor) }
        mediaPlayer = null
        descriptor = null
        queue.clear()
        autoplayIds.clear()
        autoplayJob?.cancel()
        autoplayJob = null
        audio.release()
        SongPulses.clear()
        ended = false
        _state.value = MusicPlayerState(shuffle = _state.value.shuffle, repeat = _state.value.repeat)
        // Android often keeps the app running after it is cleared from recents: no new start, which
        // would read the queue, comes then.
        if (!forget) restoreJob = scope.launch { restore() }
    }

    /** Another song picked; it plays, also from a pause that the service may not have lasted through (see [play]). */
    private fun moveByHand(position: Int) {
        catchUpSleepTimer()
        if (!_state.value.playRequested) MusicService.start(appContext)
        silentRuns.reset()
        moveTo(position)
    }

    private fun moveTo(position: Int) {
        queue.moveTo(position) ?: return
        pendingSeekMs = 0L
        startCurrent()
    }

    private fun startCurrent() {
        val songId = queue.currentId ?: return close()
        pausedByUnplugAt = 0L
        // From here on it is about this song: a call that comes in while it loads.
        pausedByFocusLoss = false
        cancelCrossfade()
        // Its open may be under way: a media it finishes is still taken below when it is this song.
        preloadJob?.cancel()
        preloadJob = null
        loadJob?.cancel()
        lyricsJob?.cancel()
        skipJob?.cancel()
        ended = false
        silentRuns.onStart()
        durationSaved = false
        autoplayJob = null
        // A new song always starts playing (next/previous while paused too), unless it is paused
        // while it loads.
        _state.update { it.copy(playRequested = true) }
        loadJob = scope.launch {
            val song = try {
                music.song(songId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Library lookup failed", e)
                null
            }
            if (song == null) {
                onFailed(null, "This song is no longer in the library")
                return@launch
            }
            // Audiobooks, podcasts and other long files pick up where they were left (20 minutes or more).
            if (pendingSeekMs == 0L) {
                pendingSeekMs = LongAudio.resumeAt(resumePrefs.getLong(LONG_AUDIO_KEY + song.id, 0L), song.durationMs)
            }
            _state.update {
                it.copy(
                    nowPlaying = nowPlaying(song),
                    isPlaying = false,
                    isBuffering = true,
                    restored = false,
                    positionMs = pendingSeekMs,
                    durationMs = song.durationMs ?: 0,
                    error = null,
                    lyrics = null,
                ).withQueue()
            }
            // The bars follow this song's own rhythm, read from its file in the background.
            if (WebAudio.isWeb(song.id)) SongPulses.clear() else SongPulses.prepare(appContext, scope, song.id, song.uri)
            loadLyrics(song)
            // Before the file is opened: skipped in the middle of this, nothing is left open.
            val volume = volumeOf(song)
            // Opened ahead while the song before played, when it was this one: no gap.
            val opened = takePreloaded(song.id) ?: open(song.uri)
            if (opened == null) {
                onFailed(song, "Can't open this song")
                return@launch
            }
            songVolume = volume
            val player = try {
                (mediaPlayer ?: VlcEngine.newMediaPlayer(appContext).also {
                    it.setEventListener(eventListener)
                    mediaPlayer = it
                }).also {
                    it.setMedia(opened.media)
                    it.volume = songVolume
                    // The equaliser (Now Playing, the video player) on the new player.
                    AudioEffects.applyCurrent(appContext, it)
                }
            } catch (e: RuntimeException) {
                Log.w(TAG, "libVLC refused a song", e)
                opened.discard()
                onFailed(song, "Can't play this song")
                return@launch
            }
            // The player keeps its own reference.
            opened.media.release()
            descriptor.closeQuietly()
            descriptor = opened.descriptor
            if (holdNextStart || !_state.value.playRequested) {
                holdNextStart = false
                pausedByFocusLoss = false
                _state.update { it.copy(playRequested = false, isBuffering = false) }
            } else if (pausedByFocusLoss) {
                // Starts once the call is over (see onFocusRegained).
                _state.update { it.copy(isBuffering = false) }
            } else {
                audio.requestFocus()
                audio.registerNoisyReceiver()
                player.play()
            }
            saveResume()
        }
    }

    /** The libVLC media of a local song, built off the main thread; never leaks a descriptor when cancelled. */
    private suspend fun open(uri: String): OpenedMedia? {
        val libVLC = VlcEngine.libVLC(appContext)
        val result = AtomicReference<OpenedMedia?>(null)
        try {
            withContext(Dispatchers.IO) {
                val parsed = Uri.parse(uri)
                val opened = if (parsed.scheme == "content") {
                    val fd = appContext.contentResolver.openFileDescriptor(parsed, "r")
                        ?: throw FileNotFoundException("The provider returned no file descriptor")
                    try {
                        OpenedMedia(Media(libVLC, fd.fileDescriptor), fd)
                    } catch (e: RuntimeException) {
                        fd.closeQuietly()
                        throw e
                    }
                } else if (parsed.scheme == "http" || parsed.scheme == "https") {
                    // Radio and podcasts. A stream that drops for a moment is picked up again.
                    OpenedMedia(Media(libVLC, parsed).apply { addOption(":http-reconnect") }, null)
                } else {
                    OpenedMedia(Media(libVLC, parsed.path ?: uri.removePrefix("file://")), null)
                }
                // Embedded cover art is a video track to libVLC; there is nothing to show it on.
                opened.media.addOption(":no-video")
                result.set(opened)
            }
        } catch (e: CancellationException) {
            result.getAndSet(null)?.discard()
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't open a song", e)
            return null
        }
        return result.getAndSet(null)
    }

    private fun onEvent(event: MediaPlayer.Event) {
        when (event.type) {
            MediaPlayer.Event.Playing -> {
                _state.update { it.copy(isPlaying = true, isBuffering = false, error = null) }
                // Paused, or a call came in, after it was asked to play but before it did.
                if (!_state.value.playRequested || pausedByFocusLoss) silence()
                // A restored song picks up where it was left.
                if (pendingSeekMs > 0L) {
                    mediaPlayer?.setTime(pendingSeekMs)
                    pendingSeekMs = 0L
                }
            }
            MediaPlayer.Event.Paused, MediaPlayer.Event.Stopped -> {
                _state.update { it.copy(isPlaying = false) }
                mediaPlayer?.volume = songVolume
            }
            MediaPlayer.Event.Buffering -> {
                val buffering = event.buffering < 100f
                if (buffering != _state.value.isBuffering) _state.update { it.copy(isBuffering = buffering) }
            }
            MediaPlayer.Event.TimeChanged -> {
                val position = event.timeChanged.coerceAtLeast(0L)
                if (position > 0L) silentRuns.onPlayed()
                _state.update { it.copy(positionMs = position) }
                if (System.currentTimeMillis() - lastSavedAt > SAVE_EVERY_MS) saveResume()
                rememberLongAudio(position)
                nearingTheEnd(position)
            }
            MediaPlayer.Event.LengthChanged -> {
                val length = event.lengthChanged
                if (length > 0) {
                    _state.update { it.copy(durationMs = length) }
                    saveDuration(length)
                }
            }
            MediaPlayer.Event.EndReached -> onEnded()
            MediaPlayer.Event.EncounteredError -> {
                val songId = _state.value.nowPlaying?.songId
                onFailed(null, "Can't play this song", songId)
            }
        }
        _state.value.let { SongPulses.report(it.positionMs, it.isPlaying) }
    }

    private fun saveDuration(length: Long) {
        val songId = _state.value.nowPlaying?.songId ?: return
        if (durationSaved) return
        durationSaved = true
        scope.launch { runCatchingLogged { music.fillDuration(songId, length) } }
    }

    private fun onEnded() {
        // Ended while the next song was still fading in: it takes over now, at the volume it has.
        if (incoming != null) {
            crossfadeJob?.cancel()
            handOver()
            return
        }
        val songId = _state.value.nowPlaying?.songId
        if (songId != null) scope.launch { runCatchingLogged { music.markPlayed(songId) } }
        // Asleep at the end of the album: once the next song is from another album (or there is none).
        if (_state.value.sleep == SleepTimer.EndOfAlbum) {
            val next = queue.nextPosition(wrap = false)
            val nextId = next?.let { queue.idAt(it) }
            val album = songId?.let { albumOf[it] }
            if (nextId == null || album == null || albumOf[nextId] != album) {
                _state.update { it.copy(sleep = null) }
                if (next != null) {
                    holdNextStart = true
                    moveTo(next)
                    return
                }
                endQueue()
                return
            }
        }
        // Asleep at the end of this song: the next one loads but waits, paused.
        if (_state.value.sleep == SleepTimer.EndOfSong) {
            _state.update { it.copy(sleep = null) }
            val next = queue.nextPosition(wrap = _state.value.repeat == RepeatMode.ALL)
            if (next != null) {
                holdNextStart = true
                moveTo(next)
                return
            }
            // Asleep at the queue's end: neither Autoplay nor Repeat One carries on.
            endQueue()
            return
        }
        if (silentRuns.giveUp(queue.size)) {
            endQueue()
            return
        }
        val repeat = _state.value.repeat
        if (repeat == RepeatMode.ONE) {
            startCurrent()
            return
        }
        val next = queue.nextPosition(wrap = repeat == RepeatMode.ALL)
        if (next != null) {
            moveTo(next)
            return
        }
        if (autoplayOn()) {
            // Autoplay had no time to choose (or found nothing yet): it chooses now and plays on.
            val earlier = autoplayJob
            autoplayJob = scope.launch {
                earlier?.join()
                val songId = queue.currentId
                if (queue.nextPosition(wrap = false) == null) extendWithAutoplay()
                val following = queue.nextPosition(wrap = false)
                if (following != null && queue.currentId == songId) moveTo(following) else endQueue()
            }
            return
        }
        endQueue()
    }

    /** The end of the queue: the last song stays, ready to play again. */
    private fun endQueue() {
        ended = true
        audio.release()
        _state.update { it.copy(isPlaying = false, isBuffering = false, playRequested = false, positionMs = 0) }
    }

    /** Autoplay is on and the queue plays through once (repeat off), as Apple Music's infinity button needs. */
    private fun autoplayOn() = settings().musicAutoplay && _state.value.repeat == RepeatMode.OFF &&
        queue.currentId?.let(WebAudio::isWeb) != true

    /**
     * Album After Album: when the queue was one whole album, another album to follow it, in track
     * order: the same artist's next by year (else any of theirs not queued), else the album of the
     * song most like it. Null when the setting is off or the queue wasn't a single album.
     */
    private fun nextAlbum(queued: List<Long>, library: List<SongEntity>): List<SongEntity>? {
        if (!settings().autoplayAlbums || queued.isEmpty()) return null
        val byId = library.associateBy { it.id }
        val songs = queued.mapNotNull { byId[it] }
        val albumKey = songs.map { it.albumKey }.distinct().singleOrNull() ?: return null
        val albums = MusicLibrary.albums(library).associateBy { it.key }
        val current = albums[albumKey] ?: return null
        // A whole album, give or take a song skipped from the queue.
        if (songs.size < current.songs.size - 1) return null
        val taken = queued.toSet()
        val sameArtist = albums.values
            .filter { it.artistKey == current.artistKey && it.key != albumKey && it.songs.none { song -> song.id in taken } }
            .sortedWith(compareBy<com.aakash.novafork.data.music.Album> { it.year ?: Int.MAX_VALUE }.thenBy { it.title })
        val next = sameArtist.firstOrNull { (it.year ?: 0) >= (current.year ?: 0) } ?: sameArtist.firstOrNull()
            ?: SimilarSongs.pick(current.songs, library, exclude = taken, limit = 1).firstOrNull()?.let { albums[it.albumKey] }
        return next?.songs?.filter { it.id !in taken }?.takeIf { it.isNotEmpty() }
    }

    /**
     * Autoplay: appends up to [AUTOPLAY_SONGS] songs of the library like the last ones queued (see
     * [SimilarSongs]), none already in this queue. False when the library has none to add.
     */
    private suspend fun extendWithAutoplay(): Boolean {
        val library = try {
            music.shownSongs()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Autoplay couldn't read the library", e)
            return false
        }
        val queued = queue.playOrder
        val byId = library.associateBy { it.id }
        val seeds = queued.takeLast(AUTOPLAY_SEEDS).mapNotNull { byId[it] }
        val picked = nextAlbum(queued, library)
            ?: SimilarSongs.pick(seeds, library, exclude = queued.toSet(), limit = AUTOPLAY_SONGS)
        if (picked.isEmpty()) return false
        for (song in picked) {
            artistOf[song.id] = song.artistKey
            albumOf[song.id] = song.albumKey
        }
        autoplayIds += picked.map { it.id }
        queue.insert(picked.map { it.id }, next = false)
        _state.update { it.withQueue() }
        saveResume()
        return true
    }

    /**
     * The song can't be played: says so, and moves on to the next one after a moment, as Apple
     * Music does. [song] is the one that failed when known before it reached the player.
     */
    private fun onFailed(song: SongEntity?, message: String, failedId: Long? = song?.id) {
        // The song before still plays when this one couldn't even be opened: it must not sound on
        // under this one's name, where Pause can't reach it.
        silence()
        _state.update { state ->
            state.copy(
                nowPlaying = song?.let { nowPlaying(it) } ?: state.nowPlaying,
                isPlaying = false,
                isBuffering = false,
                error = message,
            ).withQueue()
        }
        val next = queue.nextPosition(wrap = _state.value.repeat == RepeatMode.ALL)
        // Paused while it loaded: it says why, and nothing starts by itself.
        if (next == null || !_state.value.playRequested || silentRuns.giveUp(queue.size)) {
            _state.update { it.copy(playRequested = false) }
            return
        }
        skipJob?.cancel()
        skipJob = scope.launch {
            delay(SKIP_AFTER_ERROR_MS)
            while (pausedByFocusLoss) delay(FOCUS_CHECK_MS)
            if (queue.currentId == (failedId ?: queue.currentId)) moveTo(next)
        }
    }

    /**
     * The playing song is near its end: with a crossfade set, the next song starts fading in over
     * it; without one, the next song is opened ahead so it follows with no gap.
     */
    private var longAudioSavedAt = 0L

    /** A long file's place, kept per song every few seconds; forgotten once it is nearly finished. */
    private fun rememberLongAudio(positionMs: Long) {
        val state = _state.value
        val id = state.nowPlaying?.songId ?: return
        if (state.durationMs < LongAudio.MIN_MS) return
        val now = System.currentTimeMillis()
        if (now - longAudioSavedAt < LONG_AUDIO_SAVE_MS) return
        longAudioSavedAt = now
        val keep = if (positionMs > state.durationMs - LongAudio.END_MS) 0L else positionMs
        resumePrefs.edit().putLong(LONG_AUDIO_KEY + id, keep).apply()
    }

    private fun nearingTheEnd(positionMs: Long) {
        val state = _state.value
        val duration = state.durationMs
        if (duration <= 0L || ended || !state.playRequested) return
        // The last song of the queue: Autoplay chooses what follows before it ends, so it follows with no gap.
        if (autoplayJob == null && duration - positionMs <= AUTOPLAY_BEFORE_END_MS && queue.nextPosition(wrap = false) == null && state.sleep != SleepTimer.EndOfSong && state.sleep != SleepTimer.EndOfAlbum && autoplayOn()) {
            autoplayJob = scope.launch { extendWithAutoplay() }
        }
        // The sleep timer is fading this song out: the next one must not come in, at full volume.
        if ((state.sleep as? SleepTimer.At)?.isFading(SystemClock.elapsedRealtime()) == true) return
        val fadeMs = settings().crossfadeSeconds.coerceIn(0, MAX_CROSSFADE_SECONDS) * 1_000L
        if (fadeMs > 0L) {
            // Not into the same song again (repeat one), nor past a sleep timer set for the song's end.
            if (crossfadeJob != null || !state.isPlaying || state.repeat == RepeatMode.ONE || state.sleep == SleepTimer.EndOfSong || state.sleep == SleepTimer.EndOfAlbum) return
            if (duration < fadeMs * 3 || positionMs < duration - fadeMs) return
            val next = queue.nextPosition(wrap = state.repeat == RepeatMode.ALL) ?: return
            val nextId = queue.idAt(next) ?: return
            if (nextId == queue.currentId) return
            // An album playing in order runs on without a fade (owner: gapless albums), as live and
            // classical albums need; the preload below makes it seamless.
            val sameAlbum = !queue.shuffled && queue.currentId?.let { albumOf[it] }?.let { it == albumOf[nextId] } == true
            if (!sameAlbum) {
                crossfadeJob = scope.launch { crossfadeInto(next, nextId, fadeMs) }
                return
            }
        }
        if (preloadJob != null || preloaded != null || duration - positionMs > PRELOAD_BEFORE_END_MS) return
        val nextId = if (state.repeat == RepeatMode.ONE) {
            queue.currentId
        } else {
            queue.nextPosition(wrap = state.repeat == RepeatMode.ALL)?.let { queue.idAt(it) }
        } ?: return
        preloadJob = scope.launch {
            val song = findSong(nextId) ?: return@launch
            // Its loudness tag is read now, while this song plays, so it starts on time.
            volumeOf(song)
            val opened = open(song.uri) ?: return@launch
            preloaded?.second?.discard()
            preloaded = nextId to opened
        }
    }

    /** The media opened ahead for [songId], if it was that song; any other is let go. */
    private fun takePreloaded(songId: Long): OpenedMedia? {
        val ahead = preloaded ?: return null
        preloaded = null
        if (ahead.first == songId) return ahead.second
        ahead.second.discard()
        return null
    }

    private fun dropPreloaded() {
        preloadJob?.cancel()
        preloadJob = null
        preloaded?.second?.discard()
        preloaded = null
    }

    /**
     * Starts the song at [position] of the play order silently on a second player and fades it
     * up over [fadeMs] while this one fades down, then hands over to it ([handOver]).
     */
    private suspend fun crossfadeInto(position: Int, songId: Long, fadeMs: Long) {
        val song = findSong(songId) ?: return
        val incomingVolume = volumeOf(song)
        val opened = open(song.uri) ?: return
        val player = try {
            VlcEngine.newMediaPlayer(appContext).also { it.setMedia(opened.media) }
        } catch (e: RuntimeException) {
            Log.w(TAG, "libVLC refused the song to fade into", e)
            opened.discard()
            return
        }
        // The player keeps its own reference.
        opened.media.release()
        AudioEffects.applyCurrent(appContext, player)
        player.volume = 0
        player.play()
        incoming = Incoming(position, song, player, opened.descriptor, incomingVolume)
        val outgoing = mediaPlayer
        val steps = (fadeMs / CROSSFADE_STEP_MS).toInt().coerceAtLeast(1)
        for (step in 1..steps) {
            delay(CROSSFADE_STEP_MS)
            val share = step.toFloat() / steps
            player.volume = (incomingVolume * share).roundToInt()
            outgoing?.volume = (songVolume * (1f - share)).roundToInt()
        }
        handOver()
    }

    /** The song that faded in becomes the playing one; the one that faded out is let go. */
    private fun handOver() {
        val next = incoming ?: return
        incoming = null
        crossfadeJob = null
        _state.value.nowPlaying?.songId?.let { endedId -> scope.launch { runCatchingLogged { music.markPlayed(endedId) } } }
        mediaPlayer?.let { letGo(it, descriptor) }
        mediaPlayer = next.player
        descriptor = next.descriptor
        songVolume = next.volume
        next.player.volume = songVolume
        next.player.setEventListener(eventListener)
        queue.moveTo(next.position)
        // Heard already while it faded in.
        silentRuns.onPlayed()
        lyricsJob?.cancel()
        skipJob?.cancel()
        ended = false
        durationSaved = false
        autoplayJob = null
        pendingSeekMs = 0L
        val song = next.song
        _state.update {
            it.copy(
                nowPlaying = nowPlaying(song),
                isPlaying = next.player.isPlaying,
                playRequested = true,
                isBuffering = false,
                restored = false,
                positionMs = next.player.time.coerceAtLeast(0L),
                durationMs = song.durationMs ?: next.player.length.coerceAtLeast(0L),
                error = null,
                lyrics = null,
            ).withQueue()
        }
        if (WebAudio.isWeb(song.id)) SongPulses.clear() else SongPulses.prepare(appContext, scope, song.id, song.uri)
        loadLyrics(song)
        saveResume()
        // It ended or failed while it faded in, before anyone listened: act on it now, once
        // (listening afresh drops the same news if it is still on its way).
        val outcome = next.player.playerState
        if (outcome == IMedia.State.Ended || outcome == IMedia.State.Error) {
            next.player.setEventListener(eventListener)
            if (outcome == IMedia.State.Ended) onEnded() else onFailed(song, "Can't play this song")
        }
    }

    /** Stops a crossfade: the song coming in is let go and the playing one is back at full volume. */
    private fun cancelCrossfade() {
        dropIncoming()
        mediaPlayer?.volume = songVolume
    }

    private fun dropIncoming() {
        crossfadeJob?.cancel()
        crossfadeJob = null
        incoming?.let { letGo(it.player, it.descriptor) }
        incoming = null
    }

    /**
     * Ends a player for good, and its file after it: silent and unheard from here on, but stopped
     * and released on [releaser], as libVLC's stop() waits for its threads and would hold up the screen.
     */
    private fun letGo(player: MediaPlayer, file: ParcelFileDescriptor?) {
        player.setEventListener(null)
        player.volume = 0
        releaser.execute {
            try {
                player.stop()
                player.release()
            } catch (e: RuntimeException) {
                Log.w(TAG, "Couldn't release a player", e)
            }
            file.closeQuietly()
        }
    }

    /** The volume (percent) [song]'s loudness tag asks for with Sound Check on; 100 otherwise. */
    private suspend fun volumeOf(song: SongEntity): Int =
        if (settings().soundCheck && !WebAudio.isWeb(song.id)) soundCheck.volumeFor(song.uri) else FULL_VOLUME

    private suspend fun findSong(songId: Long): SongEntity? = try {
        music.song(songId)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Library lookup failed", e)
        null
    }

    private fun MusicPlayerState.withQueue(): MusicPlayerState {
        val wrap = repeat == RepeatMode.ALL
        val upcoming = queue.upNext(UP_NEXT_LIMIT)
        return copy(
            hasNext = queue.nextPosition(wrap = repeat != RepeatMode.OFF) != null,
            hasPrevious = queue.previousPosition(wrap = wrap) != null,
            queueIndex = queue.position,
            queueSize = queue.size,
            upNext = upcoming,
            autoplayFrom = upcoming.indexOfFirst { it in autoplayIds },
        )
    }

    private fun nowPlaying(song: SongEntity) = NowPlaying(
        songId = song.id,
        title = song.title,
        artist = MusicKeys.artistOf(null, song.artist ?: song.albumArtist),
        album = song.album,
        artUri = MusicLibrary.artUri(song),
    )

    private suspend fun runCatchingLogged(block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Reading or saving playback state failed", e)
        }
    }

    private companion object {
        const val TAG = "MusicPlayer"
        const val FULL_VOLUME = 100
        const val DUCKED_VOLUME = 30

        /** setSleepTimer's value for "stop at the end of the album". */
        const val SLEEP_END_OF_ALBUM = -2
        const val RESUME_WINDOW_MS = 30 * 60_000L
        val HEADPHONE_TYPES = setOf(
            android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET,
            android.media.AudioDeviceInfo.TYPE_USB_HEADSET,
        )
        /** The sleep timer fades the song out in this many steps. */
        const val SLEEP_FADE_STEPS = 30

        /** "Previous" restarts the song after this much of it played. */
        const val RESTART_AFTER_MS = 3_000L

        /** The longest crossfade, and the steps its volumes move in. */
        const val MAX_CROSSFADE_SECONDS = 8
        const val CROSSFADE_STEP_MS = 50L

        /** How long before a song ends the next one is opened, without a crossfade. */
        const val PRELOAD_BEFORE_END_MS = 8_000L
        const val SKIP_AFTER_ERROR_MS = 1_500L
        const val FOCUS_CHECK_MS = 500L
        const val SAVE_EVERY_MS = 5_000L
        const val UP_NEXT_LIMIT = 50

        /** Autoplay: songs added at a time, the last songs it takes after, and how early it chooses. */
        const val AUTOPLAY_SONGS = 20
        const val AUTOPLAY_SEEDS = 5
        const val AUTOPLAY_BEFORE_END_MS = 30_000L

        const val RESUME_PREFS = "music_resume"
        const val KEY_QUEUE = "queue"
        const val KEY_POSITION = "position"
        const val KEY_POSITION_MS = "positionMs"
        const val LONG_AUDIO_KEY = "long:"
        const val LONG_AUDIO_SAVE_MS = 5_000L
        const val KEY_REPEAT = "repeat"
    }
}
