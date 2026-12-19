# Thiết kế: PlayMusic (app Android nghe nhạc offline + YouTube)

## Mục đích
App nghe nhạc cá nhân trên Android: phát file nhạc có sẵn trên máy, tìm/dán link YouTube để tải âm thanh về máy rồi nghe offline như các bài khác. Chỉ dùng cá nhân, không lên Google Play. Repo GitHub công khai, build APK qua GitHub Actions.

## Mục tiêu
- Quét và phát nhạc trên máy (MP3, FLAC, M4A...), đọc tên bài, ca sĩ, ảnh bìa.
- Tìm kiếm YouTube theo từ khóa hoặc dán link; "Nghe thử" (stream, không lưu) và "Tải về" (lưu M4A/MP3 vào thư mục nhạc của app).
- Nghe nền khi tắt màn hình; điều khiển từ thanh thông báo và màn hình khóa.
- Hàng đợi, phát ngẫu nhiên hoặc theo thứ tự, lặp danh sách/một bài.
- Hẹn giờ tắt nhạc (15/30/45/60/90 phút hoặc sau khi hết bài hiện tại).
- Tự tạm dừng khi có cuộc gọi và phát lại khi cuộc gọi kết thúc (audio focus của ExoPlayer).
- Tự cập nhật từ GitHub Releases: app kiểm tra bản mới khi mở, tải APK và mở trình cài đặt.
- Logo và icon theo ảnh người dùng gửi.
- Nút "Cập nhật yt-dlp" trong app để tự sửa khi YouTube đổi.

## Không làm (non-goals)
- Không iOS, không bản máy tính, không đưa lên Google Play.
- Không đăng nhập tài khoản YouTube, không đồng bộ đám mây.
- Không tải video (chỉ âm thanh).

## Điều không được xảy ra (anti-goals)
- Nhạc dừng khi tắt màn hình hoặc chuyển app.
- Hỏng hẳn khi YouTube đổi mà không có cách cập nhật.

## Ràng buộc
- Tải từ YouTube trái điều khoản của YouTube; chấp nhận vì dùng cá nhân. Repo công khai chứa công cụ tải có thể bị gỡ theo yêu cầu bản quyền: không đưa file nhạc hay nội dung YouTube vào repo.
- Cần quyền đọc âm thanh, thông báo, chạy dịch vụ nền.

## Các cách đã cân nhắc
1. Kotlin + youtubedl-android + Media3 (ĐƯỢC CHỌN): nghe nền chuẩn, cập nhật yt-dlp trong app; APK nặng thêm ~30-50 MB.
2. Kotlin + NewPipeExtractor: nhẹ hơn nhưng phải build lại app mỗi khi YouTube đổi.
3. React + Capacitor + plugin tự viết: giữ cách làm cũ nhưng nghe nền vẫn phải viết Kotlin, dễ lỗi.

## Lựa chọn của người dùng
Chỉ Android; cách 1; tạo repo GitHub công khai.

## Các quyết định của mình (người dùng chưa duyệt từng cái)
- Ngôn ngữ/giao diện: Kotlin + Jetpack Compose, giao diện tiếng Việt, nền tối.
- Phát nhạc: Media3 (ExoPlayer + MediaSessionService).
- Danh sách nhạc trên máy: MediaStore; nhạc tải về lưu trong thư mục Music/NhacOfflineYouTube để tự vào thư viện.
- Playlist riêng và nhớ bài đang nghe lần trước: làm ở bản 1.0.5, lưu bằng SharedPreferences (JSON), không dùng Room. Chỉ lưu bài trên máy; bài nghe thử YouTube không lưu vì link hết hạn.
- Tìm kiếm YouTube: lệnh tìm của yt-dlp, không cần khóa API.
- minSdk 24; build APK bản debug-ký-sẵn bằng GitHub Actions, tải về từ mục Releases.

## Giao diện (ba màn hình chính)
- Thư viện: tab "Bài hát", "Playlist", "Đã tải".
- Tìm YouTube: ô tìm/dán link, kết quả có nút Nghe thử và Tải về, thanh tiến độ tải.
- Đang phát: ảnh bìa, tua, trộn/lặp, hàng đợi; thanh phát nhỏ ở dưới mọi màn hình.
- Cài đặt: định dạng tải (M4A mặc định), thư mục lưu, nút cập nhật yt-dlp.

## Để người làm tự quyết
Tên hiển thị app, biểu tượng, chi tiết bố cục.

## Cập nhật sau khi người dùng duyệt (ngày 2026-12-17)
- Repo: https://github.com/truongnhatdangkhoa-ai/playmusic
- Mỗi lần push lên main, GitHub Actions build APK, đặt số bản theo số lần chạy (1.0.N) và tạo Release v1.0.N. App so số N với bản đang cài để biết có bản mới.
- APK ký bằng khóa cố định `keystore/playmusic.jks` đặt trong repo (mật khẩu nằm trong `app/build.gradle.kts`), để bản mới cài đè lên bản cũ. Chấp nhận vì app dùng cá nhân; ai có khóa cũng ký được APK cùng chữ ký, nhưng app chỉ lấy bản từ Releases của repo này.
- Android không cho app tự cài ngầm: khi có bản mới, người dùng bấm "Cập nhật" rồi xác nhận cài trong hộp thoại của hệ thống (lần đầu cần bật "cho phép cài từ nguồn này").
- Nghe nền dùng ExoPlayer trong MediaSessionService, phát tiếp khi tắt màn hình, tự dừng/phát lại theo cuộc gọi.

## Thiết kế lại PlayMusic (2026-12-19)
Người dùng duyệt kế hoạch 5 giai đoạn, làm một lượt rồi tự phát hành. Quyết định: logo mới hài hòa (đĩa than tím, nút phát), giữ đĩa than xoay (thêm cần đọc), lời bài hát từ LRCLIB.
- Bảng màu: nền #101014, bề mặt #1C1C25, thẻ #252532, chính #B66CFF, phụ #8C65FF; có giao diện sáng tương ứng.
- 4 tab: Trang chủ, Thư viện (Bài hát/Playlist/Đã tải/Yêu thích/Lịch sử), YouTube, Cài đặt (9 nhóm).
- Dữ liệu mới thêm khóa mới (play_counts, play_history, hidden_folders, min_dur_s, song_sort, eq_*, sleep_fade, audio_low), không đổi khóa cũ; lịch sử ban đầu lấy từ "recent".
- Không làm: crossfade, cân bằng âm lượng (cần 2 trình phát song song, rủi ro cho phát nền/thông báo), sửa metadata (Android hỏi quyền từng file).
