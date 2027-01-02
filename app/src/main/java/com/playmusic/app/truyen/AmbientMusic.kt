package com.playmusic.app.truyen

import com.playmusic.app.models.Song
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import org.json.JSONArray
import org.json.JSONObject

/**
 * Nhạc nền nhỏ dưới giọng đọc truyện. Trình phát riêng, không xin quyền phát âm thanh (để không tự ngắt giọng đọc),
 * chạy và dừng theo truyện. Mặc định tắt.
 */
object AmbientMusic {
    private lateinit var app: Context
    private val prefs by lazy { app.getSharedPreferences("playmusic", Context.MODE_PRIVATE) }
    private val handler = Handler(Looper.getMainLooper())
    private var player: ExoPlayer? = null
    private var uris = listOf<String>()

    /** mã nguồn nhạc đang chọn ("" = không dùng) và tên để hiện */
    var source by mutableStateOf("")
        private set
    var label by mutableStateOf("")
        private set
    var volume by mutableFloatStateOf(0.2f)
        private set
    val on get() = source.isNotEmpty()
    val buttonLabel get() = if (on) label else "Nhạc nền"
    /** hẹn giờ tắt nhỏ dần */
    var sleep = 1f
        set(v) { field = v; apply() }

    fun init(ctx: Context) {
        app = ctx
        volume = prefs.getFloat("amb_vol", 0.2f)
        source = prefs.getString("amb_src", "") ?: ""
        label = prefs.getString("amb_label", "") ?: ""
        uris = try { JSONArray(prefs.getString("amb_uris", "[]")).let { a -> List(a.length()) { a.getString(it) } } } catch (_: Exception) { emptyList() }
    }

    fun choose(src: String, name: String, songs: List<Song>) {
        val changed = src != source
        source = src; label = name
        setSongs(songs, changed)
        prefs.edit().putString("amb_src", src).putString("amb_label", name).apply()
        Truyen.eval("window.KY&&KY.bg(${JSONObject.quote(buttonLabel)})")
    }

    /** danh sách bài của nguồn đang chọn có thể đổi (thêm bài vào playlist): cập nhật mà không ngắt bài đang phát */
    fun refresh(songs: List<Song>) { if (on) setSongs(songs, false) }

    private fun setSongs(songs: List<Song>, restart: Boolean) {
        val l = songs.take(300).map { it.uri.toString() }
        if (l == uris && !restart) return
        uris = l
        prefs.edit().putString("amb_uris", JSONArray(l).toString()).apply()
        if (restart) { release(); follow(Truyen.playing) }
    }

    fun changeVolume(v: Float) { volume = v.coerceIn(0.02f, 0.6f); apply(); prefs.edit().putFloat("amb_vol", volume).apply() }
    private fun apply() { player?.volume = volume * sleep }

    val playing get() = player?.isPlaying == true

    fun follow(story: Boolean) {
        handler.removeCallbacksAndMessages(null)
        if (!story) { player?.pause(); handler.postDelayed({ release() }, 10 * 60_000L); return }
        if (!on || uris.isEmpty()) return
        val p = player ?: ExoPlayer.Builder(app)
            .setAudioAttributes(AudioAttributes.Builder().setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).setUsage(C.USAGE_MEDIA).build(), false)
            .build().also { p ->
                player = p
                p.setMediaItems(uris.map { MediaItem.fromUri(Uri.parse(it)) })
                p.shuffleModeEnabled = uris.size > 1
                p.repeatMode = Player.REPEAT_MODE_ALL
                if (uris.size > 1) p.seekTo(uris.indices.random(), 0)
                p.addListener(object : Player.Listener {
                    // bài hỏng hoặc đã xoá: bỏ qua, hết bài thì thôi
                    override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                        if (p.mediaItemCount <= 1) { release(); return }
                        p.removeMediaItem(p.currentMediaItemIndex); p.prepare()
                    }
                })
                p.prepare()
            }
        apply()
        p.play()
    }

    private fun release() { player?.release(); player = null }
}
