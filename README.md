# Nhạc Youtube EQ

App nghe nhạc từ YouTube cho Android 6.0 trở lên, có bộ chỉnh âm (EQ) 10 băng.

## Cài đặt

Chép `NhacYoutubeEQ-1.6.apk` vào điện thoại, mở tệp và cho phép cài từ "Nguồn không xác định".

## Tính năng

- Trang chủ gợi ý theo các bài nghe gần đây, tải thêm khi cuộn
- Tab Thịnh hành: Top 100 Việt Nam và thế giới của YouTube Music
- Tìm bài hát (YouTube Music) hoặc video
- Tải nhạc về máy dạng MP3 (mặc định) hoặc M4A, tự chọn thư mục lưu. Chỉ nên tải nội dung bạn có quyền dùng
- Hai chế độ: chỉ nghe nhạc, hoặc xem video (240p – 720p). Khi toàn màn hình, chạm để hiện thanh công cụ,
  vuốt lên để xem thêm video gợi ý, vuốt xuống để ẩn
- Đăng nhập Google để nghe playlist và video đã thích
- Phát nền khi bấm Home hoặc tắt màn hình, điều khiển từ thông báo, màn hình khoá và tai nghe
- Tự so giờ máy với giờ mạng khi mở app: máy đã root thì chỉnh luôn giờ hệ thống, chưa root thì mở trang
  cài đặt giờ; app vẫn chạy được khi giờ máy sai
- Tự báo và cài bản mới từ GitHub Releases: máy đã root cài thẳng, máy thường phải bấm xác nhận
- Hàng đợi, phát ngẫu nhiên, lặp lại, yêu thích, nghe gần đây
- EQ 10 băng (31 Hz – 16 kHz, ±12 dB), 12 mẫu có sẵn, tăng bass, âm lượng trước EQ, mở rộng stereo
- Bộ giới hạn đỉnh tự động để tránh vỡ tiếng khi tăng mạnh

## Đăng nhập Google

Cần tạo mã OAuth riêng, làm một lần và miễn phí:

1. Vào https://console.cloud.google.com, tạo một dự án mới.
2. **APIs & Services > Library**: tìm và bật **YouTube Data API v3**.
3. **Google Auth Platform** (OAuth consent screen): chọn loại **External**, điền tên app và email. Ở mục
   **Audience**, bấm **Publish app**. Nếu để trạng thái Testing, cứ 7 ngày phải đăng nhập lại.
4. **Clients > Create client**: chọn loại **TVs and Limited Input devices**.
5. Chép Client ID và Client secret vào `oauth.properties` ở thư mục gốc, rồi build lại.

Khi đăng nhập, Google có thể cảnh báo app chưa được xác minh. Đây là app của chính bạn nên có thể bấm
**Advanced** để tiếp tục. App chỉ xin quyền xem (`youtube.readonly`). API không cho đọc lịch sử xem hay danh
sách gợi ý cá nhân.

## Build

Cần JDK 17 và Android SDK 36 (đường dẫn SDK đặt trong `local.properties`).

    $env:JAVA_HOME = (Get-ChildItem "$env:LOCALAPPDATA\Android\jdk")[0].FullName
    .\gradlew.bat assembleRelease            # APK ở app/build/outputs/apk/release
    .\gradlew.bat testDebugUnitTest          # test không cần mạng
    .\gradlew.bat testDebugUnitTest -Plive   # thêm test gọi YouTube thật

## Phát hành bản cập nhật

Làm một lần: tạo kho **công khai** trên GitHub, ghi `repo=tài-khoản/tên-kho` vào `update.properties`.

Mỗi lần phát hành:

1. Tăng `versionCode` và `versionName` trong `app/build.gradle`, chạy `.\gradlew.bat assembleRelease`.
2. Trên GitHub chọn **Releases > Draft a new release**, đặt tag trùng `versionName` (ví dụ `v1.7`), kéo tệp
   APK vào, ghi nội dung thay đổi rồi bấm **Publish release**. Không chọn "pre-release".

App kiểm tra mỗi khi mở. Bản mới phải ký cùng khoá với bản đang cài, nên hãy sao lưu `keystore.properties` và
`nhac-youtube-eq-upload.jks`. Hai tệp này cùng `oauth.properties` không được đưa lên GitHub.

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