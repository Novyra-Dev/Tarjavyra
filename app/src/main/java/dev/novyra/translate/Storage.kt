package dev.novyra.translate

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** One finished translation, kept only on this device. */
data class HistoryItem(val direction: String, val source: String, val result: String, val time: Long)

/** Local history and the theme choice. Nothing here leaves the phone. */
object Storage {
    private const val MAX_HISTORY = 100
    private const val PREFS = "settings"
    private const val KEY_THEME = "theme"

    private fun historyFile(context: Context) = File(context.filesDir, "history.json")

    fun loadHistory(context: Context): List<HistoryItem> = runCatching {
        val arr = JSONArray(historyFile(context).readText())
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            HistoryItem(o.getString("d"), o.getString("s"), o.getString("r"), o.getLong("t"))
        }
    }.getOrDefault(emptyList())

    fun addHistory(context: Context, item: HistoryItem): List<HistoryItem> {
        val list = (listOf(item) + loadHistory(context)).take(MAX_HISTORY)
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().put("d", it.direction).put("s", it.source).put("r", it.result).put("t", it.time))
        }
        historyFile(context).writeText(arr.toString())
        return list
    }

    fun clearHistory(context: Context) {
        historyFile(context).delete()
    }

    /** 0 = follow the system, 1 = light, 2 = dark. */
    fun theme(context: Context): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_THEME, 0)

    /** 0 = normal, 1 = large, 2 = extra large. */
    fun textScale(context: Context): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt("text_scale", 0)

    fun setTextScale(context: Context, value: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt("text_scale", value).apply()
    }

    fun setTheme(context: Context, value: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY_THEME, value).apply()
    }
}
