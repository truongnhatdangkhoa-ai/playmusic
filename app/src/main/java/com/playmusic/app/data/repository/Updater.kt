package com.playmusic.app.data.repository

import com.playmusic.app.*
import com.playmusic.app.data.local.*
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
import android.app.DownloadManager
import android.content.Context
import android.os.Environment
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class UpdateInfo(val version: String, val code: Int, val apkUrl: String)

/** Tự cập nhật từ GitHub Releases của repo (mỗi lần push lên main, CI tạo một release mới). */
object Updater {
    private const val LATEST = "https://api.github.com/repos/truongnhatdangkhoa-ai/playmusic/releases/latest"

    /** tên file trong bản phát hành: bản điện thoại (64-bit) và bản TV/box (32-bit và 64-bit) */
    private const val PHONE_APK = "PlayMusic.apk"
    private const val TV_APK = "PlayMusic-TV.apk"

    suspend fun check(): UpdateInfo? = withContext(Dispatchers.IO) {
        val conn = URL(LATEST).openConnection() as HttpURLConnection
        try {
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            conn.connectTimeout = 10_000
            conn.readTimeout = 10_000
            if (conn.responseCode != 200) return@withContext null
            val json = JSONObject(conn.inputStream.bufferedReader().readText())
            val tag = json.optString("tag_name").removePrefix("v")
            val code = tag.substringAfterLast('.').toIntOrNull() ?: return@withContext null
            if (code <= BuildConfig.VERSION_CODE) return@withContext null
            val assets = json.optJSONArray("assets") ?: return@withContext null
            val apks = (0 until assets.length()).map { assets.getJSONObject(it) }.filter { it.optString("name").endsWith(".apk") }
            // app đang chạy 32-bit (đa số TV, box): chỉ bản TV có thư viện 32-bit, cài bản điện thoại sẽ hỏng
            val want = if (android.os.Process.is64Bit()) PHONE_APK else TV_APK
            val a = apks.firstOrNull { it.optString("name") == want }
                ?: (if (want == PHONE_APK) apks.firstOrNull() else null) ?: return@withContext null
            UpdateInfo(tag, code, a.getString("browser_download_url"))
        } finally {
            conn.disconnect()
        }
    }

    // ---- Tải ngầm bằng trình tải của hệ thống (vẫn chạy khi thoát app) ----
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("playmusic", Context.MODE_PRIVATE)
    private fun dm(ctx: Context) = ctx.getSystemService(DownloadManager::class.java)

    data class BgState(val version: String, val progress: Float?, val done: Boolean, val failed: Boolean)

    fun startBackground(ctx: Context, info: UpdateInfo) {
        val p = prefs(ctx)
        // đã tải xong đúng bản này thì không tải lại
        if (p.getString("upd_ver", null) == info.version && state(ctx)?.done == true) return
        p.getLong("upd_id", -1L).takeIf { it >= 0 }?.let { try { dm(ctx).remove(it) } catch (_: Exception) {} }
        val req = DownloadManager.Request(Uri.parse(info.apkUrl))
            .setTitle("PlayMusic ${info.version}")
            .setDescription("Đang tải bản cập nhật")
            .setMimeType("application/vnd.android.package-archive")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
            .setDestinationInExternalFilesDir(ctx, Environment.DIRECTORY_DOWNLOADS, "PlayMusic-${info.version}.apk")
            .setAllowedOverMetered(true)
            .setAllowedOverRoaming(true)
        val id = dm(ctx).enqueue(req)
        p.edit().putLong("upd_id", id).putString("upd_ver", info.version).putInt("upd_code", info.code).apply()
    }

    /** Trạng thái bản cập nhật đang/đã tải ngầm; null nếu không có hoặc đã cài rồi. */
    fun state(ctx: Context): BgState? {
        val p = prefs(ctx)
        val id = p.getLong("upd_id", -1L)
        if (id < 0) return null
        if (p.getInt("upd_code", 0) <= BuildConfig.VERSION_CODE) { clear(ctx); return null }
        val ver = p.getString("upd_ver", "") ?: ""
        dm(ctx).query(DownloadManager.Query().setFilterById(id))?.use { c ->
            if (!c.moveToFirst()) { clear(ctx); return null }
            val status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            val done = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
            val total = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
            return BgState(
                version = ver,
                progress = if (total > 0) done.toFloat() / total else null,
                done = status == DownloadManager.STATUS_SUCCESSFUL,
                failed = status == DownloadManager.STATUS_FAILED,
            )
        }
        return null
    }

    fun clear(ctx: Context) {
        val p = prefs(ctx)
        p.getLong("upd_id", -1L).takeIf { it >= 0 }?.let { try { dm(ctx).remove(it) } catch (_: Exception) {} }
        p.edit().remove("upd_id").remove("upd_ver").remove("upd_code").apply()
    }

    fun isOurDownload(ctx: Context, id: Long) = prefs(ctx).getLong("upd_id", -1L) == id

    /** Mở trình cài đặt cho bản đã tải ngầm. Trả về false nếu cần bật quyền cài trước. */
    fun installDownloaded(ctx: Context): Boolean {
        val id = prefs(ctx).getLong("upd_id", -1L)
        if (id < 0) return false
        if (android.os.Build.VERSION.SDK_INT >= 26 && !ctx.packageManager.canRequestPackageInstalls()) {
            ctx.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return false
        }
        val uri = dm(ctx).getUriForDownloadedFile(id) ?: return false
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        return true
    }
}
