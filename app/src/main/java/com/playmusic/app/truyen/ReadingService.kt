package com.playmusic.app.truyen

import com.playmusic.app.*
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

/** Giữ app chạy khi tắt màn hình trong lúc nghe truyện, và hiện nút điều khiển trên màn hình khoá, tai nghe. */
class ReadingService : Service() {
    companion object {
        private const val CHANNEL = "doc_truyen"
        private const val ID = 78
        private const val ACTION = "com.playmusic.app.truyen.MEDIA"
        private const val KEEP_PAUSED = 15 * 60_000L
        private var inst: ReadingService? = null

        fun start(ctx: Context) {
            if (inst != null) { refresh(); return }
            try { ContextCompat.startForegroundService(ctx, Intent(ctx, ReadingService::class.java)) } catch (_: Exception) {
                // hệ thống không cho chạy dịch vụ lúc này: truyện vẫn đọc khi app còn mở
            }
        }
        fun refresh() { inst?.update() }
    }

    private val handler = Handler(Looper.getMainLooper())
    private var wake: PowerManager.WakeLock? = null
    private lateinit var session: MediaSession
    private var shown = ""
    // tạm dừng quá lâu, hoặc đã chuyển sang nghe nhạc: cất bảng điều khiển đi
    private val quit = Runnable { stopSelf() }

    override fun onCreate() {
        super.onCreate()
        inst = this
        if (Build.VERSION.SDK_INT >= 26) getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL, "Đang đọc truyện", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
        session = MediaSession(this, "truyen")
        session.setCallback(object : MediaSession.Callback() {
            override fun onPlay() = Truyen.play()
            override fun onPause() = Truyen.pause()
            override fun onStop() = Truyen.pause()
            override fun onSkipToNext() = Truyen.next()
            override fun onSkipToPrevious() = Truyen.prev()
            override fun onFastForward() = Truyen.next()
            override fun onRewind() = Truyen.prev()
            override fun onSeekTo(pos: Long) = Truyen.seek(Math.round(pos / 1000.0))
            override fun onCustomAction(action: String, extras: android.os.Bundle?) = act(action)
        })
        session.isActive = true
        Truyen.listenNoisy(this)
        wake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "KyKy:truyen").apply { setReferenceCounted(false) }
    }

    private fun act(a: String) {
        when (a) {
            "play" -> Truyen.play()
            "pause" -> Truyen.pause()
            "next" -> Truyen.next()
            "prev" -> Truyen.prev()
            "nextCh" -> Truyen.nextChapter()
            "prevCh" -> Truyen.prevChapter()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // gọi bằng startForegroundService thì luôn phải hiện thông báo, kể cả khi vừa dừng đọc
        ServiceCompat.startForeground(this, ID, build(), if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0)
        if (intent?.action == ACTION) act(intent.getStringExtra("m") ?: "")
        shown = ""
        update()
        return START_NOT_STICKY
    }

    private fun update() {
        val b = Truyen.current
        val on = Truyen.playing
        if (on) wake?.acquire(4 * 3600_000L) else wake?.let { if (it.isHeld) it.release() }
        handler.removeCallbacks(quit)
        if (!on) handler.postDelayed(quit, if (Truyen.active) KEEP_PAUSED else 0)
        val key = "$on|${b?.title}|${b?.ct}|${b?.si}|${b?.n}"
        if (key == shown || b == null) return
        shown = key
        session.setMetadata(MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, b.ct.ifEmpty { b.title })
            .putString(MediaMetadata.METADATA_KEY_ARTIST, b.title)
            .putLong(MediaMetadata.METADATA_KEY_DURATION, b.n * 1000L).build())
        session.setPlaybackState(PlaybackState.Builder()
            .setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_STOP or
                PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS or PlaybackState.ACTION_FAST_FORWARD or
                PlaybackState.ACTION_REWIND or PlaybackState.ACTION_SEEK_TO)
            .addCustomAction("prevCh", "Chương trước", android.R.drawable.ic_media_previous)
            .addCustomAction("nextCh", "Chương sau", android.R.drawable.ic_media_next)
            // mỗi câu tính là một giây để thanh tua trên màn hình khoá kéo được tới từng câu
            .setState(if (on) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED, b.si * 1000L, 0f).build())
        getSystemService(NotificationManager::class.java).notify(ID, build())
    }

    private fun button(icon: Int, label: String, m: String, code: Int) = Notification.Action.Builder(
        android.graphics.drawable.Icon.createWithResource(this, icon), label,
        PendingIntent.getService(this, code, Intent(this, ReadingService::class.java).setAction(ACTION).putExtra("m", m),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    ).build()

    private fun build(): Notification {
        val b = Truyen.current
        val on = Truyen.playing
        @Suppress("DEPRECATION")
        val n = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL) else Notification.Builder(this).setPriority(Notification.PRIORITY_LOW)
        return n.setSmallIcon(if (on) android.R.drawable.ic_media_play else android.R.drawable.ic_media_pause)
            .setContentTitle(b?.ct?.ifEmpty { b.title } ?: "Đọc truyện")
            .setContentText(b?.title ?: "")
            .setSubText(if (b != null && b.n > 0) "Câu ${b.si + 1}/${b.n}" else null)
            .setContentIntent(BgWork.openApp(this))
            .setOngoing(on).setShowWhen(false).setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .addAction(button(android.R.drawable.ic_media_previous, "Chương trước", "prevCh", 11))
            .addAction(button(android.R.drawable.ic_media_rew, "Câu trước", "prev", 12))
            .addAction(if (on) button(android.R.drawable.ic_media_pause, "Tạm dừng", "pause", 13) else button(android.R.drawable.ic_media_play, "Đọc", "play", 14))
            .addAction(button(android.R.drawable.ic_media_ff, "Câu sau", "next", 15))
            .addAction(button(android.R.drawable.ic_media_next, "Chương sau", "nextCh", 16))
            .setStyle(Notification.MediaStyle().setMediaSession(session.sessionToken).setShowActionsInCompactView(1, 2, 3))
            .build()
    }

    override fun onDestroy() {
        handler.removeCallbacks(quit)
        unregisterReceiver(Truyen.noisy)
        wake?.let { if (it.isHeld) it.release() }
        session.release()
        inst = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
