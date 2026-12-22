package com.playmusic.app

import com.playmusic.app.data.local.*
import com.playmusic.app.data.repository.*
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
import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Chế độ an toàn: chỉ dùng thành phần cơ bản của Android (không Compose, không trình phát, không thư viện nhạc)
 * để vẫn mở được và tải bản cập nhật khi phần chính của app bị lỗi.
 */
class SafeActivity : Activity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var info: TextView
    private lateinit var updateBtn: Button

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(72), dp(24), dp(48))
        }
        fun text(s: String, size: Float, color: Int = Color.WHITE) = TextView(this).apply {
            text = s; textSize = size; setTextColor(color); setPadding(0, 0, 0, dp(12)); box.addView(this)
        }
        fun button(s: String, onClick: () -> Unit) = Button(this).apply {
            text = s; isAllCaps = false; textSize = 16f; gravity = Gravity.CENTER
            setOnClickListener { onClick() }
            box.addView(this, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(56)).apply { bottomMargin = dp(8) })
        }
        text("PlayMusic đang ở chế độ an toàn", 22f)
        text("App bị lỗi liên tiếp khi mở. Nhạc, playlist và beat của bạn vẫn còn nguyên. Hãy tải bản cập nhật, hoặc sao chép lỗi để gửi đi.",
            15f, Color.LTGRAY)
        info = text("", 15f, Color.LTGRAY)
        updateBtn = button("Kiểm tra và tải bản cập nhật") { update() }
        button("Sao chép lỗi") { CrashGuard.copy(this); info.text = "Đã sao chép lỗi" }
        button("Thử mở lại app") {
            CrashGuard.reset(this)
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
            finish()
        }
        CrashGuard.lastCrash(this)?.let { text(it.take(1500), 11f, Color.GRAY) }
        setContentView(ScrollView(this).apply { setBackgroundColor(Color.rgb(16, 16, 20)); addView(box) })
    }

    private fun update() {
        updateBtn.isEnabled = false
        scope.launch {
            try {
                if (Updater.state(this@SafeActivity)?.done != true) {
                    info.text = "Đang kiểm tra…"
                    val up = Updater.check()
                    if (up == null) { info.text = "Chưa có bản mới hơn bản đang cài (${BuildConfig.VERSION_NAME})"; return@launch }
                    Updater.startBackground(this@SafeActivity, up)
                    while (true) {
                        val st = Updater.state(this@SafeActivity)
                        if (st == null || st.failed) { info.text = "Tải thất bại, hãy thử lại"; Updater.clear(this@SafeActivity); return@launch }
                        if (st.done) break
                        info.text = "Đang tải bản ${st.version}: ${((st.progress ?: 0f) * 100).toInt()}%"
                        delay(500)
                    }
                }
                info.text = if (Updater.installDownloaded(this@SafeActivity)) "Đã tải xong, làm theo hướng dẫn cài đặt"
                else "Hãy bật \"Cho phép cài từ nguồn này\" rồi bấm lại nút cập nhật"
            } catch (e: Exception) {
                info.text = "Không tải được: ${e.message?.take(120)}"
            } finally {
                updateBtn.isEnabled = true
            }
        }
    }

    override fun onDestroy() { scope.cancel(); super.onDestroy() }
}
