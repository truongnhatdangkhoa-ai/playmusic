package com.playmusic.app

import android.app.Application
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL

class PlayMusicApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Thread {
            try {
                YoutubeDL.getInstance().init(this)
                FFmpeg.getInstance().init(this)
                YouTube.ready.value = true
            } catch (t: Throwable) {
                YouTube.initError.value = t.message ?: "Không khởi tạo được công cụ tải"
            }
        }.start()
    }
}
