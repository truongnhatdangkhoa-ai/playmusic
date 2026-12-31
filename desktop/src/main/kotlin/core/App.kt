package com.playmusic.app

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.playmusic.app.data.local.Taste
import com.playmusic.app.data.repository.Lyrics
import com.playmusic.app.data.repository.LyricsResult
import com.playmusic.app.data.repository.NewPipeSource
import com.playmusic.app.models.RecoSection
import com.playmusic.app.models.YtItem
import com.playmusic.app.ui.theme.AppStyles
import com.playmusic.app.ui.theme.AppTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

enum class Tab(val label: String) { HOME("Trang chủ"), YOUTUBE("YouTube"), LIBRARY("Thư viện"), KARAOKE("Karaoke"), SETTINGS("Cài đặt") }
enum class Overlay { NONE, NOW_PLAYING, VIDEO, KARAOKE }
enum class Repeat { OFF, ALL, ONE }
/** Cách phát khi hát karaoke */
enum class KaraMode(val label: String) { BEAT("Beat AI"), CUT("Giảm giọng nhanh"), ORIGINAL("Có giọng ca sĩ") }

data class PlaylistD(val id: String, val name: String, val tracks: List<Track>)
data class Working(val track: Track, val stage: String, val progress: Float)

/** đợi NewPipe bao lâu thì gọi thêm yt-dlp (mili giây) */
private const val PATIENCE = 5000L

