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
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Ghi lại lỗi làm app tự đóng và đếm số lần lỗi ngay lúc mở.
 * Lỗi lúc mở 2 lần liên tiếp thì MainActivity chuyển sang SafeActivity (chế độ an toàn).
 */
object CrashGuard {
    private const val EARLY_MS = 15_000L
    private const val LIMIT = 2
    private var startedAt = 0L

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("crashguard", Context.MODE_PRIVATE)
    private fun file(ctx: Context) = File(ctx.filesDir, "last_crash.txt")

    fun install(ctx: Context) {
        startedAt = SystemClock.elapsedRealtime()
        // vừa cập nhật bản khác: đếm lại từ đầu
        val p = prefs(ctx)
        if (p.getInt("ver", 0) != BuildConfig.VERSION_CODE)
            p.edit().putInt("ver", BuildConfig.VERSION_CODE).putInt("early", 0).commit()
        val old = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try {
                val time = SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.US).format(Date())
                file(ctx).writeText(
                    "PlayMusic ${BuildConfig.VERSION_NAME} • $time\n${Build.MANUFACTURER} ${Build.MODEL} • Android ${Build.VERSION.RELEASE}\n" +
                        "Luồng: ${t.name}\n\n" + e.stackTraceToString().take(12_000)
                )
                val ed = p.edit().putBoolean("unseen", true)
                if (SystemClock.elapsedRealtime() - startedAt < EARLY_MS) ed.putInt("early", p.getInt("early", 0) + 1)
                ed.commit()
            } catch (_: Throwable) {}
            old?.uncaughtException(t, e)
        }
    }

    fun needSafeMode(ctx: Context) = prefs(ctx).getInt("early", 0) >= LIMIT

    /** App đã mở ổn định: xóa bộ đếm */
    fun watchStable(ctx: Context) {
        Handler(Looper.getMainLooper()).postDelayed({ reset(ctx) }, EARLY_MS)
    }

    fun reset(ctx: Context) { prefs(ctx).edit().putInt("early", 0).apply() }

    fun lastCrash(ctx: Context): String? = try { file(ctx).takeIf { it.exists() }?.readText() } catch (_: Exception) { null }

    /** Có lỗi mới chưa báo cho người dùng (chỉ trả về true một lần) */
    fun takeUnseen(ctx: Context): Boolean {
        val p = prefs(ctx)
        if (!p.getBoolean("unseen", false)) return false
        p.edit().putBoolean("unseen", false).apply()
        return true
    }

    fun clear(ctx: Context) { file(ctx).delete() }

    fun copy(ctx: Context) {
        val text = lastCrash(ctx) ?: return
        ctx.getSystemService(android.content.ClipboardManager::class.java)
            .setPrimaryClip(android.content.ClipData.newPlainText("Lỗi PlayMusic", text))
    }
}
