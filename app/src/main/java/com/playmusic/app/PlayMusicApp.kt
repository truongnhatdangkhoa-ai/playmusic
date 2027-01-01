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
import android.app.Application
import android.content.Context
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL

class PlayMusicApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashGuard.install(this)
        com.playmusic.app.truyen.Truyen.init(this)
        Thread {
            try {
                YoutubeDL.getInstance().init(this)
                FFmpeg.getInstance().init(this)
            } catch (t: Throwable) {
                YouTube.initError.value = t.message ?: "Không khởi tạo được công cụ tải"
                return@Thread
            }
            // Dùng ngay bản yt-dlp hiện có, không bắt người dùng chờ cập nhật
            YouTube.ready.value = true
            // Cập nhật ngầm nếu đã quá 12 giờ. Nếu YouTube từ chối, YouTube.retryAfterUpdate sẽ tự cập nhật rồi thử lại.
            try {
                val prefs = getSharedPreferences("playmusic", Context.MODE_PRIVATE)
                val last = prefs.getLong("ytdlp_updated", 0L)
                if (System.currentTimeMillis() - last > 12 * 3600 * 1000L) {
                    YoutubeDL.getInstance().updateYoutubeDL(this, YoutubeDL.UpdateChannel.NIGHTLY)
                    prefs.edit().putLong("ytdlp_updated", System.currentTimeMillis()).apply()
                }
            } catch (_: Throwable) {
                // không có mạng hoặc GitHub lỗi: giữ bản hiện có
            }
        }.start()
    }
}
