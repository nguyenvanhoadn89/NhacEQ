# Play Youtube EQ

App Android nghe nhạc và xem video YouTube, có bộ chỉnh âm (EQ) 10 băng. Chạy được từ **Android 6.0**.

<img src="docs/eq.png" alt="Màn hình chỉnh âm" width="300">

## Cài đặt

1. Tải tệp APK mới nhất ở trang [Releases](https://github.com/nguyenvanhoadn89/NhacEQ/releases/latest).
2. Mở tệp trên điện thoại và cho phép cài từ "Nguồn không xác định".

Bản 1.5 trở về trước ký bằng khoá khác nên phải gỡ ra trước khi cài. Từ bản 1.6, app tự báo khi có bản mới, và
có thể kiểm tra trong **Cài đặt > Kiểm tra cập nhật**.

## Tính năng

**Nghe và xem**

- Gợi ý theo các bài nghe gần đây, tìm bài hát hoặc video
- Bấm một bài ở Trang chủ hoặc kết quả tìm kiếm: tự phát tiếp các bài liên quan theo danh sách Mix của YouTube
- Thịnh hành: Top 100 Việt Nam và thế giới của YouTube Music
- Hai chế độ: chỉ nghe nhạc, hoặc xem video 240p – 720p. Ở chế độ video, bấm vào bài là mở toàn màn hình
- Khi toàn màn hình: chạm để hiện thanh công cụ, vuốt lên để xem video gợi ý, vuốt xuống để ẩn
- Phát nền khi bấm Home hoặc tắt màn hình, điều khiển từ thông báo, màn hình khoá và tai nghe
- Hàng đợi, phát ngẫu nhiên, lặp lại, yêu thích, nghe gần đây
- Đăng nhập Google để nghe playlist và video đã thích

**Âm thanh**

- EQ 10 băng (31 Hz – 16 kHz, ±12 dB) với 12 mẫu có sẵn
- Tăng bass, chỉnh treble (±12 dB), âm lượng trước EQ, mở rộng stereo
- Tự giới hạn đỉnh để tránh vỡ tiếng khi tăng mạnh

**Tải nhạc**

- Lưu dạng MP3 192 kbps (mặc định) hoặc M4A, tự chọn thư mục lưu
- Chỉ nên tải nội dung bạn có quyền dùng

**Trên máy đã root**

- Tự chỉnh giờ hệ thống theo giờ mạng khi mở app
- Cài thẳng bản cập nhật, không cần bấm xác nhận

Máy chưa root vẫn dùng được: app hướng dẫn chỉnh giờ bằng tay và cài bản mới qua trình cài đặt của Android.
## Đăng nhập Google khi tự build

Bản APK ở trang Releases đã có sẵn phần này. Nếu tự build, cần tạo mã OAuth riêng (miễn phí):

1. Vào https://console.cloud.google.com, tạo một dự án mới.
2. **APIs & Services > Library**: tìm và bật **YouTube Data API v3**.
3. **Google Auth Platform** (OAuth consent screen): chọn loại **External**, điền tên app và email. Ở mục
   **Audience**, bấm **Publish app**. Nếu để trạng thái Testing, cứ 7 ngày phải đăng nhập lại.
4. **Clients > Create client**: chọn loại **TVs and Limited Input devices**.
5. Tạo tệp `oauth.properties` ở thư mục gốc rồi build lại:

       clientId=...
       clientSecret=...

Khi đăng nhập, Google có thể cảnh báo app chưa được xác minh. Nếu dùng mã của chính bạn thì có thể bấm
**Advanced** để tiếp tục. App chỉ xin quyền xem (`youtube.readonly`). API không cho đọc lịch sử xem hay danh
sách gợi ý cá nhân.

## Build

Cần JDK 17 và Android SDK 36 (đường dẫn SDK đặt trong `local.properties`).

    $env:JAVA_HOME = (Get-ChildItem "$env:LOCALAPPDATA\Android\jdk")[0].FullName
    .\gradlew.bat assembleRelease            # APK ở app/build/outputs/apk/release
    .\gradlew.bat testDebugUnitTest          # test không cần mạng
    .\gradlew.bat testDebugUnitTest -Plive   # thêm test gọi YouTube thật

## Phát hành bản cập nhật

1. Tăng `versionCode` và `versionName` trong `app/build.gradle`.
2. `.\tools\build.ps1 testDebugUnitTest assembleRelease` để test và tạo APK ở thư mục gốc.
3. Commit và push. Chạy `.\tools\check-secrets.ps1` trước khi commit.
4. `.\tools\release.ps1 -NotesFile ghi-chu.txt` để đăng APK lên GitHub Releases.

App kiểm tra bản mới mỗi khi mở, theo kho ghi trong `update.properties`. Bản mới phải ký cùng khoá với bản đang
cài, nên hãy sao lưu `keystore.properties` và tệp `.jks`. Hai tệp này cùng `oauth.properties` không được đưa lên
GitHub.
## Khi app không tìm hoặc không phát được nhạc nữa

YouTube thay đổi thường xuyên. Nâng phiên bản `NewPipeExtractor` trong `app/build.gradle` lên bản mới
nhất tại https://github.com/TeamNewPipe/NewPipeExtractor/releases rồi build lại.

## Cấu trúc

| Tệp | Vai trò |
| --- | --- |
| `yt/Youtube.java` | Tìm kiếm, lấy địa chỉ luồng âm thanh |
| `download/` | Tải nhạc, chuyển sang MP3, lưu tệp |
| `update/` | Tìm, tải và cài bản mới từ GitHub |
| `root/` | Chạy lệnh bằng quyền root |
| `time/` | Giờ mạng, chỉnh giờ hệ thống, HTTPS khi giờ máy sai |
| `yt/GoogleAccount.java` | Đăng nhập Google, đọc playlist |
| `yt/YoutubeDataSource.java` | Tải nhạc theo khúc 1 MB (tải cả tệp sẽ bị YouTube bóp băng thông) |
| `eq/EqEngine.java` | Thuật toán EQ |
| `eq/EqAudioProcessor.java` | Gắn EQ vào ExoPlayer |
| `PlayerService.java` | Phát nền |

## Lưu ý

App không dùng API chính thức của YouTube nên không phù hợp với Điều khoản dịch vụ của YouTube và không đưa
lên Google Play được. NewPipeExtractor dùng giấy phép GPLv3 (jump3r dùng LGPL): nếu phân phối app, phải kèm mã nguồn.

## Tác giả

Mr Hòa – nguyenvanhoa.dn89@gmail.com