/** Toàn bộ trạng thái và thao tác của app trên máy tính */
class App(home: File, cache: File, val musicDir: File) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    val ctx = Context(home.apply { mkdirs() }, cache.apply { mkdirs() })
    private val prefs = ctx.getSharedPreferences("playmusic", Context.MODE_PRIVATE)
    private val taste = Taste(ctx.getSharedPreferences("taste", Context.MODE_PRIVATE))
    private val library = Library(File(home, "library.json"))
    val beats = BeatMaker(File(home, "karaoke"))
    /** nơi lưu bài tải về và bản thu */
    val saveDir = File(musicDir, "PlayMusic")

    // ---- giao diện ----
    var tab by mutableStateOf(Tab.HOME)
    var overlay by mutableStateOf(Overlay.NONE)
    var fullscreen by mutableStateOf(false)
    var status by mutableStateOf<String?>(null); private set
    private var statusJob: Job? = null
    fun say(s: String) { status = s; statusJob?.cancel(); statusJob = scope.launch { delay(5000); status = null } }

    /** 0 theo giờ (tối 18h–6h), 1 sáng, 2 tối */
    var darkPref by mutableIntStateOf(prefs.getInt("dark", 2)); private set
    fun updateDark(v: Int) { darkPref = v; prefs.edit().putInt("dark", v).apply() }
    fun updateStyle(id: String) { AppStyles.firstOrNull { it.id == id }?.let { AppTheme.style = it; prefs.edit().putString("style", id).apply() } }
    /** bảng chọn độ nét trên màn hình video đang mở */
    var pickingQuality by mutableStateOf(false)
    val videoHeights = listOf(360, 480, 720, 1080)
    var videoHeight by mutableIntStateOf(prefs.getInt("video_height", 720)); private set
    fun updateVideoHeight(v: Int) { if (v == videoHeight && lowered == null) return; videoHeight = v; lowered = null; prefs.edit().putInt("video_height", v).apply(); generation++ }
    var autoNext by mutableStateOf(prefs.getBoolean("auto_next", true)); private set
    fun updateAutoNext(v: Boolean) { autoNext = v; prefs.edit().putBoolean("auto_next", v).apply() }
    var level by mutableStateOf(prefs.getBoolean("level", true)); private set
    fun updateLevel(v: Boolean) { level = v; player.level = v; prefs.edit().putBoolean("level", v).apply() }

    // ---- YouTube ----
    private fun item(id: String) = YtItem(id, "", "", 0, "", "https://www.youtube.com/watch?v=$id")
    private val ytdlp = YtDlp(File(cache, "tools"))
    val proxy = YtProxy(File(cache, "youtube")) { id, kind, attempt ->
        val height = if (kind == "audio") null else kind.drop(1).toInt()
        val t0 = System.currentTimeMillis()
        if (attempt == 1) NewPipeSource.forget(id)
        var how = "NewPipe"
        try {
            when {
                attempt >= 3 || (attempt == 2 && height == null) -> { how = "yt-dlp"; ytdlp.link(id, height) }
                // luồng hình riêng bị từ chối: dùng luồng có sẵn tiếng, thường là 360p nhưng ít khi bị chặn
                attempt == 2 -> { how = "luồng gộp"; runBlocking { NewPipeSource.muxed(item(id), height!!) } }
                else -> first(id, kind, height) { how = it }
            }.also { Log.add("$kind $id: link lần $attempt từ $how sau ${System.currentTimeMillis() - t0} ms, itag ${YtRequest.param(it, "itag")}, máy khách ${YtRequest.param(it, "c")}, dài ${YtRequest.param(it, "clen")}") }
        } catch (e: Exception) { Log.add("$kind $id: không lấy được link lần $attempt từ $how sau ${System.currentTimeMillis() - t0} ms: ${e.message}"); throw e }
    }
    private val askers = java.util.concurrent.Executors.newCachedThreadPool { Thread(it, "yt-link").apply { isDaemon = true } }
    /** Hỏi NewPipe trước; quá [PATIENCE] mili giây chưa xong thì chạy thêm yt-dlp, bên nào xong trước dùng bên đó */
    private fun first(id: String, kind: String, height: Int?, how: (String) -> Unit): String {
        val done = java.util.concurrent.LinkedBlockingQueue<Pair<String, Result<String>>>()
        askers.execute { done += "NewPipe" to runCatching { runBlocking { if (height == null) NewPipeSource.audio(item(id)).url else NewPipeSource.video(item(id), height).videoUrl } } }
        fun backup() = askers.execute { done += "yt-dlp" to runCatching { ytdlp.link(id, height, false) } }
        var got = done.poll(PATIENCE, java.util.concurrent.TimeUnit.MILLISECONDS)
        if (got == null) Log.add("$kind $id: NewPipe quá $PATIENCE ms, chạy thêm yt-dlp")
        else if (got.second.isFailure) Log.add("$kind $id: NewPipe hỏng: ${got.second.exceptionOrNull()?.message}")
        val main = got
        if (main == null || main.second.isFailure) { backup(); got = done.take() }
        // bên về trước bị hỏng thì đợi nốt bên kia
        if (got!!.second.isFailure && main == null) { Log.add("$kind $id: ${got.first} hỏng: ${got.second.exceptionOrNull()?.message}"); val other = done.take(); if (other.second.isSuccess || other.first == "NewPipe") got = other }
        how(got.first)
        // hỏng cả hai: báo lỗi của NewPipe vì rõ nghĩa hơn
        return got.second.getOrElse { throw main?.second?.exceptionOrNull() ?: it }
    }

    var query by mutableStateOf("")
    var results by mutableStateOf<List<YtItem>>(emptyList()); private set
    var searching by mutableStateOf(false); private set
    var searchError by mutableStateOf<String?>(null); private set
    var suggestions by mutableStateOf<List<String>>(emptyList())
    var history by mutableStateOf(strings("search_history")); private set
    var popular by mutableStateOf<List<YtItem>>(emptyList()); private set
    var reco by mutableStateOf<List<RecoSection>>(emptyList()); private set
    var loadingHome by mutableStateOf(false); private set
    private var searchJob: Job? = null
    private var suggestJob: Job? = null

    private fun strings(k: String): List<String> = try { JSONArray(prefs.getString(k, "[]")).let { a -> List(a.length()) { a.getString(it) } } } catch (_: Exception) { emptyList() }

    fun onQuery(q: String) {
        query = q; suggestJob?.cancel()
        if (q.isBlank()) { suggestions = emptyList(); searchJob?.cancel(); searching = false; results = emptyList(); searchError = null; return }
        if (q.startsWith("http")) return
        suggestJob = scope.launch { delay(250); suggestions = try { NewPipeSource.suggestions(q.trim()) } catch (e: CancellationException) { throw e } catch (_: Exception) { emptyList() } }
    }

    fun search(q: String = query) {
        val s = q.trim(); if (s.isEmpty()) return
        query = s; suggestions = emptyList(); suggestJob?.cancel(); searchJob?.cancel()
        if (!s.startsWith("http")) saveHistory((listOf(s) + history.filter { !it.equals(s, true) }).take(15))
        searchJob = scope.launch {
            searching = true; searchError = null
            try { results = NewPipeSource.search(s); if (results.isEmpty()) searchError = "Không tìm thấy bài nào" }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { results = emptyList(); searchError = "Không tìm được: " + friendly(e) }
            searching = false
        }
    }
    fun saveHistory(l: List<String>) { history = l; prefs.edit().putString("search_history", JSONArray(l).toString()).apply() }

    private fun friendly(e: Throwable): String = when (e) {
        is java.net.UnknownHostException, is java.net.ConnectException -> "không có mạng"
        is java.net.SocketTimeoutException -> "mạng chậm, hãy thử lại"
        else -> plain(e.message ?: e.javaClass.simpleName)
    }
    private fun plain(m: String) = when {
        "not a bot" in m || "LOGIN_REQUIRED" in m -> "YouTube đang tạm chặn mạng này. Hãy thử lại sau hoặc đổi mạng"
        "UnknownHost" in m || "No such host" in m -> "không có mạng"
        else -> m.take(160)
    }

    private var warmed = false
    /** Trang chủ: thịnh hành và gợi ý theo gu, cùng cách làm với bản điện thoại */
    fun loadHome(force: Boolean = false) {
        if (loadingHome || (!force && popular.isNotEmpty())) return
        scope.launch {
            loadingHome = true
            suspend fun find(q: String) = try { NewPipeSource.search(q) } catch (e: CancellationException) { throw e } catch (_: Exception) { emptyList() }
            popular = find("nhạc Việt thịnh hành mới nhất").take(20)
            // lần lấy link đầu tiên phải tải mã trình phát của YouTube: làm sẵn lúc mở app để bấm xem là chạy ngay
            if (!warmed) popular.firstOrNull()?.let { y -> warmed = true; scope.launch { val t0 = System.currentTimeMillis(); NewPipeSource.prefetch(y); Log.add("chuẩn bị sẵn YouTube xong sau ${System.currentTimeMillis() - t0} ms") } }
            val used = taste.heard.map { it.id }.toHashSet()
            val out = ArrayList<RecoSection>()
            val seeds = taste.heard.take(3).map { try { NewPipeSource.related(it) } catch (e: CancellationException) { throw e } catch (_: Exception) { emptyList() } }
            val mixed = (0 until 12).flatMap { i -> seeds.mapNotNull { it.getOrNull(i) } }.filter { used.add(it.id) }.take(20)
            if (mixed.isNotEmpty()) out += RecoSection("Dành cho bạn", mixed)
            for (a in taste.topArtists(3)) find(a).filter { used.add(it.id) }.take(12).takeIf { it.size >= 3 }?.let { out += RecoSection("Vì bạn hay nghe $a", it) }
            for (t in taste.topTags(2)) find("nhạc $t hay nhất").filter { used.add(it.id) }.take(12).takeIf { it.size >= 3 }?.let { out += RecoSection("$t bạn thích", it) }
            reco = out; loadingHome = false
        }
    }
    fun resetTaste() { taste.clear(); reco = emptyList(); say("Đã xóa dữ liệu gợi ý") }

    // ---- thư viện ----
    var songs by mutableStateOf(library.cached()); private set
    var scanning by mutableStateOf(false); private set
    var folders by mutableStateOf(strings("folders").map(::File).ifEmpty { listOf(musicDir) }); private set
    var playlists by mutableStateOf(loadPlaylists()); private set
    var favorites by mutableStateOf(Track.list(prefs.getString("favorites", null))); private set
    var recent by mutableStateOf(Track.list(prefs.getString("recent", null))); private set

    private fun loadPlaylists(): List<PlaylistD> = try {
        JSONArray(prefs.getString("playlists", "[]")).let { a -> List(a.length()) { val o = a.getJSONObject(it); PlaylistD(o.getString("id"), o.getString("name"), Track.list(o.getString("tracks"))) } }
    } catch (_: Exception) { emptyList() }
    private fun savePlaylists(l: List<PlaylistD>) {
        playlists = l
        prefs.edit().putString("playlists", JSONArray(l.map { JSONObject().put("id", it.id).put("name", it.name).put("tracks", Track.text(it.tracks)) }).toString()).apply()
    }

    fun rescan() {
        if (scanning) return
        scanning = true
        scope.launch {
            try { songs = withContext(Dispatchers.IO) { library.scan(folders) { n, all -> if (n % 50 == 0) scope.launch { say("Đang đọc nhạc: $n/$all bài") } } } }
            catch (e: CancellationException) { throw e } catch (e: Exception) { say("Không quét được thư viện: " + friendly(e)) }
            scanning = false
        }
    }
    fun updateFolders(l: List<File>) { folders = l.distinctBy { it.path }.ifEmpty { listOf(musicDir) }; prefs.edit().putString("folders", JSONArray(folders.map { it.path }).toString()).apply(); rescan() }
    fun isFavorite(t: Track) = favorites.any { it.id == t.id }
    fun toggleFavorite(t: Track) {
        favorites = if (isFavorite(t)) favorites.filter { it.id != t.id } else listOf(t) + favorites
        prefs.edit().putString("favorites", Track.text(favorites)).apply()
    }
    fun createPlaylist(name: String, first: Track? = null) { savePlaylists(playlists + PlaylistD(java.util.UUID.randomUUID().toString(), name.trim(), listOfNotNull(first))); say("Đã tạo playlist \"${name.trim()}\"") }
    fun renamePlaylist(p: PlaylistD, name: String) = savePlaylists(playlists.map { if (it.id == p.id) it.copy(name = name.trim()) else it })
    fun deletePlaylist(p: PlaylistD) = savePlaylists(playlists.filter { it.id != p.id })
    fun addToPlaylist(p: PlaylistD, t: Track) {
        if (p.tracks.any { it.id == t.id }) { say("Bài này đã có trong \"${p.name}\""); return }
        savePlaylists(playlists.map { if (it.id == p.id) it.copy(tracks = it.tracks + t) else it }); say("Đã thêm vào \"${p.name}\"")
    }
    fun removeFromPlaylist(p: PlaylistD, t: Track) = savePlaylists(playlists.map { x -> if (x.id == p.id) x.copy(tracks = x.tracks.filter { it.id != t.id }) else x })
    fun clearRecent() { recent = emptyList(); prefs.edit().remove("recent").apply() }

    // ---- phát nhạc ----
    var queue by mutableStateOf<List<Track>>(emptyList()); private set
    var index by mutableIntStateOf(-1); private set
    val current: Track? get() = queue.getOrNull(index)
    var playing by mutableStateOf(false); private set
    var pos by mutableLongStateOf(0L); private set
    var shuffle by mutableStateOf(prefs.getBoolean("shuffle", false)); private set
    var repeat by mutableStateOf(Repeat.entries.getOrElse(prefs.getInt("repeat", 0)) { Repeat.OFF }); private set
    var volume by mutableFloatStateOf(prefs.getFloat("volume", 0.8f)); private set
    var semitone by mutableIntStateOf(0); private set
    var speed by mutableFloatStateOf(1f); private set
    /** tăng mỗi khi vị trí phát nhảy, để video tải lại từ đúng chỗ */
    var generation by mutableIntStateOf(0); private set
    var sleepAt by mutableStateOf<Long?>(null); private set
    private var sleepJob: Job? = null
    private val order = ArrayList<Int>()
    private var listened = 0L
    private var failures = 0
    init { com.playmusic.app.data.repository.NpNet.run { connectMs = 5_000; trace = { Log.add(it) } } }
    val player = Player({ scope.launch { ended() } }, { m -> scope.launch { failed(m) } })

    init {
        AppStyles.firstOrNull { it.id == prefs.getString("style", null) }?.let { AppTheme.style = it }
        player.volume = curve(volume); player.level = level
        scope.launch {
            var last = System.nanoTime(); var ticks = 0
            while (isActive) {
                delay(33)
                val now = System.nanoTime()
                val p = player.positionMs
                if (playing) {
                    if (p != pos) listened += (now - last) / 1_000_000
                    if (listened > 5000) failures = 0
                    recorder?.let { r -> recLevel = r.level; recMs = r.frames * 1000L / Recorder.RATE; if (++ticks % 6 == 0 && p > 0) r.anchor(p) }
                }
                pos = p; playing = player.playing; last = now
            }
        }
    }

    // tai người nghe theo thang log: kéo nửa thanh thì nghe nhỏ đi một nửa
    private fun curve(v: Float) = v * v
    fun updateVolume(v: Float) { volume = v.coerceIn(0f, 1f); player.volume = curve(volume); prefs.edit().putFloat("volume", volume).apply() }

    fun play(list: List<Track>, at: Int) { queue = list; reorder(at); start(at) }
    fun play(t: Track) = play(listOf(t), 0)
    fun playNext(t: Track) { if (current == null) play(t) else { queue = queue.toMutableList().apply { add(index + 1, t) }; reorder(index); say("Sẽ phát tiếp: ${t.title}") } }
    fun enqueue(t: Track) { if (current == null) play(t) else { queue = queue + t; reorder(index); say("Đã thêm vào hàng đợi") } }
    fun removeFromQueue(i: Int) { if (i == index) return; queue = queue.filterIndexed { k, _ -> k != i }; if (i < index) index--; reorder(index) }
    fun jump(i: Int) = start(i)

    private fun reorder(first: Int) {
        order.clear()
        if (shuffle) { order += first; order += queue.indices.filter { it != first }.shuffled() } else order += queue.indices
    }

    private fun start(i: Int, play: Boolean = true) {
        logListen()
        if (recorder != null) stopRecording(false)
        index = i
        val t = current ?: return
        if (overlay != Overlay.KARAOKE) resetTone()
        load(t, 0, play)
        recent = (listOf(t) + recent.filter { it.id != t.id }).take(100)
        prefs.edit().putString("recent", Track.text(recent)).apply()
        loadLyrics(t)
        // lấy sẵn link bài kế để chuyển bài không phải chờ
        nextIndex()?.let { queue.getOrNull(it)?.toYt() }?.let { y -> scope.launch { NewPipeSource.prefetch(y) } }
    }

    private fun load(t: Track, at: Long, play: Boolean) {
        val beat = if (overlay == Overlay.KARAOKE && karaMode == KaraMode.BEAT) beats.beatFile(t) else null
        player.cutVocal = overlay == Overlay.KARAOKE && karaMode == KaraMode.CUT
        if (beat == null && t.path != null && !File(t.path).exists()) { failed("File không còn trên máy: ${t.title}"); return }
        player.load(beat?.path ?: sourceOf(t), at, play)
        playing = play; pos = at; generation++
    }
    fun sourceOf(t: Track) = t.path ?: proxy.url(t.ytId!!, "audio")

    private fun nextIndex(): Int? {
        val k = order.indexOf(index)
        return order.getOrNull(k + 1) ?: if (repeat == Repeat.ALL) order.firstOrNull() else null
    }
    fun next() { val n = nextIndex(); if (n != null) start(n) else if (current?.ytId != null) related(true) }
    fun previous() { val k = order.indexOf(index); if (pos > 4000 || k <= 0) seek(0) else start(order[k - 1]) }

    private fun ended() {
        if (recorder != null) { stopRecording(true); return }
        when {
            repeat == Repeat.ONE -> start(index)
            overlay == Overlay.KARAOKE -> { playing = false }
            nextIndex() != null -> start(nextIndex()!!)
            autoNext && current?.ytId != null -> related(false)
            else -> logListen()
        }
    }
    private fun failed(m: String) {
        val why = if (current?.ytId != null) plain(proxy.lastError ?: m) else m
        say("Không phát được: ${current?.title ?: ""}. $why")
        // bỏ qua bài hỏng, nhưng không chạy mãi khi mất mạng
        if (++failures <= 3 && nextIndex() != null && nextIndex() != index) scope.launch { delay(1500); nextIndex()?.let { start(it) } }
    }

    /** Hết danh sách: phát bài liên quan chưa nghe */
    private fun related(manual: Boolean) {
        val y = current?.toYt() ?: return
        val from = index
        scope.launch {
            val heard = taste.heard.take(30).map { it.id }.toSet() + y.id
            val n = try { NewPipeSource.related(y) } catch (e: CancellationException) { throw e } catch (_: Exception) { emptyList() }.firstOrNull { it.id !in heard && it.durationSec in 60..900 }
            if (index != from) return@launch
            if (n == null) { if (manual) say("Không tìm được bài tiếp theo") } else { queue = queue + Track.of(n); order += queue.lastIndex; start(queue.lastIndex) }
        }
    }

    private fun logListen() { current?.let { if (listened > 3000) taste.record(it.title, it.artist, listened, it.durationMs, it.toYt()) }; listened = 0 }

    fun toggle() { if (current == null) { recent.firstOrNull()?.let { play(recent, 0) }; return }; player.toggle(); playing = player.playing }
    fun pause() { player.pause(); playing = false }
    fun seek(ms: Long) {
        if (recorder != null) { say("Đang thu âm nên không tua được"); return }
        val d = duration; player.seek(if (d > 0) ms.coerceIn(0, d) else ms.coerceAtLeast(0)); pos = player.positionMs; generation++
    }
    val duration: Long get() = current?.durationMs ?: 0
    fun toggleShuffle() { shuffle = !shuffle; prefs.edit().putBoolean("shuffle", shuffle).apply(); reorder(index) }
    fun cycleRepeat() { repeat = Repeat.entries[(repeat.ordinal + 1) % 3]; prefs.edit().putInt("repeat", repeat.ordinal).apply() }
    fun setTone(semi: Int, sp: Float = speed) {
        if (recorder != null) { say("Đang thu âm nên không đổi tông được"); return }
        semitone = semi.coerceIn(-6, 6); speed = sp.coerceIn(0.5f, 2f); player.setTone(semitone, speed); generation++
    }
    private fun resetTone() { semitone = 0; speed = 1f; player.setTone(0, 1f) }
    fun sleep(minutes: Int?) {
        sleepJob?.cancel(); sleepAt = minutes?.let { System.currentTimeMillis() + it * 60_000L }
        if (minutes != null) { sleepJob = scope.launch { delay(minutes * 60_000L); pause(); sleepAt = null }; say("Sẽ tắt nhạc sau $minutes phút") }
    }

    // ---- lời ----
    var lyrics by mutableStateOf<LyricsResult?>(null); private set
    var lyricsLoading by mutableStateOf(false); private set
    var lyricShift by mutableLongStateOf(0L); private set
    private var lyricsJob: Job? = null
    fun loadLyrics(t: Track, force: Boolean = false) {
        lyricsJob?.cancel(); lyrics = null; lyricShift = prefs.getLong("shift_${t.id}", 0)
        lyricsJob = scope.launch {
            lyricsLoading = true
            lyrics = try { Lyrics.find(ctx, t.id, t.title, t.artist, t.durationMs, t.ytId, force) } catch (e: CancellationException) { throw e } catch (_: Exception) { LyricsResult.NotFound }
            lyricsLoading = false
        }
    }
    fun chooseLyrics(c: Lyrics.Candidate) { val t = current ?: return; Lyrics.saveManual(ctx, t.id, c.raw); loadLyrics(t); say("Đã đổi lời") }
    fun shiftLyrics(d: Long) { val t = current ?: return; lyricShift = if (d == 0L) 0 else lyricShift + d; prefs.edit().putLong("shift_${t.id}", lyricShift).apply() }

    // ---- tải về ----
    var downloads by mutableStateOf<Map<String, Float>>(emptyMap()); private set
    private fun safeName(s: String) = s.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ").trim().trimEnd('.').take(120).trim().ifBlank { "Bài hát" }
    private fun freeFile(dir: File, name: String): File { var f = File(dir, "$name.m4a"); var i = 2; while (f.exists()) f = File(dir, "$name ($i).m4a").also { i++ }; return f }
    fun isDownloaded(t: Track) = t.ytId != null && prefs.getString("dl_${t.ytId}", null)?.let { File(it).exists() } == true
    fun download(t: Track) {
        val y = t.toYt() ?: return
        if (t.ytId!! in downloads) return
        if (isDownloaded(t)) { say("Bài này đã tải rồi"); return }
        downloads = downloads + (t.ytId to 0f)
        scope.launch {
            try {
                val f = withContext(Dispatchers.IO) {
                    val src = proxy.audioFile(t.ytId)
                    saveDir.mkdirs()
                    val out = freeFile(saveDir, safeName(y.title)); val tmp = File(ctx.cacheDir, "dl_${t.ytId}.m4a"); val art = File(ctx.cacheDir, "dl_${t.ytId}.jpg")
                    val hasArt = try { java.net.URL(y.thumbnail).openStream().use { i -> art.outputStream().use { i.copyTo(it) } }; true } catch (_: Exception) { false }
                    val meta = arrayOf("-metadata", Ffmpeg.meta("title", y.title), "-metadata", Ffmpeg.meta("artist", y.channel))
                    try {
                        val codec = if (Ffmpeg.isAac(src.path)) arrayOf("-c:a", "copy") else arrayOf("-c:a", "aac", "-b:a", "192k")
                        if (hasArt) Ffmpeg.run("-i", src.path, "-i", art.path, "-map", "0:a", "-map", "1:v", *codec, "-c:v", "copy", "-disposition:v:0", "attached_pic", *meta, "-f", "ipod", tmp.path)
                        else Ffmpeg.run("-i", src.path, "-map", "0:a", *codec, *meta, "-f", "ipod", tmp.path)
                        java.nio.file.Files.move(tmp.toPath(), out.toPath())
                    } finally { tmp.delete(); art.delete() }
                    out
                }
                prefs.edit().putString("dl_${t.ytId}", f.path).apply()
                say("Đã tải: ${t.title}"); rescan()
            } catch (e: CancellationException) { throw e } catch (e: Exception) { say("Không tải được: " + friendly(e)) }
            downloads = downloads - t.ytId
        }
    }

    // ---- video ----
    fun openVideo(t: Track, list: List<Track> = listOf(t)) {
        if (t.ytId == null) return
        if (overlay == Overlay.KARAOKE) closeOverlay()
        overlay = Overlay.VIDEO
        if (current?.id != t.id) play(list, list.indexOf(t).coerceAtLeast(0)) else { if (!playing) player.resume(); playing = true; generation++ }
    }
    /** luồng hình đang chạy (để kiểm thử) */
    @Volatile var videoFrames: VideoFrames? = null
    /** chỉ dùng khi tự chạy thử: phát file này thay cho video YouTube */
    var testVideo: String? = null
    /** độ nét tự hạ khi mạng chậm, dùng tới khi tắt app hoặc chọn lại độ nét */
    var lowered by mutableStateOf<Int?>(null); private set
    val showHeight: Int get() = minOf(lowered ?: videoHeight, videoHeight)
    /** Hình không theo kịp tiếng: hạ một nấc độ nét rồi mở lại hình từ chỗ đang nghe. Hết nấc thì chỉ mở lại. */
    fun videoSlow(): Boolean {
        val low = listOf(720, 480, 360).firstOrNull { it < showHeight }
        Log.add("hình chậm ở ${showHeight}p" + if (low != null) ", hạ xuống ${low}p" else "")
        if (low != null) { lowered = low; say("Video tải chậm, chuyển sang ${low}p") }
        generation++
        return low != null
    }
    fun reopenVideo() { Log.add("hình đứt giữa chừng, mở lại"); generation++ }
    /** đã xin được link hình chưa */
    fun videoLinked(t: Track) = testVideo != null || proxy.linked(t.ytId ?: "", "v$showHeight")
    fun videoFailed() { if (overlay == Overlay.VIDEO) say("Không mở được hình của video này" + (proxy.lastError?.let { ": " + plain(it) } ?: "")) }
    fun videoUrl(t: Track) = testVideo ?: proxy.url(t.ytId!!, "v$showHeight")

    // ---- karaoke ----
    var karaMode by mutableStateOf(KaraMode.BEAT); private set
    var beatList by mutableStateOf(beats.list()); private set
    var working by mutableStateOf<Working?>(null); private set
    @Volatile private var cancelBeat = false
    fun hasBeat(t: Track) = beatList.any { it.id == t.id }

    /** Mở sân khấu karaoke cho một bài; chưa có beat thì dùng giảm giọng nhanh trong lúc chờ */
    fun openKaraoke(t: Track, list: List<Track> = listOf(t)) {
        overlay = Overlay.KARAOKE
        karaMode = if (hasBeat(t)) KaraMode.BEAT else KaraMode.CUT
        if (current?.id == t.id) { if (speed != 1f) setTone(semitone, 1f); load(t, pos, true) } else play(list, list.indexOf(t).coerceAtLeast(0))
        if (!hasBeat(t) && working == null) makeBeat(t)
    }
    fun updateKaraMode(m: KaraMode) {
        val t = current ?: return
        if (recorder != null) { say("Đang thu âm nên không đổi được"); return }
        if (m == KaraMode.BEAT && !hasBeat(t)) { makeBeat(t); return }
        karaMode = m; load(t, pos, playing)
    }
    fun closeOverlay() {
        val was = overlay
        if (recorder != null) stopRecording(true)
        overlay = Overlay.NONE; fullscreen = false
        // ra khỏi karaoke thì trở lại bài gốc
        if (was == Overlay.KARAOKE) current?.let { val p = pos; semitone = 0; player.setTone(0, 1f); load(it, p, playing) }
    }
    fun makeBeat(t: Track) {
        if (working != null) { say("Đang tạo beat cho bài khác, hãy đợi xong"); return }
        cancelBeat = false; working = Working(t, "Đang chuẩn bị", 0f)
        scope.launch {
            try {
                withContext(Dispatchers.IO) { beats.make(t, { t.path ?: proxy.audioFile(t.ytId!!).path }, { cancelBeat }) { s, p -> scope.launch { if (working != null) working = Working(t, s, p) } } }
                beatList = beats.list(); say("Đã tạo xong beat: ${t.title}")
                if (overlay == Overlay.KARAOKE && current?.id == t.id && recorder == null && karaMode == KaraMode.CUT) { karaMode = KaraMode.BEAT; load(t, pos, playing) }
            } catch (e: CancellationException) { throw e } catch (_: InterruptedException) { say("Đã hủy tạo beat") }
            catch (e: Throwable) { say("Không tạo được beat: " + friendly(e)) }
            working = null
        }
    }
    fun cancelMakeBeat() { cancelBeat = true }
    fun deleteBeat(t: Track) { beats.delete(t); beatList = beats.list() }

    // ---- thu âm ----
    private var recorder by mutableStateOf<Recorder?>(null)
    val recording get() = recorder != null
    var recLevel by mutableFloatStateOf(0f); private set
    var recMs by mutableLongStateOf(0L); private set
    var take by mutableStateOf<Take?>(null)
    fun startRecording() {
        val t = current ?: return
        try {
            if (speed != 1f) setTone(semitone, 1f)
            seek(0); recorder = Recorder(); recMs = 0; player.resume(); playing = true; generation++
        } catch (e: Exception) { recorder = null; say(e.message ?: "Không thu âm được") }
    }
    fun stopRecording(keep: Boolean) {
        val r = recorder ?: return
        val t = current
        recorder = null; pause()
        val got = r.stop()
        if (!keep) return
        if (got == null || t == null) { say("Bản thu quá ngắn"); return }
        take = Take(t, player.source ?: sourceOf(t), got.first, got.second, semitone, player.cutVocal)
    }
    val takesDir get() = File(saveDir, "Thu âm")
    var takes by mutableStateOf(listTakes()); private set
    private fun listTakes() = File(File(musicDir, "PlayMusic"), "Thu âm").listFiles()?.filter { it.extension == "m4a" }?.sortedByDescending { it.lastModified() } ?: emptyList()
    fun refreshTakes() { takes = listTakes() }
    fun newTakeFile(t: Track): File { takesDir.mkdirs(); return freeFile(takesDir, safeName(t.title) + " (hát)") }
    fun playFile(f: File) { scope.launch { play(withContext(Dispatchers.IO) { trackOf(f) }) } }
    private fun trackOf(f: File): Track = songs.firstOrNull { it.path == f.path } ?: Track(Track.localId(f.path), f.nameWithoutExtension, "Tôi hát", Ffmpeg.probe(f.path)?.durationMs ?: 0, path = f.path)

    // ---- cập nhật ----
    var update by mutableStateOf<Update.Info?>(null); private set
    var updateProgress by mutableStateOf<Float?>(null); private set
    fun checkUpdate(manual: Boolean) = scope.launch {
        try { update = withContext(Dispatchers.IO) { Update.check() }; if (manual && update == null) say("Bạn đang dùng bản mới nhất") }
        catch (e: CancellationException) { throw e } catch (e: Exception) { if (manual) say(friendly(e)) }
    }
    fun installUpdate(exit: () -> Unit) {
        val u = update ?: return
        if (updateProgress != null) return
        updateProgress = 0f
        scope.launch {
            try {
                val f = withContext(Dispatchers.IO) { Update.download(u, File(ctx.cacheDir, "update")) { p -> scope.launch { if (updateProgress != null) updateProgress = p } } }
                Update.install(f); exit()
            } catch (e: CancellationException) { throw e } catch (e: Exception) { say("Không cập nhật được: " + friendly(e)); updateProgress = null }
        }
    }

    fun close() { logListen(); player.stop() }
}
