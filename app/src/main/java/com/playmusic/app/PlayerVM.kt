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
import android.app.Application
import android.content.ComponentName
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID


// chỉ số các tab dưới cùng
const val TAB_HOME = 0
const val TAB_LIBRARY = 1
const val TAB_KARAOKE = 2
const val TAB_YOUTUBE = 3
const val TAB_SETTINGS = 4
/** chỉ có trên điện thoại: phần Nghe nhạc và phần Truyện */
const val TAB_MUSIC = 5
const val TAB_STORY = 6

class PlayerVM(app: Application) : AndroidViewModel(app) {
    private val ctx: Context get() = getApplication()
    private val prefs = app.getSharedPreferences("playmusic", Context.MODE_PRIVATE)
    private var controller: MediaController? = null
    private var checkedUpdate = false
    private var restored = false
    /** Việc lấy link YouTube đang chạy: chỉ giữ lần bấm mới nhất, lần cũ bị hủy để không phát nhầm bài */
    private var streamJob: Job? = null
    private var streamSeq = 0
    /** số bài lỗi liên tiếp đã tự bỏ qua */
    private var failStreak = 0

    // Thư viện và trình phát
    var library by mutableStateOf<List<Song>>(emptyList())
        private set
    /** tra bài theo mã, khỏi dựng lại bảng mỗi lần vẽ màn hình */
    private var libraryById by mutableStateOf<Map<String, Song>>(emptyMap())
    var current by mutableStateOf<MediaItem?>(null)
    var currentIndex by mutableIntStateOf(0)
    var isPlaying by mutableStateOf(false)
    var positionMs by mutableLongStateOf(0L)
    var durationMs by mutableLongStateOf(0L)
    var shuffle by mutableStateOf(false)
    var repeat by mutableIntStateOf(Player.REPEAT_MODE_OFF)
    var queue by mutableStateOf<List<MediaItem>>(emptyList())

    // Giao diện: 0 theo hệ thống, 1 tối, 2 sáng
    var themeMode by mutableIntStateOf(prefs.getInt("theme", 1))
        private set
    fun updateTheme(mode: Int) { themeMode = mode; prefs.edit().putInt("theme", mode).apply() }

    /** Phong cách giao diện (màu, góc bo, kiểu chữ) */
    /** giao diện TV: 0 tự nhận, 1 luôn bật, 2 luôn tắt */
    var tvPref by mutableIntStateOf(prefs.getInt("tv_mode", 0))
        private set
    private val tvDetected = TvMode.detect(app)
    init { applyTv() }
    private fun applyTv() { TvMode.on = tvPref == 1 || (tvPref == 0 && tvDetected) }
    fun updateTvPref(mode: Int) { tvPref = mode; prefs.edit().putInt("tv_mode", mode).apply(); applyTv() }

    var styleId by mutableStateOf(prefs.getString("style", "tim") ?: "tim")
        private set
    fun updateStyle(id: String) {
        styleId = id
        prefs.edit().putString("style", id).apply()
        AppTheme.style = AppStyles.firstOrNull { it.id == id } ?: AppStyles[0]
    }

    // Yêu thích, nghe gần đây, nguồn đang phát (kiểu ZingMP3)
    var favorites by mutableStateOf(prefs.getStringSet("favorites", emptySet())!!.toSet())
        private set
    var recentIds by mutableStateOf(prefs.getString("recent", "")!!.split(",").filter { it.isNotBlank() })
        private set
    var playSource by mutableStateOf(prefs.getString("play_source", "Thư viện") ?: "Thư viện")
        private set

    fun isFavorite(id: String) = id in favorites
    fun toggleFavorite(id: String) {
        favorites = if (id in favorites) favorites - id else favorites + id
        prefs.edit().putStringSet("favorites", favorites).apply()
        status = if (id in favorites) "Đã thêm vào Yêu thích" else "Đã bỏ khỏi Yêu thích"
    }
    val favoriteSongs: List<Song> get() = library.filter { it.mediaId in favorites }
    val recentSongs: List<Song> get() = libraryById.let { byId -> recentIds.mapNotNull { byId[it] } }
    private fun pushRecent(id: String) {
        if (!id.startsWith("local:")) return
        recentIds = (listOf(id) + recentIds.filter { it != id }).take(30)
        prefs.edit().putString("recent", recentIds.joinToString(",")).apply()
    }
    private fun setSource(src: String) {
        playSource = src
        prefs.edit().putString("play_source", src).apply()
    }
    fun currentLocalSong(): Song? = current?.mediaId?.let { libraryById[it] }
    fun currentYtItem(): YtItem? = current?.mediaId?.takeIf { it.startsWith("yt:") }?.let { ytItems[it.removePrefix("yt:")] }

    // ---- Gợi ý theo thói quen ----
    val taste = Taste(prefs)

    // ---- Thư viện mở rộng: số lần nghe, lịch sử, thư mục, sắp xếp ----
    val store = LibraryStore(prefs)
    /** toàn bộ bài trên máy (chưa lọc thư mục ẩn / bài quá ngắn) */
    var allSongs by mutableStateOf<List<Song>>(emptyList())
        private set
    /** tăng mỗi khi lịch sử / số lần nghe đổi, để giao diện cập nhật */
    var statsVersion by mutableIntStateOf(0)
        private set
    var songSort by mutableStateOf(store.sort)
        private set
    var hiddenFolders by mutableStateOf(store.hiddenFolders)
        private set
    var minDurationSec by mutableIntStateOf(store.minDurationSec)
        private set

    fun updateSort(s: SongSort) { songSort = s; store.sort = s }

    fun sorted(list: List<Song>): List<Song> = when (songSort) {
        SongSort.TITLE -> list.sortedBy { it.title.lowercase() }
        SongSort.ARTIST -> list.sortedWith(compareBy({ it.artist.lowercase() }, { it.title.lowercase() }))
        SongSort.DURATION -> list.sortedByDescending { it.durationMs }
        SongSort.DATE -> list.sortedByDescending { it.dateAdded }
    }

    private fun applyLibraryFilter() {
        val hidden = hiddenFolders
        val minMs = minDurationSec * 1000L
        val shown = allSongs.filter { it.folder !in hidden && it.durationMs >= minMs }
        libraryById = shown.associateBy { it.mediaId }
        library = shown
    }

    fun toggleFolderHidden(path: String) {
        hiddenFolders = if (path in hiddenFolders) hiddenFolders - path else hiddenFolders + path
        store.hiddenFolders = hiddenFolders
        applyLibraryFilter()
    }

    fun updateMinDuration(sec: Int) {
        minDurationSec = sec
        store.minDurationSec = sec
        applyLibraryFilter()
    }

    fun folderInfos(): List<FolderInfo> = allSongs.groupBy { it.folder }.map { (f, l) ->
        FolderInfo(f, l.size, l.sumOf { it.sizeBytes }, f in hiddenFolders)
    }.sortedByDescending { it.count }

    /** Nghe nhiều nhất (chỉ bài đã nghe ít nhất 1 lần) */
    fun mostPlayed(limit: Int = 50): List<Song> {
        statsVersion
        return library.filter { (store.playCounts[it.mediaId] ?: 0) > 0 }
            .sortedByDescending { store.playCounts[it.mediaId] ?: 0 }.take(limit)
    }
    fun playCount(id: String) = store.playCounts[id] ?: 0

    /** Mới thêm / mới tải: theo ngày thêm vào máy */
    fun newlyAdded(limit: Int = 50): List<Song> = library.sortedByDescending { it.dateAdded }.take(limit)

    /** Lịch sử nghe kèm thời gian (bài còn trên máy) */
    fun historyEntries(): List<Pair<Song, Long>> {
        statsVersion
        val byId = libraryById
        return store.history.mapNotNull { e -> byId[e.mediaId]?.let { it to e.at } }
    }

    fun clearPlayHistory() {
        store.clearHistory()
        statsVersion++
        status = "Đã xóa lịch sử nghe"
    }
    var recoSections by mutableStateOf<List<RecoSection>>(emptyList())
    var loadingReco by mutableStateOf(false)
    var tasteSummary by mutableStateOf("")
    var autoplay by mutableStateOf(prefs.getBoolean("autoplay", true))
        private set
    fun updateAutoplay(on: Boolean) { autoplay = on; prefs.edit().putBoolean("autoplay", on).apply() }
    private var recoBuiltAt = 0L
    private var recoDirty = true

    // bài đang theo dõi thời gian nghe
    private var trackKey: String? = null
    private var trackTitle = ""
    private var trackArtist = ""
    private var trackDur = 0L
    private var trackPlayed = 0L

    private fun updateTasteSummary() {
        val parts = taste.topArtists(3) + taste.topTags(2)
        tasteSummary = parts.joinToString(" · ")
    }

    /** Gọi mỗi 0,5 giây: cộng thời gian nghe, chốt khi chuyển bài. */
    private fun trackTick() {
        val c = controller ?: return
        val mi = c.currentMediaItem
        val key = mi?.mediaId
        if (key != trackKey) {
            finishTrack()
            trackKey = key
            trackTitle = mi?.mediaMetadata?.title?.toString() ?: ""
            trackArtist = mi?.mediaMetadata?.artist?.toString() ?: ""
            trackPlayed = 0L
        }
        if (c.isPlaying) trackPlayed += 500
        if (c.duration > 0) trackDur = c.duration
    }

    private fun finishTrack() {
        val key = trackKey ?: return
        if (trackPlayed <= 0) return
        val yt = if (key.startsWith("yt:")) ytItems[key.removePrefix("yt:")] else null
        taste.record(trackTitle, trackArtist, trackPlayed, trackDur, yt)
        // tính một lượt nghe khi nghe từ 30 giây hoặc quá nửa bài
        if (key.startsWith("local:") && (trackPlayed >= 30_000 || (trackDur > 0 && trackPlayed * 2 >= trackDur))) {
            store.addPlay(key)
            statsVersion++
        }
        trackPlayed = 0
        recoDirty = true
        updateTasteSummary()
    }

