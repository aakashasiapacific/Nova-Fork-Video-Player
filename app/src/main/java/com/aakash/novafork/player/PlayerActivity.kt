package com.aakash.novafork.player

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toAndroidRect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.aakash.novafork.NovaApp
import com.aakash.novafork.ui.MainActivity
import com.aakash.novafork.ui.adaptive.rememberDeviceLayout
import com.aakash.novafork.ui.common.HapticsSetting
import com.aakash.novafork.ui.common.LocalGlassTint
import com.aakash.novafork.ui.player.PlayerScreen
import com.aakash.novafork.ui.theme.NovaPlayerTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.videolan.libvlc.util.VLCVideoLayout

/**
 * Full-screen player in its own task, with picture-in-picture. Started through [PlayerIntents].
 * Playback lives in [PlaybackService]: this screen binds to it, renders its controller's state,
 * lends it the video surface while visible and tells it when it is shown and hidden, which is
 * where background audio starts and ends.
 */
class PlayerActivity : ComponentActivity(), PlayerController.Host {

    private var service: PlaybackService? = null

    /** The last volume key down went to the player's indicator; its key up is swallowed too. */
    private var volumeKeyHandled = false
    private val connected = MutableStateFlow<PlayerController?>(null)
    private val controller: PlayerController? get() = connected.value
    private var bound = false

    private lateinit var pip: PipController
    private lateinit var cableScreen: CableScreen
    private lateinit var subtitlePicker: ActivityResultLauncher<Array<String>>
    private var videoLayout: VLCVideoLayout? = null

    /** The intent to act on once the service is connected, with the state it was restored with. */
    private var pendingIntent: Intent? = null
    private var pendingRestore: Bundle? = null

