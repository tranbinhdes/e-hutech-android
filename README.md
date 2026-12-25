<p align="center">
  <img src="app/src/main/res/drawable-nodpi/hutech_logo_crest.png" alt="Biểu trưng HUTECH" width="96" />
</p>

<h1 align="center">eHutech Pro 1.0.5</h1>

<p align="center">
  <strong>Tri thức - Đạo đức - Sáng tạo</strong><br />
  Ứng dụng Android tiện ích cá nhân (không chính thức) hỗ trợ sinh viên HUTECH tra cứu lịch học, điểm số, điểm danh và thẻ sinh viên gọn nhẹ.
</p>

<p align="center">
  <a href="https://github.com/tranbinhdes/e-hutech-android/releases/latest">Tải APK mới nhất (v1.0.5 · build 282)</a> ·
  <a href="docs/index.html">Trang giới thiệu</a> ·
  <a href="LICENSE">Giấy phép MIT</a> ·
  <a href="NOTICE">Ghi nhận bên thứ ba</a> ·
  <a href="APACHE-2.0.txt">Apache 2.0 (Bên thứ ba)</a>
</p>

<p align="center">
  <img src="docs/assets/ehutech-pro-1.0-showcase.png" alt="Tổng quan giao diện eHutech Pro 1.0: 3 ảnh chụp thực tế từ bản 1.0-brandqa (Đăng nhập font 100%, Trang chủ Bento dữ liệu giả lập, và Giới thiệu & Giấy phép ngoại tuyến)" width="100%" />
</p>

---

## Giao diện & Biểu tượng thích ứng
- **Ảnh chụp thật từ bản `1.0-brandqa` (`versionCode 277`)**: [Đăng nhập chuẩn font 100%](docs/assets/ehutech-pro-1.0-login-light.png) · [Trợ năng chữ lớn font 200%](docs/assets/ehutech-pro-1.0-login-font200.png) *(không chứa tài khoản thật, mật khẩu hay dữ liệu cá nhân)*.
- **Hai khung giữa và phải trên bảng tổng quan**: ảnh chụp thật từ cùng Composable `HomeScreen` và `UtilitiesScreen` (qua màn hình xem trước debug-only offline) bằng **dữ liệu giả lập** (`Nguyễn Văn A (Demo)`, `MSSV: 2400000000`).
- **Minh họa mô phỏng mặt nạ biểu tượng thích ứng Android (`66/108` safe-zone, 0 pixel bị cắt — dựng mô phỏng từ `ic_launcher_foreground.png`, không phải ảnh chụp launcher thực tế)**:

<p align="center">
  <img src="docs/assets/ehutech-pro-1.0-adaptive-icon.png" alt="Minh họa mô phỏng biểu tượng thích ứng eHutech Pro 1.0 trên 3 mặt nạ Android: Tròn, Squircle và Bo góc với 0 pixel bị cắt" width="680" />
</p>

---

## Tuyên bố độc lập & Miễn trừ trách nhiệm
- **Không chính thức**: `eHutech Pro` là ứng dụng tiện ích cá nhân do **Hira Takahashi** phát triển (`© 2026 Hira Takahashi`), **không liên kết, không đại diện và không được bảo trợ** bởi Trường Đại học Công nghệ TP.HCM (HUTECH).
- **Nguồn chính thức**: Cổng thông tin chính thức của HUTECH là nguồn có giá trị pháp lý cuối cùng đối với thời khóa biểu, điểm số, học phí và thông báo. Dữ liệu hiển thị trong ứng dụng có thể trễ, sai lệch hoặc tạm gián đoạn; phần mềm được cung cấp theo nguyên trạng (*as-is*), không bảo đảm. Người dùng tự đối chiếu nguồn chính thức và tự chịu trách nhiệm trong phạm vi pháp luật hiện hành.
- **Quyền sở hữu biểu trưng**: Tên gọi `"HUTECH"`, biểu trưng và khẩu hiệu `"Tri thức - Đạo đức - Sáng tạo"` thuộc quyền sở hữu riêng của Trường Đại học Công nghệ TP.HCM (HUTECH), **không thuộc phạm vi giấy phép MIT**.

