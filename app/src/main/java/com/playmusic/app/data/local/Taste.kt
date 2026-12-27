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
import java.text.Normalizer

/**
 * Gu nghe nhạc của người dùng, học từ thói quen: ca sĩ/kênh và thể loại (đoán từ tên bài).
 * Nghe lâu thì cộng điểm, bỏ qua sớm thì trừ; điểm cũ giảm dần để gợi ý bám theo gu gần đây.
 */
class Taste(private val prefs: SharedPreferences) {
    val artists = HashMap<String, Double>()
    val tags = HashMap<String, Double>()
    /** Bài YouTube đã nghe gần đây (mới nhất trước), dùng làm hạt giống gợi ý "liên quan" */
    val heard = ArrayList<YtItem>()

    init { load() }

    companion object {
        /** Thể loại hiển thị -> từ khóa nhận diện trong tên bài (đã bỏ dấu, chữ thường) */
        val TAGS: Map<String, List<String>> = linkedMapOf(
            "Remix" to listOf("remix", "vinahouse", "edm", "house", "mixtape"),
            "Lofi" to listOf("lofi", "lo-fi", "chill"),
            "Bolero" to listOf("bolero", "tru tinh"),
            "Rap" to listOf("rap", "hiphop", "hip hop", "hip-hop"),
            "Acoustic" to listOf("acoustic", "guitar", "cover", "unplugged"),
            "Ballad" to listOf("ballad"),
            "Nhạc xưa" to listOf("nhac xua", "nhac vang", "hai ngoai"),
            "Nhạc Trịnh" to listOf("trinh cong son", "nhac trinh"),
            "Piano" to listOf("piano", "khong loi", "instrumental"),
            "K-Pop" to listOf("kpop", "k-pop"),
            "US-UK" to listOf("us-uk", "us uk"),
            "Nhạc Hoa" to listOf("nhac hoa", "douyin", "tik tok trung"),
            "Live" to listOf("live", "concert"),
        )

        private val MARKS = Regex("\\p{Mn}+")
        fun plain(s: String): String =
            Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD)
                .replace(MARKS, "").replace('đ', 'd')

        /** Tên nghệ sĩ gọn: bỏ "- Topic", "Official", "Music"… */
        fun cleanArtist(a: String): String = a
            .replace(Regex("(?i)\\s*-\\s*topic$"), "")
            .replace(Regex("(?i)\\b(official|channel|music|entertainment|records|vevo)\\b"), "")
            .replace(Regex("\\s+"), " ").trim()
            .ifBlank { a.trim() }

        fun tagsOf(title: String): List<String> {
            val t = plain(title)
            return TAGS.filter { (_, keys) -> keys.any { t.contains(it) } }.keys.toList()
        }
    }

    /**
     * Ghi nhận một lần nghe/xem. listenedMs: thời gian thật sự phát; durationMs: độ dài bài (0 nếu không rõ).
     */
    fun record(title: String, artist: String, listenedMs: Long, durationMs: Long, yt: YtItem?) {
        val ratio = if (durationMs > 0) listenedMs.toDouble() / durationMs else 0.0
        val weight = when {
            listenedMs < 12_000 -> -0.6                                   // bỏ qua ngay
            ratio >= 0.85 || listenedMs >= 4 * 60_000 -> 1.5               // nghe gần hết
            listenedMs >= 30_000 -> 1.0                                    // nghe đủ lâu
            else -> 0.2
        }
        // giảm dần điểm cũ
        artists.replaceAll { _, v -> v * 0.97 }
        tags.replaceAll { _, v -> v * 0.97 }
        val a = cleanArtist(artist)
        if (a.isNotBlank() && !a.equals("Không rõ nghệ sĩ", true) && !a.equals("YouTube", true)) {
            artists[a] = (artists[a] ?: 0.0) + weight
        }
        tagsOf(title).forEach { tags[it] = (tags[it] ?: 0.0) + weight }
        artists.entries.removeIf { it.value < -2.0 || it.value in -0.05..0.05 }
        tags.entries.removeIf { it.value in -0.05..0.05 }
        if (yt != null && weight > 0) {
            heard.removeAll { it.id == yt.id }
            heard.add(0, yt)
            while (heard.size > 50) heard.removeAt(heard.size - 1)
        }
        save()
    }

    fun topArtists(n: Int) = artists.entries.filter { it.value >= 1.2 }.sortedByDescending { it.value }.take(n).map { it.key }
    fun topTags(n: Int) = tags.entries.filter { it.value >= 1.2 }.sortedByDescending { it.value }.take(n).map { it.key }
    val isEmpty get() = artists.isEmpty() && heard.isEmpty()

    fun clear() {
        artists.clear(); tags.clear(); heard.clear(); save()
    }

    private fun save() {
        val o = JSONObject()
        o.put("artists", JSONObject(artists as Map<*, *>))
        o.put("tags", JSONObject(tags as Map<*, *>))
        val h = JSONArray()
        heard.forEach {
            h.put(JSONObject().put("id", it.id).put("title", it.title).put("channel", it.channel).put("dur", it.durationSec))
        }
        o.put("heard", h)
        prefs.edit().putString("taste", o.toString()).apply()
    }

    private fun load() {
        try {
            val o = JSONObject(prefs.getString("taste", null) ?: return)
            o.optJSONObject("artists")?.let { j -> j.keys().forEach { artists[it] = j.getDouble(it) } }
            o.optJSONObject("tags")?.let { j -> j.keys().forEach { tags[it] = j.getDouble(it) } }
            o.optJSONArray("heard")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val j = arr.getJSONObject(i)
                    val id = j.getString("id")
                    heard += YtItem(id, j.getString("title"), j.getString("channel"), j.optLong("dur"),
                        "https://i.ytimg.com/vi/$id/mqdefault.jpg", "https://www.youtube.com/watch?v=$id")
                }
            }
        } catch (_: Exception) {}
    }
}

