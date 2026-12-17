# PlayMusic

Ứng dụng Android nghe nhạc cá nhân: phát nhạc có sẵn trên máy, tìm và nghe thử bài trên YouTube, tải âm thanh về nghe offline.

## Tính năng
- Thư viện nhạc trên máy, tab "Đã tải" cho bài lấy từ YouTube (lưu ở `Music/PlayMusic`)
- Playlist riêng (tạo, đổi tên, xóa, thêm/bớt bài); mở lại app nối tiếp bài và vị trí đang nghe
- Phát theo thứ tự hoặc ngẫu nhiên, lặp danh sách/một bài, hàng đợi
- Hẹn giờ tắt nhạc (theo phút hoặc sau bài hiện tại)
- Nghe nền, điều khiển từ thông báo; tự tạm dừng khi có cuộc gọi và phát lại khi hết cuộc gọi
- Tìm kiếm YouTube hoặc dán link; nghe thử và tải về (yt-dlp, có nút cập nhật trong app)
- Tự kiểm tra và cài bản mới từ [Releases](../../releases)

## Cài đặt
Tải `PlayMusic.apk` ở mục Releases rồi cài. Các bản sau cài đè trực tiếp từ trong app (Cài đặt, Kiểm tra cập nhật).

## Build
Mỗi lần push lên `main`, GitHub Actions build APK và tạo Release mới (`v1.0.N`). Tự build: `gradle :app:assembleRelease`.

## Lưu ý
Dự án dùng cá nhân. Tải âm thanh từ YouTube trái điều khoản của YouTube; người dùng tự chịu trách nhiệm. Không đưa nhạc hay nội dung tải về vào repo.
