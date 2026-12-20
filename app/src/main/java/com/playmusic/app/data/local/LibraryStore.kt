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
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/**
 * Dữ liệu thư viện mới (thêm khóa mới, không đụng khóa cũ để bản cũ nâng cấp không mất dữ liệu):
 * - play_counts: số lần nghe từng bài
 * - play_history: lịch sử nghe có thời gian (tối đa 300)
 * - hidden_folders, min_dur_s: quản lý thư mục
 * - song_sort: cách sắp xếp danh sách
 */
class LibraryStore(private val prefs: SharedPreferences) {
    val playCounts = HashMap<String, Int>()
    val history = ArrayList<PlayEvent>()

    init {
        try {
            val o = JSONObject(prefs.getString("play_counts", "{}") ?: "{}")
            o.keys().forEach { playCounts[it] = o.getInt(it) }
        } catch (_: Exception) {}
        try {
            val a = JSONArray(prefs.getString("play_history", "[]") ?: "[]")
            for (i in 0 until a.length()) {
                val j = a.getJSONObject(i)
                history += PlayEvent(j.getString("id"), j.getLong("t"))
            }
        } catch (_: Exception) {}
        // nâng cấp từ bản cũ: chưa có lịch sử thì lấy "recent" làm lịch sử ban đầu
        if (history.isEmpty()) {
            val now = System.currentTimeMillis()
            prefs.getString("recent", "")!!.split(",").filter { it.isNotBlank() }
                .forEachIndexed { i, id -> history += PlayEvent(id, now - i * 60_000L) }
        }
    }

    /** Ghi một lần nghe đã tính (nghe đủ lâu). */
    fun addPlay(id: String) {
        playCounts[id] = (playCounts[id] ?: 0) + 1
        history.add(0, PlayEvent(id, System.currentTimeMillis()))
        while (history.size > 300) history.removeAt(history.size - 1)
        save()
    }

    fun clearHistory() {
        history.clear()
        save()
    }

    fun forget(ids: Set<String>) {
        ids.forEach { playCounts.remove(it) }
        history.removeAll { it.mediaId in ids }
        save()
    }

    var hiddenFolders: Set<String>
        get() = prefs.getStringSet("hidden_folders", emptySet())!!.toSet()
        set(v) { prefs.edit().putStringSet("hidden_folders", v).apply() }

    var minDurationSec: Int
        get() = prefs.getInt("min_dur_s", 10)
        set(v) { prefs.edit().putInt("min_dur_s", v).apply() }

    var sort: SongSort
        get() = try { SongSort.valueOf(prefs.getString("song_sort", "TITLE")!!) } catch (_: Exception) { SongSort.TITLE }
        set(v) { prefs.edit().putString("song_sort", v.name).apply() }

    private fun save() {
        val o = JSONObject()
        playCounts.forEach { (k, v) -> o.put(k, v) }
        val a = JSONArray()
        history.forEach { a.put(JSONObject().put("id", it.mediaId).put("t", it.at)) }
        prefs.edit().putString("play_counts", o.toString()).putString("play_history", a.toString()).apply()
    }
}
