# URL Monitor (Android)

Ứng dụng Android theo dõi nhiều URL. Mỗi lượt kiểm tra:
- HTTP 404: hủy thông báo đang hiển thị cho URL đó.
- HTTP status khác 404: gửi/cập nhật thông báo cho URL đó ở mỗi lượt quét.
- Lỗi DNS, timeout, TLS hoặc mất mạng: lưu lỗi, không coi là 404 và không gửi thông báo thành công.

## Build
Yêu cầu JDK 17 và Gradle 8.9:

```bash
gradle assembleDebug
```

APK: `app/build/outputs/apk/debug/app-debug.apk`

## GitHub Actions
Push lên `main` sẽ build APK và lưu ở Actions > workflow run > Artifacts. Tạo tag `v1.0.0` để build và đính APK vào GitHub Release.

## Lưu ý vận hành
- Foreground Service giữ tác vụ kiểm tra khi app ở nền; Android sẽ hiển thị thông báo thường trực của dịch vụ.
- Chu kỳ tối thiểu 10 giây; Android/OEM có thể trì hoãn do tiết kiệm pin hoặc giới hạn nền.
- Cần cấp quyền thông báo trên Android 13+.
- Phiên bản đầu dùng lưu trữ cục bộ, không cần server hay API key.