    /** Dựng các mục gợi ý: liên quan tới bài vừa nghe, theo ca sĩ hay nghe, theo thể loại thích. */
    fun loadReco(force: Boolean = false) {
        if (loadingReco) return
        val fresh = System.currentTimeMillis() - recoBuiltAt < 20 * 60_000
        if (!force && fresh && !recoDirty && recoSections.isNotEmpty()) return
        // lấy thêm tên ca sĩ từ nhạc trên máy hay nghe nếu chưa có dữ liệu YouTube
        updateTasteSummary()
        viewModelScope.launch {
            loadingReco = true
            val heardIds = taste.heard.map { it.id }.toSet()
            val used = HashSet<String>(heardIds)
            fun pick(list: List<YtItem>, n: Int): List<YtItem> =
                list.filter { used.add(it.id) }.take(n)
            val out = ArrayList<RecoSection>()
            try {
                // 1) Dành cho bạn: trộn bài liên quan của 3 bài YouTube nghe gần nhất
                val seeds = taste.heard.take(3)
                if (seeds.isNotEmpty()) {
                    val lists = seeds.map { s -> try { NewPipeSource.related(s) } catch (_: Exception) { emptyList() } }
                    val mixed = ArrayList<YtItem>()
                    for (i in 0 until 12) lists.forEach { l -> l.getOrNull(i)?.let { mixed += it } }
                    pick(mixed, 20).takeIf { it.isNotEmpty() }?.let { out += RecoSection("Dành cho bạn", it) }
                }
                // 2) Theo ca sĩ hay nghe (cả nhạc trên máy)
                for (a in taste.topArtists(3)) {
                    val r = try { NewPipeSource.search(a) } catch (_: Exception) { emptyList() }
                    pick(r, 12).takeIf { it.size >= 3 }?.let { out += RecoSection("Vì bạn hay nghe $a", it) }
                }
                // 3) Theo thể loại thích
                for (t in taste.topTags(2)) {
                    val r = try { NewPipeSource.search("nhạc $t hay nhất") } catch (_: Exception) { emptyList() }
                    pick(r, 12).takeIf { it.size >= 3 }?.let { out += RecoSection("$t bạn thích", it) }
                }
                recoSections = out
                recoBuiltAt = System.currentTimeMillis()
                recoDirty = false
                out.firstOrNull()?.items?.take(2)?.forEach { YouTube.prefetch(ctx, it) }
            } finally {
                loadingReco = false
            }
        }
    }

    fun resetTaste() {
        taste.clear()
        recoSections = emptyList()
        tasteSummary = ""
        recoDirty = true
        status = "Đã xóa dữ liệu gợi ý, app sẽ học lại từ đầu"
    }

    /** Hết bài YouTube: tự phát bài liên quan chưa nghe (như YouTube). */
    private fun autoplayNext(manual: Boolean = false) {
        val item = currentYtItem() ?: return
        cancelStream()
        streamJob = viewModelScope.launch {
            val heard = taste.heard.take(30).map { it.id }.toSet() + item.id
            val related = try { NewPipeSource.related(item) } catch (e: CancellationException) { throw e } catch (_: Exception) { emptyList() }
            val next = related.firstOrNull { it.id !in heard && it.durationSec in 60..900 }
            if (next == null) {
                if (manual) status = "Không tìm được bài tiếp theo"
            } else {
                status = "Tự phát tiếp: ${next.title}"
                playYoutube(next, source = "Tự phát tiếp")
            }
        }
    }

    /** Video liên quan cho màn hình xem video */
    var videoRelated by mutableStateOf<List<YtItem>>(emptyList())
    private var videoWatchStart = 0L

    // Playlist riêng
    var playlists by mutableStateOf<List<Playlist>>(emptyList())

    // YouTube
    var query by mutableStateOf("")
    var results by mutableStateOf<List<YtItem>>(emptyList())
    var searching by mutableStateOf(false)
    var suggestions by mutableStateOf<List<String>>(emptyList())

    // Trang đầu tab YouTube: lịch sử tìm kiếm và nhạc phổ biến
    var history by mutableStateOf(loadHistory())
    var popular by mutableStateOf<List<YtItem>>(emptyList())
    var loadingPopular by mutableStateOf(false)

    private fun loadHistory(): List<String> = try {
        val arr = JSONArray(prefs.getString("search_history", "[]"))
        List(arr.length()) { arr.getString(it) }
    } catch (_: Exception) { emptyList() }

    private fun pushHistory(q: String) {
        history = (listOf(q) + history.filter { !it.equals(q, true) }).take(15)
        prefs.edit().putString("search_history", JSONArray(history).toString()).apply()
    }

    fun removeHistory(q: String) {
        history = history - q
        prefs.edit().putString("search_history", JSONArray(history).toString()).apply()
    }

    fun clearHistory() {
        history = emptyList()
        prefs.edit().remove("search_history").apply()
    }

    fun loadPopular(force: Boolean = false) {
        if (loadingPopular || (popular.isNotEmpty() && !force)) return
        viewModelScope.launch {
            loadingPopular = true
            try {
                popular = NewPipeSource.search("nhạc Việt thịnh hành mới nhất").take(20)
                popular.take(2).forEach { YouTube.prefetch(ctx, it) }
            } catch (_: Exception) {
            } finally {
                loadingPopular = false
            }
        }
    }

    fun goHome() {
        searchJob?.cancel()
        searching = false
        onQueryChange("")
        results = emptyList()
        searchError = null
    }
    var showSuggestions by mutableStateOf(false)
    private var suggestJob: kotlinx.coroutines.Job? = null

    fun onQueryChange(q: String) {
        query = q
        suggestJob?.cancel()
        val text = q.trim()
        if (text.isEmpty() || text.startsWith("http")) {
            suggestions = emptyList()
            showSuggestions = false
            return
        }
        showSuggestions = true
        suggestJob = viewModelScope.launch {
            delay(250) // chờ người dùng gõ xong một chút
            suggestions = try { NewPipeSource.suggestions(text) } catch (_: Exception) { emptyList() }
        }
    }

    fun pickSuggestion(s: String) {
        query = s
        search()
    }
    var searchError by mutableStateOf<String?>(null)
    val downloads get() = BgWork.downloads // 0..100 đang tải, -1 đã xong
    var loadingStream by mutableStateOf<String?>(null)
    var videoItem by mutableStateOf<YtItem?>(null)
    var videoQuality by mutableIntStateOf(prefs.getInt("video_q", 480))
        private set
    /** Tiến độ tải video theo mã bài: 0..100, -1 đã xong */
    val videoDownloads get() = BgWork.videoDownloads

    fun downloadVideo(item: YtItem) {
        val cur = videoDownloads[item.id]
        if (cur != null && cur >= 0f) return
        videoDownloads[item.id] = 0f
        val q = videoQuality
        status = "Đang tải video ${q}p: ${item.title}"
        val c = ctx
        val task = "video:${item.id}"
        BgWork.run(c, task, "Tải video: ${item.title}") {
            try {
                val label = VideoDownloader.download(c, item, q) { BgWork.videoDownloads[item.id] = it; BgWork.progress(task, it / 100f) }
                BgWork.videoDownloads[item.id] = -1f
                BgWork.report(c, "Đã tải video ($label) vào Movies/PlayMusic")
            } catch (e: kotlinx.coroutines.CancellationException) {
                BgWork.videoDownloads.remove(item.id)
            } catch (e: Exception) {
                BgWork.videoDownloads.remove(item.id)
                NewPipeSource.forget(item.id)
                BgWork.report(c, "Tải video thất bại: ${e.message?.take(120)}")
            }
        }
    }

    fun changeVideoQuality(h: Int) {
        if (h == videoQuality) return
        videoQuality = h
        prefs.edit().putInt("video_q", h).apply()
        videoItem?.let { loadVideo(it, keepPosition = true) }
    }

