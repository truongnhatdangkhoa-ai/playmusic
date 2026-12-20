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
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Ảnh bìa nhúng trong file nhạc, có bộ nhớ đệm. */
object ArtCache {
    private val cache = LruCache<String, ImageBitmap>(80)
    private val missing = HashSet<String>()

    suspend fun load(ctx: Context, uri: Uri): ImageBitmap? = withContext(Dispatchers.IO) {
        val key = uri.toString()
        cache.get(key)?.let { return@withContext it }
        if (synchronized(missing) { key in missing }) return@withContext null
        var result: ImageBitmap? = null
        var retriever: MediaMetadataRetriever? = null
        try {
            retriever = MediaMetadataRetriever()
            retriever.setDataSource(ctx, uri)
            val bytes = retriever.embeddedPicture
            if (bytes != null) {
                val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                result = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.asImageBitmap()
            }
        } catch (_: Exception) {
        } finally {
            try { retriever?.release() } catch (_: Exception) {}
        }
        if (result == null) {
            MusicSaver.artFile(ctx, uri)?.let { f ->
                result = BitmapFactory.decodeFile(f.absolutePath)?.asImageBitmap()
            }
        }
        if (result != null) cache.put(key, result!!) else synchronized(missing) { missing.add(key) }
        result
    }
}

@Composable
fun SongArt(mediaUri: Uri?, artUri: Uri?, modifier: Modifier, corner: Dp = 12.dp) {
    val ctx = LocalContext.current
    val isRemote = artUri?.scheme?.startsWith("http") == true
    Box(
        modifier
            .clip(RoundedCornerShape(corner))
            .background(MaterialTheme.colorScheme.surfaceVariant),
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
            val bmp by produceState<ImageBitmap?>(null, mediaUri) { value = ArtCache.load(ctx, mediaUri) }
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
