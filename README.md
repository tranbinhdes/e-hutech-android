# eHutech Pro (Android)

Ứng dụng Android native (Jetpack Compose + Material 3) cho sinh viên HUTECH, kế thừa toàn bộ tính năng nâng cấp từ `e-hutech-v2`.

## Tính năng chính
- **Trang chủ Bento**: đếm ngược tiết học kế tiếp, GPA tích lũy, lịch thi 14 ngày và lưới 8 tiện ích 1 chạm.
- **QR Thẻ Sinh Viên chuẩn ISO**: mã hóa đúng MSSV bằng `ZXing Core`, tự đẩy độ sáng 100% để quét cổng Thư viện HUTECH.
- **Thời khóa biểu & Lịch thi**: xem theo tuần, xuất lịch `.ics`.
- **GPA & Bảng điểm**: phân tích hệ 4/10, máy tính What-If, gợi ý môn học cải thiện (ROI), xuất bảng điểm `.csv` mở chuẩn Excel.
- **Học phần & Điểm danh**: chọn 5 cơ sở GPS, nhập mã 4 số / dán QR, xem lịch sử điểm danh và danh sách lớp.
- **Thông báo tùy chọn 2 tầng**: ưu tiên hằng ngày mặc định bật (nhắc giờ học 15/30/60p, bản tin sáng 06:00, nhắc lịch thi, tin Đào tạo/ĐKHP/Học phí) và các kênh phụ mặc định tắt (Khoa/Viện, CTSV, SV5T, Tốt nghiệp).
- **Bảo mật & Cập nhật**: mã hóa AES-256-GCM bằng Android Keystore, Auto Re-Auth, Circuit Breaker, và kiểm tra cập nhật trực tiếp qua GitHub Releases.

## Tải bản cài đặt
Tải tệp `.apk` mới nhất tại mục [Releases](https://github.com/tranbinhdes/e-hutech-android/releases).
