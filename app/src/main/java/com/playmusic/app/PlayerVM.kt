package com.playmusic.app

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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class PlayerVM(app: Application) : AndroidViewModel(app) {
    private val ctx: Context get() = getApplication()
    private val prefs = app.getSharedPreferences("playmusic", Context.MODE_PRIVATE)
    private var controller: MediaController? = null
    private var checkedUpdate = false

    // Thư viện và trình phát
    var library by mutableStateOf<List<Song>>(emptyList())
    var current by mutableStateOf<MediaItem?>(null)
    var currentIndex by mutableIntStateOf(0)
    var isPlaying by mutableStateOf(false)
    var positionMs by mutableLongStateOf(0L)
    var durationMs by mutableLongStateOf(0L)
    var shuffle by mutableStateOf(false)
    var repeat by mutableIntStateOf(Player.REPEAT_MODE_OFF)
    var queue by mutableStateOf<List<MediaItem>>(emptyList())

    // YouTube
    var query by mutableStateOf("")
    var results by mutableStateOf<List<YtItem>>(emptyList())
    var searching by mutableStateOf(false)
    var searchError by mutableStateOf<String?>(null)
    val downloads = mutableStateMapOf<String, Float>() // 0..100 đang tải, -1 đã xong
    var loadingStream by mutableStateOf<String?>(null)

    // Thông báo và cập nhật
    var status by mutableStateOf<String?>(null)
    var update by mutableStateOf<UpdateInfo?>(null)
    var updateProgress by mutableStateOf<Float?>(null)
    var checkingUpdate by mutableStateOf(false)
    var updatingYtdlp by mutableStateOf(false)

    init {
        val token = SessionToken(app, ComponentName(app, PlayerService::class.java))
        val future = MediaController.Builder(app, token).buildAsync()
        future.addListener({
            val c = future.get()
            controller = c
            c.shuffleModeEnabled = prefs.getBoolean("shuffle", false)
            c.repeatMode = prefs.getInt("repeat", Player.REPEAT_MODE_OFF)
            c.addListener(object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) {
                    sync(events.contains(Player.EVENT_TIMELINE_CHANGED))
                }
            })
            sync(true)
        }, ContextCompat.getMainExecutor(app))

        viewModelScope.launch {
            while (true) {
                controller?.let {
                    positionMs = it.currentPosition
                    durationMs = it.duration.coerceAtLeast(0L)
                }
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
            library = withContext(Dispatchers.IO) { LocalLibrary.load(ctx) }
        }
    }

    // ---- Điều khiển phát ----
    fun playList(list: List<Song>, index: Int, shuffleMode: Boolean? = null) {
        val c = controller ?: return
        if (list.isEmpty()) return
        shuffleMode?.let { applyShuffle(it) }
        c.setMediaItems(list.map { it.toMediaItem() }, index.coerceIn(0, list.lastIndex), 0L)
        c.prepare()
        c.play()
    }

    fun playYoutube(item: YtItem) {
        if (controller == null) return
        viewModelScope.launch {
            loadingStream = item.id
            try {
                val url = YouTube.streamUrl(item)
                controller?.apply {
                    setMediaItem(item.toMediaItem(url))
                    prepare()
                    play()
                }
            } catch (e: Exception) {
                status = "Không nghe thử được: ${e.message?.take(120)}"
            } finally {
                loadingStream = null
            }
        }
    }

    fun togglePlay() {
        val c = controller ?: return
        if (c.isPlaying) c.pause() else c.play()
    }

    fun next() { controller?.seekToNextMediaItem() }
    fun previous() {
        val c = controller ?: return
        if (c.currentPosition > 3000) c.seekTo(0) else c.seekToPreviousMediaItem()
    }
    fun seekTo(ms: Long) { controller?.seekTo(ms) }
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
        if (!YouTube.ready.value) {
            status = YouTube.initError.value ?: "Công cụ tải đang khởi tạo, thử lại sau vài giây"
            return
        }
        viewModelScope.launch {
            searching = true
            searchError = null
            try {
                results = YouTube.search(q)
                if (results.isEmpty()) searchError = "Không có kết quả"
            } catch (e: Exception) {
                searchError = "Lỗi tìm kiếm: ${e.message?.take(160)}. Thử bấm \"Cập nhật yt-dlp\" trong Cài đặt."
            } finally {
                searching = false
            }
        }
    }

    fun download(item: YtItem) {
        if (!YouTube.ready.value) {
            status = "Công cụ tải đang khởi tạo, thử lại sau vài giây"
            return
        }
        if (downloads[item.id] != null && downloads[item.id] != -1f) return
        downloads[item.id] = 0f
        viewModelScope.launch {
            try {
                YouTube.download(ctx, item) { p -> downloads[item.id] = p }
                downloads[item.id] = -1f
                status = "Đã tải: ${item.title}"
                refreshLibrary()
            } catch (e: Exception) {
                downloads.remove(item.id)
                status = "Tải thất bại: ${e.message?.take(120)}"
            }
        }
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
                if (info != null) update = info
                else if (!silent) status = "Bạn đang dùng bản mới nhất (${BuildConfig.VERSION_NAME})"
            } catch (e: Exception) {
                if (!silent) status = "Không kiểm tra được cập nhật: ${e.message?.take(100)}"
            }
            checkingUpdate = false
        }
    }

    fun installUpdate(info: UpdateInfo) {
        viewModelScope.launch {
            try {
                updateProgress = 0f
                val file = Updater.download(ctx, info) { updateProgress = it }
                updateProgress = null
                if (!Updater.install(ctx, file)) {
                    status = "Hãy bật \"Cho phép cài từ nguồn này\" rồi bấm Cập nhật lại"
                } else {
                    update = null
                }
            } catch (e: Exception) {
                updateProgress = null
                status = "Tải bản cập nhật thất bại: ${e.message?.take(100)}"
            }
        }
    }

    fun dismissUpdate() { update = null }

    override fun onCleared() {
        controller?.release()
        super.onCleared()
    }
}
