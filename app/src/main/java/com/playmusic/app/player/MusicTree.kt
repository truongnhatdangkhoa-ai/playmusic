package com.playmusic.app.player

import com.playmusic.app.*
import com.playmusic.app.data.local.*
import com.playmusic.app.data.repository.*
import com.playmusic.app.karaoke.*
import com.playmusic.app.models.*
import com.playmusic.app.ui.components.*
import com.playmusic.app.ui.home.*
import com.playmusic.app.ui.karaoke.*
import com.playmusic.app.ui.library.*
import com.playmusic.app.ui.player.*
import com.playmusic.app.ui.settings.*
import com.playmusic.app.ui.theme.*
import com.playmusic.app.ui.youtube.*
import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import org.json.JSONArray
import java.util.concurrent.Callable
import java.util.concurrent.Executors

/** Cây thư mục nhạc cho Android Auto: đọc thẳng từ bộ nhớ, chạy được cả khi app chưa mở. */
@OptIn(UnstableApi::class)
class MusicTree(private val ctx: Context) : MediaLibraryService.MediaLibrarySession.Callback {
    private val exec = MoreExecutors.listeningDecorator(Executors.newSingleThreadExecutor())
    private val prefs = ctx.getSharedPreferences("playmusic", Context.MODE_PRIVATE)
    private var songs: List<Song> = emptyList()
    private var loadedAt = 0L

    fun release() { exec.shutdown() }

    private fun library(): List<Song> {
        if (songs.isEmpty() || System.currentTimeMillis() - loadedAt > 30_000) {
            val st = LibraryStore(prefs)
            val hidden = st.hiddenFolders
            val min = st.minDurationSec * 1000L
            songs = LocalLibrary.load(ctx).filter { it.folder !in hidden && it.durationMs >= min }
            loadedAt = System.currentTimeMillis()
        }
        return songs
    }

    private fun folder(id: String, title: String) = MediaItem.Builder().setMediaId(id).setMediaMetadata(
        MediaMetadata.Builder().setTitle(title).setIsBrowsable(true).setIsPlayable(false)
            .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED).build()).build()

    private fun playlists(): List<Triple<String, String, List<String>>> = try {
        val a = JSONArray(prefs.getString("playlists", "[]"))
        List(a.length()) { i ->
            val o = a.getJSONObject(i); val s = o.getJSONArray("songs")
            Triple(o.getString("id"), o.getString("name"), List(s.length()) { s.getString(it) })
        }
    } catch (_: Exception) { emptyList() }

    private fun songsIn(folder: String): List<Song> {
        val all = library()
        val by = all.associateBy { it.mediaId }
        return when {
            folder == "fav" -> { val f = prefs.getStringSet("favorites", emptySet())!!; all.filter { it.mediaId in f } }
            folder == "recent" -> prefs.getString("recent", "")!!.split(",").mapNotNull { by[it] }
            folder == "dl" -> all.filter { it.downloaded }
            folder == "new" -> all.sortedByDescending { it.dateAdded }.take(100)
            folder.startsWith("pl:") -> playlists().firstOrNull { "pl:" + it.first == folder }?.third?.mapNotNull { by[it] } ?: emptyList()
            else -> all
        }
    }

    /** mã trong cây: "br/<thư mục>/<mã bài>" để khi chọn một bài thì phát tiếp cả thư mục đó */
    private fun browse(folder: String, s: Song) = s.toMediaItem().buildUpon().setMediaId("br/$folder/${s.mediaId}")
        .setMediaMetadata(s.toMediaItem().mediaMetadata.buildUpon().setIsBrowsable(false).build()).build()

    private fun children(id: String): List<MediaItem> = when (id) {
        "root" -> listOf(folder("recent", "Nghe gần đây"), folder("fav", "Yêu thích"), folder("pls", "Playlist"), folder("all", "Tất cả bài"),
            folder("dl", "Đã tải từ YouTube"), folder("new", "Mới thêm"))
        "pls" -> playlists().map { folder("pl:" + it.first, it.second) }
        else -> songsIn(id).map { browse(id, it) }
    }

    override fun onGetLibraryRoot(session: MediaLibraryService.MediaLibrarySession, browser: MediaSession.ControllerInfo,
                                  params: MediaLibraryService.LibraryParams?): ListenableFuture<LibraryResult<MediaItem>> =
        Futures.immediateFuture(LibraryResult.ofItem(folder("root", "PlayMusic"), params))

    override fun onGetChildren(session: MediaLibraryService.MediaLibrarySession, browser: MediaSession.ControllerInfo, parentId: String,
                               page: Int, pageSize: Int, params: MediaLibraryService.LibraryParams?): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> =
        exec.submit(Callable {
            val all = children(parentId)
            val from = (page.toLong() * pageSize).coerceIn(0, all.size.toLong()).toInt()
            val to = (from.toLong() + pageSize).coerceAtMost(all.size.toLong()).toInt()
            LibraryResult.ofItemList(ImmutableList.copyOf(all.subList(from, to)), params)
        })

    override fun onGetItem(session: MediaLibraryService.MediaLibrarySession, browser: MediaSession.ControllerInfo,
                           mediaId: String): ListenableFuture<LibraryResult<MediaItem>> =
        exec.submit(Callable {
            val id = mediaId.substringAfterLast('/')
            val s = library().firstOrNull { it.mediaId == id }
            if (s != null) LibraryResult.ofItem(browse("all", s), null) else LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE)
        })

    override fun onAddMediaItems(mediaSession: MediaSession, controller: MediaSession.ControllerInfo,
                                 mediaItems: MutableList<MediaItem>): ListenableFuture<MutableList<MediaItem>> {
        // app của mình gửi kèm địa chỉ phát: dùng luôn
        if (mediaItems.all { it.localConfiguration != null }) return Futures.immediateFuture(mediaItems)
        return exec.submit(Callable { resolve(mediaItems).first.toMutableList() })
    }

    override fun onSetMediaItems(mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: MutableList<MediaItem>,
                                 startIndex: Int, startPositionMs: Long): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
        if (mediaItems.all { it.localConfiguration != null })
            return Futures.immediateFuture(MediaSession.MediaItemsWithStartPosition(mediaItems, startIndex, startPositionMs))
        return exec.submit(Callable {
            val (list, index) = resolve(mediaItems)
            MediaSession.MediaItemsWithStartPosition(list, index ?: startIndex, if (index != null) C.TIME_UNSET else startPositionMs)
        })
    }

    /** Đổi mã bài (từ Android Auto, trợ lý giọng nói) thành bài có địa chỉ phát */
    private fun resolve(items: List<MediaItem>): Pair<List<MediaItem>, Int?> {
        val one = items.singleOrNull()
        if (one != null) {
            if (one.mediaId.startsWith("br/")) {
                val folder = one.mediaId.removePrefix("br/").substringBefore('/')
                val id = one.mediaId.substringAfterLast('/')
                val list = songsIn(folder)
                val i = list.indexOfFirst { it.mediaId == id }
                if (i >= 0) return list.map { it.toMediaItem() } to i
            }
            // "phát bài ..." bằng giọng nói
            one.requestMetadata.searchQuery?.let { q ->
                val hit = library().filter { it.title.contains(q, true) || it.artist.contains(q, true) }.ifEmpty { library() }
                return hit.map { it.toMediaItem() } to 0
            }
        }
        val by = library().associateBy { it.mediaId }
        return items.mapNotNull { m -> if (m.localConfiguration != null) m else by[m.mediaId.substringAfterLast('/')]?.toMediaItem() } to null
    }
}
