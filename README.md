# PlayMusic

Trình phát nhạc cá nhân cho Android: nhạc offline trên máy và YouTube. Không quảng cáo, không tài khoản, dữ liệu lưu trên máy.

## Tính năng
**Giao diện** (tím hiện đại, sáng/tối): Trang chủ, Thư viện, YouTube, Cài đặt; trình phát với đĩa than xoay và cần đọc.

**Nhạc trên máy**
- Thư viện 5 tab: Bài hát, Playlist, Đã tải, Yêu thích, Lịch sử; tìm kiếm, sắp xếp (tên, nghệ sĩ, thời lượng, mới thêm)
- Menu từng bài: phát tiếp theo, thêm vào hàng đợi, yêu thích, thêm vào playlist, xóa khỏi máy
- Playlist thông minh: Smart Mix, Nghe gần đây, Nghe nhiều nhất, Mới thêm
- Tìm kiếm toàn thư viện (bài, ca sĩ, album, thư mục, playlist)
- Quản lý thư mục (ẩn/hiện), bỏ qua bài ngắn, thống kê dung lượng
- Nhớ bài và vị trí đang nghe

**Trình phát**
- Phát nền, điều khiển từ thông báo, màn hình khóa và widget màn hình chính
- Tự dừng khi có cuộc gọi; ngẫu nhiên, lặp, hàng đợi
- Equalizer (kiểu âm có sẵn, chỉnh từng dải, tăng âm trầm)
- Lời bài hát đồng bộ (LRC) từ LRCLIB, chạm dòng để tua
- Hẹn giờ: theo phút, hết bài, sau N bài; giảm dần âm lượng
- Chế độ lái xe (nút lớn, màn hình luôn sáng)
- Karaoke: giảm giọng nhanh khi phát, hoặc tách giọng bằng AI (Spleeter của sherpa-onnx, chạy trên máy, mô hình ~35 MB tải ở lần đầu) để có beat sạch; lời chạy theo nhạc chữ lớn

**YouTube**
- Tìm kiếm, dán link, gợi ý từ khóa, lịch sử tìm
- Nghe thử, tải âm thanh (có tiến độ và nút hủy), xem video 360p–1080p, thu nhỏ video, tải video
- Gợi ý theo gu nghe, tự phát bài liên quan, Mix YouTube, danh sách theo tâm trạng

**Khác**: sao lưu/phục hồi ra file JSON; tự cập nhật từ [Releases](../../releases) (tải ngầm).

## Cài đặt
Điện thoại tải `PlayMusic.apk`, TV và box tải `PlayMusic-TV.apk` (chạy cả chip 32-bit và 64-bit, từ Android 7) ở mục Releases rồi cài. Máy tính Windows 10/11 (64-bit) tải `PlayMusic-Setup.msi`; Windows có thể cảnh báo vì bộ cài chưa có chữ ký số, bấm "Thông tin thêm" rồi "Vẫn chạy". Các bản sau cập nhật trong app (Cài đặt → Cập nhật ứng dụng).

## Mã nguồn
```
app/src/main/java/com/playmusic/app/
  MainActivity, PlayerVM, PlayerService (+SleepTimer), PlayerWidget, UpdateReceiver, PlayMusicApp
  models/            Song, YtItem, Playlist, ...
  data/local/        LocalLibrary, LibraryStore, Taste, MusicSaver, Backup
  data/repository/   NewPipeSource, YouTube (yt-dlp), YtDataSource, ChunkedDataSource, VideoDownloader, Updater, Lyrics
  player/            AudioFx (Equalizer)
  ui/theme|components|home|library|player|youtube|settings
```

## Build
Mỗi lần push lên `main`, GitHub Actions build APK và tạo Release (`v1.0.N`). Tự build: `gradle :app:assembleRelease`.

## Lưu ý
Dự án dùng cá nhân. Tải nội dung từ YouTube trái điều khoản của YouTube; người dùng tự chịu trách nhiệm. Khóa ký APK nằm trong repo để các bản cài đè được lên nhau.

## Mới (12/2026)
- Chống lỗi tự đóng: nhật ký lỗi và chế độ an toàn (vẫn tải được bản cập nhật). Mỗi bản được mở thử trên máy ảo (`ci/smoke.py`, `app/src/androidTest`) trước khi phát hành.
- Tách beat, tải nhạc, tải video chạy bằng dịch vụ nền có thông báo tiến độ.
- Karaoke: đổi tông, chỉnh lời sớm/trễ, thu âm ghép beat, lưu beat ra thư mục Nhạc.
- Nhớ tạm nhạc YouTube, chuyển bài mượt, cân bằng âm lượng, tốc độ phát.
- Video thu nhỏ ngoài app, Android Auto.
- Android TV và box: giao diện ngang, điều khiển hoàn toàn bằng remote. App tự nhận TV; box không tự nhận thì bật ở Cài đặt → Giao diện → Giao diện cho TV.
- Máy tính Windows: nghe nhạc trên máy và YouTube, xem video, karaoke toàn màn hình, tách beat bằng AI, thu âm. Mã nằm ở `desktop/`, dùng chung phần tìm YouTube, lời, tách giọng và phong cách với bản điện thoại.