## Tính năng hiện có
- **Trang chủ Light gọn nhẹ (bo góc chọn lọc `HutechRadius`)**: đếm ngược tiết học kế tiếp, lịch thi 14 ngày, GPA tích lũy và lối tắt 1 chạm tới các cổng HUTECH (tách riêng **LMS** và **Thư viện**, ưu tiên mở app đã cài trước khi mở trình duyệt mặc định).
- **Thẻ Sinh viên & QR chuẩn ISO**: tạo mã QR MSSV ngoại tuyến bằng `ZXing Core`, tự tăng độ sáng màn hình khi quét cổng Thư viện.
- **Thời khóa biểu & Lịch thi**: xem theo tuần/học kỳ, xuất lịch `.ics`.
- **GPA & Bảng điểm**: tính điểm hệ 4/10, mô phỏng What-If, xuất bảng điểm `.csv`.
- **Điểm danh & Học phần**: quét QR hoặc nhập mã 4 số, popup xác nhận điểm danh thành công kèm chuyển thẳng sang bảng số buổi đã điểm danh của môn học, chọn cơ sở và xem danh sách lớp.
- **Tiện ích & Thông báo tùy chọn**: nhắc lịch học/thi, bản tin sáng, quản lý minh chứng SV5T cục bộ, mục **Giới thiệu, Giấy phép & Quyền riêng tư** đọc toàn văn MIT và ghi nhận bên thứ ba ngoại tuyến.

## Quyền riêng tư & Xử lý dữ liệu (theo mã nguồn thực tế)
- **Hồ sơ tài khoản (`accounts_enc`)**: Lần ghi hồ sơ mới bắt buộc mã hóa bằng **Android Keystore / AES-256-GCM** (*fail-closed*, không ghi Base64 fallback); dữ liệu Base64 cũ (nếu có) chỉ được nâng cấp khi mã hóa và ghi thành công, nếu thất bại bản cũ vẫn được giữ và khóa thao tác ghi để tránh mất dữ liệu.
- **Tên tài khoản đang dùng & cache cục bộ**: cache thời khóa biểu/lịch thi/điểm số (`cache_data_*`) mới ghi cũng được mã hóa bằng **Android Keystore / AES-256-GCM** (`cache:v1:`); tên tài khoản đang dùng (`active_username`), ghi chú học tập và minh chứng SV5T lưu riêng trong bộ nhớ ứng dụng.
- **Kết nối mạng**: ứng dụng kết nối trực tiếp tới các cổng/API HUTECH khi bạn sử dụng, mở liên kết cổng web bằng trình duyệt mặc định, tự động kiểm tra thông báo công khai từ cổng HUTECH ở nền qua `ReminderReceiver` **nếu bạn bật tùy chọn thông báo tin mới**, và tự động kiểm tra bản phát hành mới trên GitHub Releases khi mở app (tối đa 1 lần mỗi 6 giờ, hoặc khi bạn bấm kiểm tra thủ công; luôn xác minh đúng gói `vn.ehutech.pro`, chứng chỉ ký và `versionCode` tăng nghiêm ngặt trước khi mở trình cài đặt); **không có máy chủ trung gian hay telemetry bên thứ ba**.

## Cài đặt & Nâng cấp
1. Tải tệp `eHutech-Pro-1.0.5-release.apk` từ mục [GitHub Releases](https://github.com/tranbinhdes/e-hutech-android/releases/latest).
2. Cài trực tiếp đè lên bản cũ (cùng `applicationId = vn.ehutech.pro`, cùng chứng chỉ ký và `versionCode = 282` tăng đơn điệu nên giữ nguyên dữ liệu cục bộ).
3. *Lưu ý nâng cấp*: Các bản `v2.7.6` cũ so sánh theo chuỗi phiên bản (`1.0 < 2.7.6`) nên sẽ không tự báo cập nhật lên `v1.0`; hãy tải và cài thủ công 1 lần từ trang Releases. Từ `v1.0 (build 277)` trở đi, trình kiểm tra cập nhật ưu tiên so sánh theo `versionCode` tăng đơn điệu.

## Bản quyền & Giấy phép
- Mã nguồn phần mềm `eHutech Pro`: **MIT License** (`SPDX: MIT`), `Copyright (c) 2026 Hira Takahashi` — xem toàn văn tại [LICENSE](LICENSE).
- Thư viện bên thứ ba (`AndroidX`, `Jetpack Compose`, `Material 3`, `Kotlin/Coroutines`, `ZXing Core 3.5.3` — Apache-2.0) và quyền sở hữu trí tuệ của HUTECH: xem chi tiết tại [NOTICE](NOTICE) và toàn văn giấy phép Apache 2.0 tại [APACHE-2.0.txt](APACHE-2.0.txt) (cả 3 tài liệu đều được nhúng ngoại tuyến trong APK).
