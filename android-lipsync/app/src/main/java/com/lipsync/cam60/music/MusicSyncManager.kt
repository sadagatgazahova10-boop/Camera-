package com.lipsync.cam60.music

import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.lipsync.cam60.model.MusicTrackState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Finds and controls the active MediaSession with priority for YouTube Music:
 * 1) app.rvx.android.apps.youtube.music (RVX)
 * 2) app.revanced.android.apps.youtube.music (ReVanced)
 * 3) com.google.android.apps.youtube.music (Stock YTM)
 * 4) Any other active MediaSession (Spotify, Yandex Music, etc.)
 *
 * Never calls requestAudioFocus()!
 */
class MusicSyncManager(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val sessionManager =
        appContext.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _trackState = MutableStateFlow(
        MusicTrackState(
            autoStartTrack = prefs.getBoolean(KEY_AUTO_START, true),
            startOffsetMs = prefs.getLong(KEY_START_OFFSET_MS, 0L)
        )
    )
    val trackState: StateFlow<MusicTrackState> = _trackState.asStateFlow()

    private val _syncOffsetMs = MutableStateFlow(prefs.getInt(KEY_SYNC_OFFSET_MS, 0).coerceIn(-350, 350))
    val syncOffsetMs: StateFlow<Int> = _syncOffsetMs.asStateFlow()

    private var activeController: MediaController? = null
    private var lastTrackKey: String = ""
    private var activeSessionListenerRegistered = false
    private var polling = false

    private val sessionsChangedListener =
        MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
            selectBestController(controllers.orEmpty())
        }

    private val controllerCallback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) {
            pushControllerState(activeController)
        }

        override fun onPlaybackStateChanged(state: PlaybackState?) {
            pushControllerState(activeController)
        }

        override fun onSessionDestroyed() {
            refreshSessions()
        }
    }

    private val pollRunnable = object : Runnable {
        override fun run() {
            if (!polling) return
            updateInterpolatedPosition()
            mainHandler.postDelayed(this, 200L)
        }
    }

    init {
        LipSyncMediaListener.onConnectionChanged = {
            mainHandler.post { startListening() }
        }
    }

    fun startListening() {
        val granted = LipSyncMediaListener.isAccessGranted(appContext)
        _trackState.update { it.copy(hasNotificationAccess = granted) }

        if (!granted) {
            detachController()
            _trackState.update {
                it.copy(
                    hasActivePlayer = false,
                    packageName = "",
                    appLabel = "",
                    title = "",
                    artist = "",
                    durationMs = 0L,
                    positionMs = 0L,
                    isPlaying = false
                )
            }
            return
        }

        if (!activeSessionListenerRegistered) {
            runCatching {
                sessionManager.addOnActiveSessionsChangedListener(
                    sessionsChangedListener,
                    LipSyncMediaListener.componentName(appContext),
                    mainHandler
                )
                activeSessionListenerRegistered = true
            }
        }
        refreshSessions()
        if (!polling) {
            polling = true
            mainHandler.post(pollRunnable)
        }
    }

    fun stopListening() {
        polling = false
        mainHandler.removeCallbacks(pollRunnable)
        if (activeSessionListenerRegistered) {
            runCatching { sessionManager.removeOnActiveSessionsChangedListener(sessionsChangedListener) }
            activeSessionListenerRegistered = false
        }
        detachController()
    }

    fun refreshSessions() {
        val granted = LipSyncMediaListener.isAccessGranted(appContext)
        _trackState.update { it.copy(hasNotificationAccess = granted) }
        if (!granted) {
            detachController()
            return
        }
        val list = runCatching {
            sessionManager.getActiveSessions(LipSyncMediaListener.componentName(appContext))
        }.getOrDefault(emptyList())
        selectBestController(list)
    }

    private fun selectBestController(controllers: List<MediaController>) {
        if (controllers.isEmpty()) {
            detachController()
            _trackState.update {
                it.copy(
                    hasActivePlayer = false,
                    packageName = "",
                    appLabel = "",
                    title = "",
                    artist = "",
                    durationMs = 0L,
                    positionMs = 0L,
                    isPlaying = false
                )
            }
            return
        }

        val best = controllers.minByOrNull { c ->
            val pkg = c.packageName ?: ""
            val priorityIdx = YTM_PRIORITY.indexOf(pkg).let { if (it >= 0) it else YTM_PRIORITY.size }
            val playingBonus = if (isStatePlaying(c.playbackState)) 0 else 10
            priorityIdx * 2 + playingBonus
        }

        if (best == null) {
            detachController()
            return
        }

        val currentToken = activeController?.sessionToken
        if (currentToken != best.sessionToken) {
            detachController()
            activeController = best
            runCatching { best.registerCallback(controllerCallback, mainHandler) }
        }
        pushControllerState(best)
    }

    private fun detachController() {
        activeController?.let { c ->
            runCatching { c.unregisterCallback(controllerCallback) }
        }
        activeController = null
    }

    private fun pushControllerState(controller: MediaController?) {
        if (controller == null) return
        val pkg = controller.packageName.orEmpty()
        val meta = controller.metadata
        val pb = controller.playbackState
        val title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
            ?: ""
        val artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: meta?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: ""
        val duration = (meta?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L).coerceAtLeast(0L)
        val pos = computeCurrentPosition(pb, duration)
        val playing = isStatePlaying(pb)

        val newTrackKey = "$pkg|$title|$artist"
        val resetOffset = newTrackKey.isNotEmpty() && newTrackKey != lastTrackKey && lastTrackKey.isNotEmpty()
        if (newTrackKey.isNotEmpty()) lastTrackKey = newTrackKey

        _trackState.update { prev ->
            val startOff = if (resetOffset) {
                prefs.edit().putLong(KEY_START_OFFSET_MS, 0L).apply()
                0L
            } else {
                prev.startOffsetMs.coerceIn(0L, if (duration > 0L) duration else Long.MAX_VALUE)
            }
            prev.copy(
                hasNotificationAccess = true,
                hasActivePlayer = true,
                packageName = pkg,
                appLabel = shortPlayerLabel(pkg),
                title = title.ifBlank { shortPlayerLabel(pkg) },
                artist = artist,
                durationMs = duration,
                positionMs = pos,
                isPlaying = playing,
                startOffsetMs = startOff
            )
        }
    }

    private fun updateInterpolatedPosition() {
        val c = activeController ?: return
        val pb = c.playbackState ?: return
        val duration = _trackState.value.durationMs
        val pos = computeCurrentPosition(pb, duration)
        val playing = isStatePlaying(pb)
        _trackState.update {
            if (it.positionMs == pos && it.isPlaying == playing) it
            else it.copy(positionMs = pos, isPlaying = playing)
        }
    }

    private fun computeCurrentPosition(state: PlaybackState?, durationMs: Long): Long {
        if (state == null) return 0L
        var pos = state.position.coerceAtLeast(0L)
        if (state.state == PlaybackState.STATE_PLAYING && state.lastPositionUpdateTime > 0L) {
            val delta = SystemClock.elapsedRealtime() - state.lastPositionUpdateTime
            if (delta > 0L) {
                pos += (delta * state.playbackSpeed).toLong()
            }
        }
        return if (durationMs > 0L) pos.coerceIn(0L, durationMs) else pos.coerceAtLeast(0L)
    }

    private fun isStatePlaying(state: PlaybackState?): Boolean {
        return state?.state == PlaybackState.STATE_PLAYING ||
            state?.state == PlaybackState.STATE_BUFFERING
    }

    private fun shortPlayerLabel(pkg: String): String = when (pkg) {
        PKG_YTM_RVX -> "YTM RVX"
        PKG_YTM_REVANCED -> "YTM ReVanced"
        PKG_YTM_STOCK -> "YT Music"
        "com.spotify.music" -> "Spotify"
        "ru.yandex.music" -> "Яндекс Муз."
        else -> pkg.substringAfterLast('.').ifBlank { "Плеер" }.take(12)
    }

    // ---- Transport controls (never request audio focus!) ----

    fun pause() {
        runCatching { activeController?.transportControls?.pause() }
    }

    fun play() {
        runCatching { activeController?.transportControls?.play() }
    }

    fun togglePlayPause() {
        val c = activeController ?: return
        if (isStatePlaying(c.playbackState)) {
            runCatching { c.transportControls.pause() }
        } else {
            runCatching { c.transportControls.play() }
        }
    }

    fun seekTo(positionMs: Long) {
        val c = activeController ?: return
        val max = _trackState.value.durationMs
        val clamped = if (max > 0L) positionMs.coerceIn(0L, max) else positionMs.coerceAtLeast(0L)
        runCatching { c.transportControls.seekTo(clamped) }
        _trackState.update { it.copy(positionMs = clamped) }
    }

    fun seekToStartAndPause() {
        val startMs = _trackState.value.startOffsetMs
        pause()
        seekTo(startMs)
    }

    fun seekToStartOffset() {
        seekTo(_trackState.value.startOffsetMs)
    }

    fun rememberCurrentPositionAsStart() {
        val pos = _trackState.value.positionMs
        setStartOffsetMs(pos)
    }

    fun setStartOffsetMs(ms: Long) {
        val max = _trackState.value.durationMs
        val clamped = if (max > 0L) ms.coerceIn(0L, max) else ms.coerceAtLeast(0L)
        prefs.edit().putLong(KEY_START_OFFSET_MS, clamped).apply()
        _trackState.update { it.copy(startOffsetMs = clamped) }
    }

    fun setAutoStartTrack(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_START, enabled).apply()
        _trackState.update { it.copy(autoStartTrack = enabled) }
    }

    fun setSyncOffsetMs(ms: Int) {
        val clamped = ms.coerceIn(-350, 350)
        prefs.edit().putInt(KEY_SYNC_OFFSET_MS, clamped).apply()
        _syncOffsetMs.value = clamped
    }

    fun adjustSyncOffsetMs(delta: Int) {
        setSyncOffsetMs(_syncOffsetMs.value + delta)
    }

    fun release() {
        stopListening()
        LipSyncMediaListener.onConnectionChanged = null
    }

    companion object {
        const val PKG_YTM_RVX = "app.rvx.android.apps.youtube.music"
        const val PKG_YTM_REVANCED = "app.revanced.android.apps.youtube.music"
        const val PKG_YTM_STOCK = "com.google.android.apps.youtube.music"

        private val YTM_PRIORITY = listOf(
            PKG_YTM_RVX,
            PKG_YTM_REVANCED,
            PKG_YTM_STOCK
        )

        private const val PREFS_NAME = "lipsync_music_prefs"
        private const val KEY_AUTO_START = "auto_start_track"
        private const val KEY_START_OFFSET_MS = "start_offset_ms"
        private const val KEY_SYNC_OFFSET_MS = "sync_offset_ms"
    }
}
