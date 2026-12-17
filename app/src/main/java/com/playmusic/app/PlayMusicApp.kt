package com.playmusic.app

import android.app.Application
import android.content.Context
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL

class PlayMusicApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Thread {
            try {
                YoutubeDL.getInstance().init(this)
                FFmpeg.getInstance().init(this)
            } catch (t: Throwable) {
                YouTube.initError.value = t.message ?: "Không khởi tạo được công cụ tải"
                return@Thread
            }
            // Tự cập nhật yt-dlp nếu đã quá 12 giờ, để tìm và tải không bị YouTube từ chối
            try {
                val prefs = getSharedPreferences("playmusic", Context.MODE_PRIVATE)
                val last = prefs.getLong("ytdlp_updated", 0L)
                if (System.currentTimeMillis() - last > 12 * 3600 * 1000L) {
                    YoutubeDL.getInstance().updateYoutubeDL(this, YoutubeDL.UpdateChannel.NIGHTLY)
                    prefs.edit().putLong("ytdlp_updated", System.currentTimeMillis()).apply()
                }
            } catch (_: Throwable) {
                // không có mạng hoặc GitHub lỗi: dùng bản hiện có
            }
            YouTube.ready.value = true
        }.start()
    }
}
