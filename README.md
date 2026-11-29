# BadmintonVision AI — Ứng dụng Camera Phân Tích Cầu Lông Thời Gian Thực

Ứng dụng Android gốc (Kotlin + Jetpack Compose + CameraX + Google ML Kit Pose Detection) giúp biến camera điện thoại thành màn hình HUD phân tích thông số cầu lông trực tiếp và lưu báo cáo sau mỗi hiệp đấu.

## Tính năng nổi bật

1. **Phân tích tư thế & động tác người chơi (AI Pose 33 khớp xương)**
   - Hiển thị khung xương neon trực tiếp trên người chơi.
   - Đo góc **Khuỷu tay**, **Góc mở vai**, **Góc chùng đầu gối** thời gian thực.
   - Tự động phân loại cú đánh: **Đập cầu (Smash)**, **Phông cầu (Clear)**, **Bỏ nhỏ (Drop)**, **Phản tạt (Drive)**, **Trên lưới (Net)**.
   - Chấm điểm kỹ thuật tư thế (`/100`) và đưa ra lời nhắc HLV AI trực tiếp.

2. **Theo dõi quỹ đạo cầu, ước tính tốc độ (`km/h`) & đếm Rally**
   - Dò chuyển động vật thể sáng tốc độ cao trên kênh độ chói YUV trực tiếp từ CameraX.
   - Vẽ vệt cầu sao chổi phát sáng kèm tốc độ tức thời, tốc độ đỉnh (`Max km/h`), tốc độ trung bình (`Avg km/h`).
   - Tự động đếm số chạm cầu mỗi pha bóng (**Rally Counter**) và thời lượng pha cầu.

3. **Bảng điểm BWF 21 điểm, Bản đồ sân Mini & Quay lưu Video**
   - Bảng tỉ số truyền hình trực tiếp theo luật cầu lông BWF (21 điểm, cách 2 điểm, tối đa 30 điểm, tự đổi quyền giao cầu).
   - Sân cầu lông chuẩn BWF thu nhỏ ngay góc màn hình hiển thị điểm rơi cầu theo màu từng loại cú đánh (có thể chạm tay vào sân để đánh dấu nhanh).
   - Quay video `.mp4` có âm thanh lưu thẳng vào thư mục `Movies/BadmintonVision` trong Bộ sưu tập điện thoại.
   - Chế độ **DEMO** ngay trên góc phải màn hình để trải nghiệm thử toàn bộ hiệu ứng AI ngay cả khi chưa ra sân.

4. **Báo cáo thống kê sau hiệp**
   - Tổng hợp tỉ số, tốc độ tối đa/trung bình, tổng số chạm cầu, pha cầu dài nhất, biểu đồ phần trăm loại cú đánh, bản đồ nhiệt toàn sân và danh sách phát lại video đã quay.

## Cài đặt nhanh lên điện thoại Android

1. Chép file `BadmintonVisionAI.apk` sang điện thoại Android (qua Zalo, Google Drive hoặc cáp USB).
2. Mở file trên điện thoại và chọn **Cài đặt** (cho phép cài ứng dụng từ nguồn này nếu Android hỏi lần đầu).
3. Mở **BadmintonVision AI**, cấp quyền **Camera** và **Micro**.
4. Đặt điện thoại ngang (Landscape) trên chân máy (tripod) ở góc sân hoặc biên dọc, bật biểu tượng **Lưới hiệu chuẩn sân** để chỉnh bề rộng thực tế của khung hình giúp đo `km/h` chuẩn xác nhất.

## Biên dịch lại từ mã nguồn

```powershell
cd "c:\Users\BAO KHUONG\Downloads\Phan_Mem\BadmintonVisionAI"
.\gradlew.bat assembleDebug
```
