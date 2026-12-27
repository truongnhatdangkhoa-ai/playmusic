package com.playmusic.app.player

import com.playmusic.app.*
import com.playmusic.app.data.local.*
import com.playmusic.app.data.repository.*
import com.playmusic.app.karaoke.*
import com.playmusic.app.models.*
import com.playmusic.app.ui.components.*
import com.playmusic.app.ui.home.*
import com.playmusic.app.ui.karaoke.*
import com.playmusic.app.ui.library.*
import com.playmusic.app.ui.player.*
import com.playmusic.app.ui.settings.*
import com.playmusic.app.ui.theme.*
import com.playmusic.app.ui.youtube.*
import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer

/** Quản lý âm lượng trình phát: gộp giảm dần của hẹn giờ và chuyển bài mượt để hai việc không giẫm lên nhau. */
object VolumeCtl {
    private const val TICK = 60L
    private val handler = Handler(Looper.getMainLooper())
    private var player: ExoPlayer? = null
    /** số giây nhỏ dần/lớn dần khi chuyển bài, 0 = tắt */
    var fadeSec = 0
        set(v) { field = v; kick() }
    /** đang hát karaoke/thu âm thì không làm mượt */
    var paused = false
        set(v) { field = v; kick() }
    var sleep = 1f
        set(v) { field = v; apply() }
    private var fade = 1f

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) = kick()
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = kick()
        override fun onPositionDiscontinuity(o: Player.PositionInfo, n: Player.PositionInfo, reason: Int) = kick()
    }
    private val tick = object : Runnable {
        override fun run() {
            val p = player ?: return
            fade = compute(p)
            apply()
            if (p.isPlaying && fadeSec > 0 && !paused) handler.postDelayed(this, nextDelay(p))
        }
    }

    /** Giữa bài âm lượng không đổi: ngủ tới gần đoạn nhỏ dần thay vì tính lại 16 lần mỗi giây (đỡ tốn pin) */
    private fun nextDelay(p: ExoPlayer): Long {
        val dur = p.duration
        if (dur == C.TIME_UNSET) return TICK
        if (dur < 30_000) return 1000
        val speed = p.playbackParameters.speed.coerceAtLeast(0.1f)
        val out = fadeSec * 1000f * speed
        val pos = p.currentPosition
        if (pos < out * 0.6f) return TICK
        return ((dur - out - pos) / speed).toLong().coerceIn(TICK, 1000)
    }

    private fun compute(p: ExoPlayer): Float {
        val dur = p.duration
        if (fadeSec <= 0 || paused || dur == C.TIME_UNSET || dur < 30_000) return 1f
        val out = fadeSec * 1000f * p.playbackParameters.speed.coerceAtLeast(0.1f)
        val inMs = out * 0.6f
        val pos = p.currentPosition.toFloat()
        // cong nhẹ để tai nghe thấy đều
        val a = (pos / inMs).coerceIn(0.03f, 1f)
        val b = ((dur - pos) / out).coerceIn(0.03f, 1f)
        val x = minOf(a, b)
        return x * (2 - x)
    }

    private fun kick() { handler.removeCallbacks(tick); if (player != null) tick.run() }
    private fun apply() { player?.volume = (sleep * fade).coerceIn(0f, 1f) }

    fun attach(ctx: Context, p: ExoPlayer) {
        player = p
        fadeSec = ctx.getSharedPreferences("playmusic", Context.MODE_PRIVATE).getInt("fade_sec", 0)
        sleep = 1f
        p.addListener(listener)
    }

    fun detach() { handler.removeCallbacks(tick); player?.removeListener(listener); player = null }
}
