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
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import java.util.concurrent.atomic.AtomicLong

/**
 * Gửi yêu cầu tới máy chủ video YouTube theo cách app NewPipe làm (POST, vị trí trong địa chỉ,
 * số thứ tự rn, User-Agent đúng loại máy khách). Gửi kiểu thường dễ bị từ chối (403).
 */
object YtRequest {
    val POST_BODY = byteArrayOf(0x78, 0)
    private val rn = AtomicLong(0)

    fun isYtStream(uri: Uri): Boolean =
        uri.host?.endsWith("googlevideo.com") == true && uri.path?.startsWith("/videoplayback") == true

    private fun clientOf(uri: Uri): String = uri.getQueryParameter("c")?.uppercase() ?: ""

    /** Gọi hàm User-Agent của NewPipe nếu có (tên hàm khác nhau giữa các phiên bản). */
    private fun helperUa(name: String): String? = try {
        YoutubeParsingHelper::class.java.methods
            .firstOrNull { it.name == name && it.parameterTypes.size == 1 }
            ?.invoke(null, null) as? String
    } catch (_: Throwable) { null }

    fun userAgentFor(uri: Uri): String {
        val c = clientOf(uri)
        return when {
            c.startsWith("VISIONOS") -> helperUa("getVisionOsUserAgent")
            c.startsWith("IOS") -> helperUa("getIosUserAgent")
            c.startsWith("ANDROID") -> helperUa("getAndroidUserAgent")
            else -> null
        } ?: WEB_UA
    }

    fun headersFor(uri: Uri): Map<String, String> {
        val h = HashMap<String, String>()
        h["User-Agent"] = userAgentFor(uri)
        if (clientOf(uri).startsWith("WEB")) {
            h["Origin"] = "https://www.youtube.com"
            h["Referer"] = "https://www.youtube.com/"
            h["Sec-Fetch-Dest"] = "empty"
            h["Sec-Fetch-Mode"] = "cors"
            h["Sec-Fetch-Site"] = "cross-site"
        }
        return h
    }

    /** Địa chỉ cho một đoạn [start, end] (end = null nghĩa là đến hết). */
    fun chunkUrl(url: String, start: Long, end: Long?): String {
        val sb = StringBuilder(url)
        if (start > 0 || end != null) sb.append("&range=").append(start).append('-').append(end?.toString() ?: "")
        sb.append("&rn=").append(rn.incrementAndGet())
        return sb.toString()
    }

    @OptIn(UnstableApi::class)
    fun transform(spec: DataSpec): DataSpec {
        if (!isYtStream(spec.uri)) return spec
        val end = if (spec.length == C.LENGTH_UNSET.toLong()) null else spec.position + spec.length - 1
        val url = chunkUrl(spec.uri.toString(), spec.position, end)
        val headers = HashMap(spec.httpRequestHeaders)
        headers.putAll(headersFor(spec.uri))
        return spec.buildUpon()
            .setUri(Uri.parse(url))
            .setPosition(0)
            .setLength(spec.length)
            .setHttpMethod(DataSpec.HTTP_METHOD_POST)
            .setHttpBody(POST_BODY)
            .setHttpRequestHeaders(headers)
            .build()
    }

    @OptIn(UnstableApi::class)
    fun factory(ctx: Context, chunkBytes: Long = 2L * 1024 * 1024): DataSource.Factory {
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(null) // đặt theo từng yêu cầu
            .setDefaultRequestProperties(mapOf("User-Agent" to WEB_UA))
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(20_000)
        val base = ResolvingDataSource.Factory(DefaultDataSource.Factory(ctx, http)) { transform(it) }
        // khúc 2 MB: đủ lớn để ít yêu cầu, đủ nhỏ để YouTube không bóp tốc độ
        return DataSource.Factory { ChunkedDataSource(base.createDataSource(), chunkBytes) }
    }
}