    /** Our own document picker is opening: leaving now is not the user heading home, so no PiP. */
    private var pickingSubtitle = false

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            val playback = (binder as? PlaybackService.LocalBinder)?.service ?: return
            onConnected(playback)
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            // Same process: only happens when the whole process goes.
            service = null
            connected.value = null
        }
    }

    override val supportsPictureInPicture: Boolean get() = pip.isSupported

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val graph = NovaApp.graph(this)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideSystemBars()
        volumeControlStream = AudioManager.STREAM_MUSIC
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE

        // The player fades away as it closes (it is pulled down, or back), instead of sliding.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, android.R.anim.fade_out)
        }
        pip = PipController(this) { controller?.togglePlay() }
        pip.register()
        cableScreen = CableScreen(this) { layout ->
            // The phone's own layout is made again by the player screen once this one is gone.
            if (layout != null) onVideoLayoutCreated(layout) else videoLayout?.let(::onVideoLayoutReleased)
        }
        lifecycleScope.launch {
            graph.settings.settings.map { it.videoAloneOnTv }.distinctUntilChanged().collect(cableScreen::setWanted)
        }
        subtitlePicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            pickingSubtitle = false
            controller?.onSubtitleFilePicked(uri)
        }
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    val current = controller
                    if (current != null) current.onBackPressed() else finish()
                }
            },
        )

        setContent {
            val controller by connected.collectAsStateWithLifecycle()
            val settings by graph.settings.settings.collectAsStateWithLifecycle()
            // The player's glass is as tinted as Preferences › Appearance › Glass sets the app's.
            NovaPlayerTheme {
                CompositionLocalProvider(LocalGlassTint provides settings.glassTint) { HapticsSetting(settings.haptics) {
                    // Until the service is bound (a moment) the window's black background shows.
                    val current = controller
                    if (current != null) {
                        val state by current.state.collectAsStateWithLifecycle()
                        // Handed over unread: only what draws the time is drawn again as it moves.
                        val position = current.position.collectAsStateWithLifecycle()
                        val secondScreen by cableScreen.name.collectAsStateWithLifecycle()
                        PlayerScreen(
                            state = state,
                            position = remember(position) { { position.value } },
                            actions = current,
                            layout = rememberDeviceLayout(settings.layoutMode),
                            copyFrame = { onCopied ->
                                val layout = videoLayout
                                if (layout == null) onCopied(null) else FrameCapture.copy(layout, onCopied)
                            },
                            settings = settings,
                            onControlsHeight = ::liftSubtitles,
                            secondScreen = secondScreen,
                        ) {
                            if (secondScreen == null) AndroidView(
                                factory = { context -> VLCVideoLayout(context).also { onVideoLayoutCreated(it) } },
                                modifier = Modifier
                                    .fillMaxSize()
                                    // For a smooth shrink into the pop-up window (PipController).
                                    .onGloballyPositioned { pip.videoBounds = it.boundsInWindow().toAndroidRect() },
                                onRelease = { layout -> onVideoLayoutReleased(layout) },
                            )
                        }
                    }
                } }
            }
        }

        pendingIntent = intent
        pendingRestore = savedInstanceState
        bound = true
        if (!bindService(Intent(this, PlaybackService::class.java), connection, Context.BIND_AUTO_CREATE)) {
            PlayerDiagnostics.record("playback service unavailable")
            finish()
        }
    }

    private fun onConnected(playback: PlaybackService) {
        if (isDestroyed) return
        service = playback
        val controller = playback.controller
        controller.attachHost(this)
        connected.value = controller
        observe(controller)
        attachToService()
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) controller.onHostResumed()
        val intent = pendingIntent
        val restore = pendingRestore
        pendingIntent = null
        pendingRestore = null
        if (intent != null) handleIntent(controller, intent, restore)
    }

    private fun observe(controller: PlayerController) {
        val graph = NovaApp.graph(this)
        lifecycleScope.launch {
            controller.state
                // Casting, the video is on the TV: this screen may go off as usual.
                .map { (it.isPlaying || it.isBuffering) && it.castingTo == null }
                .distinctUntilChanged()
                .collect { active -> keepScreenOn(active) }
        }
        lifecycleScope.launch {
            combine(
                controller.state.map { it.isPlaying }.distinctUntilChanged(),
                controller.videoSize,
                graph.settings.settings.map { it.backgroundAudio }.distinctUntilChanged(),
                controller.state.map { it.castingTo != null }.distinctUntilChanged(),
            ) { _, _, _, _ -> }
                .collect { refreshPip() }
        }
    }

    /**
     * Opens what [intent] asks for. A screen re-created over a session that is still going
     * ([restore] set) keeps it; one re-created after the process was gone reopens where it was.
     */
    private fun handleIntent(controller: PlayerController, intent: Intent, restore: Bundle?) {
        if (restore != null && controller.hasContent) return
        val subtitle = SubtitleIntents.subtitleOf(this, intent)
        if (subtitle != null) {
            openSubtitle(controller, subtitle)
            return
        }
        val position = restore?.getLong(KEY_POSITION, 0L)?.takeIf { it > 0 }
        val restoredVideoId = restore?.getLong(KEY_VIDEO_ID, 0L)?.takeIf { it > 0 }
        val notedAt = restore?.getLong(KEY_NOTED_AT, 0L)?.takeIf { it > 0 }
        if (intent.action == PlayerIntents.ACTION_SHOW_PLAYER) {
            when {
                controller.hasContent -> Unit
                restoredVideoId != null ->
                    controller.open(PlayRequest(videoId = restoredVideoId, startPositionMs = position, notedAtMs = notedAt))
                // Playback ended while the notification was being tapped.
                else -> finish()
            }
            return
        }
        val queue = QueueRequest.fromIntent(intent)
        if (queue != null) {
            controller.openQueue(queue.startingAt(restoredVideoId), startPositionMs = position, notedAtMs = notedAt)
            return
        }
        val request = PlayRequest.fromIntent(intent)
        when {
            // The player had moved on (next episode) before the process was gone.
            restoredVideoId != null && request?.videoId != restoredVideoId ->
                controller.open(PlayRequest(videoId = restoredVideoId, startPositionMs = position, notedAtMs = notedAt))
            request != null -> controller.open(request.copy(startPositionMs = position, notedAtMs = notedAt))
            !controller.hasContent -> finish()
        }
    }

    /** A subtitle file opened from another app joins the playing video; with none, the library opens. */
    private fun openSubtitle(controller: PlayerController, uri: Uri) {
        if (controller.onSubtitleFileOpened(uri)) return
        Toast.makeText(this, "Play the video first, then open its subtitle", Toast.LENGTH_LONG).show()
        if (!controller.hasContent) {
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            finish()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        PlayerDiagnostics.record("new intent")
        // The notification's tap: whatever plays is shown, and the intent that opened it stays
        // the one a re-created screen falls back on.
        if (intent.action == PlayerIntents.ACTION_SHOW_PLAYER) return
        val playing = controller
        val subtitle = SubtitleIntents.subtitleOf(this, intent)
        if (playing != null && subtitle != null) {
            openSubtitle(playing, subtitle)
            return
        }
        setIntent(intent)
        val current = controller
        if (current != null) {
            handleIntent(current, intent, restore = null)
        } else {
            pendingIntent = intent
            pendingRestore = null
        }
    }

    override fun onStart() {
        super.onStart()
        cableScreen.start()
        attachToService()
    }

    override fun onResume() {
        super.onResume()
        pickingSubtitle = false
        hideSystemBars()
        controller?.onHostResumed()
    }

    override fun onPause() {
        super.onPause()
        val controller = controller ?: return
        // Paused but still on screen: in picture-in-picture, and on Android 8-9 in split screen
        // as soon as the other app is touched. onStop pauses once it really is gone.
        if (isInPictureInPictureMode || isInMultiWindowMode) return
        // Leaving with background audio: the sound must not stop on the way out; onStop decides.
        if (!pickingSubtitle && controller.canPlayInBackground) return
        controller.onHostPaused()
    }

    /**
     * Leaving the app (home, recents) while a video plays: with Settings.pipOnLeave it shrinks into
     * the pop-up window instead of pausing or playing on as sound. Not while casting, picking a
     * subtitle file, or when the system has no picture-in-picture.
     */
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        val current = controller ?: return
        if (pickingSubtitle || isInPictureInPictureMode || !pip.isSupported) return
        if (!NovaApp.graph(this).settings.settings.value.pipOnLeave) return
        if (!current.state.value.isPlaying || current.isCasting || cableScreen.name.value != null) return
        PlayerDiagnostics.record("picture-in-picture: entered on leaving")
        pip.enter()
    }

    override fun onStop() {
        super.onStop()
        val playback = service ?: return
        val controller = playback.controller
        // Another video was opened in a new player screen: what plays now is that screen's.
        if (!controller.isHost(this)) return
        if (isInPictureInPictureMode && isScreenOn()) {
            // The PiP window was dismissed.
            PlayerDiagnostics.record("picture-in-picture window closed")
            controller.close()
            return
        }
        // Left the app, or the screen went off (in PiP too): the sound plays on in the
        // background, or playback pauses and keeps the session.
        if (!playback.onPlayerHidden(allowBackground = !pickingSubtitle)) {
            controller.onHostPaused()
            controller.detachSurface()
        }
        cableScreen.stop()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        controller?.onConfigurationChanged(newConfig)
    }

    override fun onDestroy() {
        pip.unregister()
        cableScreen.stop()
        service?.let { playback ->
            videoLayout?.let { playback.controller.detachSurface(it) }
            playback.controller.detachHost(this)
        }
        service = null
        connected.value = null
        // Without background playback this ends the service, and with it the player.
        if (bound) {
            bound = false
            try {
                unbindService(connection)
            } catch (e: IllegalArgumentException) {
                // The binding never got registered.
                Log.w(TAG, "Playback service was not bound", e)
            }
        }
        videoLayout = null
        super.onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        val current = controller
        if (current == null) {
            pendingRestore?.let { outState.putAll(it) }
            return
        }
        outState.putLong(KEY_POSITION, current.positionMs)
        outState.putLong(KEY_NOTED_AT, System.currentTimeMillis())
        current.currentVideoId?.let { outState.putLong(KEY_VIDEO_ID, it) }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    /**
     * The volume keys change the media volume with the player's own iOS-style indicator instead
     * of the system's panel; in picture-in-picture (or before the player is connected) the
     * system handles them as usual.
     */
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (!isInPictureInPictureMode) {
            if (shortcutsHelp.onKey(keyCode)) return true
            if (event.unicodeChar == '?'.code || (keyCode == KeyEvent.KEYCODE_SLASH && event.isShiftPressed)) {
                if (event.repeatCount == 0) shortcutsHelp.toggle()
                return true
            }
        }
        if (isVolumeKey(keyCode) && !isInPictureInPictureMode && controller?.onVolumeKey(keyCode) == true) {
            volumeKeyHandled = true
            return true
        }
        if (!isInPictureInPictureMode && onPlayerShortcut(keyCode, event)) return true
        return super.onKeyDown(keyCode, event)
    }

    private val shortcutsHelp by lazy {
        com.aakash.novafork.ui.common.ShortcutsOverlay(this, "Keyboard Shortcuts", com.aakash.novafork.ui.common.ShortcutsOverlay.Player)
    }

    /**
     * A keyboard's shortcuts in the player (owner), as YouTube's and VLC's: Space or K plays and
     * pauses; ← → (or J L) go back and forward 10 s; ↑ ↓ change the volume and M mutes; N and P
     * play the next and previous; F changes fit or zoom; [ and ] slow down and speed up; 0 to 9
     * jump to that tenth of the video; , and . step one frame back or on; ? lists them all. A media keyboard's play, next and previous keys work too.
     */
    private fun onPlayerShortcut(keyCode: Int, event: KeyEvent): Boolean {
        val player = controller ?: return false
        if (event.isCtrlPressed || event.isAltPressed || event.isMetaPressed) return false
        val state = player.state.value
        when (keyCode) {
            KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_K, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                if (event.repeatCount == 0) player.togglePlay()
            }
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_J -> player.seekBy(-KEY_SEEK_MS)
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_L -> player.seekBy(KEY_SEEK_MS)
            KeyEvent.KEYCODE_DPAD_UP -> player.onVolumeKey(KeyEvent.KEYCODE_VOLUME_UP)
            KeyEvent.KEYCODE_DPAD_DOWN -> player.onVolumeKey(KeyEvent.KEYCODE_VOLUME_DOWN)
            KeyEvent.KEYCODE_M -> if (event.repeatCount == 0) player.onVolumeKey(KeyEvent.KEYCODE_VOLUME_MUTE)
            KeyEvent.KEYCODE_N, KeyEvent.KEYCODE_MEDIA_NEXT -> if (event.repeatCount == 0 && state.hasNext) player.playNext()
            KeyEvent.KEYCODE_P, KeyEvent.KEYCODE_MEDIA_PREVIOUS -> if (event.repeatCount == 0) player.playPrevious()
            KeyEvent.KEYCODE_F -> if (event.repeatCount == 0) player.cycleAspect()
            KeyEvent.KEYCODE_COMMA -> player.stepFrame(forward = false)
            KeyEvent.KEYCODE_PERIOD -> player.stepFrame(forward = true)
            KeyEvent.KEYCODE_LEFT_BRACKET -> player.setRate(state.rate - KEY_RATE_STEP)
            KeyEvent.KEYCODE_RIGHT_BRACKET -> player.setRate(state.rate + KEY_RATE_STEP)
            in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> {
                if (state.durationMs > 0L) player.seekTo(state.durationMs * (keyCode - KeyEvent.KEYCODE_0) / 10)
            }
            else -> return false
        }
        return true
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        // The release of a key the player took, so the system doesn't act on it (a click sound, its panel).
        if (isVolumeKey(keyCode) && volumeKeyHandled) {
            volumeKeyHandled = false
            return true
        }
        return super.onKeyUp(keyCode, event)
    }

    private fun isVolumeKey(keyCode: Int): Boolean =
        keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN ||
            keyCode == KeyEvent.KEYCODE_VOLUME_MUTE

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        controller?.onPictureInPictureModeChanged(isInPictureInPictureMode)
        // Left PiP while stopped: the window was dismissed rather than expanded.
        if (!isInPictureInPictureMode && lifecycle.currentState == Lifecycle.State.CREATED && !isFinishing) {
            PlayerDiagnostics.record("picture-in-picture window closed")
            val current = controller
            if (current != null) current.close() else finish()
        }
    }

    // PlayerController.Host

    override fun enterPictureInPicture() {
        pip.enter()
    }

    override fun captureFrame(onDone: (Boolean) -> Unit) {
        val layout = videoLayout ?: return onDone(false)
        FrameCapture.copy(layout) { bitmap ->
            if (bitmap == null) {
                onDone(false)
            } else {
                lifecycleScope.launch {
                    val saved = withContext(Dispatchers.IO) { FrameCapture.save(applicationContext, bitmap, controller?.state?.value?.title) }
                    onDone(saved)
                }
            }
        }
    }

    override fun launchSubtitlePicker(): Boolean {
        // Launching our own picker must not trigger auto-enter PiP on Android 12+.
        pip.update(playing = false, videoSize = controller?.videoSize?.value)
        pickingSubtitle = true
        return try {
            subtitlePicker.launch(arrayOf("*/*"))
            true
        } catch (e: ActivityNotFoundException) {
            pickingSubtitle = false
            false
        }
    }

    override fun finishPlayback() {
        if (!isFinishing) finish()
    }

    override fun leavePlayer() {
        // The sound goes on in the background (see onStop), not in a PiP window.
        refreshPip()
        if (!moveTaskToBack(true)) finish()
    }

    override var windowBrightness: Float
        get() = window.attributes.screenBrightness
        set(value) {
            val attributes = window.attributes
            attributes.screenBrightness = value
            window.attributes = attributes
        }

    override var screenOrientation: Int
        get() = requestedOrientation
        set(value) {
            requestedOrientation = value
        }

    override val screenConfiguration: Configuration get() = resources.configuration

    /**
     * Visible with the video surface ready: the service gets the surface, then the picture back.
     * Casting, the screen may show a placeholder instead of the surface; it counts as shown then.
     */
    private fun attachToService() {
        val playback = service ?: return
        val layout = videoLayout
        if (layout == null && !playback.controller.isCasting) return
        if (!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return
        if (layout != null) playback.controller.attachSurface(layout)
        playback.onPlayerShown()
        refreshPip()
    }

    /**
     * PiP parameters for the current state: auto-enter only while playing without background
     * audio, and never while casting (there is no video here to put in a window).
     */
    private fun refreshPip() {
        val current = controller ?: return
        val playing = current.state.value.isPlaying
        pip.update(
            playing = playing,
            videoSize = current.videoSize.value,
            // Leaving the player pauses (or plays on in the background when that is wanted); it
            // never turns into a picture-in-picture window by itself: the PiP button does that.
            autoEnter = false,
        )
    }

    /**
     * libVLC draws subtitles on a surface of their own over the picture's: it moves up by as much
     * of the picture's foot as the player's controls cover ([controls] px from the screen's bottom).
     */
    private fun liftSubtitles(controls: Float) {
        val layout = videoLayout ?: return
        val subtitles = layout.findViewById<View>(org.videolan.R.id.surface_subtitles) ?: return
        // On a TV the controls aren't over the picture.
        val covered = if (cableScreen.name.value != null) 0f else subtitleLift(controls, layoutHeight = layout.height, pictureHeight = subtitles.height)
        if (subtitles.translationY != -covered) subtitles.translationY = -covered
    }

    private fun onVideoLayoutCreated(layout: VLCVideoLayout) {
        videoLayout = layout
        attachToService()
    }

    private fun onVideoLayoutReleased(layout: VLCVideoLayout) {
        controller?.detachSurface(layout)
        if (videoLayout === layout) videoLayout = null
    }

    /** Dismissing the PiP window and turning the screen off both stop the activity while in PiP. */
    private fun isScreenOn(): Boolean = getSystemService(PowerManager::class.java)?.isInteractive ?: true

    private fun keepScreenOn(on: Boolean) {
        if (on) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private fun hideSystemBars() {
        WindowInsetsControllerCompat(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    private companion object {
        const val TAG = "PlayerActivity"
        const val KEY_POSITION = "player_position_ms"
        const val KEY_VIDEO_ID = "player_video_id"
        const val KEY_NOTED_AT = "player_noted_at"
    }
}

/** A keyboard's ← and →, and the speed [ and ] change by. */
private const val KEY_SEEK_MS = 10_000L
private const val KEY_RATE_STEP = 0.25f
