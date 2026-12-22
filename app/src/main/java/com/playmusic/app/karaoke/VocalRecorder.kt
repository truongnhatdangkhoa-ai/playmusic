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
import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTimestamp
import android.media.MediaRecorder
import android.os.Build
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Một lần thu: giọng mono 44,1 kHz và vị trí trong bài ứng với mẫu đầu tiên. */
class Take(
    val mediaId: String, val title: String, val artist: String,
    val voiceFile: File, val frames: Int, val startMs: Double,
    /** tông đã chọn lúc hát (nửa cung) và có bật "lọc thêm" hay không, để bản ghép giống lúc nghe */
    val semitone: Int, val extraFilter: Boolean,
) { val durationMs get() = frames * 1000L / VocalRecorder.RATE }

/** Thu giọng hát từ micro, có mốc thời gian để ghép khớp với beat. */
class VocalRecorder(ctx: Context) {
    companion object {
        const val RATE = 44100
        fun hasHeadphones(ctx: Context): Boolean =
            ctx.getSystemService(AudioManager::class.java).getDevices(AudioManager.GET_DEVICES_OUTPUTS).any {
                it.type in setOf(
                    AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                    AudioDeviceInfo.TYPE_USB_HEADSET, 26 /* TYPE_BLE_HEADSET */
                )
            }
    }

    val file = File(ctx.cacheDir, "take_${System.currentTimeMillis()}.pcm")
    @Volatile private var running = false
    @Volatile var frames = 0; private set
    /** mức âm 0..1 để vẽ */
    @Volatile var level = 0f; private set
    @Volatile var failed = false; private set
    @Volatile private var firstFrameNs = 0L
    private val offsets = ArrayList<Double>()
    private var rec: AudioRecord? = null
    private var thread: Thread? = null

    @SuppressLint("MissingPermission")
    fun start() {
        val min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val sources = if (Build.VERSION.SDK_INT >= 29)
            listOf(MediaRecorder.AudioSource.VOICE_PERFORMANCE, MediaRecorder.AudioSource.MIC) else listOf(MediaRecorder.AudioSource.MIC)
        var r: AudioRecord? = null
        for (src in sources) {
            r = try {
                AudioRecord(src, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min * 4, 32768))
            } catch (_: Exception) { null }
            if (r?.state == AudioRecord.STATE_INITIALIZED) break
            r?.release(); r = null
        }
        val a = r ?: error("Không mở được micro")
        rec = a
        a.startRecording()
        if (a.recordingState != AudioRecord.RECORDSTATE_RECORDING) { a.release(); rec = null; error("Micro đang bị app khác dùng") }
        running = true
        thread = Thread({ loop(a) }, "vocal-rec").apply { priority = Thread.MAX_PRIORITY; start() }
    }

    private fun loop(a: AudioRecord) {
        val buf = ShortArray(1024)
        val bytes = ByteBuffer.allocate(buf.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        val ts = AudioTimestamp()
        try {
            file.outputStream().buffered(1 shl 16).use { out ->
                while (running) {
                    val n = a.read(buf, 0, buf.size)
                    if (n < 0) { failed = true; break }
                    if (n == 0) continue
                    if (firstFrameNs == 0L) firstFrameNs = System.nanoTime() - n * 1_000_000_000L / RATE
                    // mốc chính xác hơn do phần cứng báo (khi có)
                    if (a.getTimestamp(ts, AudioTimestamp.TIMEBASE_MONOTONIC) == AudioRecord.SUCCESS && ts.framePosition > 0)
                        firstFrameNs = ts.nanoTime - ts.framePosition * 1_000_000_000L / RATE
                    bytes.clear()
                    var peak = 0
                    for (i in 0 until n) { bytes.putShort(buf[i]); peak = maxOf(peak, kotlin.math.abs(buf[i].toInt())) }
                    out.write(bytes.array(), 0, n * 2)
                    frames += n
                    level = maxOf(peak / 32768f, level * 0.8f)
                }
            }
        } catch (_: Exception) { failed = true }
    }

    /** Ghi nhận vị trí phát tại thời điểm hiện tại (gọi đều khi nhạc đang chạy) */
    fun anchor(positionMs: Long) { offsets += positionMs - System.nanoTime() / 1e6 }
    val anchored get() = offsets.isNotEmpty()

    /** Dừng thu; trả về vị trí bài (ms) ứng với mẫu đầu tiên, null nếu chưa thu được gì */
    fun stop(): Double? {
        running = false
        try { thread?.join(1500) } catch (_: InterruptedException) {}
        try { rec?.stop() } catch (_: Exception) {}
        rec?.release(); rec = null
        if (frames < RATE / 2 || offsets.isEmpty()) return null
        val off = offsets.sorted()[offsets.size / 2]
        return off + firstFrameNs / 1e6
    }

    fun discard() { file.delete() }
}

fun readPcm(f: File): ShortArray = RandomAccessFile(f, "r").use { r ->
    val out = ShortArray((r.length() / 2).toInt())
    val b = ByteArray(1 shl 16)
    var i = 0
    while (true) {
        val n = r.read(b)
        if (n <= 0) break
        val s = ByteBuffer.wrap(b, 0, n).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        val c = minOf(s.remaining(), out.size - i)
        s.get(out, i, c); i += c
    }
    out
}
