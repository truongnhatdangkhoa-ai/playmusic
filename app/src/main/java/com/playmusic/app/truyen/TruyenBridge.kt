package com.playmusic.app.truyen

import com.playmusic.app.*
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.provider.MediaStore
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Base64
import android.util.Log
import android.webkit.JavascriptInterface
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.concurrent.Executors

/** Các hàm trang đọc truyện gọi được (window.KyNative). Chạy ở luồng riêng của WebView, không phải luồng chính. */
class TruyenBridge(private val ctx: Context, private val main: Handler) {
    private val prefs = ctx.getSharedPreferences("doctruyen", Context.MODE_PRIVATE)

    @JavascriptInterface fun ready() { main.post { Truyen.onReady() } }
    @JavascriptInterface fun state(j: String) { main.post { Truyen.onState(j) } }
    @JavascriptInterface fun books(j: String, last: String) { main.post { Truyen.onBooks(j, last) } }
    @JavascriptInterface fun toast(m: String) { Log.i("KyKy", "trang báo: $m"); main.post { Truyen.say(m) } }
    @JavascriptInterface fun log(m: String) { Log.w("KyKy", "trang: $m") }
    @JavascriptInterface fun home() { main.post { BgWork.vm?.mainTab = TAB_HOME } }
    @JavascriptInterface fun openBg() { main.post { BgWork.vm?.showAmbient = true } }
    @JavascriptInterface fun timer(minutes: Int) {
        main.post {
            when {
                minutes > 0 -> SleepTimer.startMinutes(minutes, BgWork.vm?.sleepFade == true)
                minutes == -1 -> SleepTimer.startEndOfChapter()
                else -> SleepTimer.cancel()
            }
        }
    }

    /** chỗ đang đọc: ghi ngay xuống máy để không mất khi app bị tắt đột ngột */
    @JavascriptInterface fun saveKv(k: String, v: String) { prefs.edit().putString(k, v).commit() }
    @JavascriptInterface fun loadKv(): String {
        val o = JSONObject()
        for (k in listOf("dt_pos", "dt_last", "dt_prefs")) prefs.getString(k, null)?.let { o.put(k, it) }
        return o.toString()
    }

    private fun done(id: Int, v: JSONObject = JSONObject()) = Truyen.eval("__ky.done($id,true,$v)")
    private fun fail(id: Int, e: Throwable, what: String) { Log.w("KyKy", what, e); Truyen.eval("__ky.done($id,false,${JSONObject.quote(what + ": " + (e.message ?: e.javaClass.simpleName))})") }

    private val voiceExec = Executors.newSingleThreadExecutor()
    private val fileExec = Executors.newSingleThreadExecutor()

    @JavascriptInterface fun call(id: Int, m: String, args: String) {
        val a = JSONObject(args)
        when {
            m.startsWith("piper") -> voiceExec.execute {
                try { done(id, piper(m, a)) } catch (e: Throwable) { fail(id, e, "giọng Piper") }
            }
            m.startsWith("save") -> fileExec.execute {
                try { done(id, save(m, a)) } catch (e: Throwable) { closeSave(); fail(id, e, "không lưu được file") }
            }
            m.startsWith("tts") -> main.post {
                try { tts(id, m, a) } catch (e: Throwable) { fail(id, e, "giọng của máy") }
            }
            else -> fail(id, IllegalArgumentException(m), "không có hàm")
        }
    }

