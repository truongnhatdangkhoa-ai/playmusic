package com.playmusic.app.ui.components

import com.playmusic.app.*
import com.playmusic.app.data.local.*
import com.playmusic.app.data.repository.*
import com.playmusic.app.karaoke.*
import com.playmusic.app.models.*
import com.playmusic.app.player.*
import com.playmusic.app.ui.home.*
import com.playmusic.app.ui.karaoke.*
import com.playmusic.app.ui.library.*
import com.playmusic.app.ui.player.*
import com.playmusic.app.ui.settings.*
import com.playmusic.app.ui.theme.*
import com.playmusic.app.ui.youtube.*
import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Ảnh bìa nhúng trong file nhạc, có bộ nhớ đệm giới hạn theo dung lượng. */
object ArtCache {
    /** cạnh ảnh (px) cho ba cỡ: dòng danh sách, thẻ, toàn màn hình */
    private val SIZES = intArrayOf(200, 420, 720)
    private val cache = object : LruCache<String, ImageBitmap>((Runtime.getRuntime().maxMemory() / 8 / 1024).toInt()) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = (value.width * value.height / 256).coerceAtLeast(1) // KB
    }
    private val missing = HashSet<String>()
    /** cuộn nhanh không mở quá nhiều file cùng lúc */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val io = Dispatchers.IO.limitedParallelism(4)

    /** Cỡ ảnh cần cho ô rộng px điểm ảnh */
    fun level(px: Int): Int = SIZES.indexOfFirst { px <= it }.let { if (it < 0) SIZES.lastIndex else it }

    /** Hệ số thu nhỏ khi giải mã: ảnh ra không nhỏ hơn cỡ cần dùng */
    fun sampleSize(w: Int, h: Int, target: Int): Int {
        var s = 1
        while (minOf(w, h) / (s * 2) >= target) s *= 2
        return s
    }

    private val beatName = Regex("local_(\\d+)\\.(m4a|wav)")
    /** Beat của bài trên máy không có ảnh bìa riêng: dùng ảnh của bài gốc */
    private fun sourceOf(uri: Uri): Uri {
        if (uri.scheme != "file") return uri
        val id = uri.lastPathSegment?.let { beatName.matchEntire(it) }?.groupValues?.get(1)?.toLongOrNull() ?: return uri
        return android.content.ContentUris.withAppendedId(android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
    }

    /** Ảnh có sẵn trong bộ nhớ (cỡ lớn nhất đang có), không đọc file */
    fun peek(uri: Uri): ImageBitmap? {
        val key = sourceOf(uri).toString()
        return SIZES.indices.reversed().firstNotNullOfOrNull { cache.get("$it|$key") }
    }

    private fun decode(level: Int, run: (BitmapFactory.Options) -> android.graphics.Bitmap?): ImageBitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        run(o)
        if (o.outWidth <= 0 || o.outHeight <= 0) return null
        o.inSampleSize = sampleSize(o.outWidth, o.outHeight, SIZES[level])
        o.inJustDecodeBounds = false
        return run(o)?.asImageBitmap()
    }

    suspend fun load(ctx: Context, mediaUri: Uri, level: Int = SIZES.lastIndex): ImageBitmap? = withContext(io) {
        val uri = sourceOf(mediaUri)
        val key = uri.toString()
        for (l in level..SIZES.lastIndex) cache.get("$l|$key")?.let { return@withContext it }
        if (synchronized(missing) { key in missing }) return@withContext null
        var result: ImageBitmap? = null
        var retriever: MediaMetadataRetriever? = null
        try {
            retriever = MediaMetadataRetriever()
            retriever.setDataSource(ctx, uri)
            retriever.embeddedPicture?.let { b -> result = decode(level) { BitmapFactory.decodeByteArray(b, 0, b.size, it) } }
        } catch (_: Exception) {
        } finally {
            try { retriever?.release() } catch (_: Exception) {}
        }
        if (result == null) {
            MusicSaver.artFile(ctx, uri)?.let { f -> result = decode(level) { BitmapFactory.decodeFile(f.absolutePath, it) } }
        }
        val found = result
        if (found != null) cache.put("$level|$key", found) else synchronized(missing) { missing.add(key) }
        found
    }
}

@Composable
fun SongArt(mediaUri: Uri?, artUri: Uri?, modifier: Modifier, corner: Dp = 12.dp) {
    val ctx = LocalContext.current
    var level by remember { mutableIntStateOf(-1) } // -1: chưa đo được kích thước ô
    val isRemote = artUri?.scheme?.startsWith("http") == true
    Box(
        modifier
            .clip(RoundedCornerShape(corner))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .onSizeChanged { if (it.width > 0) level = ArtCache.level(it.width) },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            Icons.Rounded.MusicNote, null,
            tint = MaterialTheme.colorScheme.outline,
            modifier = Modifier.fillMaxSize(0.5f)
        )
        if (isRemote) {
            AsyncImage(
                model = artUri.toString(), contentDescription = null,
                contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()
            )
        } else if (mediaUri != null) {
            // có sẵn trong bộ nhớ thì hiện ngay, cuộn danh sách không bị nháy
            val ready = remember(mediaUri) { ArtCache.peek(mediaUri) }
            val bmp by produceState(ready, mediaUri, level) {
                value = ready
                if (level >= 0) value = ArtCache.load(ctx, mediaUri, level)
            }
            bmp?.let {
                Image(it, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
        }
    }
}

@Composable
fun ScreenTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.headlineMedium.copy(brush = AccentBrush),
        modifier = modifier
    )
}
