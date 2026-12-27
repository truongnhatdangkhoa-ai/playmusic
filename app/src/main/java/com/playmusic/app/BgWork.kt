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
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * Việc chạy nền (tách beat, tải nhạc, tải video, lưu bản thu). Trạng thái nằm ở đây chứ không nằm trong
 * màn hình, nên đóng giao diện rồi mở lại vẫn thấy tiến độ. WorkService giữ app sống trong lúc chạy.
 */
object BgWork {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    class Task(val title: String, val job: Job, @Volatile var progress: Float? = null, @Volatile var stage: String = "")
    val tasks = ConcurrentHashMap<String, Task>()

    /** Màn hình đang mở (null khi giao diện đã đóng) */
    @Volatile var vm: PlayerVM? = null
    /** Người dùng đang nhìn thấy app */
    @Volatile var visible = false

    // trạng thái cho giao diện
    val downloads = mutableStateMapOf<String, Float>()      // 0..100 đang tải, -1 đã xong
    val videoDownloads = mutableStateMapOf<String, Float>() // 0..100 đang tải, -1 đã xong
    var beatStage by mutableStateOf<String?>(null)
    var beatProgress by mutableStateOf(0f)
    var beatTitle by mutableStateOf<String?>(null)
    var beatTargetId by mutableStateOf<String?>(null)
    var beatSaving by mutableStateOf(false)
    var beatJob: Job? = null

    /** Chạy một việc nền kèm thông báo tiến độ. */
    fun run(ctx: Context, id: String, title: String, block: suspend () -> Unit): Job {
        val job = scope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) { block() }
        val task = Task(title, job)
        // chỉ xóa đúng việc này: hủy rồi bấm tải lại ngay thì việc mới dùng chung mã không bị xóa nhầm
        job.invokeOnCompletion { tasks.remove(id, task) }
        tasks[id] = task
        try {
            ContextCompat.startForegroundService(ctx, Intent(ctx, WorkService::class.java))
        } catch (_: Exception) {
            // hệ thống không cho chạy dịch vụ lúc này: việc vẫn chạy khi app còn mở
        }
        job.start()
        return job
    }

    fun progress(id: String, p: Float?, stage: String = "") {
        tasks[id]?.let { it.progress = p; it.stage = stage }
    }

    /** Báo kết quả: trong app thì hiện dòng nhắn, ngoài app thì hiện thông báo. */
    fun report(ctx: Context, msg: String) {
        val v = vm
        if (v != null) v.status = msg
        if (v != null && visible) return
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (android.os.Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel("done", "Việc đã xong", NotificationManager.IMPORTANCE_DEFAULT))
        val n = NotificationCompat.Builder(ctx, "done")
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("PlayMusic")
            .setContentText(msg)
            .setStyle(NotificationCompat.BigTextStyle().bigText(msg))
            .setContentIntent(openApp(ctx))
            .setAutoCancel(true)
            .build()
        try { NotificationManagerCompat.from(ctx).notify(msg.hashCode(), n) } catch (_: SecurityException) {}
    }

    fun openApp(ctx: Context): PendingIntent = PendingIntent.getActivity(
        ctx, 7, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
}

/** Dịch vụ giữ app chạy khi tắt màn hình hoặc đóng giao diện, hiện tiến độ trên thanh thông báo. */
class WorkService : Service() {
    companion object {
        private const val CANCEL = "com.playmusic.app.work.CANCEL"
        private const val ID = 77
        private const val CHANNEL = "work"
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var lastStart = 0
    private var watching = false
    private var wake: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        if (android.os.Build.VERSION.SDK_INT >= 26) getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL, "Đang xử lý", NotificationManager.IMPORTANCE_LOW))
        wake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "PlayMusic:work")
            .apply { setReferenceCounted(false); acquire(60 * 60_000L) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStart = startId
        try {
            ServiceCompat.startForeground(this, ID, build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } catch (_: Exception) { stopSelf(); return START_NOT_STICKY }
        if (intent?.action == CANCEL) BgWork.tasks.values.forEach { it.job.cancel() }
        if (!watching) {
            watching = true
            scope.launch {
                while (true) {
                    if (BgWork.tasks.isEmpty() && stopSelfResult(lastStart)) return@launch
                    if (BgWork.tasks.isNotEmpty())
                        try { NotificationManagerCompat.from(this@WorkService).notify(ID, build()) } catch (_: SecurityException) {}
                    delay(800)
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun build(): Notification {
        val list = BgWork.tasks.values.toList()
        val first = list.firstOrNull()
        val b = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(if (list.size > 1) "PlayMusic: ${list.size} việc đang chạy" else first?.title ?: "PlayMusic")
            .setContentText(
                if (list.size > 1) list.joinToString(" • ") { it.title }
                else listOfNotNull(first?.stage?.ifBlank { null }, first?.progress?.let { "${(it * 100).toInt()}%" }).joinToString(" ")
            )
            .setOngoing(true).setOnlyAlertOnce(true).setSilent(true)
            .setContentIntent(BgWork.openApp(this))
        if (list.isNotEmpty()) {
            val p = if (list.size == 1) first?.progress else list.mapNotNull { it.progress }.ifEmpty { null }?.average()?.toFloat()
            b.setProgress(100, ((p ?: 0f) * 100).toInt(), p == null)
            b.addAction(0, if (list.size > 1) "Hủy tất cả" else "Hủy", PendingIntent.getService(
                this, 8, Intent(this, WorkService::class.java).setAction(CANCEL), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
        }
        return b.build()
    }

    override fun onDestroy() {
        scope.cancel()
        try { wake?.release() } catch (_: Exception) {}
        super.onDestroy()
    }
}