    // ---------- giọng Piper ----------
    private val engine = PiperEngine()
    private val threads = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 4)
    private fun voiceFile(id: String) = File(File(ctx.filesDir, "piper").apply { mkdirs() }, id.replace(Regex("[^A-Za-z0-9_.-]"), "_") + ".onnx")
    private fun dropOptimized(f: File) { File(f.path + ".opt").delete(); File(f.path + ".noopt").delete() }

    private fun piper(m: String, a: JSONObject): JSONObject {
        val r = JSONObject()
        when (m) {
            "piperInfo" -> r.put("size", voiceFile(a.getString("id")).length())
            "piperPut" -> {
                val f = voiceFile(a.getString("id")); val part = File(f.path + ".part")
                val first = a.optBoolean("first")
                if (first) { engine.closeIf(f.path); f.delete(); dropOptimized(f) }
                FileOutputStream(part, !first).use { it.write(Base64.decode(a.getString("data"), Base64.DEFAULT)) }
                if (a.optBoolean("last")) {
                    val size = a.optLong("size")
                    if (size > 0 && part.length() != size) { val got = part.length(); part.delete(); error("chép thiếu ($got/$size)") }
                    check(part.renameTo(f)) { "không lưu được file giọng" }
                }
            }
            "piperOpen" -> {
                val t0 = System.currentTimeMillis()
                val f = voiceFile(a.getString("id"))
                check(f.exists()) { "chưa có file giọng" }
                engine.open(f.path, threads)
                Log.i("KyKy", "mở giọng ${System.currentTimeMillis() - t0} ms")
            }
            "piperRun" -> {
                val ids = a.getJSONArray("ids")
                val t0 = System.currentTimeMillis()
                val seq = LongArray(ids.length()) { ids.getLong(it) }
                fun gen() = engine.run(seq, a.optDouble("ns", 0.667).toFloat(), a.optDouble("ls", 1.0).toFloat(), a.optDouble("nw", 0.8).toFloat(), 0)
                val pcm = try { gen() } catch (e: Throwable) {
                    Log.w("KyKy", "tạo tiếng bị lỗi, mở lại giọng kiểu đơn giản", e)
                    if (!engine.reopenPlain()) throw e
                    gen()
                }
                val b = ByteBuffer.allocate(pcm.size * 2).order(ByteOrder.LITTLE_ENDIAN)
                b.asShortBuffer().put(pcm)
                r.put("pcm", Base64.encodeToString(b.array(), Base64.NO_WRAP)).put("ms", System.currentTimeMillis() - t0)
                Log.i("KyKy", "tạo tiếng ${pcm.size} mẫu, ${System.currentTimeMillis() - t0} ms")
            }
            "piperDel" -> {
                val f = voiceFile(a.getString("id"))
                engine.closeIf(f.path); f.delete(); File(f.path + ".part").delete(); dropOptimized(f)
            }
        }
        return r
    }

    // ---------- sao lưu ra thư mục Tải xuống ----------
    private var out: OutputStream? = null
    private var outUri: Uri? = null

    private fun save(m: String, a: JSONObject): JSONObject {
        when (m) {
            "saveOpen" -> {
                closeSave()
                val name = a.getString("name").replace(Regex("[\\\\/:*?\"<>|]"), "_")
                if (Build.VERSION.SDK_INT >= 29) {
                    val v = ContentValues().apply {
                        put(MediaStore.Downloads.DISPLAY_NAME, name)
                        put(MediaStore.Downloads.MIME_TYPE, "application/octet-stream")
                        put(MediaStore.Downloads.IS_PENDING, 1)
                    }
                    val u = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v) ?: error("không tạo được file")
                    outUri = u
                    out = ctx.contentResolver.openOutputStream(u)
                } else {
                    @Suppress("DEPRECATION")
                    val d = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).apply { mkdirs() }
                    out = FileOutputStream(File(d, name))
                }
            }
            "saveChunk" -> (out ?: error("chưa mở file")).write(Base64.decode(a.getString("data"), Base64.DEFAULT))
            "saveClose" -> {
                (out ?: error("chưa mở file")).close()
                out = null
                val u = outUri
                if (u != null && Build.VERSION.SDK_INT >= 29)
                    ctx.contentResolver.update(u, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
                outUri = null
            }
        }
        return JSONObject()
    }

    private fun closeSave() {
        try { out?.close() } catch (_: Exception) {}
        out = null
        outUri?.let { try { ctx.contentResolver.delete(it, null, null) } catch (_: Exception) {} }
        outUri = null
    }

    // ---------- giọng của máy (luồng chính) ----------
    private var tts: TextToSpeech? = null
    private var ttsOk: Boolean? = null
    private val waiting = ArrayList<() -> Unit>()
    private var speaking = 0

    private fun withTts(id: Int, f: (TextToSpeech) -> Unit) {
        val t = tts
        if (ttsOk == true && t != null) { f(t); return }
        waiting += { if (ttsOk == true) f(tts!!) else fail(id, IllegalStateException("máy chưa có bộ đọc"), "giọng của máy") }
        if (t == null) tts = TextToSpeech(ctx) { st ->
            main.post {
                ttsOk = st == TextToSpeech.SUCCESS
                if (ttsOk == true) tts?.setOnUtteranceProgressListener(progress)
                val w = waiting.toList(); waiting.clear()
                w.forEach { it() }
                // lần sau thử lại: bộ đọc có thể vừa được cài
                if (ttsOk == false) { tts = null; ttsOk = null }
            }
        }
    }

    private val progress = object : UtteranceProgressListener() {
        override fun onStart(u: String) {}
        override fun onDone(u: String) { done(u.toInt()) }
        override fun onStop(u: String, interrupted: Boolean) { done(u.toInt()) }
        @Deprecated("bản cũ của Android") override fun onError(u: String) { fail(u.toInt(), IllegalStateException("không đọc được"), "giọng của máy") }
        override fun onError(u: String, code: Int) { fail(u.toInt(), IllegalStateException("lỗi $code"), "giọng của máy") }
    }

    private fun tts(id: Int, m: String, a: JSONObject) {
        when (m) {
            "ttsStop" -> { speaking++; tts?.stop(); done(id) }
            "ttsVoices" -> withTts(id) { t ->
                val l = JSONArray()
                val vs = try { t.voices } catch (_: Exception) { null }
                vs.orEmpty().filter { it != null && "notInstalled" !in it.features.orEmpty() }.sortedBy { it.name }.forEach { v ->
                    l.put(JSONObject().put("voiceURI", v.name).put("name", v.name).put("lang", v.locale.toLanguageTag()))
                }
                done(id, JSONObject().put("voices", l))
            }
            "ttsSpeak" -> {
                val my = ++speaking
                withTts(id) { t ->
                    if (my != speaking) return@withTts // đã bấm dừng trong lúc chờ bộ đọc mở
                    val want = a.optString("voice")
                    val v = if (want.isEmpty()) null else try { t.voices?.firstOrNull { it.name == want } } catch (_: Exception) { null }
                    if (v != null) t.voice = v else t.language = Locale.forLanguageTag(a.optString("lang", "vi-VN"))
                    t.setSpeechRate(a.optDouble("rate", 1.0).toFloat())
                    if (t.speak(a.optString("text"), TextToSpeech.QUEUE_FLUSH, Bundle(), id.toString()) != TextToSpeech.SUCCESS)
                        fail(id, IllegalStateException("bộ đọc không nhận câu này"), "giọng của máy")
                }
            }
        }
    }
}
