package com.playmusic.app.player

import com.playmusic.app.data.repository.NewPipeSource
import com.playmusic.app.data.repository.YtRequest
import android.content.Context
import android.net.ConnectivityManager
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlin.math.abs

/** Trạng thái của nhạc mà hình phải chạy theo */
data class AudioClock(val positionMs: Long, val playing: Boolean, val speed: Float)

/** Cách kéo hình về khớp nhạc: lệch ít thì chạy nhanh/chậm hơn một chút, lệch nhiều thì tua. */
object BackdropSync {
    const val HARD_MS = 2500L
    private const val PAUSED_MS = 300L

    class Step(val seek: Boolean, val speed: Float)

    /** [driftMs] = nhạc trừ hình (dương: hình đang chậm) */
    fun step(driftMs: Long, playing: Boolean, audioSpeed: Float): Step {
        val d = abs(driftMs)
        if (d > (if (playing) HARD_MS else PAUSED_MS)) return Step(true, audioSpeed)
        val nudge = when { !playing || d < 80 -> 0f; d < 500 -> 0.08f; else -> 0.25f }
        return Step(false, audioSpeed * (1f + if (driftMs > 0) nudge else -nudge))
    }
}

/**
 * Video chạy làm nền màn hình hát. Chỉ có hình: tiếng luôn do trình phát nhạc chính phát ra (bài gốc hoặc beat),
 * hình tự bám theo khi tạm dừng, tua, đổi tốc độ. Lỗi hoặc nghẽn mạng thì [visible] = false để lộ ảnh bìa.
 */
@OptIn(UnstableApi::class)
class KaraokeBackdrop(private val ctx: Context) {
    var player by mutableStateOf<ExoPlayer?>(null)
        private set
    /** có hình và đang khớp nhạc; false thì hiện ảnh bìa */
    var visible by mutableStateOf(false)
        private set
    var ratio by mutableFloatStateOf(16f / 9f)
        private set

    /** Nơi lấy địa chỉ video (bài thử thay bằng file có sẵn) */
    internal var source: suspend (String, Int) -> String = { id, h -> NewPipeSource.videoOnly(id, h) }

    private fun metered(): Boolean =
        (ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager)?.isActiveNetworkMetered ?: true

    /** Chạy tới khi bị hủy (đổi bài, tắt nền video, rời màn hình). Mất mạng thì thử lại vài lần. */
    suspend fun run(ytId: String, lowData: Boolean, clock: () -> AudioClock) {
        delay(600) // lướt nhanh qua nhiều bài thì không tải
        for (wait in RETRY_MS) {
            try {
                val url = source(ytId, if (lowData || metered()) 360 else 480)
                play(url, clock)
            } catch (e: CancellationException) {
                throw e
            } catch (e: IllegalStateException) {
                Log.i(TAG, "không có video nền: ${e.message}"); return
            } catch (e: Exception) {
                Log.i(TAG, "video nền lỗi, dùng ảnh bìa: $e")
            }
            NewPipeSource.forget(ytId) // link có thể đã hết hạn
            delay(wait)
        }
    }

    /** Phát và bám theo nhạc; chỉ thoát khi lỗi hoặc bị hủy */
    private suspend fun play(url: String, clock: () -> AudioClock) {
        var error: PlaybackException? = null
        var hasFrame = false
        val p = ExoPlayer.Builder(ctx)
            // nạp trước ít thôi để đỡ tốn mạng khi bỏ dở bài
            .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(15_000, 30_000, 1_000, 2_000).build())
            .build()
        try {
            p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true).build()
            p.volume = 0f
            p.addListener(object : Player.Listener {
                override fun onPlayerError(e: PlaybackException) { error = e }
                override fun onRenderedFirstFrame() { hasFrame = true }
                override fun onVideoSizeChanged(s: VideoSize) {
                    if (s.width > 0 && s.height > 0) ratio = s.width * s.pixelWidthHeightRatio / s.height
                }
            })
            p.setMediaSource(ProgressiveMediaSource.Factory(YtRequest.factory(ctx)).createMediaSource(MediaItem.fromUri(url)))
            var expected = clock().positionMs // vị trí nhạc suy ra từ lần tua gần nhất
            p.seekTo(expected)
            p.prepare()
            player = p
            var last = SystemClock.elapsedRealtime()
            var stalledAt = last
            var wantSeek = false
            while (true) {
                error?.let { throw it }
                val now = SystemClock.elapsedRealtime()
                val c = clock()
                if (c.playing) expected += ((now - last) * c.speed).toLong()
                last = now
                val dur = p.duration
                val end = if (dur == C.TIME_UNSET) Long.MAX_VALUE else (dur - 200).coerceAtLeast(0)
                val target = c.positionMs.coerceIn(0, end)
                val drift = target - p.currentPosition
                val s = BackdropSync.step(drift, c.playing, c.speed)
                val buffering = p.playbackState == Player.STATE_BUFFERING
                // đang nạp dở thì chỉ tua lại khi người hát vừa nhảy sang chỗ khác
                val seek = s.seek && (!buffering || abs(target - expected.coerceIn(0, end)) > BackdropSync.HARD_MS)
                // chờ thấy lệch hai nhịp liền: lúc đổi bài gốc/beat vị trí nhạc có thể nhảy trong chốc lát
                if (seek && wantSeek) { p.seekTo(target); expected = c.positionMs; wantSeek = false } else wantSeek = seek
                if (p.playbackParameters.speed != s.speed) p.playbackParameters = PlaybackParameters(s.speed)
                p.playWhenReady = c.playing && target < end
                if (!buffering) stalledAt = now
                visible = hasFrame && now - stalledAt < STALL_MS
                delay(TICK_MS)
            }
        } finally {
            visible = false
            player = null
            p.release()
        }
    }

    private companion object {
        const val TAG = "KaraokeBackdrop"
        const val TICK_MS = 150L
        const val STALL_MS = 3000L
        val RETRY_MS = longArrayOf(10_000, 30_000, 60_000, 120_000)
    }
}
