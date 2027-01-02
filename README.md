# Kỳ Kỳ (trước là PlayMusic)

Nghe nhạc trên máy và YouTube, hát karaoke, đọc và nghe truyện trong một app Android. Không quảng cáo, không tài khoản, dữ liệu lưu trên máy.

## Tính năng
**Giao diện** (tím hiện đại, sáng/tối): Trang chủ, Thư viện, YouTube, Cài đặt; trình phát với đĩa than xoay và cần đọc.

**Trang chủ điện thoại**: nửa trên là thứ đang nghe (đĩa than hoặc bìa truyện), nửa dưới là bốn dải Nghe nhạc, YouTube, Karaoke, Truyện. Bản TV giữ cột chọn mục như cũ và chưa có Truyện.

**Truyện**
- Tủ truyện: thêm file TXT, EPUB, PDF, MOBI, AZW3, dán chữ, hoặc tải từ Kho trên Drive
- Đọc to bằng giọng của máy hoặc giọng Piper chạy ngay trên máy; đọc tiếp khi tắt màn hình, nút điều khiển trên màn hình khoá
- Nhạc nền nhỏ dưới giọng đọc (mặc định tắt); nhạc và truyện tự nhường nhau; hẹn giờ và tìm kiếm chung
- Khôi phục được file sao lưu `.dtbak` của app Đọc truyện cũ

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

## Phần Truyện lấy từ kho app-doc-truyen
Trang đọc truyện là `index.html` của kho `app-doc-truyen`, ghép thêm `truyen-web/` (cầu nối, giao diện) rồi chạy trong WebView. Trang gốc đổi thì ghép lại và thử:
```
node truyen-web/dong-bo.mjs ../app-doc-truyen
node truyen-web/thu.mjs
```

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
- Karaoke: bài có nguồn YouTube thì video chạy làm nền sau lời (chỉ hình, không tiếng), bật/tắt ngay trên màn hình hát.
- Nhớ tạm nhạc YouTube, chuyển bài mượt, cân bằng âm lượng, tốc độ phát.
- Video thu nhỏ ngoài app, Android Auto.
- Android TV và box: giao diện ngang, điều khiển hoàn toàn bằng remote. App tự nhận TV; box không tự nhận thì bật ở Cài đặt → Giao diện → Giao diện cho TV.
- Máy tính Windows: nghe nhạc trên máy và YouTube, xem video, karaoke toàn màn hình, tách beat bằng AI, thu âm. Mã nằm ở `desktop/`, dùng chung phần tìm YouTube, lời, tách giọng và phong cách với bản điện thoại.
