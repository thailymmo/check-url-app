package com.thailymmo.urlmonitor

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class WatchedUrl(val id: String = UUID.randomUUID().toString(), val url: String, val enabled: Boolean = true, val intervalSeconds: Int = 60, val lastStatus: String = "Chưa kiểm tra", val lastChecked: Long = 0)

object MonitorStore {
    private const val PREF = "url_monitor"
    private const val KEY = "items"
    private const val RUNNING = "running"
    fun load(context: Context): List<WatchedUrl> {
        val raw = context.getSharedPreferences(PREF, 0).getString(KEY, null) ?: return listOf(WatchedUrl(url = "https://ontops.link/jhvm_1Pkhi"))
        return runCatching {
            val a = JSONArray(raw); (0 until a.length()).map { i -> val o=a.getJSONObject(i); WatchedUrl(o.optString("id"),o.optString("url"),o.optBoolean("enabled",true),o.optInt("interval",60),o.optString("status","Chưa kiểm tra"),o.optLong("checked",0)) }
        }.getOrDefault(emptyList())
    }
    fun save(context: Context, items: List<WatchedUrl>) {
        val a=JSONArray(); items.forEach { a.put(JSONObject().put("id",it.id).put("url",it.url).put("enabled",it.enabled).put("interval",it.intervalSeconds).put("status",it.lastStatus).put("checked",it.lastChecked)) }
        context.getSharedPreferences(PREF,0).edit().putString(KEY,a.toString()).apply()
    }
    fun isRunning(context: Context) = context.getSharedPreferences(PREF,0).getBoolean(RUNNING,false)
    fun setRunning(context: Context, value: Boolean) { context.getSharedPreferences(PREF,0).edit().putBoolean(RUNNING,value).apply() }
}
