# Gộp nghe nhạc và đọc truyện thành app Kỳ Kỳ

**Muốn gì:** một app duy nhất cho nhạc, truyện, karaoke, YouTube. Giao diện theo mẫu 6 đã duyệt; có nhạc nền khi nghe truyện, mặc định tắt. Phần nhạc tên "Nghe nhạc", app tên "Kỳ Kỳ".

**Các cách đã cân nhắc**
1. Viết lại trình đọc bằng Compose: đồng nhất nhất, nhưng phải làm lại phần đọc EPUB, MOBI, PDF, tách âm Piper, lọc chữ, kho Drive.
2. (Chọn) Giữ trang đọc truyện, chạy trong một WebView sống suốt đời app, thay Capacitor bằng cầu nối nhỏ. Sửa ở kho truyện thì ghép lại là có.
3. Thêm Capacitor vào app nhạc: kéo theo Activity riêng, khó dùng chung thanh phát.

**Điểm chính**
- `truyen/Truyen.kt`: giữ WebView, trạng thái, quyền phát âm thanh. `TruyenBridge.kt`: giọng máy, giọng Piper, lưu file. `ReadingService.kt`: chạy nền, màn hình khoá. `AmbientMusic.kt`: nhạc nền.
- Chỉ một thứ phát chính: nhạc phát thì truyện dừng và ngược lại. Nhạc nền là trình phát riêng, không xin quyền âm thanh.
- Mã gói `com.playmusic.app`, khoá ký, tên file APK và thư mục Music/PlayMusic giữ nguyên để cài đè và tự cập nhật được.
- Dữ liệu app Đọc truyện cũ nằm trong app khác nên không tự chuyển: sao lưu ở app cũ, khôi phục ở app này. Giọng Piper phải tải lại.
- Không làm: Truyện trên TV, đổi bản PC.
