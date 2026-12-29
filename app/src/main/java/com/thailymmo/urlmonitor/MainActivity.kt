package com.thailymmo.urlmonitor

import android.Manifest
import android.content.pm.PackageManager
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); setContent { MonitorScreen() } }
    @Composable private fun MonitorScreen() {
        var urls by remember { mutableStateOf(MonitorStore.load(this)) }
        var newUrl by remember { mutableStateOf("") }
        var interval by remember { mutableStateOf("60") }
        var running by remember { mutableStateOf(MonitorStore.isRunning(this)) }
        val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
        fun persist(list: List<WatchedUrl>) { urls=list; MonitorStore.save(this,list) }
        MaterialTheme(colorScheme = lightColorScheme(primary = androidx.compose.ui.graphics.Color(0xFF3157D5))) {
            Scaffold { padding -> Column(Modifier.fillMaxSize().padding(padding).padding(18.dp), verticalArrangement=Arrangement.spacedBy(14.dp)) {
                Text("URL Monitor", style=MaterialTheme.typography.headlineMedium)
                Text("Theo dõi URL và nhận thông báo mỗi lần quét nếu máy chủ không trả về HTTP 404.", style=MaterialTheme.typography.bodyMedium)
                Card(shape=RoundedCornerShape(18.dp)) { Column(Modifier.padding(16.dp), verticalArrangement=Arrangement.spacedBy(10.dp)) {
                    Text("Thêm địa chỉ", style=MaterialTheme.typography.titleMedium)
                    OutlinedTextField(newUrl,{newUrl=it},Modifier.fillMaxWidth(),label={Text("https://example.com/path")},singleLine=true)
                    OutlinedTextField(interval,{interval=it.filter(Char::isDigit)},Modifier.fillMaxWidth(),label={Text("Chu kỳ quét (giây, tối thiểu 10)")},singleLine=true)
                    Button(onClick={ val u=newUrl.trim(); if (u.startsWith("http://")||u.startsWith("https://")) { persist(urls+WatchedUrl(url=u,intervalSeconds=(interval.toIntOrNull()?:60).coerceIn(10,86400))); newUrl="" } },Modifier.fillMaxWidth()) { Text("Thêm URL") }
                } }
                Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                    Button(onClick={ if (Build.VERSION.SDK_INT>=33 && ContextCompat.checkSelfPermission(this@MainActivity,Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED) permission.launch(Manifest.permission.POST_NOTIFICATIONS); MonitorService.start(this@MainActivity); running=true },modifier=Modifier.weight(1f)) { Text("Bắt đầu") }
                    OutlinedButton(onClick={MonitorService.stop(this@MainActivity); running=false},modifier=Modifier.weight(1f)) { Text("Dừng") }
                }
                Text(if(running) "● Đang chạy nền" else "○ Đã dừng", color=if(running) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Danh sách theo dõi (${urls.size})",style=MaterialTheme.typography.titleMedium)
                LazyColumn(verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    items(urls,key={it.id}) { item -> Card(shape=RoundedCornerShape(14.dp)) { Column(Modifier.fillMaxWidth().padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                        Text(item.url,style=MaterialTheme.typography.titleSmall)
                        Text("${item.lastStatus} · Chu kỳ ${item.intervalSeconds}s",style=MaterialTheme.typography.bodySmall)
                        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick={persist(urls.map{if(it.id==item.id) it.copy(enabled=!it.enabled) else it})}) { Text(if(item.enabled) "Tắt URL" else "Bật URL") }
                            TextButton(onClick={persist(urls.filterNot{it.id==item.id})}) { Text("Xóa") }
                        }
                    } } }
                }
                Text("Lưu ý: Android yêu cầu cấp quyền thông báo. Một số hãng điện thoại có thể giới hạn chạy nền; hãy cho phép ứng dụng chạy nền không hạn chế pin.",style=MaterialTheme.typography.bodySmall)
            } }
        }
    }
}
