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
import java.nio.ByteOrder

/** Cân bằng âm lượng giữa các bài ngay lúc phát (phần tính ở AudioCore.Leveler). */
@UnstableApi
class LevelProcessor : BaseAudioProcessor() {
    companion object { @Volatile var enabled = false }
    private var leveler: AudioCore.Leveler? = null
    private var frame = FloatArray(2)
    private var lastRate = 0

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) return AudioProcessor.AudioFormat.NOT_SET
        return inputAudioFormat
    }

    override fun onFlush() {
        val ch = inputAudioFormat.channelCount
        val rate = inputAudioFormat.sampleRate
        if (ch <= 0 || rate <= 0) return
        val old = leveler
        if (old != null && lastRate == rate && frame.size == ch) old.restart()
        else { leveler = AudioCore.Leveler(rate, ch); frame = FloatArray(ch); lastRate = rate }
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        val out = replaceOutputBuffer(size)
        val lv = leveler
        if (!enabled || lv == null) out.put(inputBuffer)
        else {
            val src = inputBuffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
            out.order(ByteOrder.LITTLE_ENDIAN)
            val ch = frame.size
            while (src.remaining() >= ch * 2) {
                for (c in 0 until ch) frame[c] = src.short.toFloat()
                lv.frame(frame)
                for (c in 0 until ch) out.putShort(AudioCore.clip(frame[c]))
            }
            inputBuffer.position(inputBuffer.limit())
        }
        out.flip()
    }

    override fun onReset() { leveler = null }
}
