# Hướng dẫn Phát Hành Bản Cập Nhật Tự Động (OTA) — `baokhuong-gif/BadmintonVisionAI`

Ứng dụng **BadmintonVision AI** đã được gắn sẵn kênh cập nhật mặc định tới kho GitHub **`baokhuong-gif/BadmintonVisionAI`** của bạn. Bạn bè cài file `BadmintonVisionAI.apk` không cần cấu hình bất cứ gì thêm!

---

## 1. Thiết lập kho GitHub lần đầu (Chỉ làm 1 lần duy nhất - mất 1 phút)

1. Mở trình duyệt vào **[github.com/new](https://github.com/new)** (đăng nhập tài khoản **`baokhuong-gif`**).
2. Tại ô **Repository name**, nhập chính xác:
   `BadmintonVisionAI`
3. Chọn chế độ **Public** (để điện thoại tải bản cập nhật trực tiếp không cần tài khoản) -> bấm nút xanh **Create repository** (không cần tích thêm README hay .gitignore).
4. Mở thư mục `C:\Users\BAO KHUONG\Downloads\Phan_Mem\BadmintonVisionAI` trên máy tính và nhấp đúp chuột chạy **`publish_update.bat`**:
   - Nhập số phiên bản: `1.0.0` (hoặc `1.0.1`)
   - Nhập ghi chú ngắn: `Phiên bản đầu tiên`
   - Một cửa sổ đăng nhập GitHub sẽ hiện ra lần đầu để bạn bấm **Authorize** cho phép máy tính đẩy code lên `baokhuong-gif/BadmintonVisionAI`.

---

## 2. Cách phát hành bản cập nhật mới sau này

Mỗi khi bạn sửa code (hoặc nhờ AI nâng cấp tính năng):
1. Nhấp đúp chuột chạy **`publish_update.bat`**.
2. Nhập số phiên bản mới (ví dụ: `1.1.0`) và ghi chú thay đổi (ví dụ: `Tăng độ nhạy bắt cầu`).
3. Script sẽ tự động:
   - Tăng `versionCode` & cập nhật `versionName` trong dự án.
   - Biên dịch bản APK mới ký bằng khóa cố định `keystore/badminton-release.jks`.
   - Đẩy tag `v1.1.0` lên `github.com/baokhuong-gif/BadmintonVisionAI`, kích hoạt **GitHub Actions** tự tạo mục **Release** đính kèm file `BadmintonVisionAI.apk`.

---

## 3. Trải nghiệm trên điện thoại người dùng

- Ngay khi mở app, ứng dụng âm thầm kiểm tra `baokhuong-gif/BadmintonVisionAI` và hiện dòng chữ nhẹ nhàng **`Tuỳ chọn · Bản mới!`** ở góc trái dưới.
- Người dùng cũng có thể chủ động bấm **`Tuỳ chọn -> Kiểm tra cập nhật`** bất cứ lúc nào.
- Bấm **`Tải & Cập nhật`** -> xem thanh tiến trình `%` ngay trong app -> bấm **Cập nhật** đè lên app cũ mà không cần xoá hay mất dữ liệu!
