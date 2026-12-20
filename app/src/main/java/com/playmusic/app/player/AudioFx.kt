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
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Trạng thái Equalizer để giao diện hiển thị */
data class EqState(
    val available: Boolean = false,
    val enabled: Boolean = false,
    val bandFreqs: List<Int> = emptyList(),     // Hz
    val levels: List<Int> = emptyList(),        // millibel
    val minLevel: Int = -1500,
    val maxLevel: Int = 1500,
    val presets: List<String> = emptyList(),
    val preset: Int = -1,                       // -1 = tự chỉnh
    val bass: Int = 0,                          // 0..1000
    val bassAvailable: Boolean = false,
)

/**
 * Equalizer + tăng âm trầm, gắn vào phiên âm thanh của trình phát nền (PlayerService).
 * Cài đặt lưu trong prefs và áp dụng lại mỗi lần dịch vụ khởi động.
 */
object AudioFx {
    private var eq: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var prefs: android.content.SharedPreferences? = null
    private val _state = MutableStateFlow(EqState())
    val state: StateFlow<EqState> = _state

    /** Tên preset hệ thống thường là tiếng Anh: đổi sang tiếng Việt cho dễ hiểu */
    private val viNames = mapOf(
        "Normal" to "Bình thường", "Classical" to "Cổ điển", "Dance" to "Dance", "Flat" to "Phẳng",
        "Folk" to "Dân gian", "Heavy Metal" to "Metal", "Hip Hop" to "Hip Hop", "Jazz" to "Jazz",
        "Pop" to "Pop", "Rock" to "Rock",
    )

    fun attach(ctx: Context, sessionId: Int) {
        release()
        prefs = ctx.getSharedPreferences("playmusic", Context.MODE_PRIVATE)
        try {
            val e = Equalizer(0, sessionId)
            eq = e
            try { bassBoost = BassBoost(0, sessionId) } catch (_: Throwable) { bassBoost = null }
            val p = prefs!!
            val n = e.numberOfBands.toInt()
            val saved = p.getString("eq_bands", null)?.split(",")?.mapNotNull { it.toIntOrNull() }
            val preset = p.getInt("eq_preset", -1)
            if (preset >= 0 && preset < e.numberOfPresets) e.usePreset(preset.toShort())
            else if (saved != null && saved.size == n) saved.forEachIndexed { i, v -> e.setBandLevel(i.toShort(), v.toShort()) }
            e.enabled = p.getBoolean("eq_enabled", false)
            bassBoost?.let { b ->
                if (b.strengthSupported) b.setStrength(p.getInt("eq_bass", 0).toShort())
                b.enabled = e.enabled && p.getInt("eq_bass", 0) > 0
            }
            publish()
        } catch (t: Throwable) {
            eq = null
            _state.value = EqState(available = false)
        }
    }

    fun release() {
        try { eq?.release() } catch (_: Throwable) {}
        try { bassBoost?.release() } catch (_: Throwable) {}
        eq = null
        bassBoost = null
    }

    private fun publish() {
        val e = eq ?: return
        val n = e.numberOfBands.toInt()
        val range = e.bandLevelRange
        _state.value = EqState(
            available = true,
            enabled = e.enabled,
            bandFreqs = (0 until n).map { e.getCenterFreq(it.toShort()) / 1000 },
            levels = (0 until n).map { e.getBandLevel(it.toShort()).toInt() },
            minLevel = range[0].toInt(),
            maxLevel = range[1].toInt(),
            presets = (0 until e.numberOfPresets).map { e.getPresetName(it.toShort()).let { name -> viNames[name] ?: name } },
            preset = prefs?.getInt("eq_preset", -1) ?: -1,
            bass = prefs?.getInt("eq_bass", 0) ?: 0,
            bassAvailable = bassBoost?.strengthSupported == true,
        )
    }

    fun setEnabled(on: Boolean) {
        val e = eq ?: return
        e.enabled = on
        bassBoost?.enabled = on && (prefs?.getInt("eq_bass", 0) ?: 0) > 0
        prefs?.edit()?.putBoolean("eq_enabled", on)?.apply()
        publish()
    }

    fun usePreset(i: Int) {
        val e = eq ?: return
        try { e.usePreset(i.toShort()) } catch (_: Throwable) { return }
        prefs?.edit()?.putInt("eq_preset", i)?.putString("eq_bands", null)?.apply()
        publish()
    }

    fun setBand(band: Int, level: Int) {
        val e = eq ?: return
        e.setBandLevel(band.toShort(), level.toShort())
        val levels = (0 until e.numberOfBands).map { e.getBandLevel(it.toShort()).toInt() }
        prefs?.edit()?.putInt("eq_preset", -1)?.putString("eq_bands", levels.joinToString(","))?.apply()
        publish()
    }

    fun setBass(strength: Int) {
        val b = bassBoost ?: return
        try {
            b.setStrength(strength.coerceIn(0, 1000).toShort())
            b.enabled = (eq?.enabled == true) && strength > 0
        } catch (_: Throwable) {}
        prefs?.edit()?.putInt("eq_bass", strength)?.apply()
        publish()
    }

    fun reset() {
        val e = eq ?: return
        val mid = 0
        for (i in 0 until e.numberOfBands) e.setBandLevel(i.toShort(), mid.toShort())
        prefs?.edit()?.putInt("eq_preset", -1)?.putString("eq_bands", null)?.apply()
        setBass(0)
        publish()
    }
}
