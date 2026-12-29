# URL Monitor (Android)

Ứng dụng Android theo dõi nhiều URL bằng HTTP GET.

## Chức năng
- Theo dõi URL mặc định `https://ontops.link/jhvm_1Pkhi` hoặc thêm URL khác.
- Chu kỳ quét riêng từng URL (10 giây đến 24 giờ).
- HTTP 404: hủy thông báo tương ứng.
- HTTP status khác 404: gửi/cập nhật thông báo sau mỗi lần quét.
- Bật/tắt hoặc xóa URL; chạy nền bằng Foreground Service.
- Kiểm tra phiên bản mới từ GitHub Releases khi mở ứng dụng và theo yêu cầu.

## Build APK
GitHub Actions tự build APK debug mỗi khi push lên `main`. APK nằm trong workflow artifact `url-monitor-debug-apk`.

Tạo tag dạng `v1.0.0` để workflow build và đính kèm APK vào GitHub Release.

## Cài đặt và cập nhật
APK hiện là bản debug để thử nghiệm. Android yêu cầu người dùng xác nhận cài đặt. Để cập nhật đè lên bản cũ ổn định qua nhiều lần phát hành, cần cấu hình keystore ký APK cố định trong GitHub Actions Secrets; không dùng debug keystore tạm của runner cho bản production.

## Lưu ý
- Android 13+ cần cấp quyền thông báo.
- Tắt tối ưu pin cho ứng dụng nếu muốn chạy nền ổn định. Android/OEM vẫn có thể trì hoãn tác vụ nền.
- Khoảng thời gian 10 giây là cấu hình ngắn; hệ điều hành có thể giới hạn hoạt động khi thiết bị ngủ.
