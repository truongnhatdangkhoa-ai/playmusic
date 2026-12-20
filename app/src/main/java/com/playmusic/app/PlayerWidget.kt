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
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

/** Widget điều khiển nhạc ngoài màn hình chính: tên bài, bài trước / phát-dừng / bài kế. */
class PlayerWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        val p = PlayerService.current
        val md = p?.mediaMetadata
        render(ctx, mgr, ids, md?.title?.toString(), md?.artist?.toString(), p?.isPlaying == true)
    }

    companion object {
        fun update(ctx: Context, title: String?, artist: String?, playing: Boolean) {
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, PlayerWidget::class.java))
            if (ids.isNotEmpty()) render(ctx, mgr, ids, title, artist, playing)
        }

        private fun action(ctx: Context, a: String, code: Int): PendingIntent =
            PendingIntent.getBroadcast(
                ctx, code, Intent(ctx, WidgetActionReceiver::class.java).setAction(a),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

        private fun render(ctx: Context, mgr: AppWidgetManager, ids: IntArray, title: String?, artist: String?, playing: Boolean) {
            val v = RemoteViews(ctx.packageName, R.layout.widget_player)
            v.setTextViewText(R.id.widget_title, title ?: "PlayMusic")
            v.setTextViewText(R.id.widget_artist, artist ?: if (title == null) "Chạm để mở" else "")
            v.setImageViewResource(
                R.id.widget_toggle,
                if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
            )
            v.setOnClickPendingIntent(R.id.widget_prev, action(ctx, WidgetActionReceiver.PREV, 1))
            v.setOnClickPendingIntent(R.id.widget_toggle, action(ctx, WidgetActionReceiver.TOGGLE, 2))
            v.setOnClickPendingIntent(R.id.widget_next, action(ctx, WidgetActionReceiver.NEXT, 3))
            v.setOnClickPendingIntent(
                R.id.widget_root,
                PendingIntent.getActivity(
                    ctx, 4, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
            mgr.updateAppWidget(ids, v)
        }
    }
}

/** Nút trên widget: điều khiển trình phát đang chạy; nếu chưa chạy thì mở app. */
class WidgetActionReceiver : BroadcastReceiver() {
    companion object {
        const val PREV = "com.playmusic.app.widget.PREV"
        const val TOGGLE = "com.playmusic.app.widget.TOGGLE"
        const val NEXT = "com.playmusic.app.widget.NEXT"
    }

    override fun onReceive(ctx: Context, intent: Intent) {
        val p = PlayerService.current
        if (p == null || p.mediaItemCount == 0) {
            ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        }
        when (intent.action) {
            PREV -> if (p.currentPosition > 3000) p.seekTo(0) else p.seekToPreviousMediaItem()
            TOGGLE -> if (p.isPlaying) p.pause() else { if (p.playbackState == androidx.media3.common.Player.STATE_IDLE) p.prepare(); p.play() }
            NEXT -> p.seekToNextMediaItem()
        }
    }
}
