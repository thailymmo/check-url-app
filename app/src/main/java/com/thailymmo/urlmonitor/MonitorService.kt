package com.thailymmo.urlmonitor

import android.app.*
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.*
import okhttp3.OkHttpClient
import okhttp3.Request
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

class MonitorService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()
    private val channel = "url_monitor_status"
    private var monitorJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        createChannels()
        startForeground(1001, serviceNotification("Đang theo dõi URL"))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "STOP") {
            stopSelf()
            return START_NOT_STICKY
        }
        if (monitorJob?.isActive != true) monitorJob = scope.launch { monitorLoop() }
        return START_STICKY
    }

    private suspend fun monitorLoop() {
        while (currentCoroutineContext().isActive) {
            val now = System.currentTimeMillis()
            val dueItems = MonitorStore.load(this@MonitorService).filter { item ->
                item.enabled && (item.lastChecked == 0L || now - item.lastChecked >= item.intervalSeconds.coerceIn(10, 86400) * 1000L)
            }
            for (item in dueItems) {
                if (!currentCoroutineContext().isActive) break
                val result = check(item.url)
                val checkedAt = System.currentTimeMillis()
                val latest = MonitorStore.load(this@MonitorService).map {
                    if (it.id == item.id) it.copy(lastStatus = result, lastChecked = checkedAt) else it
                }
                MonitorStore.save(this@MonitorService, latest)
                val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                val notificationId = item.id.hashCode()
                if (result == "HTTP 404") {
                    notificationManager.cancel(notificationId)
                } else if (result.startsWith("HTTP ")) {
                    val checkedText = SimpleDateFormat("HH:mm:ss dd/MM", Locale.getDefault()).format(Date(checkedAt))
                    notificationManager.notify(notificationId, NotificationCompat.Builder(this@MonitorService, channel)
                        .setSmallIcon(android.R.drawable.stat_notify_sync_noanim)
                        .setContentTitle("URL không trả về 404")
                        .setContentText("${item.url} · $result")
                        .setStyle(NotificationCompat.BigTextStyle().bigText("${item.url}\nKết quả: $result\nĐã kiểm tra: $checkedText"))
                        .setPriority(NotificationCompat.PRIORITY_HIGH)
                        .setAutoCancel(true)
                        .build())
                }
            }
            delay(1000)
        }
    }

    private fun check(url: String): String = try {
        val request = Request.Builder().url(url).header("User-Agent", "URL-Monitor-Android/1.0").get().build()
        client.newCall(request).execute().use { "HTTP ${it.code}" }
    } catch (e: Exception) {
        "Lỗi kết nối: ${e.javaClass.simpleName}"
    }

    private fun createChannels() {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(NotificationChannel(channel, "Kết quả URL", NotificationManager.IMPORTANCE_HIGH))
            nm.createNotificationChannel(NotificationChannel("url_monitor_service", "Dịch vụ URL Monitor", NotificationManager.IMPORTANCE_LOW))
        }
    }

    private fun serviceNotification(message: String) = NotificationCompat.Builder(this, "url_monitor_service")
        .setSmallIcon(android.R.drawable.stat_notify_sync)
        .setContentTitle("URL Monitor")
        .setContentText(message)
        .setOngoing(true)
        .build()

    override fun onDestroy() {
        monitorJob?.cancel()
        scope.cancel()
        MonitorStore.setRunning(this, false)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        fun start(context: Context) {
            val intent = Intent(context, MonitorService::class.java)
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent) else context.startService(intent)
            MonitorStore.setRunning(context, true)
        }
        fun stop(context: Context) {
            context.stopService(Intent(context, MonitorService::class.java))
            MonitorStore.setRunning(context, false)
        }
    }
}
