package com.playmusic.app.truyen

import com.playmusic.app.*
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.MutableContextWrapper
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.View
import android.webkit.RenderProcessGoneDetail
import android.webkit.ValueCallback
import android.util.Log
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject

/** Một truyện trong tủ. Với truyện đang mở thì ch, ct, si, n là chỗ đang đọc. */
data class Book(
    val id: String, val title: String, val by: String, val color: String,
    val pct: Int, val note: String,
    /** chương đang đọc (đếm từ 1), số chương, tên chương */
    val ch: Int, val chs: Int, val ct: String,
    /** câu đang đọc, số câu của chương */
    val si: Int = 0, val n: Int = 0,
) {
    /** ảnh bìa vẽ sẵn của hai truyện mẫu */
    val art: String? get() = if (id == "den" || id == "meo") "file:///android_asset/truyen/bia/$id.png" else null
}

/**
 * Phần đọc truyện: trang web (assets/truyen) chạy trong một WebView sống suốt đời app, nên ra khỏi
 * màn hình truyện hay tắt màn hình máy vẫn đọc tiếp. Trang báo trạng thái về đây cho giao diện Compose,
 * giao diện gọi lại trang qua các hàm KY.* (truyen-web/gop.js).
 */
object Truyen {
    private const val ORIGIN = "https://localhost"
    private val main = Handler(Looper.getMainLooper())
    private lateinit var app: Context

    var playing by mutableStateOf(false)
        private set
    /** đang chờ trang mở hoặc chờ câu đầu tiên sau khi bấm phát */
    var starting by mutableStateOf(false)
        private set
    /** đang xem trang đọc (không phải tủ truyện) */
    var readerOpen by mutableStateOf(false)
        private set
    /** trang đang theo phong cách của app (người đọc không chọn nền Sáng, Giấy, Tối riêng) */
    var pageScene by mutableStateOf(false)
    var pageColor by mutableStateOf<Int?>(null)
        private set
    /** truyện đang nghe hoặc nghe gần nhất */
    var current by mutableStateOf<Book?>(null)
        private set
    var books by mutableStateOf<List<Book>>(emptyList())
        private set
    /** thứ đang chiếm thanh phát và khu đang phát ở Trang chủ: truyện (true) hay nhạc (false) */
    var active by mutableStateOf(false)
        private set

    private val prefs by lazy { app.getSharedPreferences("doctruyen", Context.MODE_PRIVATE) }

    /** Gọi một lần khi mở app: nạp lại tủ truyện đã nhớ để Trang chủ hiện ngay, chưa mở trang truyện. */
    fun init(ctx: Context) {
        app = ctx.applicationContext
        try {
            val a = JSONArray(prefs.getString("ky_books", null) ?: "[]")
            books = List(a.length()) { book(a.getJSONObject(it)) }
            current = prefs.getString("ky_cur", null)?.let { book(JSONObject(it)) }
        } catch (_: Exception) {}
        active = prefs.getBoolean("ky_active", false) && current != null
        AmbientMusic.init(app)
    }

    private fun book(o: JSONObject) = Book(
        o.getString("id"), o.getString("title"), o.optString("by"), o.optString("color", "#0f3b46"),
        o.optInt("pct"), o.optString("note"), o.optInt("ch", 1), o.optInt("chs", 1), o.optString("ct"), o.optInt("si"), o.optInt("n")
    )

    // ---------- trang web ----------
    private var web: WebView? = null
    private var base: MutableContextWrapper? = null
    private var pageReady = false
    private val queue = ArrayList<String>()
    private var look = ""

