package com.playmusic.app

import com.playmusic.app.data.local.*
import com.playmusic.app.data.repository.*
import com.playmusic.app.karaoke.*
import com.playmusic.app.models.*
import com.playmusic.app.player.*
import com.playmusic.app.ui.components.*
import com.playmusic.app.ui.home.*
import com.playmusic.app.ui.karaoke.*
import com.playmusic.app.ui.library.*
import com.playmusic.app.ui.player.*
import com.playmusic.app.ui.settings.*
import com.playmusic.app.ui.theme.*
import com.playmusic.app.ui.youtube.*
import com.playmusic.app.truyen.AmbientMusic
import com.playmusic.app.truyen.Truyen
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
import androidx.media3.session.MediaLibraryService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Dịch vụ phát nhạc nền. ExoPlayer tự xử lý audio focus: khi có cuộc gọi đến (hoặc app khác
 * chiếm âm thanh) nhạc tự tạm dừng, và tự phát lại khi cuộc gọi kết thúc.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PlayerService : MediaLibraryService() {
    private var session: MediaLibrarySession? = null
    private var tree: MusicTree? = null

    override fun onCreate() {
        super.onCreate()
        // bộ xử lý "Giảm giọng nhanh" cho chế độ Karaoke
        val renderers = object : androidx.media3.exoplayer.DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: android.content.Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): androidx.media3.exoplayer.audio.AudioSink =
                androidx.media3.exoplayer.audio.DefaultAudioSink.Builder(context)
                    .setAudioProcessors(arrayOf(KaraokeProcessor(), LevelProcessor()))
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .build()
        }
        LevelProcessor.enabled = getSharedPreferences("playmusic", MODE_PRIVATE).getBoolean("level_on", false)
        val player = ExoPlayer.Builder(this, renderers)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .setUsage(C.USAGE_MEDIA)
                    .build(),
                /* handleAudioFocus = */ true
            )
            .setHandleAudioBecomingNoisy(true)
            .setMediaSourceFactory(
                androidx.media3.exoplayer.source.DefaultMediaSourceFactory(MediaCache.factory(this, YtRequest.factory(this)))
            )
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val t = MusicTree(this).also { tree = it }
        session = MediaLibrarySession.Builder(this, player, t).setSessionActivity(open).build()
        VolumeCtl.attach(this, player)
        SleepTimer.attach(player)
        // phiên âm thanh riêng để gắn Equalizer
        val sessionId = C.generateAudioSessionIdV21(this)
        player.setAudioSessionId(sessionId)
        AudioFx.attach(this, sessionId)
        current = player
        player.addListener(object : Player.Listener {
            override fun onEvents(p: Player, events: Player.Events) {
                if (events.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_IS_PLAYING_CHANGED, Player.EVENT_MEDIA_METADATA_CHANGED)) {
                    val md = p.mediaMetadata
                    PlayerWidget.update(this@PlayerService, md.title?.toString(), md.artist?.toString(), p.isPlaying)
                    // mở nhạc thì truyện dừng, thanh phát chuyển sang nhạc
                    if (p.isPlaying) { Truyen.pause(); Truyen.makeActive(false) }
                }
            }
        })
    }

    companion object {
        /** trình phát đang chạy (để widget điều khiển khi app đang mở dịch vụ) */
        @Volatile var current: ExoPlayer? = null
            private set
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        current = null
        AudioFx.release()
        PlayerWidget.update(this, null, null, false)
        SleepTimer.detach()
        VolumeCtl.detach()
        tree?.release()
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }
}

/**
 * Hẹn giờ tắt nhạc: theo số phút, dừng sau khi hết bài hiện tại, hoặc sau N bài.
 * Tùy chọn giảm dần âm lượng trong 30 giây cuối rồi mới dừng.
 */
object SleepTimer {
    private const val FADE_MS = 30_000L
    private val handler = Handler(Looper.getMainLooper())
    private var player: ExoPlayer? = null
    private var endAt = 0L
    private var fade = false
    private var lastId: String? = null

    private val _remaining = MutableStateFlow<Long?>(null)
    val remaining: StateFlow<Long?> = _remaining
    private val _endOfTrack = MutableStateFlow(false)
    val endOfTrack: StateFlow<Boolean> = _endOfTrack
    /** số bài còn lại trước khi dừng (null nếu không dùng chế độ này) */
    private val _tracksLeft = MutableStateFlow<Int?>(null)
    val tracksLeft: StateFlow<Int?> = _tracksLeft
    /** dừng đọc truyện khi hết chương (trang truyện tự dừng rồi báo về) */
    private val _endOfChapter = MutableStateFlow(false)
    val endOfChapter: StateFlow<Boolean> = _endOfChapter

    private val listener = object : Player.Listener {
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (!playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM &&
                (_endOfTrack.value || _tracksLeft.value != null)) {
                cancel()
            }
        }

        override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
            // bài YouTube kế được nạp thay cho bài cũ (không phải "chuyển bài" của trình phát) nên phải tự nhận ra
            val newYt = reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED &&
                mediaItem?.mediaId?.startsWith("yt:") == true && mediaItem.mediaId != lastId
            lastId = mediaItem?.mediaId
            val left = _tracksLeft.value ?: return
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO || reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK || newYt) {
                val n = left - 1
                _tracksLeft.value = n
                if (n <= 1) player?.pauseAtEndOfMediaItems = true
            }
        }
    }

    private val tick = object : Runnable {
        override fun run() {
            val left = endAt - SystemClock.elapsedRealtime()
            if (left <= 0) {
                player?.pause()
                Truyen.pause()
                cancel()
            } else {
                _remaining.value = left
                if (fade && left < FADE_MS) (left.toFloat() / FADE_MS).coerceIn(0.05f, 1f).let { VolumeCtl.sleep = it; AmbientMusic.sleep = it }
                handler.postDelayed(this, if (fade && left < FADE_MS) 250 else 1000)
            }
        }
    }

    fun attach(p: ExoPlayer) {
        player = p
        p.addListener(listener)
    }

    fun detach() {
        // trình phát nhạc đóng lại mà truyện vẫn đang đọc thì giữ hẹn giờ
        if (!Truyen.playing) cancel()
        player?.removeListener(listener)
        player = null
    }

    fun startMinutes(minutes: Int, fadeOut: Boolean = false) {
        cancel()
        fade = fadeOut
        endAt = SystemClock.elapsedRealtime() + minutes * 60_000L
        _remaining.value = minutes * 60_000L
        handler.postDelayed(tick, 1000)
        Truyen.showTimer(minutes)
    }

    fun startEndOfChapter() {
        cancel()
        _endOfChapter.value = true
        Truyen.showTimer(-1)
    }

    fun startEndOfTrack() {
        cancel()
        _endOfTrack.value = true
        player?.pauseAtEndOfMediaItems = true
    }

    /** Dừng sau n bài (tính cả bài đang phát). */
    fun startAfterTracks(n: Int) {
        if (n <= 1) { startEndOfTrack(); return }
        cancel()
        _tracksLeft.value = n
    }

    fun cancel() {
        handler.removeCallbacks(tick)
        _remaining.value = null
        _endOfTrack.value = false
        _tracksLeft.value = null
        _endOfChapter.value = false
        fade = false
        player?.pauseAtEndOfMediaItems = false
        VolumeCtl.sleep = 1f
        AmbientMusic.sleep = 1f
        Truyen.showTimer(0)
    }
}
