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
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener

/**
 * Đọc luồng YouTube theo từng khúc nhỏ (mỗi khúc một yêu cầu riêng) thay vì một yêu cầu dài.
 * YouTube bóp tốc độ các yêu cầu dài, nên chia khúc giúp video/nhạc tải kịp, đỡ giật.
 */
@OptIn(UnstableApi::class)
class ChunkedDataSource(private val upstream: DataSource, private val chunk: Long) : DataSource {
    private var chunked = false
    private var spec: DataSpec? = null
    private var pos = 0L
    private var end = 0L          // vị trí kết thúc (không gồm), -1 nếu không rõ
    private var chunkLeft = 0L
    private var opened = false

    override fun addTransferListener(transferListener: TransferListener) = upstream.addTransferListener(transferListener)

    override fun open(dataSpec: DataSpec): Long {
        val total = dataSpec.uri.getQueryParameter("clen")?.toLongOrNull()
        chunked = YtRequest.isYtStream(dataSpec.uri) && total != null
        if (!chunked) {
            opened = true
            return upstream.open(dataSpec)
        }
        spec = dataSpec
        pos = dataSpec.position
        end = if (dataSpec.length != C.LENGTH_UNSET.toLong()) minOf(total!!, pos + dataSpec.length) else total!!
        openChunk()
        return end - dataSpec.position
    }

    private fun openChunk() {
        val len = minOf(chunk, end - pos)
        val s = spec!!.buildUpon().setPosition(pos).setLength(len).build()
        upstream.open(s)
        opened = true
        chunkLeft = len
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (!chunked) return upstream.read(buffer, offset, length)
        if (pos >= end) return C.RESULT_END_OF_INPUT
        if (chunkLeft <= 0) {
            upstream.close()
            opened = false
            openChunk()
        }
        val n = upstream.read(buffer, offset, minOf(length.toLong(), chunkLeft).toInt())
        if (n == C.RESULT_END_OF_INPUT) {
            // khúc kết thúc sớm: mở khúc tiếp từ vị trí hiện tại
            chunkLeft = 0
            return if (pos >= end) C.RESULT_END_OF_INPUT else 0
        }
        pos += n
        chunkLeft -= n
        return n
    }

    override fun getUri(): Uri? = spec?.uri ?: upstream.uri
    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    override fun close() {
        if (opened) upstream.close()
        opened = false
        spec = null
    }
}
