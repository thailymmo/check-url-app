package com.thailymmo.urlmonitor

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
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
        var releaseUrl by remember { mutableStateOf<String?>(null) }
        var checkingUpdate by remember { mutableStateOf(false) }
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
                            val html = json.optString("html_url", RELEASES_PAGE)
                            tag to html
                        }
                    }
                }
                checkingUpdate = false
                result.onSuccess { (latest, page) ->
                    releaseUrl = page
                    if (isNewerVersion(latest, BuildConfig.VERSION_NAME)) {
                        updateMessage = "Có bản mới: v$latest — nhấn Tải bản cập nhật"
                    } else {
                        updateMessage = "Bạn đang dùng phiên bản mới nhất (${BuildConfig.VERSION_NAME})"
                    }
                }.onFailure { failure ->
                    releaseUrl = RELEASES_PAGE
                    updateMessage = when (failure.message) {
                        "NO_RELEASE" -> "Chưa có bản phát hành trên GitHub Releases. Bạn vẫn có thể dùng ứng dụng; hãy quay lại kiểm tra sau."
                        "RATE_LIMIT" -> "GitHub đang giới hạn số lần kiểm tra. Vui lòng thử lại sau ít phút."
                        else -> "Không kết nối được GitHub hoặc máy chủ đang lỗi. Vui lòng kiểm tra mạng và thử lại."
                    }
                }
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
                                OutlinedButton(onClick = { checkForUpdate() }, enabled = !checkingUpdate) { Text("Kiểm tra cập nhật") }
                                if (releaseUrl != null && updateMessage.startsWith("Có bản mới")) {
                                    Button(onClick = {
                                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(releaseUrl)))
                                    }) { Text("Tải bản cập nhật") }
                                } else if (releaseUrl != null && updateMessage.startsWith("Chưa có bản phát hành")) {
                                    OutlinedButton(onClick = {
                                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(releaseUrl)))
                                    }) { Text("Mở GitHub Releases") }
                                }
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
