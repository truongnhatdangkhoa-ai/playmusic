package android.content

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Bản rút gọn của vài lớp Android, vừa đủ để mã dùng chung với điện thoại chạy trên máy tính. */
class Context(val filesDir: File, val cacheDir: File) {
    private val prefs = HashMap<String, SharedPreferences>()
    fun getSharedPreferences(name: String, @Suppress("UNUSED_PARAMETER") mode: Int): SharedPreferences =
        synchronized(prefs) { prefs.getOrPut(name) { SharedPreferences(File(filesDir, "$name.json")) } }
    companion object { const val MODE_PRIVATE = 0 }
}

/** Cài đặt lưu trong một file JSON; ghi ra file tạm rồi đổi tên để không hỏng khi mất điện */
class SharedPreferences(private val file: File) {
    private val data: JSONObject = try { JSONObject(file.readText()) } catch (_: Exception) { JSONObject() }

    fun getString(k: String, d: String?): String? = synchronized(data) { if (data.has(k)) data.optString(k) else d }
    fun getInt(k: String, d: Int): Int = synchronized(data) { data.optInt(k, d) }
    fun getLong(k: String, d: Long): Long = synchronized(data) { data.optLong(k, d) }
    fun getFloat(k: String, d: Float): Float = synchronized(data) { data.optDouble(k, d.toDouble()).toFloat() }
    fun getBoolean(k: String, d: Boolean): Boolean = synchronized(data) { data.optBoolean(k, d) }
    fun getStringSet(k: String, d: Set<String>): Set<String> = synchronized(data) {
        data.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() } ?: d
    }
    fun contains(k: String) = synchronized(data) { data.has(k) }
    fun edit() = Editor()

    inner class Editor {
        private val ops = ArrayList<() -> Unit>()
        private fun put(k: String, v: Any) = apply { ops += { data.put(k, v) } }
        fun putString(k: String, v: String?) = if (v == null) remove(k) else put(k, v)
        fun putInt(k: String, v: Int) = put(k, v)
        fun putLong(k: String, v: Long) = put(k, v)
        fun putFloat(k: String, v: Float) = put(k, v.toDouble())
        fun putBoolean(k: String, v: Boolean) = put(k, v)
        fun putStringSet(k: String, v: Set<String>) = put(k, JSONArray(v))
        fun remove(k: String) = apply { ops += { data.remove(k) } }
        fun apply() = synchronized(data) {
            ops.forEach { it() }
            try {
                file.parentFile.mkdirs()
                val tmp = File(file.path + ".tmp")
                tmp.writeText(data.toString())
                java.nio.file.Files.move(tmp.toPath(), file.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
            } catch (_: Exception) {}
            Unit
        }
    }
}
