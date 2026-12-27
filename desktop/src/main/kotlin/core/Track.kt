package com.playmusic.app

import com.playmusic.app.models.YtItem
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/** Một bài trong hàng đợi, playlist hay lịch sử: file trên máy ([path]) hoặc YouTube ([ytId]) */
data class Track(val id: String, val title: String, val artist: String, val durationMs: Long, val path: String? = null, val ytId: String? = null) {
    val searchText: String by lazy(LazyThreadSafetyMode.PUBLICATION) { com.playmusic.app.data.local.Taste.plain("$title\n$artist\n${path?.let { File(it).name } ?: ""}") }

    fun json(): JSONObject = JSONObject().put("id", id).put("title", title).put("artist", artist).put("dur", durationMs).put("path", path ?: "").put("yt", ytId ?: "")
    fun toYt() = ytId?.let { YtItem(it, title, artist, durationMs / 1000, "https://i.ytimg.com/vi/$it/mqdefault.jpg", "https://www.youtube.com/watch?v=$it") }

    companion object {
        fun of(o: JSONObject) = Track(o.getString("id"), o.optString("title"), o.optString("artist"), o.optLong("dur"),
            o.optString("path").ifBlank { null }, o.optString("yt").ifBlank { null })
        fun of(y: YtItem) = Track("yt:${y.id}", y.title, y.channel, y.durationSec * 1000, ytId = y.id)
        fun localId(path: String) = "local:" + MessageDigest.getInstance("SHA-1").digest(path.toByteArray()).take(10).joinToString("") { "%02x".format(it) }
        fun list(s: String?): List<Track> = try { JSONArray(s ?: "[]").let { a -> (0 until a.length()).map { of(a.getJSONObject(it)) } } } catch (_: Exception) { emptyList() }
        fun text(l: List<Track>) = JSONArray(l.map { it.json() }).toString()
    }
}

/** Nhạc trên máy: quét thư mục, đọc tên bài/ca sĩ, nhớ lại để lần sau mở ngay */
class Library(private val index: File) {
    private val exts = setOf("mp3", "m4a", "aac", "flac", "wav", "ogg", "opus", "wma", "webm")
    private var known = HashMap<String, Pair<Long, Track>>()

    init {
        try {
            val a = JSONArray(index.readText())
            for (i in 0 until a.length()) { val o = a.getJSONObject(i); known[o.getString("path")] = o.getLong("at") to Track.of(o) }
        } catch (_: Exception) {}
    }

    fun cached(): List<Track> = known.values.map { it.second }.sortedBy { it.title.lowercase() }

    /** Quét lại; [onProgress] báo số bài mới đã đọc */
    fun scan(folders: List<File>, onProgress: (Int, Int) -> Unit): List<Track> {
        val files = folders.flatMap { d -> d.walkTopDown().onFail { _, _ -> }.filter { it.isFile && it.extension.lowercase() in exts }.toList() }.distinctBy { it.path }
        val out = HashMap<String, Pair<Long, Track>>()
        val fresh = files.filter { f -> val k = known[f.path]; if (k != null && k.first == f.lastModified()) { out[f.path] = k; false } else true }
        var n = 0
        val pool = java.util.concurrent.Executors.newFixedThreadPool(4)
        fresh.map { f ->
            f to pool.submit<Track?> {
                Ffmpeg.probe(f.path)?.let { t -> Track(Track.localId(f.path), t.title ?: f.nameWithoutExtension, t.artist ?: "Không rõ nghệ sĩ", t.durationMs, path = f.path) }
            }
        }.forEach { (f, r) -> r.get()?.let { out[f.path] = f.lastModified() to it }; onProgress(++n, fresh.size) }
        pool.shutdown()
        known = out
        try {
            index.parentFile.mkdirs()
            index.writeText(JSONArray(out.map { (_, v) -> v.second.json().put("at", v.first) }).toString())
        } catch (_: Exception) {}
        return cached()
    }
}