    // ---- Trình phát video dùng chung cho màn hình lớn và khung thu nhỏ ----
    var videoMinimized by mutableStateOf(false)
    var videoError by mutableStateOf<String?>(null)
    var videoLabel by mutableStateOf("")
    var videoPlaying by mutableStateOf(false)
    var videoPlayer: androidx.media3.exoplayer.ExoPlayer? = null
        private set
    private var videoJob: kotlinx.coroutines.Job? = null

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    private fun ensureVideoPlayer(): androidx.media3.exoplayer.ExoPlayer =
        videoPlayer ?: androidx.media3.exoplayer.ExoPlayer.Builder(ctx)
            .setLoadControl(
                androidx.media3.exoplayer.DefaultLoadControl.Builder()
                    .setBufferDurationsMs(20_000, 60_000, 2_000, 4_000)
                    .build()
            )
            // giữ quyền phát âm thanh: bật nhạc thì video dừng, bật video thì nhạc dừng, có cuộc gọi cũng dừng
            .setAudioAttributes(
                androidx.media3.common.AudioAttributes.Builder()
                    .setContentType(androidx.media3.common.C.AUDIO_CONTENT_TYPE_MOVIE)
                    .setUsage(androidx.media3.common.C.USAGE_MEDIA).build(),
                true
            )
            .setHandleAudioBecomingNoisy(true)
            .build().also { p ->
                p.addListener(object : Player.Listener {
                    override fun onIsPlayingChanged(isPlaying: Boolean) { videoPlaying = isPlaying }
                    override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                        videoError = "Lỗi phát video: ${error.errorCodeName.removePrefix("ERROR_CODE_")}"
                    }
                })
                videoPlayer = p
            }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    private fun loadVideo(item: YtItem, keepPosition: Boolean) {
        val p = ensureVideoPlayer()
        val resumeAt = if (keepPosition && p.mediaItemCount > 0) p.currentPosition else 0L
        videoJob?.cancel()
        videoError = null
        videoLabel = ""
        videoJob = viewModelScope.launch {
            launch {
                videoRelated = try { NewPipeSource.related(item).take(20) } catch (_: Exception) { emptyList() }
            }
            try {
                val pick = NewPipeSource.video(item, videoQuality)
                videoLabel = pick.label
                val factory = androidx.media3.exoplayer.source.ProgressiveMediaSource.Factory(YtRequest.factory(ctx))
                val v = factory.createMediaSource(MediaItem.fromUri(pick.videoUrl))
                val source = if (pick.audioUrl != null)
                    androidx.media3.exoplayer.source.MergingMediaSource(v, factory.createMediaSource(MediaItem.fromUri(pick.audioUrl)))
                else v
                p.setMediaSource(source)
                p.prepare()
                if (resumeAt > 0) p.seekTo(resumeAt)
                p.playWhenReady = true
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                videoError = "Không mở được video: ${e.message?.take(150)}"
            }
        }
    }

    /** Mở một file video có sẵn (dùng cho bài thử tự động) */
    internal fun openVideoFile(item: YtItem, uri: android.net.Uri) {
        videoItem = item
        videoMinimized = false
        videoLabel = "thử"
        ensureVideoPlayer().apply { setMediaItem(MediaItem.fromUri(uri)); prepare(); playWhenReady = true }
    }

    fun toggleVideoPlay() { videoPlayer?.let { if (it.isPlaying) it.pause() else it.play() } }
    fun minimizeVideo() { videoMinimized = true }
    fun expandVideo() { videoMinimized = false }
    private val ytItems = HashMap<String, YtItem>()
    private val ytAttempts = HashMap<String, Int>()
    /** Đo thời gian nghe thử, hiện ở thanh phát để biết chỗ chậm */
    var loadInfo by mutableStateOf<String?>(null)
    private var ytPendingId: String? = null
    private var ytClickAt = 0L
    private var ytResolveMs = 0L
    private var ytSource = ""
    private var ytFirstError: String? = null

    /** Ghi nhận thời gian xem video vào gu */
    private fun recordVideo() {
        val v = videoItem ?: return
        val p = videoPlayer ?: return
        val watched = p.currentPosition
        if (watched > 0) {
            taste.record(v.title, v.channel, watched, p.duration.coerceAtLeast(0), v)
            recoDirty = true
            updateTasteSummary()
        }
    }

    fun openVideo(item: YtItem) {
        if (videoItem != null && videoItem?.id != item.id) recordVideo()
        cancelStream()
        controller?.pause()
        videoMinimized = false
        if (videoItem?.id != item.id || videoPlayer == null) {
            videoItem = item
            loadVideo(item, keepPosition = false)
        } else {
            videoPlayer?.play()
        }
    }

    fun closeVideo() {
        recordVideo()
        videoRelated = emptyList()
        videoJob?.cancel()
        videoPlayer?.release()
        videoPlayer = null
        videoPlaying = false
        videoItem = null
        videoMinimized = false
    }

    // Thông báo và cập nhật
    var status by mutableStateOf<String?>(null)
    var update by mutableStateOf<UpdateInfo?>(null)
    var updateProgress by mutableStateOf<Float?>(null)
    var checkingUpdate by mutableStateOf(false)
    var updatingYtdlp by mutableStateOf(false)

    init {
        AppTheme.style = AppStyles.firstOrNull { it.id == styleId } ?: AppStyles[0]
        playlists = loadPlaylists()
        updateTasteSummary()
        NewPipeSource.preferLowData = prefs.getBoolean("audio_low", false)
        val token = SessionToken(app, ComponentName(app, PlayerService::class.java))
        val future = MediaController.Builder(app, token).buildAsync()
        future.addListener({
            val c = try { future.get() } catch (e: Exception) { status = "Không khởi động được trình phát: ${e.message?.take(80)}"; return@addListener }
            controller = c
            c.shuffleModeEnabled = prefs.getBoolean("shuffle", false)
            c.repeatMode = prefs.getInt("repeat", Player.REPEAT_MODE_OFF)
            c.addListener(object : Player.Listener {
                override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                    val mediaId = c.currentMediaItem?.mediaId ?: return
                    val id = mediaId.removePrefix("yt:")
                    val item = if (mediaId.startsWith("yt:")) ytItems[id] else null
                    if (item == null) {
                        // file trên máy bị hỏng hoặc đã bị xóa
                        skipBroken("Không phát được: ${c.currentMediaItem?.mediaMetadata?.title ?: "bài này"}")
                        return
                    }
                    val attempt = (ytAttempts[id] ?: 0) + 1
                    ytAttempts[id] = attempt
                    if (attempt > 2) {
                        loadInfo = null
                        skipBroken("Không phát được bài này: ${error.errorCodeName}")
                        return
                    }
                    // Lần 1: lấy link mới bằng NewPipe (nhanh). Lần 2: dùng yt-dlp (chậm hơn).
                    var reason = error.errorCodeName.removePrefix("ERROR_CODE_")
                    var cause: Throwable? = error.cause
                    while (cause != null) {
                        if (cause is androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException) {
                            reason = "HTTP ${cause.responseCode}"
                            break
                        }
                        cause = cause.cause
                    }
                    ytFirstError = reason
                    startYoutube(item, useYtdlp = attempt == 2, reason = reason, resumeAt = c.currentPosition.coerceAtLeast(0L))
                }

                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    // "Lặp danh sách" với hàng đợi YouTube: trình phát chỉ giữ một bài nên tự lặp mãi bài đó
                    if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT && c.repeatMode == Player.REPEAT_MODE_ALL &&
                        c.mediaItemCount == 1 && ytQueue.size > 1 && ytQueue.any { "yt:${it.id}" == mediaItem?.mediaId }
                    ) {
                        c.pause()
                        finishTrack()
                        playNextInYtQueue(wrap = true)
                    }
                }

                override fun onEvents(player: Player, events: Player.Events) {
                    if (player.isPlaying) failStreak = 0
                    if (player.isPlaying && ytPendingId != null && player.currentMediaItem?.mediaId == "yt:$ytPendingId") {
                        val total = android.os.SystemClock.elapsedRealtime() - ytClickAt
                        loadInfo = "$ytSource · lấy link ${sec(ytResolveMs)} · bắt đầu phát sau ${sec(total)}"
                        ytPendingId = null
                    }
                    sync(events.contains(Player.EVENT_TIMELINE_CHANGED))
                    if (events.contains(Player.EVENT_TIMELINE_CHANGED)) saveQueue()
                    if (events.contains(Player.EVENT_PLAYBACK_STATE_CHANGED) && player.playbackState == Player.STATE_ENDED &&
                        player.playWhenReady && // hẹn giờ "hết bài này" vừa dừng nhạc thì không tự phát tiếp
                        autoplay && player.repeatMode == Player.REPEAT_MODE_OFF &&
                        player.currentMediaItem?.mediaId?.startsWith("yt:") == true && !player.hasNextMediaItem()
                    ) {
                        finishTrack()
                        if (!playNextInYtQueue()) autoplayNext()
                    }
                    if (events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION)) {
                        player.currentMediaItem?.mediaId?.let { pushRecent(it) }
                        onKaraokeTransition()
                        applyPlayback()
                    }
                    if (events.containsAny(
                            Player.EVENT_MEDIA_ITEM_TRANSITION,
                            Player.EVENT_IS_PLAYING_CHANGED,
                            Player.EVENT_TIMELINE_CHANGED
                        )
                    ) savePosition()
                }
            })
            sync(true)
            applyPlayback()
            tryRestore()
        }, ContextCompat.getMainExecutor(app))

        // Dispatchers.Main (không phải Main.immediate): đợi khởi tạo xong mọi thuộc tính bên dưới rồi mới chạy
        viewModelScope.launch(Dispatchers.Main) {
            var ticks = 0
            while (true) {
                controller?.let {
                    positionMs = it.currentPosition
                    durationMs = it.duration.coerceAtLeast(0L)
                }
                trackTick()
                if (++ticks % 10 == 0 && isPlaying) savePosition()
                // chỉ hỏi trình tải của hệ thống khi đang mở app; tải xong rồi thì hỏi thưa hơn
                if (BgWork.visible && ticks % (if (bgUpdate?.done == true) 60 else 2) == 0) pollBgUpdate()
                delay(500)
            }
        }
    }

    private fun sync(rebuildQueue: Boolean) {
        val c = controller ?: return
        current = c.currentMediaItem
        currentIndex = c.currentMediaItemIndex
        isPlaying = c.isPlaying
        shuffle = c.shuffleModeEnabled
        repeat = c.repeatMode
        if (rebuildQueue) queue = List(c.mediaItemCount) { c.getMediaItemAt(it) }
    }

    fun refreshLibrary() {
        viewModelScope.launch {
            allSongs = withContext(Dispatchers.IO) { LocalLibrary.load(ctx) }
            applyLibraryFilter()
            tryRestore()
        }
    }

    // ---- Nhớ bài đang nghe ----
    /** Chỉ lưu khi toàn bộ hàng đợi là bài trên máy (link nghe thử YouTube hết hạn nên không lưu). */
    private fun saveQueue() {
        val c = controller ?: return
        val n = c.mediaItemCount
        if (n == 0) return
        val ids = List(n) { c.getMediaItemAt(it).mediaId }
        if (ids.any { !it.startsWith("local:") }) {
            prefs.edit().remove("q_ids").apply()
            return
        }
        prefs.edit().putString("q_ids", ids.joinToString(",")).apply()
    }

    private fun savePosition() {
        val c = controller ?: return
        val item = c.currentMediaItem ?: return
        if (!item.mediaId.startsWith("local:")) return
        prefs.edit()
            .putString("q_current", item.mediaId)
            .putLong("q_pos", c.currentPosition.coerceAtLeast(0L))
            .apply()
    }

    private fun tryRestore() {
        val c = controller ?: return
        if (restored || library.isEmpty()) return
        restored = true
        if (c.mediaItemCount > 0) return // dịch vụ vẫn đang phát, không ghi đè
        val ids = prefs.getString("q_ids", null)?.split(",") ?: return
        val byId = libraryById
        val songs = ids.mapNotNull { byId[it] }
        if (songs.isEmpty()) return
        val currentId = prefs.getString("q_current", null)
        val index = songs.indexOfFirst { it.mediaId == currentId }.coerceAtLeast(0)
        val pos = if (songs[index].mediaId == currentId) prefs.getLong("q_pos", 0L) else 0L
        c.setMediaItems(songs.map { it.toMediaItem() }, index, pos)
        c.prepare() // chỉ nạp lại, không tự phát
    }

    // ---- Playlist riêng ----
    private fun loadPlaylists(): List<Playlist> {
        val raw = prefs.getString("playlists", null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                val ids = o.getJSONArray("songs")
                Playlist(o.getString("id"), o.getString("name"), List(ids.length()) { ids.getString(it) })
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun persistPlaylists() {
        val arr = JSONArray()
        playlists.forEach { p ->
            arr.put(JSONObject().put("id", p.id).put("name", p.name).put("songs", JSONArray(p.songIds)))
        }
        prefs.edit().putString("playlists", arr.toString()).apply()
    }

    fun createPlaylist(name: String, firstSongId: String? = null) {
        val n = name.trim()
        if (n.isEmpty()) return
        playlists = playlists + Playlist(UUID.randomUUID().toString(), n, listOfNotNull(firstSongId))
        persistPlaylists()
        status = if (firstSongId != null) "Đã tạo playlist \"$n\" và thêm bài" else "Đã tạo playlist \"$n\""
    }

    fun addToPlaylist(playlistId: String, songId: String) {
        val p = playlists.firstOrNull { it.id == playlistId } ?: return
        if (songId in p.songIds) {
            status = "Bài này đã có trong \"${p.name}\""
            return
        }
        playlists = playlists.map { if (it.id == playlistId) it.copy(songIds = it.songIds + songId) else it }
        persistPlaylists()
        status = "Đã thêm vào \"${p.name}\""
    }

    fun removeFromPlaylist(playlistId: String, songId: String) {
        playlists = playlists.map { if (it.id == playlistId) it.copy(songIds = it.songIds - songId) else it }
        persistPlaylists()
    }

    fun renamePlaylist(playlistId: String, name: String) {
        val n = name.trim()
        if (n.isEmpty()) return
        playlists = playlists.map { if (it.id == playlistId) it.copy(name = n) else it }
        persistPlaylists()
    }

    fun deletePlaylist(playlistId: String) {
        playlists = playlists.filter { it.id != playlistId }
        persistPlaylists()
    }

    fun songsOf(p: Playlist): List<Song> {
        val byId = libraryById
        return p.songIds.mapNotNull { byId[it] }
    }

    // ---- Điều khiển phát ----
    fun playList(list: List<Song>, index: Int, shuffleMode: Boolean? = null, source: String = "Thư viện") {
        val c = controller ?: return
        if (list.isEmpty()) return
        cancelStream()
        videoPlayer?.pause()
        ytQueue = emptyList()
        setSource(source)
        shuffleMode?.let { applyShuffle(it) }
        c.setMediaItems(list.map { it.toMediaItem() }, index.coerceIn(0, list.lastIndex), 0L)
        c.prepare()
        c.play()
    }

    private fun sec(ms: Long) = "%.1f giây".format(ms / 1000f).replace('.', ',')

    fun playYoutube(item: YtItem, source: String = "YouTube") {
        videoPlayer?.pause()
        setSource(source)
        ytAttempts.remove(item.id)
        ytClickAt = android.os.SystemClock.elapsedRealtime()
        startYoutube(item, useYtdlp = false, reason = null)
    }

    /** Bỏ lần lấy link đang chờ (người dùng đã chọn bài khác) */
    private fun cancelStream() {
        streamSeq++
        streamJob?.cancel()
        streamJob = null
        if (loadingStream != null) { loadingStream = null; loadInfo = null }
        ytPendingId = null
    }

    /** Bài hiện tại không phát được: báo cho người dùng rồi sang bài kế (tối đa 3 bài lỗi liên tiếp) */
    private fun skipBroken(msg: String) {
        val c = controller ?: return
        status = msg
        if (!c.playWhenReady || ++failStreak > 3) return
        if (c.hasNextMediaItem()) { c.seekToNextMediaItem(); c.prepare(); c.play() }
        else playNextInYtQueue()
    }

    private fun startYoutube(item: YtItem, useYtdlp: Boolean, reason: String?, resumeAt: Long = 0L) {
        if (controller == null) return
        cancelStream()
        ytItems[item.id] = item
        val my = streamSeq
        streamJob = viewModelScope.launch {
            loadingStream = item.id
            ytPendingId = item.id
            loadInfo = "Đang lấy link…"
            val t0 = android.os.SystemClock.elapsedRealtime()
            try {
                val saved = if (useYtdlp || reason != null) null else withContext(Dispatchers.IO) { MediaCache.completeUrl(ctx, item.id) }
                // bài đã nhớ tạm mà phát lỗi: bỏ bản nhớ, lấy lại từ mạng
                if (reason != null) withContext(Dispatchers.IO) { MediaCache.forget(ctx, item.id) }
                val url = if (saved != null) {
                    ytSource = "Đã nhớ trên máy"
                    saved
                } else if (useYtdlp) {
                    ytSource = "yt-dlp" + (reason?.let { " (NewPipe lỗi: $it)" } ?: "")
                    YouTube.streamUrlYtdlp(ctx, item)
                } else {
                    if (reason != null) NewPipeSource.forget(item.id)
                    try {
                        val age = NewPipeSource.cacheAgeSec(item.id)
                        val linkKind = if (age == null) "link mới" else "link có sẵn ${age}s"
                        ytSource = if (reason == null) "NewPipe ($linkKind)"
                        else "NewPipe lần 2, lần 1 lỗi $reason"
                        NewPipeSource.audio(item).url
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        ytSource = "yt-dlp (NewPipe không lấy được link)"
                        YouTube.streamUrlYtdlp(ctx, item)
                    }
                }
                ensureActive() // đã bấm bài khác trong lúc chờ thì thôi
                ytResolveMs = (if (reason == null) 0L else ytResolveMs) + android.os.SystemClock.elapsedRealtime() - t0
                loadInfo = "$ytSource · lấy link ${sec(ytResolveMs)} · đang tải đệm…"
                if (saved == null) MediaCache.remember(ctx, item.id, url)
                controller?.apply {
                    val mi = item.toMediaItem(url)
                    if (reason != null && currentMediaItem?.mediaId == mi.mediaId) {
                        // thử lại đúng bài đang nghe dở: giữ vị trí và hàng đợi
                        val idx = currentMediaItemIndex
                        replaceMediaItem(idx, mi)
                        seekTo(idx, resumeAt)
                    } else setMediaItem(mi)
                    prepare()
                    play()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (my != streamSeq) return@launch // lần bấm này đã bị thay bằng bài khác
                status = "Không nghe thử được: ${e.message?.take(120)}"
                loadInfo = null
                ytPendingId = null
                loadingStream = null
                // đang phát cả danh sách YouTube thì bỏ qua bài lỗi, sang bài kế
                if (ytQueue.any { it.id == item.id } && ++failStreak <= 3) playNextInYtQueue(item.id)
            } finally {
                if (my == streamSeq) loadingStream = null
            }
        }
    }

    fun addManyToPlaylist(playlistId: String, songIds: List<String>) {
        val p = playlists.firstOrNull { it.id == playlistId } ?: return
        val add = songIds.filter { it !in p.songIds }
        if (add.isEmpty()) { status = "Các bài đã có sẵn trong playlist"; return }
        playlists = playlists.map { if (it.id == playlistId) it.copy(songIds = it.songIds + add) else it }
        persistPlaylists()
        status = "Đã thêm ${add.size} bài vào \"${p.name}\""
    }

    /** Phát tiếp; bài đã hết (hoặc đứng ở cuối bài) thì phát lại từ đầu */
    private fun playFromHere(c: MediaController) {
        if (c.playbackState == Player.STATE_IDLE) c.prepare()
        val atEnd = c.duration > 0 && c.currentPosition >= c.duration - 1000
        if (c.playbackState == Player.STATE_ENDED || atEnd) c.seekTo(0)
        c.play()
    }

    fun togglePlay() {
        val c = controller ?: return
        if (c.isPlaying) c.pause() else playFromHere(c)
    }

    fun next() {
        val c = controller ?: return
        if (c.currentMediaItem?.mediaId?.startsWith("yt:") == true && !c.hasNextMediaItem()) {
            if (!playNextInYtQueue()) autoplayNext(manual = true)
            return
        }
        if (c.hasNextMediaItem()) c.seekToNextMediaItem() else status = "Đã hết danh sách phát"
    }

    // ---- Hàng đợi YouTube (Smart Mix YouTube, Tâm trạng) ----
    var ytQueue by mutableStateOf<List<YtItem>>(emptyList())
        private set

    /** Phát lần lượt một danh sách bài YouTube */
    fun playYtQueue(items: List<YtItem>, source: String, start: Int = 0) {
        if (items.isEmpty()) return
        ytQueue = items
        playYoutube(items[start], source)
    }

    /** Chuyển trong hàng đợi YouTube; tính từ bài đang lấy link (nếu có) để bấm liên tiếp vẫn đi tới đúng bài */
    private fun playNextInYtQueue(fromId: String? = loadingStream ?: currentYtItem()?.id, wrap: Boolean = false, step: Int = 1): Boolean {
        val i = ytQueue.indexOfFirst { it.id == fromId }
        if (i < 0) return false // bài đang phát không thuộc hàng đợi YouTube
        val to = if (wrap) (i + step).mod(ytQueue.size) else i + step
        playYoutube(ytQueue.getOrNull(to) ?: return false, playSource)
        return true
    }

    // ---- Thêm vào hàng đợi bài trên máy ----
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    fun playNextSong(song: Song) {
        val c = controller ?: return
        if (c.mediaItemCount == 0) { playList(listOf(song), 0, source = playSource); return }
        val p = PlayerService.current
        if (p != null && p.shuffleModeEnabled) {
            // đang phát ngẫu nhiên: trình phát xếp bài mới vào chỗ bất kỳ, nên tự đặt nó ngay sau bài hiện tại
            val at = p.currentMediaItemIndex
            val tl = p.currentTimeline
            val order = ArrayList<Int>()
            var w = tl.getFirstWindowIndex(true)
            while (w != androidx.media3.common.C.INDEX_UNSET) {
                order += if (w > at) w + 1 else w
                w = tl.getNextWindowIndex(w, Player.REPEAT_MODE_OFF, true)
            }
            order.add(order.indexOf(at) + 1, at + 1)
            p.addMediaItem(at + 1, song.toMediaItem())
            p.setShuffleOrder(androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder(order.toIntArray(), System.nanoTime()))
        } else c.addMediaItem(c.currentMediaItemIndex + 1, song.toMediaItem())
        status = "Sẽ phát tiếp: ${song.title}"
    }

    fun addToQueue(song: Song) {
        val c = controller ?: return
        if (c.mediaItemCount == 0) { playList(listOf(song), 0, source = playSource); return }
        c.addMediaItem(song.toMediaItem())
        status = "Đã thêm vào hàng đợi: ${song.title}"
    }

    fun removeFromQueue(index: Int) { controller?.removeMediaItem(index) }

    // ---- Smart Mix và Tâm trạng ----
    /** Mix nhạc trên máy theo thói quen: bài nghe nhiều, yêu thích, cùng ca sĩ hay nghe, thêm bài ít nghe để khám phá */
    fun smartMixLocal(): List<Song> {
        if (library.isEmpty()) return emptyList()
        val top = mostPlayed(15)
        val fav = favoriteSongs.shuffled().take(10)
        val artists = taste.topArtists(5).map { it.lowercase() }
        val byArtist = library.filter { s -> artists.any { a -> s.artist.lowercase().contains(a) } }.shuffled().take(12)
        val discover = library.filter { playCount(it.mediaId) == 0 }.shuffled().take(10)
        return (top + fav + byArtist + discover).distinctBy { it.mediaId }.shuffled().take(40)
            .ifEmpty { library.shuffled().take(40) }
    }

    fun playSmartMix() {
        val mix = smartMixLocal()
        if (mix.isEmpty()) { status = "Thư viện trống, chưa tạo được Mix"; return }
        playList(mix, 0, shuffleMode = false, source = "Smart Mix")
    }

    /** Mix YouTube theo gu: lấy từ các mục gợi ý */
    fun playYoutubeMix() {
        val items = recoSections.flatMap { it.items }.distinctBy { it.id }.shuffled().take(30)
        if (items.isEmpty()) {
            status = if (taste.isEmpty) "Nghe vài bài YouTube để app học gu trước nhé"
            else "Đang chuẩn bị Mix theo gu của bạn, bấm lại sau vài giây"
            loadReco(force = true)
            return
        }
        playYtQueue(items, "Mix YouTube cho bạn")
    }

    data class Mood(val name: String, val query: String)
    val moods = listOf(
        Mood("Chill", "nhạc chill việt nhẹ nhàng"),
        Mood("Sôi động", "nhạc remix việt sôi động"),
        Mood("Buồn", "nhạc ballad buồn tâm trạng"),
        Mood("Tập trung", "nhạc không lời tập trung làm việc"),
        Mood("Ngủ ngon", "nhạc thư giãn ngủ ngon piano"),
        Mood("Lofi", "lofi việt chill"),
        Mood("Bolero", "nhạc bolero trữ tình hay nhất"),
        Mood("Rap Việt", "rap việt hay nhất"),
    )
    var loadingMood by mutableStateOf<String?>(null)

    /** Phát danh sách theo tâm trạng (tìm trên YouTube, phát lần lượt) */
    fun playMood(m: Mood) {
        if (loadingMood != null) return
        viewModelScope.launch {
            loadingMood = m.name
            try {
                val items = NewPipeSource.search(m.query).filter { it.durationSec in 60..900 }.shuffled()
                if (items.isEmpty()) status = "Không tìm được bài cho \"${m.name}\""
                else playYtQueue(items, "Tâm trạng: ${m.name}")
            } catch (e: Exception) {
                status = "Không tải được danh sách: ${e.message?.take(100)}"
            } finally {
                loadingMood = null
            }
        }
    }

    // ---- Lời bài hát ----
    var lyrics by mutableStateOf<LyricsResult?>(null)
        private set
    var lyricsLoading by mutableStateOf(false)
        private set
    var lyricsError by mutableStateOf<String?>(null)
        private set
    private var lyricsKey: String? = null

    /** Tải lời cho bài đang phát (gọi khi mở màn hình lời hoặc khi đổi bài trong lúc đang mở) */
    fun loadLyrics(force: Boolean = false) {
        val mi = current ?: return
        val key = mi.mediaId
        if (!force && key == lyricsKey && (lyrics != null || lyricsLoading)) return
        lyricsKey = key
        lyrics = null
        lyricsError = null
        val title = mi.mediaMetadata.title?.toString() ?: return
        val artist = mi.mediaMetadata.artist?.toString() ?: ""
        viewModelScope.launch {
            lyricsLoading = true
            try {
                val dur = if (durationMs > 0) durationMs else (currentLocalSong()?.durationMs ?: 0L)
                val r = Lyrics.find(ctx, key, title, artist, dur, currentYtId(), force)
                if (lyricsKey == key) lyrics = r
            } catch (e: Exception) {
                if (lyricsKey == key) lyricsError = "Không tải được lời (kiểm tra mạng)"
            } finally {
                if (lyricsKey == key) lyricsLoading = false
            }
        }
    }

    // ---- Cài đặt phát nhạc ----
    var audioLowData by mutableStateOf(prefs.getBoolean("audio_low", false))
        private set
    fun updateAudioLowData(on: Boolean) {
        audioLowData = on
        NewPipeSource.preferLowData = on
        prefs.edit().putBoolean("audio_low", on).apply()
    }
    var sleepFade by mutableStateOf(prefs.getBoolean("sleep_fade", true))
        private set
    fun updateSleepFade(on: Boolean) { sleepFade = on; prefs.edit().putBoolean("sleep_fade", on).apply() }

    // ---- Sao lưu / phục hồi ----
    fun exportBackup(uri: android.net.Uri) {
        viewModelScope.launch {
            status = try {
                val n = withContext(Dispatchers.IO) { Backup.export(ctx, uri) }
                "Đã sao lưu $n mục dữ liệu"
            } catch (e: Exception) { "Sao lưu thất bại: ${e.message?.take(100)}" }
        }
    }

    /** Phục hồi xong cần khởi động lại app để nạp dữ liệu mới */
    var restartNeeded by mutableStateOf(false)
    fun importBackup(uri: android.net.Uri) {
        viewModelScope.launch {
            try {
                val n = withContext(Dispatchers.IO) { Backup.import(ctx, uri) }
                status = "Đã phục hồi $n mục. App sẽ khởi động lại."
                restartNeeded = true
            } catch (e: Exception) {
                status = "Phục hồi thất bại: ${e.message?.take(120)}"
            }
        }
    }

    // ---- Điều hướng giữa các tab (Trang chủ mở thẳng mục trong Thư viện) ----
    var mainTab by mutableIntStateOf(0)
    var libTab by mutableIntStateOf(0)
    var libSub by mutableStateOf<String?>(null)
    var showSearch by mutableStateOf(false)
    /** bảng chọn nhạc nền khi nghe truyện */
    var showAmbient by mutableStateOf(false)
    /** lùi một màn hình: Thư viện về Nghe nhạc, còn lại về Trang chủ (TV có cột chọn mục nên luôn về Trang chủ) */
    fun goBack() { mainTab = if (mainTab == TAB_LIBRARY && !TvMode.on) TAB_MUSIC else TAB_HOME }
    fun openStory(id: String? = null) { mainTab = TAB_STORY; if (id == null) com.playmusic.app.truyen.Truyen.library() else com.playmusic.app.truyen.Truyen.open(id) }
    fun openLibrary(tab: Int, sub: String? = null) { libTab = tab; libSub = sub; mainTab = TAB_LIBRARY }

    // ---- Karaoke ----
    /** 0 = bài gốc, 1 = giảm giọng nhanh, 2 = beat AI */
    var karaokeMode by mutableIntStateOf(0)
        private set
    /** Tạo beat với mức lọc giọng mạnh */
    var beatStrong by mutableStateOf(prefs.getBoolean("beat_strong", true))
        private set
    fun setBeatStrongPref(on: Boolean) { beatStrong = on; prefs.edit().putBoolean("beat_strong", on).apply() }
    /** Khi hát bằng beat AI: lọc thêm phần giọng còn sót ở giữa */
    var beatExtra by mutableStateOf(prefs.getBoolean("beat_extra", false))
        private set
    fun setBeatExtraPref(on: Boolean) {
        beatExtra = on
        prefs.edit().putBoolean("beat_extra", on).apply()
        if (karaokeMode == 2) KaraokeProcessor.enabled = on
    }
    private var karaokeOpen by mutableStateOf(false)
    var showKaraoke: Boolean
        get() = karaokeOpen
        set(v) { karaokeOpen = v; applyPlayback() }
    /** true khi đã tách xong và đang lưu bản beat nén phía sau */
    val beatSaving get() = BgWork.beatSaving
    val karaokeStage get() = BgWork.beatStage
    val karaokeProgress get() = BgWork.beatProgress
    /** danh sách beat đã tạo (cả bài trên máy và YouTube) */
    var beatList by mutableStateOf<List<KaraokeEngine.BeatInfo>>(emptyList())
        private set
    // Phải nằm SAU khai báo beatList: Kotlin khởi tạo theo thứ tự trong file
    // Đang tách beat ở nền thì không dọn file tạm
    init { if (BgWork.beatJob?.isActive != true) KaraokeEngine.cleanupTemp(ctx); refreshBeats() }
    /** mediaId đang phát bằng beat (không dựa vào đường dẫn file vì trình điều khiển không trả về) */
    private var beatActiveFor: String? = null
    /** bài đang được tách giọng (để hiện tiến độ đúng chỗ) */
    val karaokeTitle get() = BgWork.beatTitle
    val karaokeTargetId get() = BgWork.beatTargetId

    fun refreshBeats() { beatList = KaraokeEngine.list(ctx) }

    fun hasBeat(mediaId: String?): Boolean {
        if (mediaId == null) return false
        val k = KaraokeEngine.key(mediaId)
        return beatList.any { it.file.nameWithoutExtension == k }
    }

    /** Thay bài đang phát bằng bản khác (beat/gốc) nhưng giữ vị trí và trạng thái phát */
    private fun swapCurrent(item: MediaItem) {
        val c = controller ?: return
        val idx = c.currentMediaItemIndex
        val pos = c.currentPosition
        val play = c.playWhenReady
        c.replaceMediaItem(idx, item)
        c.seekTo(idx, pos)
        c.playWhenReady = play
    }

    private fun isBeatPlaying(): Boolean = beatActiveFor != null && beatActiveFor == current?.mediaId

    private fun beatItemFor(mediaId: String): MediaItem? {
        val f = KaraokeEngine.beatFile(ctx, mediaId) ?: return null
        val uri = android.net.Uri.fromFile(f)
        library.firstOrNull { it.mediaId == mediaId }?.let { return it.toMediaItem().buildUpon().setUri(uri).build() }
        if (mediaId.startsWith("yt:")) {
            val id = mediaId.removePrefix("yt:")
            val info = beatList.firstOrNull { it.ytId == id }
            val yt = ytItems[id] ?: YtItem(id, info?.title ?: "YouTube", info?.artist ?: "YouTube", 0,
                "https://i.ytimg.com/vi/$id/mqdefault.jpg", "https://www.youtube.com/watch?v=$id").also { ytItems[id] = it }
            return yt.toMediaItem(uri.toString())
        }
        return null
    }

    private fun restoreOriginal() {
        val id = beatActiveFor ?: return
        beatActiveFor = null
        if (current?.mediaId != id) return
        library.firstOrNull { it.mediaId == id }?.let { swapCurrent(it.toMediaItem()); return }
        if (id.startsWith("yt:")) {
            val yt = ytItems[id.removePrefix("yt:")] ?: return
            viewModelScope.launch {
                val url = try { YouTube.streamUrl(ctx, yt) } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
                // trong lúc chờ link có thể đã sang bài khác, hoặc bật lại beat
                if (url != null && current?.mediaId == id && beatActiveFor != id) swapCurrent(yt.toMediaItem(url))
            }
        }
    }

    fun setKaraoke(mode: Int) {
        val id = current?.mediaId
        when (mode) {
            0 -> { KaraokeProcessor.enabled = false; restoreOriginal() }
            1 -> { restoreOriginal(); KaraokeProcessor.enabled = true }
            2 -> {
                val item = id?.let { beatItemFor(it) }
                if (id == null || item == null) { status = "Chưa có beat AI cho bài này"; return }
                KaraokeProcessor.enabled = beatExtra
                if (!isBeatPlaying()) { swapCurrent(item); beatActiveFor = id }
            }
        }
        karaokeMode = mode
    }

    /** Thoát karaoke: trở lại bài gốc */
    fun exitKaraoke() {
        if (recording) { stopRecording(); return }
        pendingKaraoke = null // bài chưa kịp phát thì khi phát cũng không giảm giọng nữa
        setKaraoke(0)
        showKaraoke = false
    }

    private var pendingKaraoke: Pair<String, Int>? = null

    /** Khi chuyển bài trong lúc karaoke: dùng beat nếu bài mới đã có, không thì giảm giọng nhanh */
    private fun onKaraokeTransition() {
        val id = current?.mediaId
        if (beatActiveFor != null && beatActiveFor != id) beatActiveFor = null
        pendingKaraoke?.let { (pid, mode) ->
            if (id == pid) { pendingKaraoke = null; setKaraoke(mode); return }
        }
        if (!showKaraoke || karaokeMode != 2 || isBeatPlaying()) return
        if (hasBeat(id)) setKaraoke(2)
        else { setKaraoke(1); status = "Bài này chưa có beat AI, đang dùng giảm giọng nhanh" }
    }

    private fun runBeatJob(mediaId: String, title: String, artist: String, ytId: String?, source: suspend () -> android.net.Uri, cleanup: () -> Unit = {}) {
        if (BgWork.beatJob?.isActive == true) {
            status = if (beatSaving) "Đang lưu beat trước, chờ vài giây rồi thử lại" else "Đang tách giọng bài khác, đợi xong nhé"; return
        }
        BgWork.beatTitle = title
        BgWork.beatTargetId = mediaId
        BgWork.beatStage = "Đang chuẩn bị"
        BgWork.beatProgress = 0f
        SpleeterCore.strong = beatStrong
        val c = ctx
        val task = "beat"
        val job = BgWork.run(c, task, "Tách beat: $title") {
            try {
                val uri = source()
                KaraokeEngine.createBeat(c, mediaId, uri, title, artist, ytId, onReady = {
                    // tách xong: hát được ngay, phần lưu beat chạy tiếp phía sau
                    withContext(Dispatchers.Main) {
                        cleanup()
                        BgWork.beatSaving = true
                        BgWork.report(c, "Đã tách xong: $title. Hát được ngay, beat đang được lưu ngầm")
                        BgWork.vm?.let { v ->
                            v.refreshBeats()
                            if (v.showKaraoke && v.current?.mediaId == mediaId) v.setKaraoke(2)
                        }
                    }
                }) { stage, p ->
                    BgWork.beatStage = stage; BgWork.beatProgress = p; BgWork.progress(task, p, stage)
                }
                BgWork.vm?.let { it.refreshBeats(); it.status = "Đã lưu beat: $title" }
            } catch (e: kotlinx.coroutines.CancellationException) {
                BgWork.vm?.status = "Đã hủy tách giọng"
            } catch (e: OutOfMemoryError) {
                BgWork.report(c, "Bài quá dài, máy không đủ bộ nhớ để tách giọng")
            } catch (e: Exception) {
                BgWork.report(c, "Tách giọng thất bại: ${e.message?.take(120)}")
            }
        }
        BgWork.beatJob = job
        job.invokeOnCompletion {
            cleanup()
            BgWork.beatSaving = false
            BgWork.beatStage = null
            BgWork.beatTitle = null
            BgWork.beatTargetId = null
        }
    }

    /** Tạo beat cho bài trên máy (mặc định: bài đang phát) */
    fun createBeat(target: Song? = null) {
        val song = target ?: currentLocalSong()
        if (song == null) { currentYtItem()?.let { createBeatYt(it) } ?: run { status = "Hãy chọn một bài để tạo beat" }; return }
        val ytId = song.uri.lastPathSegment?.let { prefs.getString("ytid_$it", null) }
        runBeatJob(song.mediaId, song.title, song.artist, ytId, { song.uri })
    }

    /** Tạo beat cho bài YouTube: tải tạm âm thanh rồi tách (không lưu bài gốc vào máy) */
    fun createBeatYt(item: YtItem) {
        ytItems[item.id] = item
        val tmp = java.io.File(ctx.cacheDir, "kara_src_${item.id}.m4a")
        runBeatJob("yt:${item.id}", item.title, item.channel, item.id, {
            BgWork.beatStage = "Đang tải âm thanh từ YouTube"
            withContext(Dispatchers.IO) {
                val pick = NewPipeSource.audio(item, forDownload = true)
                fetchYtTo(pick.url, tmp) { done, total ->
                    ensureActive() // cho phép hủy giữa chừng
                    if (total > 0) { BgWork.beatProgress = done.toFloat() / total; BgWork.progress("beat", done.toFloat() / total, "Đang tải âm thanh") }
                }
            }
            android.net.Uri.fromFile(tmp)
        }, { tmp.delete() })
    }

    /** Từ tab Karaoke: phát bài và mở màn hình hát (beat AI nếu có, không thì giảm giọng) */
    fun startKaraoke(song: Song, list: List<Song>) {
        val mode = if (hasBeat(song.mediaId)) 2 else 1
        if (current?.mediaId == song.mediaId) {
            setKaraoke(mode); controller?.let { playFromHere(it) }
        } else {
            pendingKaraoke = song.mediaId to mode
            val l = list.ifEmpty { listOf(song) }
            playList(l, l.indexOfFirst { it.mediaId == song.mediaId }.coerceAtLeast(0), source = "Karaoke")
        }
        showKaraoke = true
    }

    /** Hát bài YouTube: có beat thì phát beat, chưa có thì nghe trực tuyến với giảm giọng */
    fun startKaraokeYt(item: YtItem) {
        ytItems[item.id] = item
        val id = "yt:${item.id}"
        if (hasBeat(id)) {
            val beat = beatItemFor(id) ?: return
            cancelStream()
            videoPlayer?.pause()
            ytQueue = emptyList()
            setSource("Karaoke")
            controller?.apply { setMediaItem(beat); prepare(); play() }
            beatActiveFor = id
            KaraokeProcessor.enabled = false
            karaokeMode = 2
        } else {
            pendingKaraoke = id to 1
            playYoutube(item, "Karaoke")
        }
        showKaraoke = true
    }

    /** Mở màn hình hát cho bài đang phát */
    fun karaokeCurrent() {
        if (current == null) return
        setKaraoke(if (hasBeat(current?.mediaId)) 2 else 1)
        showKaraoke = true
    }

    /** Phát lại một beat từ danh sách beat */
    fun playBeat(b: KaraokeEngine.BeatInfo) {
        val id = b.mediaId
        if (id == null) { status = "Beat cũ thiếu thông tin, hãy tạo lại"; return }
        library.firstOrNull { it.mediaId == id }?.let { startKaraoke(it, listOf(it)); return }
        if (b.ytId != null) {
            startKaraokeYt(ytItems[b.ytId] ?: YtItem(b.ytId, b.title, b.artist, 0,
                "https://i.ytimg.com/vi/${b.ytId}/mqdefault.jpg", "https://www.youtube.com/watch?v=${b.ytId}"))
        } else status = "Bài gốc không còn trên máy"
    }

    /** Tạo lại beat (vd. sau khi đổi mức lọc giọng) */
    fun recreateBeat(b: KaraokeEngine.BeatInfo) {
        val id = b.mediaId
        if (id == null) { status = "Beat cũ thiếu thông tin, hãy tạo từ bài gốc"; return }
        library.firstOrNull { it.mediaId == id }?.let { createBeat(it); return }
        if (b.ytId != null) createBeatYt(ytItems[b.ytId] ?: YtItem(b.ytId, b.title, b.artist, 0,
            "https://i.ytimg.com/vi/${b.ytId}/mqdefault.jpg", "https://www.youtube.com/watch?v=${b.ytId}"))
        else status = "Bài gốc không còn trên máy"
    }

    fun cancelBeat() { BgWork.beatJob?.cancel() }

    fun deleteBeat(b: KaraokeEngine.BeatInfo) {
        if (b.mediaId != null && b.mediaId == beatActiveFor) setKaraoke(0)
        val ok = KaraokeEngine.deleteBeatFile(b.file)
        refreshBeats()
        status = if (ok) "Đã xóa beat: ${b.title}" else "Không xóa được beat: ${b.title}"
    }

    fun deleteBeatOf(mediaId: String) {
        beatList.firstOrNull { it.file.nameWithoutExtension == KaraokeEngine.key(mediaId) }?.let { deleteBeat(it) }
    }

    fun deleteAllBeats() {
        if (beatActiveFor != null) setKaraoke(0)
        KaraokeEngine.deleteAllBeats(ctx)
        refreshBeats()
        status = if (beatList.isEmpty()) "Đã xóa toàn bộ beat karaoke" else "Còn ${beatList.size} beat chưa xóa được"
    }

    fun beatStats(): Pair<Int, Long> = beatList.size to beatList.sumOf { it.file.length() }

    // ---- Tìm bài YouTube trong tab Karaoke ----
    var karaokeQuery by mutableStateOf("")
    var karaokeYt by mutableStateOf<List<YtItem>>(emptyList())
        private set
    var karaokeSearching by mutableStateOf(false)
        private set
    private var karaokeSearchJob: Job? = null
    fun searchKaraokeYt() {
        val q = karaokeQuery.trim()
        if (q.isEmpty()) return
        karaokeSearchJob?.cancel()
        karaokeSearchJob = viewModelScope.launch {
            karaokeSearching = true
            karaokeYt = try { NewPipeSource.search(q) } catch (e: CancellationException) { throw e } catch (e: Exception) {
                ensureActive()
                status = "Không tìm được: ${e.message?.take(80)}"; emptyList()
            }
            karaokeSearching = false
        }
    }

    // ---- Lời bài hát: tìm thủ công ----
    var lyricCandidates by mutableStateOf<List<Lyrics.Candidate>>(emptyList())
        private set
    var lyricSearching by mutableStateOf(false)
        private set
    private var lyricSearchJob: Job? = null
    fun searchLyricsManual(q: String) {
        lyricSearchJob?.cancel()
        lyricSearchJob = viewModelScope.launch {
            lyricSearching = true
            lyricCandidates = try { Lyrics.searchLrclib(q) } catch (e: CancellationException) { throw e } catch (_: Exception) { ensureActive(); status = "Không tìm được lời (kiểm tra mạng)"; emptyList() }
            lyricSearching = false
        }
    }
    fun chooseLyrics(c: Lyrics.Candidate) {
        val id = current?.mediaId ?: return
        Lyrics.saveManual(ctx, id, c.raw)
        loadLyrics(force = true)
    }
    /** mã video YouTube của bài đang phát (bài YouTube, hoặc bài đã tải từ YouTube) */
    fun currentYtId(): String? {
        val id = current?.mediaId ?: return null
        if (id.startsWith("yt:")) return id.removePrefix("yt:")
        return currentLocalSong()?.uri?.lastPathSegment?.let { prefs.getString("ytid_$it", null) }
    }
    fun useYoutubeCaptions() {
        val id = current?.mediaId ?: return
        val yt = currentYtId() ?: run { status = "Bài này không có nguồn YouTube để lấy phụ đề"; return }
        viewModelScope.launch {
            lyricsLoading = true
            val r = try { Lyrics.useYoutubeCaptions(ctx, id, yt) } catch (_: Exception) { null }
            if (current?.mediaId != id) return@launch // đã sang bài khác
            lyricsLoading = false
            if (r == null) status = "Video YouTube này không có phụ đề" else { lyrics = r; lyricsError = null }
        }
    }

    // ---- Tốc độ, tông, chuyển bài mượt, cân bằng âm lượng ----
    var speed by mutableStateOf(prefs.getFloat("speed", 1f))
        private set
    fun updateSpeed(v: Float) { speed = v; prefs.edit().putFloat("speed", v).apply(); applyPlayback() }

    /** tông của bài đang hát, tính bằng nửa cung; nhớ riêng từng bài */
    var semitone by mutableIntStateOf(0)
        private set
    fun changeSemitone(d: Int) {
        val id = current?.mediaId ?: return
        val v = if (d == 0) 0 else (semitone + d).coerceIn(-6, 6)
        prefs.edit().apply { if (v == 0) remove("tone_$id") else putInt("tone_$id", v) }.apply()
        applyPlayback()
    }

    /** Tốc độ dùng khi nghe thường; tông chỉ dùng trong màn hình karaoke (lúc đó phát đúng tốc độ gốc) */
    private fun applyPlayback() {
        val c = controller ?: return
        val id = c.currentMediaItem?.mediaId
        semitone = if (showKaraoke && id != null) prefs.getInt("tone_$id", 0) else 0
        val want = if (showKaraoke) androidx.media3.common.PlaybackParameters(1f, Math.pow(2.0, semitone / 12.0).toFloat())
        else androidx.media3.common.PlaybackParameters(speed)
        if (c.playbackParameters != want) c.playbackParameters = want
        VolumeCtl.paused = showKaraoke
        lyricOffset = if (id != null) prefs.getInt("lyoff_$id", 0) else 0
    }

    /** Chỉnh lời sớm/trễ (ms, dương = lời hiện sớm hơn), nhớ riêng từng bài */
    var lyricOffset by mutableIntStateOf(0)
        private set
    fun changeLyricOffset(d: Int) {
        val id = current?.mediaId ?: return
        val v = if (d == 0) 0 else (lyricOffset + d).coerceIn(-15_000, 15_000)
        lyricOffset = v
        prefs.edit().apply { if (v == 0) remove("lyoff_$id") else putInt("lyoff_$id", v) }.apply()
    }

    var fadeSec by mutableIntStateOf(prefs.getInt("fade_sec", 0))
        private set
    fun updateFade(sec: Int) { fadeSec = sec; prefs.edit().putInt("fade_sec", sec).apply(); VolumeCtl.fadeSec = sec }

    var levelOn by mutableStateOf(prefs.getBoolean("level_on", false))
        private set
    fun updateLevel(on: Boolean) { levelOn = on; prefs.edit().putBoolean("level_on", on).apply(); LevelProcessor.enabled = on }

    // ---- Bộ nhớ tạm YouTube ----
    var cacheMb by mutableIntStateOf(MediaCache.limitMb(app))
        private set
    var cacheUsed by mutableLongStateOf(0L)
        private set
    fun refreshCacheUsed() { viewModelScope.launch { cacheUsed = withContext(Dispatchers.IO) { MediaCache.usedBytes(ctx) } } }
    fun updateCacheMb(mb: Int) {
        cacheMb = mb
        viewModelScope.launch { withContext(Dispatchers.IO) { MediaCache.setLimit(ctx, mb) }; refreshCacheUsed() }
    }
    fun clearCache() {
        viewModelScope.launch { withContext(Dispatchers.IO) { MediaCache.clear(ctx) }; refreshCacheUsed(); status = "Đã xóa nhạc nhớ tạm" }
    }

    // ---- Lưu beat ra thư mục Nhạc ----
    fun exportBeat(b: KaraokeEngine.BeatInfo) {
        if (b.file.extension != "m4a") { status = "Beat đang được lưu, thử lại sau vài giây"; return }
        val c = ctx
        BgWork.run(c, "export:${b.file.name}", "Lưu beat: ${b.title}") {
            try {
                withContext(Dispatchers.IO) {
                    val tmp = java.io.File(c.cacheDir, MusicSaver.safeName(b.title + " (Beat)") + ".m4a")
                    try {
                        b.file.copyTo(tmp, overwrite = true)
                        val uri = MusicSaver.save(c, tmp)
                        uri.lastPathSegment?.let { k -> prefs.edit().putString("artist_$k", b.artist.ifBlank { "Beat karaoke" }).apply() }
                    } finally { tmp.delete() }
                }
                BgWork.report(c, "Đã lưu beat vào Music/PlayMusic: ${b.title}")
                BgWork.vm?.refreshLibrary()
            } catch (e: Exception) { BgWork.report(c, "Không lưu được beat: ${e.message?.take(100)}") }
        }
    }

    // ---- Thu âm giọng hát ----
    private var recorder: VocalRecorder? = null
    private var recordId: String? = null
    private var recordItem: MediaItem? = null
    private var recordTone = 0
    var recording by mutableStateOf(false)
        private set
    var recordMs by mutableLongStateOf(0L)
        private set
    var recordLevel by mutableStateOf(0f)
        private set
    /** bản vừa thu, chờ nghe lại / lưu */
    var take by mutableStateOf<Take?>(null)
        private set
    private var mixer: TakeMixer? = null
    private var previewPlayer: android.media.MediaPlayer? = null
    var mixBusy by mutableStateOf(false)
        private set
    var previewing by mutableStateOf(false)
        private set
    /** bản thu vừa lưu, để chia sẻ */
    var savedTake by mutableStateOf<android.net.Uri?>(null)

    /** Bắt đầu thu (cần đang hát bằng Beat AI và đã có quyền micro) */
    fun startRecording(fromStart: Boolean) {
        val c = controller ?: return
        val item = current ?: return
        if (recording) return
        if (karaokeMode != 2 || !hasBeat(item.mediaId)) { status = "Hãy chọn Beat AI trước khi thu"; return }
        dropTake()
        val r = VocalRecorder(ctx)
        try { r.start() } catch (e: Exception) { r.discard(); status = "Không thu được: ${e.message?.take(80)}"; return }
        recorder = r
        recordId = item.mediaId
        recordItem = item
        recordTone = semitone
        recording = true
        recordMs = 0
        if (fromStart) c.seekTo(0)
        c.play()
        val id = item.mediaId
        viewModelScope.launch {
            val began = android.os.SystemClock.elapsedRealtime()
            var lastPos = -1L
            while (recording && recorder === r) {
                val p = PlayerService.current
                val same = p?.currentMediaItem?.mediaId == id
                if (p != null && same && p.isPlaying) {
                    val pos = p.currentPosition
                    // có người tua giữa chừng: dừng lại để giọng không lệch beat
                    if (r.anchored && kotlin.math.abs(pos - lastPos) > 1500) { stopRecording(); break }
                    // chỉ lấy mốc khi nhạc đã thật sự chạy
                    if (lastPos >= 0 && pos > lastPos && pos - lastPos < 400) r.anchor(pos)
                    lastPos = pos
                } else if (r.anchored || !same || android.os.SystemClock.elapsedRealtime() - began > 8000) { stopRecording(); break }
                if (r.failed) { status = "Micro bị ngắt"; stopRecording(); break }
                recordMs = r.frames * 1000L / VocalRecorder.RATE
                recordLevel = r.level
                delay(100)
            }
        }
    }

    fun stopRecording() {
        val r = recorder ?: return
        recorder = null
        recording = false
        val item = recordItem
        val start = r.stop()
        controller?.pause()
        if (start == null || item == null) { r.discard(); status = "Bản thu quá ngắn"; return }
        val t = Take(recordId ?: item.mediaId, item.mediaMetadata.title?.toString() ?: "Karaoke", item.mediaMetadata.artist?.toString() ?: "",
            r.file, r.frames, start, recordTone, beatExtra)
        savedTake = null
        take = t
        mixer = TakeMixer(ctx, t)
    }

    fun togglePreview(s: MixSettings) {
        if (previewing) { stopPreview(); return }
        val m = mixer ?: return
        if (mixBusy) return
        viewModelScope.launch {
            mixBusy = true
            try {
                val f = m.preview(s)
                controller?.pause()
                val mp = android.media.MediaPlayer()
                previewPlayer = mp
                mp.setDataSource(f.absolutePath)
                mp.setOnCompletionListener { stopPreview() }
                mp.prepare(); mp.start()
                previewing = true
            } catch (e: kotlinx.coroutines.CancellationException) { throw e
            } catch (e: Throwable) { status = "Không nghe thử được: ${e.message?.take(100)}" }
            finally { mixBusy = false }
        }
    }

    fun stopPreview() {
        try { previewPlayer?.release() } catch (_: Exception) {}
        previewPlayer = null
        previewing = false
    }

    fun saveTake(s: MixSettings) {
        val m = mixer ?: return
        val t = take ?: return
        stopPreview()
        mixBusy = true
        val c = ctx
        val task = "take"
        BgWork.run(c, task, "Lưu bản thu: ${t.title}") {
            try {
                val stamp = java.text.SimpleDateFormat("ddMMyy HHmm", java.util.Locale.US).format(java.util.Date())
                val tmp = java.io.File(c.cacheDir, MusicSaver.safeName(t.title.take(70) + " (Tôi hát $stamp)") + ".m4a")
                val uri = try {
                    m.export(s, tmp) { BgWork.progress(task, it) }
                    withContext(Dispatchers.IO) { MusicSaver.save(c, tmp) }
                } finally { tmp.delete() }
                uri.lastPathSegment?.let { k -> prefs.edit().putString("artist_$k", "Tôi hát").apply() }
                BgWork.vm?.let { it.savedTake = uri; it.refreshLibrary() }
                BgWork.report(c, "Đã lưu bản thu vào Music/PlayMusic")
            } catch (e: kotlinx.coroutines.CancellationException) { throw e
            } catch (e: Throwable) { BgWork.report(c, "Không lưu được bản thu: ${e.message?.take(100)}") }
            finally { mixBusy = false }
        }
    }

    /** Đóng bản thu và xóa file tạm */
    fun dropTake() {
        stopPreview()
        mixer?.release(); mixer = null
        take?.voiceFile?.delete()
        take = null
        savedTake = null
    }

    // ---- Video thu nhỏ ngoài app ----
    var pipOn by mutableStateOf(prefs.getBoolean("pip_on", true))
        private set
    fun updatePip(on: Boolean) { pipOn = on; prefs.edit().putBoolean("pip_on", on).apply() }
    var inPip by mutableStateOf(false)

    // ---- Video làm nền màn hình hát ----
    var karaVideoOn by mutableStateOf(prefs.getBoolean("kara_video", true))
        private set
    fun updateKaraVideo(on: Boolean) {
        karaVideoOn = on
        prefs.edit().putBoolean("kara_video", on).apply()
        status = if (on) "Đã bật nền video (tốn thêm dữ liệu mạng)" else "Đã tắt nền video, dùng ảnh bìa"
    }
    val karaBackdrop = KaraokeBackdrop(app)
    fun audioClock() = AudioClock(livePosition(), isPlaying, controller?.playbackParameters?.speed ?: 1f)

    // Đặt cuối cùng: mọi thuộc tính ở trên đã sẵn sàng
    init {
        BgWork.vm = this
        KaraokeProcessor.enabled = false
        java.io.File(ctx.cacheDir, "").listFiles()?.filter { it.name.startsWith("take_") }?.forEach { it.delete() }
    }

    // ---- Car Mode ----
    var carMode by mutableStateOf(false)
    fun previous() {
        val c = controller ?: return
        when {
            c.currentPosition > 3000 -> seekTo(0)
            c.hasPreviousMediaItem() -> c.seekToPreviousMediaItem()
            !playNextInYtQueue(step = -1) -> seekTo(0)
        }
    }
    fun seekTo(ms: Long) {
        controller?.seekTo(ms)
        positionMs = ms // hiện vị trí mới ngay, không đợi nhịp cập nhật sau
    }
    /** vị trí phát hiện tại, đọc trực tiếp (cho lời bài hát đồng bộ) */
    fun livePosition(): Long = controller?.currentPosition ?: positionMs
    fun skipTo(index: Int) {
        controller?.apply { seekTo(index, 0L); play() }
    }

    fun applyShuffle(on: Boolean) {
        controller?.shuffleModeEnabled = on
        prefs.edit().putBoolean("shuffle", on).apply()
    }
    fun toggleShuffle() = applyShuffle(!shuffle)

    fun cycleRepeat() {
        val next = when (repeat) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
        controller?.repeatMode = next
        prefs.edit().putInt("repeat", next).apply()
    }

    // ---- YouTube ----
    fun search() {
        val q = query.trim()
        if (q.isEmpty()) return
        suggestJob?.cancel()
        showSuggestions = false
        if (!q.startsWith("http")) pushHistory(q)
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            searching = true
            searchError = null
            try {
                results = YouTube.search(ctx, q)
                startPrefetch(results)
                if (results.isEmpty()) searchError = "Không có kết quả"
                searching = false
            } catch (e: CancellationException) {
                throw e // có lần tìm mới hơn
            } catch (e: Exception) {
                ensureActive()
                searchError = "Lỗi tìm kiếm: ${e.message?.take(160)}. Thử bấm \"Cập nhật yt-dlp\" trong Cài đặt."
                searching = false
            }
        }
    }
    private var searchJob: Job? = null

    // ---- Xóa bài đã tải khỏi máy ----
    /** Android 10+ cần người dùng xác nhận trong hộp thoại hệ thống; MainActivity mở hộp thoại này. */
    var pendingDelete by mutableStateOf<android.content.IntentSender?>(null)
    private var deleting: List<Song> = emptyList()

    fun deleteSongs(songs: List<Song>) {
        if (songs.isEmpty()) return
        deleting = songs
        val resolver = ctx.contentResolver
        val uris = songs.map { it.uri }
        try {
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                pendingDelete = android.provider.MediaStore.createDeleteRequest(resolver, uris).intentSender
                return
            }
            uris.forEach { resolver.delete(it, null, null) }
            onDeleteResult(true)
        } catch (e: SecurityException) {
            if (android.os.Build.VERSION.SDK_INT >= 29 && e is android.app.RecoverableSecurityException) {
                pendingDelete = e.userAction.actionIntent.intentSender
            } else {
                status = "Không xóa được: ${e.message?.take(100)}"
            }
        } catch (e: Exception) {
            status = "Không xóa được: ${e.message?.take(100)}"
        }
    }

    fun onDeleteResult(ok: Boolean) {
        pendingDelete = null
        if (!ok) { deleting = emptyList(); return }
        // Android 10 chỉ xin quyền cho từng file: xóa nốt nếu còn
        if (android.os.Build.VERSION.SDK_INT == 29) {
            deleting.forEach { try { ctx.contentResolver.delete(it.uri, null, null) } catch (_: Exception) {} }
        }
        val ids = deleting.map { it.mediaId }.toSet()
        store.forget(ids)
        statsVersion++
        controller?.let { c ->
            for (i in c.mediaItemCount - 1 downTo 0) if (c.getMediaItemAt(i).mediaId in ids) c.removeMediaItem(i)
        }
        if (playlists.any { p -> p.songIds.any { it in ids } }) {
            playlists = playlists.map { p -> p.copy(songIds = p.songIds.filter { it !in ids }) }
            persistPlaylists()
        }
        status = if (deleting.size == 1) "Đã xóa: ${deleting[0].title}" else "Đã xóa ${deleting.size} bài"
        deleting = emptyList()
        refreshLibrary()
    }

    private var prefetchJob: kotlinx.coroutines.Job? = null

    /** Chuẩn bị ngầm 3 bài đầu để bấm nghe thử hoặc tải là chạy ngay. */
    private fun startPrefetch(list: List<YtItem>) {
        prefetchJob?.cancel()
        prefetchJob = viewModelScope.launch {
            list.take(3).forEach { YouTube.prefetch(ctx, it) }
        }
    }

    fun download(item: YtItem) {
        if (downloads[item.id] != null && downloads[item.id] != -1f) return
        downloads[item.id] = 0f
        val c = ctx
        val task = "dl:${item.id}"
        BgWork.run(c, task, "Tải nhạc: ${item.title}") {
            try {
                YouTube.download(c, item) { p -> BgWork.downloads[item.id] = p; BgWork.progress(task, p / 100f) }
                BgWork.downloads[item.id] = -1f
                BgWork.report(c, "Đã tải: ${item.title}")
                BgWork.vm?.refreshLibrary()
            } catch (e: kotlinx.coroutines.CancellationException) {
                YouTube.cancel(item.id)
                BgWork.downloads.remove(item.id)
            } catch (e: Exception) {
                BgWork.downloads.remove(item.id)
                BgWork.report(c, "Tải thất bại: ${e.message?.replace("WARNING: ", "")?.take(220)}")
            }
        }
    }

    fun cancelDownload(item: YtItem) {
        BgWork.tasks["dl:${item.id}"]?.job?.cancel()
        YouTube.cancel(item.id)
        downloads.remove(item.id)
        status = "Đã hủy tải: ${item.title}"
    }

    fun updateYtdlp() {
        if (!YouTube.ready.value || updatingYtdlp) {
            status = "Công cụ tải chưa sẵn sàng"
            return
        }
        viewModelScope.launch {
            updatingYtdlp = true
            status = try {
                when (YouTube.updateYtdlp(ctx)) {
                    "ALREADY_UP_TO_DATE" -> "yt-dlp đã là bản mới nhất"
                    else -> "Đã cập nhật yt-dlp"
                }
            } catch (e: Exception) {
                "Cập nhật yt-dlp thất bại: ${e.message?.take(120)}"
            }
            updatingYtdlp = false
        }
    }

    // ---- Cập nhật app từ GitHub ----
    fun checkUpdate(silent: Boolean) {
        if (silent) {
            if (checkedUpdate) return
            checkedUpdate = true
        }
        viewModelScope.launch {
            checkingUpdate = true
            try {
                val info = Updater.check()
                val bg = Updater.state(ctx)
                if (info != null && bg?.version == info.version) {
                    refreshBgUpdate()
                    if (!silent) status = if (bg.done) "Bản ${info.version} đã tải xong" else "Bản ${info.version} đang tải ngầm"
                } else if (info != null) update = info
                else if (!silent) status = "Bạn đang dùng bản mới nhất (${BuildConfig.VERSION_NAME})"
            } catch (e: Exception) {
                if (!silent) status = "Không kiểm tra được cập nhật: ${e.message?.take(100)}"
            }
            checkingUpdate = false
        }
    }

    /** Bản cập nhật đang tải ngầm hoặc đã tải xong */
    var bgUpdate by mutableStateOf<Updater.BgState?>(null)
    var askInstall by mutableStateOf(false)
    private var announcedDone: String? = null

    fun refreshBgUpdate() = applyBgUpdate(try { Updater.state(ctx) } catch (_: Exception) { null })

    private var pollingUpdate = false
    /** Như trên nhưng hỏi hệ thống ở luồng nền để giao diện không khựng */
    private fun pollBgUpdate() {
        if (pollingUpdate) return
        pollingUpdate = true
        viewModelScope.launch {
            val st = try { withContext(Dispatchers.IO) { Updater.state(ctx) } } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
            pollingUpdate = false
            applyBgUpdate(st)
        }
    }

    private fun applyBgUpdate(st: Updater.BgState?) {
        bgUpdate = st
        if (st?.done == true && announcedDone != st.version) {
            announcedDone = st.version
            askInstall = true
        }
        if (st?.failed == true) {
            status = "Tải bản cập nhật thất bại, thử lại trong Cài đặt"
            Updater.clear(ctx)
            bgUpdate = null
        }
    }

    fun installUpdate(info: UpdateInfo) {
        try {
            Updater.startBackground(ctx, info)
            update = null
            status = "Đang tải bản ${info.version} ngầm. Bạn cứ dùng app hoặc thoát ra, tải xong sẽ có thông báo."
            refreshBgUpdate()
        } catch (e: Exception) {
            status = "Không bắt đầu tải được: ${e.message?.take(100)}"
        }
    }

    fun installDownloaded() {
        askInstall = false
        if (!Updater.installDownloaded(ctx)) status = "Hãy bật \"Cho phép cài từ nguồn này\" rồi bấm Cài đặt lại"
    }

    fun dismissUpdate() { update = null }

    override fun onCleared() {
        if (BgWork.vm === this) BgWork.vm = null
        finishTrack() // ghi nốt bài đang nghe vào lịch sử
        recorder?.let { it.stop(); it.discard() }
        stopPreview()
        videoPlayer?.release()
        controller?.release()
        super.onCleared()
    }
}
