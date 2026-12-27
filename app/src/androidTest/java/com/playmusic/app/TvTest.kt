package com.playmusic.app

import android.net.Uri
import android.view.KeyEvent
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.playmusic.app.models.YtItem
import com.playmusic.app.ui.components.TvMode
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Xem video trên TV bằng phím remote (chỉ chạy trên máy ảo TV, do ci/smoke_tv.py gọi). */
@RunWith(AndroidJUnit4::class)
class TvTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private fun <T> main(f: () -> T): T { var r: T? = null; inst.runOnMainSync { r = f() }; @Suppress("UNCHECKED_CAST") return r as T }
    private fun waitFor(what: String, f: () -> Boolean) {
        val end = System.currentTimeMillis() + 15_000
        while (System.currentTimeMillis() < end) { if (main(f)) return; Thread.sleep(100) }
        fail("hết thời gian chờ: $what")
    }
    private fun key(k: Int) { inst.sendKeyDownUpSync(k); Thread.sleep(700) }

    /** Chép dữ liệu thử vào bộ nhớ riêng của app (máy ảo TV mới không cho quyền root) */
    @Test fun prepare() {
        fun shell(c: String) = android.os.ParcelFileDescriptor.AutoCloseInputStream(inst.uiAutomation.executeShellCommand(c)).use { it.readBytes() }
        val names = String(shell("ls /data/local/tmp/pm")).split(Regex("\\s+")).filter { it.isNotBlank() }
        assertTrue("không có dữ liệu thử", names.isNotEmpty())
        // tên dạng karaoke@local_1.m4a: thư mục và tên file
        for (n in names) {
            val (dir, file) = n.split("@")
            val d = if (dir == "cache") inst.targetContext.cacheDir else java.io.File(inst.targetContext.filesDir, dir)
            d.mkdirs(); java.io.File(d, file).writeBytes(shell("cat /data/local/tmp/pm/$n"))
        }
    }

    @Test fun videoByRemote() {
        assumeTrue(TvMode.detect(inst.targetContext))
        ActivityScenario.launch(MainActivity::class.java).use { sc ->
            lateinit var vm: PlayerVM
            sc.onActivity { vm = ViewModelProvider(it)[PlayerVM::class.java] }
            assertTrue("chưa bật giao diện TV", TvMode.on)
            Thread.sleep(2000)
            main { vm.openVideoFile(YtItem("tv", "Video thu", "CI", 60, "", ""), Uri.parse("file://${inst.targetContext.cacheDir}/clip.mp4")) }
            waitFor("video phát") { vm.videoPlaying }
            Thread.sleep(1500)
            key(KeyEvent.KEYCODE_DPAD_CENTER); waitFor("OK phải dừng video") { !vm.videoPlaying }
            val at = main { vm.videoPlayer!!.currentPosition }
            key(KeyEvent.KEYCODE_DPAD_LEFT); waitFor("bấm trái phải tua lùi") { vm.videoPlayer!!.currentPosition < at }
            key(KeyEvent.KEYCODE_DPAD_CENTER); waitFor("OK phải phát lại") { vm.videoPlaying }
            key(KeyEvent.KEYCODE_DPAD_DOWN); assertNotNull(main { vm.videoItem })
            key(KeyEvent.KEYCODE_BACK); assertNotNull("Back ở trang chi tiết phải về toàn màn hình", main { vm.videoItem })
            key(KeyEvent.KEYCODE_BACK); waitFor("Back phải đóng video") { vm.videoItem == null }
        }
    }
}