    /** WebView của trang; màn hình truyện gắn vào, rời đi thì gỡ ra nhưng trang vẫn chạy. */
    @SuppressLint("SetJavaScriptEnabled")
    fun view(activity: Activity? = null): WebView {
        web?.let { w -> if (activity != null) base?.baseContext = activity; return w }
        val b = MutableContextWrapper(activity ?: app).also { base = it }
        // luôn báo là đang hiện: ẩn đi thì trang bị hệ thống làm chậm, giọng đọc ngắt quãng khi tắt màn hình
        val w = object : WebView(b) {
            override fun onWindowVisibilityChanged(visibility: Int) = super.onWindowVisibilityChanged(View.VISIBLE)
        }
        w.setBackgroundColor(android.graphics.Color.TRANSPARENT)
        w.overScrollMode = View.OVER_SCROLL_NEVER
        w.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            allowFileAccess = false
            allowContentAccess = false
            textZoom = 100
            setSupportMultipleWindows(false)
        }
        w.addJavascriptInterface(TruyenBridge(app, main), "KyNative")
        w.webViewClient = client
        w.webChromeClient = chrome
        web = w
        w.loadUrl("$ORIGIN/index.html")
        return w
    }

    /** Màn hình chứa trang đã đóng: trả WebView về ngữ cảnh của app để không giữ màn hình cũ trong bộ nhớ. */
    fun detach() { base?.baseContext = app; pickFile?.onReceiveValue(null); pickFile = null }

    private val client = object : WebViewClient() {
        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
            val u = request.url
            if (u.scheme != "https" || u.host != "localhost") return null
            val name = (u.path ?: "/").trimStart('/').ifEmpty { "index.html" }
            val head = mapOf("Cache-Control" to "no-cache")
            return try {
                WebResourceResponse(mime(name), if (name.endsWith(".html") || name.endsWith(".js")) "utf-8" else null, 200, "OK", head, open(name))
            } catch (_: java.io.IOException) {
                WebResourceResponse("text/plain", "utf-8", 404, "Not Found", head, java.io.ByteArrayInputStream(ByteArray(0)))
            }
        }

        /** phong/... và nen/... là font và hình nền của phong cách, nằm trong tài nguyên của app */
        private fun open(name: String): java.io.InputStream {
            val key = name.substringAfter('/').substringBeforeLast('.')
            val res = when {
                name.startsWith("phong/") -> com.playmusic.app.ui.theme.SceneFonts[key]
                name.startsWith("nen/") -> com.playmusic.app.ui.theme.SceneStyles.firstOrNull { it.scene?.key == key }?.scene?.bg
                else -> return app.assets.open("truyen/$name")
            } ?: throw java.io.FileNotFoundException(name)
            return app.resources.openRawResource(res)
        }

        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            if (request.url.host == "localhost") return false
            try { app.startActivity(Intent(Intent.ACTION_VIEW, request.url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {}
            return true
        }

        // máy thiếu bộ nhớ làm hỏng trang: bỏ trang cũ, lần sau mở trang mới, app không bị kéo theo
        @androidx.annotation.RequiresApi(26)
        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            (view.parent as? android.view.ViewGroup)?.removeView(view)
            view.destroy()
            web = null; pageReady = false; queue.clear(); starting = false
            changePlaying(false); readerOpen = false
            generation++
            return true
        }
    }

    /** tăng lên mỗi lần phải mở trang mới, để màn hình truyện gắn lại */
    var generation by mutableStateOf(0)
        private set

    private fun mime(n: String) = when (n.substringAfterLast('.')) {
        "html" -> "text/html"; "js" -> "text/javascript"; "wasm" -> "application/wasm"; "png" -> "image/png"; "webp" -> "image/webp"; "ttf" -> "font/ttf"; else -> "application/octet-stream"
    }

    // ---------- chọn file truyện ----------
    private var pickFile: ValueCallback<Array<Uri>>? = null
    /** màn hình truyện đặt hàm mở trình chọn file của máy */
    var openPicker: ((Intent) -> Unit)? = null

    private val chrome = object : WebChromeClient() {
        override fun onShowFileChooser(v: WebView, cb: ValueCallback<Array<Uri>>, p: FileChooserParams): Boolean {
            val open = openPicker ?: return false
            pickFile?.onReceiveValue(null)
            pickFile = cb
            // để mọi loại file: nhiều máy không biết đuôi .epub, .mobi, .dtbak nên lọc theo loại sẽ làm mờ mất file
            val i = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, p.mode == FileChooserParams.MODE_OPEN_MULTIPLE)
            try { open(i) } catch (_: Exception) {
                pickFile = null
                say("Máy này không có ứng dụng chọn file")
                cb.onReceiveValue(null)
            }
            return true
        }
    }

    fun onPicked(data: Intent?) {
        val clip = data?.clipData
        val uris = if (clip != null) Array(clip.itemCount) { clip.getItemAt(it).uri } else data?.data?.let { arrayOf(it) }
        pickFile?.onReceiveValue(uris)
        pickFile = null
    }

    // ---------- gọi vào trang ----------
    internal fun eval(js: String) { main.post { web?.evaluateJavascript(js, null) } }
    /** Gọi KY.*; trang chưa mở xong thì xếp hàng chờ */
    private fun run(js: String) {
        view()
        if (pageReady) eval(js) else queue += js
    }

    fun play() {
        starting = true
        makeActive(true)
        run("KY.play()")
        main.removeCallbacks(giveUp); main.postDelayed(giveUp, 25_000)
    }
    private val giveUp = Runnable { starting = false }
    fun pause() { starting = false; resumeAfterFocus = false; if (web != null) { if (pageReady) eval("KY.pause()") else queue.remove("KY.play()") } }
    fun toggle() { if (playing || starting) pause() else play() }
    fun next() = run("KY.next()")
    fun prev() = run("KY.prev()")
    fun nextChapter() = run("KY.nextCh()")
    fun prevChapter() = run("KY.prevCh()")
    fun seek(sentence: Long) = run("KY.seek($sentence)")
    fun open(id: String? = null) = run("KY.open(${if (id == null) "" else JSONObject.quote(id)})")
    fun library() { if (web != null) run("KY.lib()") }
    fun settings() = run("KY.settings()")
    fun backup() = run("KY.backup()")
    fun shown() { if (web != null) run("KY.shown()") }

    /** Nút Back: trang tự lùi một bước thì thôi, không còn gì để lùi thì gọi [out]. */
    fun back(out: () -> Unit) {
        val w = web
        if (w == null || !pageReady) { out(); return }
        w.evaluateJavascript("KY.back()") { if (it != "true") out() }
    }

    fun setLook(json: String) { if (json != look) { look = json; if (pageReady) eval("KY.look($json)") } }

    /** số phút hẹn giờ (0 = tắt, -1 = hết chương): để trang hiện đúng khi đặt từ chỗ khác */
    fun showTimer(minutes: Int) { if (pageReady) eval("KY.timer($minutes)") else if (minutes != 0) queue += "KY.timer($minutes)" }

    // ---------- trang báo về (luồng chính) ----------
    internal fun onReady() {
        pageReady = true
        if (look.isNotEmpty()) eval("KY.look($look)")
        eval("KY.bg(${JSONObject.quote(AmbientMusic.buttonLabel)})")
        queue.forEach { eval(it) }
        queue.clear()
    }

    internal fun onState(j: String) {
        val o = JSONObject(j)
        readerOpen = o.optBoolean("reader")
        pageScene = o.optBoolean("scene")
        pageColor = Regex("""rgba?\((\d+), (\d+), (\d+)""").find(o.optString("bg"))?.destructured?.let { (r, g, b) -> android.graphics.Color.rgb(r.toInt(), g.toInt(), b.toInt()) }
        o.optJSONObject("cur")?.let { c ->
            val b = book(c)
            if (b != current) { current = b; prefs.edit().putString("ky_cur", c.toString()).apply() }
        }
        changePlaying(o.optBoolean("playing"))
        ReadingService.refresh()
    }

    internal fun onBooks(j: String, last: String) {
        val a = JSONArray(j)
        books = List(a.length()) { book(a.getJSONObject(it)) }
        prefs.edit().putString("ky_books", j).apply()
        // truyện đang nhớ đã bị xoá, hoặc chưa mở truyện nào trong lần chạy này
        if (!playing && books.none { it.id == current?.id }) {
            current = books.firstOrNull { it.id == last }
            if (current == null) { prefs.edit().remove("ky_cur").apply(); makeActive(false) }
        }
    }

    internal fun say(m: String) { BgWork.vm?.status = m }

    fun makeActive(story: Boolean) {
        if (active == story) return
        active = story
        prefs.edit().putBoolean("ky_active", story).apply()
        ReadingService.refresh()
    }

    private fun changePlaying(on: Boolean) {
        if (on) { starting = false; main.removeCallbacks(giveUp) }
        if (on == playing) return
        playing = on
        Log.i("KyKy", if (on) "bắt đầu đọc" else "dừng đọc")
        if (on) {
            makeActive(true)
            takeFocus()
            PlayerService.current?.pause()
            ReadingService.start(app)
        } else if (!resumeAfterFocus) dropFocus()
        AmbientMusic.follow(on)
    }

    // ---------- quyền phát âm thanh: cuộc gọi tới thì dừng, gọi xong đọc tiếp; app khác phát nhạc thì dừng hẳn ----------
    private var resumeAfterFocus = false
    private var focus: Any? = null
    private val onFocus = AudioManager.OnAudioFocusChangeListener { c ->
        Log.i("KyKy", "quyền phát tiếng: $c")
        when (c) {
            AudioManager.AUDIOFOCUS_LOSS -> { pause(); dropFocus() }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> if (playing) { pause(); resumeAfterFocus = true }
            AudioManager.AUDIOFOCUS_GAIN -> if (resumeAfterFocus) { resumeAfterFocus = false; if (!playing) play() }
        }
    }
    private val audio by lazy { app.getSystemService(Context.AUDIO_SERVICE) as AudioManager }

    private fun takeFocus() {
        resumeAfterFocus = false
        if (Build.VERSION.SDK_INT >= 26) {
            val r = focus as? AudioFocusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setOnAudioFocusChangeListener(onFocus, main).build().also { focus = it }
            audio.requestAudioFocus(r)
        } else @Suppress("DEPRECATION") audio.requestAudioFocus(onFocus, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
    }

    private fun dropFocus() {
        if (Build.VERSION.SDK_INT >= 26) (focus as? AudioFocusRequest)?.let { audio.abandonAudioFocusRequest(it) }
        else @Suppress("DEPRECATION") audio.abandonAudioFocus(onFocus)
    }

    /** rút tai nghe hoặc ngắt loa bluetooth: dừng, không để máy đọc to ra loa ngoài */
    internal val noisy = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) { pause() }
    }
    internal fun listenNoisy(ctx: Context) {
        ContextCompat.registerReceiver(ctx, noisy, android.content.IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), ContextCompat.RECEIVER_NOT_EXPORTED)
    }
}
