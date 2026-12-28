package com.playmusic.app

import java.io.File
import java.time.LocalTime
import java.time.temporal.ChronoUnit

/** Nhật ký ngắn để tìm lỗi. Chỉ nằm trên máy này, không ghi địa chỉ luồng (có địa chỉ mạng của người dùng). */
object Log {
    private val lines = ArrayDeque<String>()

    @Synchronized fun add(s: String) {
        lines += "${LocalTime.now().truncatedTo(ChronoUnit.MILLIS)} ${s.replace(Regex("https?://\\S+"), "<link>").take(400)}"
        while (lines.size > 400) lines.removeFirst()
    }

    @Synchronized fun text(): String = "PlayMusic ${Update.version} • ${System.getProperty("os.name")} ${System.getProperty("os.version")} • ${Runtime.getRuntime().availableProcessors()} nhân\n" + lines.joinToString("\n")

    fun copy() = java.awt.Toolkit.getDefaultToolkit().systemClipboard.setContents(java.awt.datatransfer.StringSelection(text()), null)
}
