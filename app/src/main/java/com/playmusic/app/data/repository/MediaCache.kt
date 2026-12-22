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
import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheEvictor
import androidx.media3.datasource.cache.CacheSpan
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.SimpleCache
import java.io.File
import java.util.TreeSet

/** Nhớ tạm các bài YouTube đã nghe để nghe lại phát ngay, không tốn mạng. Tự xóa bài lâu không nghe khi đầy. */
@OptIn(UnstableApi::class)
object MediaCache {
    const val DEFAULT_MB = 512
    @Volatile private var limitBytes = 0L
    private var cache: SimpleCache? = null

    private fun main(ctx: Context) = ctx.getSharedPreferences("playmusic", Context.MODE_PRIVATE)
    private fun urls(ctx: Context) = ctx.getSharedPreferences("mediacache", Context.MODE_PRIVATE)

    fun limitMb(ctx: Context) = main(ctx).getInt("yt_cache_mb", DEFAULT_MB)

    @Synchronized
    fun get(ctx: Context): SimpleCache = cache ?: run {
        limitBytes = limitMb(ctx) * 1024L * 1024
        SimpleCache(File(ctx.cacheDir, "ytmedia"), Evictor, StandaloneDatabaseProvider(ctx.applicationContext)).also { cache = it }
    }

    /** Khóa ổn định cho một luồng (địa chỉ YouTube đổi liên tục nên không dùng địa chỉ làm khóa) */
    fun keyFor(ytId: String, url: String): String? {
        val u = Uri.parse(url)
        if (!YtRequest.isYtStream(u)) return null
        return "yt_${ytId}_${u.getQueryParameter("itag") ?: "0"}"
    }

    fun setLimit(ctx: Context, mb: Int) {
        main(ctx).edit().putInt("yt_cache_mb", mb).apply()
        val c = get(ctx)
        limitBytes = mb * 1024L * 1024
        Evictor.trim(c, 0)
    }

    fun usedBytes(ctx: Context): Long = try { get(ctx).cacheSpace } catch (_: Exception) { 0L }

    fun clear(ctx: Context) {
        val c = get(ctx)
        c.keys.toList().forEach { try { c.removeResource(it) } catch (_: Exception) {} }
        urls(ctx).edit().clear().apply()
    }

    fun remember(ctx: Context, ytId: String, url: String) { urls(ctx).edit().putString(ytId, url).apply() }

    /** Địa chỉ của bài đã nhớ trọn vẹn (phát không cần mạng); null nếu chưa đủ. Gọi ở luồng nền. */
    fun completeUrl(ctx: Context, ytId: String): String? = try {
        val url = urls(ctx).getString(ytId, null)
        val key = url?.let { keyFor(ytId, it) }
        if (key == null || limitMb(ctx) == 0) null else {
            val c = get(ctx)
            val len = ContentMetadata.getContentLength(c.getContentMetadata(key))
            if (len > 0 && c.isCached(key, 0, len)) url else null
        }
    } catch (_: Exception) { null }

    fun forget(ctx: Context, ytId: String) {
        val url = urls(ctx).getString(ytId, null) ?: return
        urls(ctx).edit().remove(ytId).apply()
        try { keyFor(ytId, url)?.let { get(ctx).removeResource(it) } } catch (_: Exception) {}
    }

    /** Bọc nguồn mạng: luồng có khóa "yt_" đi qua bộ nhớ tạm, còn lại đọc thẳng. */
    fun factory(ctx: Context, upstream: DataSource.Factory): DataSource.Factory = DataSource.Factory {
        Switching(upstream.createDataSource(), { limitMb(ctx) > 0 }) {
            CacheDataSource.Factory().setCache(get(ctx)).setUpstreamDataSourceFactory(upstream)
                .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR).createDataSource()
        }
    }

    private class Switching(private val direct: DataSource, private val on: () -> Boolean, private val makeCached: () -> DataSource) : DataSource {
        private var cached: DataSource? = null
        private var active: DataSource = direct
        private val listeners = ArrayList<TransferListener>()
        override fun addTransferListener(l: TransferListener) {
            listeners += l; direct.addTransferListener(l); cached?.addTransferListener(l)
        }
        override fun open(spec: DataSpec): Long {
            active = if (spec.key?.startsWith("yt_") == true && on()) {
                cached ?: try {
                    makeCached().also { c -> listeners.forEach { c.addTransferListener(it) }; cached = c }
                } catch (_: Exception) { direct }
            } else direct
            return active.open(spec)
        }
        override fun read(b: ByteArray, off: Int, len: Int) = active.read(b, off, len)
        override fun getUri(): Uri? = active.uri
        override fun getResponseHeaders(): Map<String, List<String>> = active.responseHeaders
        override fun close() = active.close()
    }

    /** Xóa đoạn lâu không dùng nhất khi vượt giới hạn (giới hạn đổi được lúc đang chạy) */
    private object Evictor : CacheEvictor {
        private val lru = TreeSet<CacheSpan> { a, b ->
            val d = a.lastTouchTimestamp.compareTo(b.lastTouchTimestamp)
            if (d != 0) d else a.compareTo(b)
        }
        private var size = 0L
        override fun requiresCacheSpanTouches() = true
        override fun onCacheInitialized() {}
        override fun onStartFile(cache: Cache, key: String, position: Long, length: Long) {
            if (length != C.LENGTH_UNSET.toLong()) trim(cache, length)
        }
        override fun onSpanAdded(cache: Cache, span: CacheSpan) { lru.add(span); size += span.length; trim(cache, 0) }
        override fun onSpanRemoved(cache: Cache, span: CacheSpan) { lru.remove(span); size -= span.length }
        override fun onSpanTouched(cache: Cache, oldSpan: CacheSpan, newSpan: CacheSpan) {
            onSpanRemoved(cache, oldSpan); onSpanAdded(cache, newSpan)
        }
        fun trim(cache: Cache, need: Long) {
            synchronized(cache) {
                while (size + need > limitBytes && lru.isNotEmpty()) cache.removeSpan(lru.first())
            }
        }
    }
}
