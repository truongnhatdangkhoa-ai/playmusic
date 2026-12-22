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
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.exp

/**
 * "Giảm giọng nhanh": triệt phần âm nằm giữa hai kênh (nơi giọng ca thường đặt),
 * giữ lại âm trầm dưới ~150 Hz để trống/bass không bị mất. Chạy tức thì khi phát.
 */
@UnstableApi
class KaraokeProcessor(private val force: Boolean = false) : BaseAudioProcessor() {
    companion object {
        @Volatile var enabled = false
    }
    private var alpha = 0f
    private var low = 0f

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT || inputAudioFormat.channelCount != 2) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        alpha = (1.0 - exp(-2.0 * Math.PI * 150.0 / inputAudioFormat.sampleRate)).toFloat()
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        val out = replaceOutputBuffer(size)
        if (!enabled && !force) {
            out.put(inputBuffer)
        } else {
            while (inputBuffer.remaining() >= 4) {
                // PCM 16-bit little-endian: đọc từng byte để không phụ thuộc thứ tự byte của bộ đệm
                val l = ((inputBuffer.get().toInt() and 0xFF) or (inputBuffer.get().toInt() shl 8)).toShort().toFloat()
                val r = ((inputBuffer.get().toInt() and 0xFF) or (inputBuffer.get().toInt() shl 8)).toShort().toFloat()
                val mid = (l + r) * 0.5f
                val side = (l - r) * 0.5f
                low += alpha * (mid - low)
                val gain = 1.3f
                putLe(out, clip(low + side * gain))
                putLe(out, clip(low - side * gain))
            }
            if (inputBuffer.hasRemaining()) out.put(inputBuffer)
        }
        out.flip()
    }

    override fun onReset() { low = 0f }
    override fun onFlush() { low = 0f }

    private fun putLe(b: ByteBuffer, v: Short) {
        b.put((v.toInt() and 0xFF).toByte()); b.put(((v.toInt() shr 8) and 0xFF).toByte())
    }

    private fun clip(v: Float): Short = v.coerceIn(-32768f, 32767f).toInt().toShort()
}
