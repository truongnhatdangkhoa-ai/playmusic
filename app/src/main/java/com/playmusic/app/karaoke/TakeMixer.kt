package com.playmusic.app.karaoke

import com.playmusic.app.*
import com.playmusic.app.data.local.*
import com.playmusic.app.data.repository.*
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
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.playmusic.app.player.AudioCore
import com.playmusic.app.player.KaraokeProcessor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.pow

/** Cài đặt ghép giọng với beat */
data class MixSettings(val voice: Float = 1f, val beat: Float = 0.8f, val echo: Float = 0.25f, val shiftMs: Int = 0)

/** Ghép bản thu với beat: nghe thử và lưu thành .m4a */
class TakeMixer(private val ctx: Context, val take: Take) {
    private var beat: ShortArray? = null
    private var voice: ShortArray? = null
    private var autoGain = 1f

    suspend fun load() = withContext(Dispatchers.Default) {
        if (beat != null) return@withContext
        val f = KaraokeEngine.beatFile(ctx, take.mediaId) ?: error("Không còn beat của bài này")
        val v = readPcm(take.voiceFile)
        val (l, r) = KaraokeEngine.decode(ctx, Uri.fromFile(f)) {}
        val from = (take.startMs / 1000 * VocalRecorder.RATE).toInt().coerceIn(0, l.size)
        // chỉ giữ đoạn đã thu (và một chút đuôi) để đỡ tốn bộ nhớ
        val to = (from.toLong() + v.size + VocalRecorder.RATE).coerceAtMost(l.size.toLong()).toInt()
        val x = ShortArray((to - from) * 2)
        for (i in from until to) { x[(i - from) * 2] = l[i]; x[(i - from) * 2 + 1] = r[i] }
        autoGain = AudioCore.suggestVoiceGain(v, VocalRecorder.RATE)
        beat = render(x)
        voice = v
    }

    /** Áp đúng tông và bộ lọc như lúc hát */
    @OptIn(UnstableApi::class)
    private suspend fun render(x: ShortArray): ShortArray {
        val chain = ArrayList<AudioProcessor>()
        if (take.extraFilter) chain += KaraokeProcessor(force = true)
        if (take.semitone != 0) chain += SonicAudioProcessor().apply { setPitch(2.0.pow(take.semitone / 12.0).toFloat()) }
        var cur = x
        for (p in chain) cur = runThrough(p, cur)
        return cur
    }

    @OptIn(UnstableApi::class)
    private suspend fun runThrough(p: AudioProcessor, x: ShortArray): ShortArray {
        p.configure(AudioProcessor.AudioFormat(VocalRecorder.RATE, 2, C.ENCODING_PCM_16BIT))
        p.flush()
        val out = ShortArray(x.size)
        var w = 0
        fun drain() {
            while (true) {
                val o = p.output
                if (!o.hasRemaining()) return
                val s = o.order(ByteOrder.nativeOrder()).asShortBuffer()
                val n = minOf(s.remaining(), out.size - w)
                s.get(out, w, n); w += n
                o.position(o.limit())
            }
        }
        val buf = ByteBuffer.allocateDirect(8192 * 2).order(ByteOrder.nativeOrder())
        var i = 0
        while (i < x.size) {
            kotlin.coroutines.coroutineContext.ensureActive()
            buf.clear()
            val n = minOf(8192, x.size - i)
            buf.asShortBuffer().put(x, i, n); i += n
            buf.limit(n * 2)
            while (buf.hasRemaining()) { p.queueInput(buf); drain() }
        }
        p.queueEndOfStream(); drain(); p.reset()
        return out
    }

    private fun mixed(s: MixSettings, maxSec: Int?): ShortArray {
        val b = beat!!; val v0 = voice!!
        val v = if (maxSec != null) v0.copyOf(minOf(v0.size, maxSec * VocalRecorder.RATE)) else v0
        // đoạn beat đã cắt bắt đầu từ max(0, start)
        val start = (take.startMs / 1000 * VocalRecorder.RATE).toInt().coerceAtMost(0)
        return AudioCore.mix(b, v, start, s.shiftMs * VocalRecorder.RATE / 1000, s.beat, s.voice * autoGain, s.echo, VocalRecorder.RATE)
    }

    suspend fun preview(s: MixSettings): File = withContext(Dispatchers.Default) {
        load()
        File(ctx.cacheDir, "preview.wav").also { KaraokeEngine.writeWav(mixed(s, 40), it) }
    }

    suspend fun export(s: MixSettings, out: File, onProgress: (Float) -> Unit) = withContext(Dispatchers.Default) {
        load()
        KaraokeEngine.encode(mixed(s, null), out, onProgress)
    }

    fun release() { beat = null; voice = null }
}
