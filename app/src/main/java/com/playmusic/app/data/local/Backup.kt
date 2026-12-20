package com.playmusic.app.data.local

import com.playmusic.app.*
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
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject

/**
 * Sao lưu / phục hồi dữ liệu cá nhân ra file JSON: playlist, yêu thích, lịch sử, số lần nghe,
 * gu nghe nhạc, lịch sử tìm kiếm và cài đặt. Không sao lưu trạng thái cập nhật APK.
 */
object Backup {
    private val skip = Regex("^(upd_|ytdlp_updated)")

    fun export(ctx: Context, uri: Uri): Int {
        val prefs = ctx.getSharedPreferences("playmusic", Context.MODE_PRIVATE)
        val data = JSONObject()
        var n = 0
        prefs.all.forEach { (k, v) ->
            if (skip.containsMatchIn(k) || v == null) return@forEach
            val e = JSONObject()
            when (v) {
                is String -> e.put("t", "s").put("v", v)
                is Int -> e.put("t", "i").put("v", v)
                is Long -> e.put("t", "l").put("v", v)
                is Boolean -> e.put("t", "b").put("v", v)
                is Float -> e.put("t", "f").put("v", v.toDouble())
                is Set<*> -> e.put("t", "set").put("v", JSONArray(v.map { it.toString() }))
                else -> return@forEach
            }
            data.put(k, e); n++
        }
        val root = JSONObject().put("app", "PlayMusic").put("format", 1)
            .put("createdAt", System.currentTimeMillis()).put("data", data)
        ctx.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(root.toString(2).toByteArray()) }
        return n
    }

    /** Ghi đè dữ liệu bằng bản sao lưu. Trả về số mục đã phục hồi. */
    fun import(ctx: Context, uri: Uri): Int {
        val text = ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) }
        val root = JSONObject(text)
        require(root.optString("app") == "PlayMusic") { "File không phải bản sao lưu PlayMusic" }
        val data = root.getJSONObject("data")
        val ed = ctx.getSharedPreferences("playmusic", Context.MODE_PRIVATE).edit()
        var n = 0
        data.keys().forEach { k ->
            if (skip.containsMatchIn(k)) return@forEach
            val e = data.getJSONObject(k)
            when (e.getString("t")) {
                "s" -> ed.putString(k, e.getString("v"))
                "i" -> ed.putInt(k, e.getInt("v"))
                "l" -> ed.putLong(k, e.getLong("v"))
                "b" -> ed.putBoolean(k, e.getBoolean("v"))
                "f" -> ed.putFloat(k, e.getDouble("v").toFloat())
                "set" -> { val a = e.getJSONArray("v"); ed.putStringSet(k, (0 until a.length()).map { a.getString(it) }.toSet()) }
                else -> return@forEach
            }
            n++
        }
        ed.commit()
        return n
    }
}
