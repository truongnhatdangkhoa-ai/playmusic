package com.playmusic.app

import android.app.PendingIntent
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Dịch vụ phát nhạc nền. ExoPlayer tự xử lý audio focus: khi có cuộc gọi đến (hoặc app khác
 * chiếm âm thanh) nhạc tự tạm dừng, và tự phát lại khi cuộc gọi kết thúc.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PlayerService : MediaSessionService() {
    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .setUsage(C.USAGE_MEDIA)
                    .build(),
                /* handleAudioFocus = */ true
            )
            .setHandleAudioBecomingNoisy(true)
            .setMediaSourceFactory(
                androidx.media3.exoplayer.source.DefaultMediaSourceFactory(
                    androidx.media3.datasource.DefaultDataSource.Factory(
                        this,
                        androidx.media3.datasource.DefaultHttpDataSource.Factory()
                            .setUserAgent(WEB_UA)
                            .setAllowCrossProtocolRedirects(true)
                    )
                )
            )
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        session = MediaSession.Builder(this, player).setSessionActivity(open).build()
        SleepTimer.attach(player)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        SleepTimer.detach()
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }
}

/** Hẹn giờ tắt nhạc: theo số phút, hoặc dừng sau khi hết bài hiện tại. */
object SleepTimer {
    private val handler = Handler(Looper.getMainLooper())
    private var player: ExoPlayer? = null
    private var endAt = 0L

    private val _remaining = MutableStateFlow<Long?>(null)
    val remaining: StateFlow<Long?> = _remaining
    private val _endOfTrack = MutableStateFlow(false)
    val endOfTrack: StateFlow<Boolean> = _endOfTrack

    private val listener = object : Player.Listener {
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (!playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM && _endOfTrack.value) {
                cancel()
            }
        }
    }

    private val tick = object : Runnable {
        override fun run() {
            val left = endAt - SystemClock.elapsedRealtime()
            if (left <= 0) {
                player?.pause()
                cancel()
            } else {
                _remaining.value = left
                handler.postDelayed(this, 1000)
            }
        }
    }

    fun attach(p: ExoPlayer) {
        player = p
        p.addListener(listener)
    }

    fun detach() {
        cancel()
        player?.removeListener(listener)
        player = null
    }

    fun startMinutes(minutes: Int) {
        cancel()
        endAt = SystemClock.elapsedRealtime() + minutes * 60_000L
        _remaining.value = minutes * 60_000L
        handler.postDelayed(tick, 1000)
    }

    fun startEndOfTrack() {
        cancel()
        _endOfTrack.value = true
        player?.pauseAtEndOfMediaItems = true
    }

    fun cancel() {
        handler.removeCallbacks(tick)
        _remaining.value = null
        _endOfTrack.value = false
        player?.pauseAtEndOfMediaItems = false
    }
}
