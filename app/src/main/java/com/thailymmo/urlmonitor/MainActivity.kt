package com.thailymmo.urlmonitor

import android.Manifest
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

private const val RELEASES_API = "https://api.github.com/repos/thailymmo/check-url-app/releases/latest"
private const val RELEASES_PAGE = "https://github.com/thailymmo/check-url-app/releases/latest"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MonitorScreen() }
    }

    @Composable
    private fun MonitorScreen() {
        var urls by remember { mutableStateOf(MonitorStore.load(this)) }
        var newUrl by remember { mutableStateOf("") }
        var interval by remember { mutableStateOf("60") }
        var editingItem by remember { mutableStateOf<WatchedUrl?>(null) }
        var editUrl by remember { mutableStateOf("") }
        var editInterval by remember { mutableStateOf("60") }
        var deletingItem by remember { mutableStateOf<WatchedUrl?>(null) }
        var running by remember { mutableStateOf(MonitorStore.isRunning(this)) }
        var updateMessage by remember { mutableStateOf("Phiên bản ${BuildConfig.VERSION_NAME}") }
        var apkDownloadUrl by remember { mutableStateOf<String?>(null) }
        var latestVersion by remember { mutableStateOf<String?>(null) }
        var checkingUpdate by remember { mutableStateOf(false) }
        var downloadId by remember { mutableStateOf<Long?>(null) }
        var downloadProgress by remember { mutableStateOf(0) }
        var downloadMessage by remember { mutableStateOf("") }
        var downloadedApkUri by remember { mutableStateOf<Uri?>(null) }
        val scope = rememberCoroutineScope()
        val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

        fun persist(list: List<WatchedUrl>) {
            urls = list
            MonitorStore.save(this, list)
        }

        fun checkForUpdate() {
            if (checkingUpdate) return
            checkingUpdate = true
            updateMessage = "Đang kiểm tra phiên bản mới..."
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        val client = OkHttpClient.Builder().callTimeout(15, TimeUnit.SECONDS).build()
                        val request = Request.Builder().url(RELEASES_API)
                            .header("Accept", "application/vnd.github+json")
                            .header("User-Agent", "URL-Monitor-Android")
                            .build()
                        client.newCall(request).execute().use { response ->
                            if (response.code == 404) error("NO_RELEASE")
                            if (response.code == 403) error("RATE_LIMIT")
                            if (!response.isSuccessful) error("HTTP_${response.code}")
                            val json = JSONObject(response.body?.string().orEmpty())
                            val tag = json.optString("tag_name").removePrefix("v")
                            val assets = json.optJSONArray("assets") ?: org.json.JSONArray()
                            val apk = (0 until assets.length()).map { assets.optJSONObject(it) }
                                .firstOrNull { it?.optString("name")?.endsWith(".apk", ignoreCase = true) == true }
                            val download = apk?.optString("browser_download_url").orEmpty()
                            if (download.isBlank()) error("NO_APK")
                            tag to download
                        }
                    }
                }
                checkingUpdate = false
                result.onSuccess { (latest, download) ->
                    latestVersion = latest
                    apkDownloadUrl = download
                    if (isNewerVersion(latest, BuildConfig.VERSION_NAME)) {
                        updateMessage = "Có bản mới: v$latest. Tải APK trực tiếp trong ứng dụng."
                    } else {
                        updateMessage = "Bạn đang dùng phiên bản mới nhất (${BuildConfig.VERSION_NAME})"
                    }
                }.onFailure { failure ->
                    apkDownloadUrl = null
                    updateMessage = when (failure.message) {
                        "NO_RELEASE" -> "Chưa có bản phát hành trên GitHub Releases."
                        "NO_APK" -> "Release mới chưa đính kèm file APK."
                        "RATE_LIMIT" -> "GitHub đang giới hạn số lần kiểm tra. Vui lòng thử lại sau ít phút."
                        else -> "Không kết nối được GitHub (${failure.message ?: "lỗi không xác định"}). Vui lòng thử lại."
                    }
                }
            }
        }

        LaunchedEffect(downloadId) {
            val id = downloadId ?: return@LaunchedEffect
            val manager = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            var finished = false
            while (!finished) {
                manager.query(DownloadManager.Query().setFilterById(id)).use { cursor ->
                    if (cursor != null && cursor.moveToFirst()) {
                        val status = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                        val total = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                        val soFar = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                        if (total > 0) downloadProgress = ((soFar * 100) / total).toInt().coerceIn(0, 100)
                        when (status) {
                            DownloadManager.STATUS_SUCCESSFUL -> {
                                downloadedApkUri = manager.getUriForDownloadedFile(id)
                                downloadMessage = if (downloadedApkUri != null) "Tải APK hoàn tất." else "Không đọc được file APK đã tải."
                                downloadId = null
                                finished = true
                            }
                            DownloadManager.STATUS_FAILED -> {
                                val reason = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))
                                downloadMessage = "Tải APK thất bại (mã $reason). Hãy thử lại."
                                downloadId = null
                                finished = true
                            }
                        }
                    } else {
                        downloadMessage = "Không tìm thấy tác vụ tải xuống."
                        downloadId = null
                        finished = true
                    }
                }
                if (!finished) kotlinx.coroutines.delay(500)
            }
        }

        LaunchedEffect(Unit) { checkForUpdate() }

        MaterialTheme(colorScheme = lightColorScheme(primary = androidx.compose.ui.graphics.Color(0xFF3157D5))) {
            Scaffold { padding ->
                Column(
                    Modifier.fillMaxSize().padding(padding).padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text("URL Monitor", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        "Theo dõi URL và nhận thông báo mỗi lần quét nếu máy chủ không trả về HTTP 404.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Card(shape = RoundedCornerShape(18.dp)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Thêm địa chỉ", style = MaterialTheme.typography.titleMedium)
                            OutlinedTextField(
                                value = newUrl, onValueChange = { newUrl = it }, modifier = Modifier.fillMaxWidth(),
                                label = { Text("https://example.com/path") }, singleLine = true
                            )
                            OutlinedTextField(
                                value = interval, onValueChange = { interval = it.filter(Char::isDigit) },
                                modifier = Modifier.fillMaxWidth(), label = { Text("Chu kỳ quét (giây, tối thiểu 10)") },
                                singleLine = true
                            )
                            Button(onClick = {
                                val url = newUrl.trim()
                                if (url.startsWith("http://") || url.startsWith("https://")) {
                                    persist(urls + WatchedUrl(url = url, intervalSeconds = (interval.toIntOrNull() ?: 60).coerceIn(10, 86400)))
                                    newUrl = ""
                                }
                            }, modifier = Modifier.fillMaxWidth()) { Text("Thêm URL") }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = {
                            if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(
                                    this@MainActivity, Manifest.permission.POST_NOTIFICATIONS
                                ) != PackageManager.PERMISSION_GRANTED
                            ) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                            MonitorService.start(this@MainActivity)
                            running = true
                        }, modifier = Modifier.weight(1f)) { Text("Bắt đầu") }
                        OutlinedButton(onClick = {
                            MonitorService.stop(this@MainActivity)
                            running = false
                        }, modifier = Modifier.weight(1f)) { Text("Dừng") }
                    }
                    Text(if (running) "● Đang chạy nền" else "○ Đã dừng", color = if (running) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                    Card(shape = RoundedCornerShape(14.dp)) {
                        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Cập nhật ứng dụng", style = MaterialTheme.typography.titleMedium)
                            Text(updateMessage, style = MaterialTheme.typography.bodySmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { checkForUpdate() }, enabled = !checkingUpdate && downloadId == null) {
                                    Text("Kiểm tra cập nhật")
                                }
                                if (apkDownloadUrl != null && latestVersion != null &&
                                    isNewerVersion(latestVersion!!, BuildConfig.VERSION_NAME) && downloadId == null && downloadedApkUri == null) {
                                    Button(onClick = {
                                        val request = DownloadManager.Request(Uri.parse(apkDownloadUrl!!))
                                            .setTitle("URL Monitor v$latestVersion")
                                            .setDescription("Đang tải bản cập nhật")
                                            .setMimeType("application/vnd.android.package-archive")
                                            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                                            .setAllowedOverMetered(true)
                                            .setAllowedOverRoaming(true)
                                            .setDestinationInExternalPublicDir(
                                                Environment.DIRECTORY_DOWNLOADS, "URL-Monitor-v$latestVersion.apk"
                                            )
                                        val manager = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
                                        downloadId = manager.enqueue(request)
                                        downloadProgress = 0
                                        downloadMessage = "Đang tải bản cập nhật..."
                                    }) { Text("Tải xuống") }
                                }
                                if (downloadedApkUri != null) {
                                    Button(onClick = {
                                        if (Build.VERSION.SDK_INT >= 26 && !packageManager.canRequestPackageInstalls()) {
                                            startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
                                            downloadMessage = "Hãy cho phép cài ứng dụng không rõ nguồn, quay lại và bấm Cài đặt."
                                        } else {
                                            val install = Intent(Intent.ACTION_VIEW).apply {
                                                setDataAndType(downloadedApkUri, "application/vnd.android.package-archive")
                                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                                            }
                                            startActivity(install)
                                        }
                                    }) { Text("Cài đặt bản cập nhật") }
                                }
                            }
                            if (downloadId != null) {
                                LinearProgressIndicator(progress = { downloadProgress / 100f }, modifier = Modifier.fillMaxWidth())
                                Text("$downloadMessage $downloadProgress%", style = MaterialTheme.typography.bodySmall)
                            }
                            if (downloadedApkUri != null) {
                                Text(downloadMessage.ifBlank { "APK đã tải xong. Bấm Cài đặt bản cập nhật." }, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    Text("Danh sách theo dõi (${urls.size})", style = MaterialTheme.typography.titleMedium)
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f, fill = false)) {
                        items(urls, key = { it.id }) { item ->
                            Card(shape = RoundedCornerShape(14.dp)) {
                                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(item.url, style = MaterialTheme.typography.titleSmall)
                                    Text("${item.lastStatus} · Chu kỳ ${item.intervalSeconds}s", style = MaterialTheme.typography.bodySmall)
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        TextButton(onClick = { persist(urls.map { if (it.id == item.id) it.copy(enabled = !it.enabled) else it }) }) {
                                            Text(if (item.enabled) "Tắt" else "Bật")
                                        }
                                        TextButton(onClick = {
                                            editingItem = item
                                            editUrl = item.url
                                            editInterval = item.intervalSeconds.toString()
                                        }) { Text("Sửa") }
                                        TextButton(onClick = { deletingItem = item }) { Text("Xóa") }
                                    }
                                }
                            }
                        }
                    }
                    Text(
                        "Lưu ý: Android yêu cầu cấp quyền thông báo. Một số hãng điện thoại có thể giới hạn chạy nền; hãy cho phép ứng dụng chạy nền không hạn chế pin.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
            editingItem?.let { item ->
                AlertDialog(
                    onDismissRequest = { editingItem = null },
                    title = { Text("Chỉnh sửa URL") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(value = editUrl, onValueChange = { editUrl = it }, label = { Text("Địa chỉ URL") }, singleLine = true)
                            OutlinedTextField(value = editInterval, onValueChange = { editInterval = it.filter(Char::isDigit) }, label = { Text("Chu kỳ quét (giây)") }, singleLine = true)
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            val normalized = editUrl.trim()
                            if (normalized.startsWith("https://") || normalized.startsWith("http://")) {
                                val seconds = (editInterval.toIntOrNull() ?: item.intervalSeconds).coerceIn(10, 86400)
                                persist(urls.map { if (it.id == item.id) it.copy(url = normalized, intervalSeconds = seconds, lastStatus = "Chưa kiểm tra", lastChecked = 0L) else it })
                                editingItem = null
                            }
                        }) { Text("Lưu") }
                    },
                    dismissButton = { TextButton(onClick = { editingItem = null }) { Text("Hủy") } }
                )
            }
            deletingItem?.let { item ->
                AlertDialog(
                    onDismissRequest = { deletingItem = null },
                    title = { Text("Xóa URL này?") },
                    text = { Text("Bạn có chắc muốn xóa ${item.url} khỏi danh sách theo dõi không?") },
                    confirmButton = {
                        TextButton(onClick = {
                            persist(urls.filterNot { it.id == item.id })
                            deletingItem = null
                        }) { Text("Xóa") }
                    },
                    dismissButton = { TextButton(onClick = { deletingItem = null }) { Text("Hủy") } }
                )
            }
        }
    }

    private fun isNewerVersion(latest: String, current: String): Boolean {
        fun parts(value: String) = value.split(".").map { it.toIntOrNull() ?: 0 }
        val a = parts(latest)
        val b = parts(current)
        for (i in 0 until maxOf(a.size, b.size)) {
            val left = a.getOrElse(i) { 0 }
            val right = b.getOrElse(i) { 0 }
            if (left != right) return left > right
        }
        return false
    }
}
