# J2ME MicroEmulator Launcher

[English](README.md) | [Tiếng Việt](README_VI.md)

## Giới Thiệu

J2ME MicroEmulator Launcher là ứng dụng desktop mạnh mẽ cho phép chạy và quản lý nhiều instance ứng dụng J2ME (Java 2 Micro Edition) sử dụng MicroEmulator. Được xây dựng với caching bytecode tiên tiến và quản lý bộ nhớ tối ưu để khởi động nhanh và hoạt động mượt mà.

## Tính Năng

### 📱 Quản Lý Ứng Dụng
- Cài đặt thông minh với tự động trích xuất metadata từ JAR/JAD manifests
- Sao chép file để tránh mất dữ liệu
- Cache icon để hiển thị tức thì

### 📚 Thư viện: game và profile
- Thêm game (.jar/.jad) bằng **+ Thêm game** hoặc kéo thả file vào cửa sổ
- **Profile** là một cách chạy game đã lưu: emulator, kích thước màn hình, tốc độ, full display mode, proxy.
  Mỗi profile có dữ liệu lưu (RMS) riêng nên các tài khoản không lẫn nhau
- Double-click profile để chạy; **Chạy N clone…** tạo nhiều profile đánh số một lần

### 🖥️ Workspace
- Mỗi profile đang chạy có một thẻ: đang khởi động, đang chạy, hoặc lỗi kèm lý do và nút **↻ Thử lại**
- Trên từng thẻ: tốc độ, đồng bộ input (⇄), chụp màn hình, bắt gói tin, khởi động lại, dừng
- **■ Dừng hết**, tỉ lệ hiển thị, và popup Hiệu năng (FPS vẽ tối đa, ngừng vẽ khi không thao tác)

### 🌐 Mạng
- Ghi log mọi kết nối kèm game · profile, địa chỉ thực tế, proxy và lỗi
- Luật chuyển hướng với host dạng `*`, cho mọi game, một game hoặc một profile, theo thứ tự
- Proxy SOCKS5 / HTTP cho từng profile, có username/password và nút **Kiểm tra**
- Bắt gói tin theo instance, xem dạng hex. Xem [docs/NETWORK.md](docs/NETWORK.md)

### 🔌 Plugin và script console
- Gắn plugin JAR vào game: **entry** để chạy lên instance và class **@Hook** để can thiệp method của game,
  có thể giới hạn cho vài profile
- Plugin tự nạp lại khi bạn build lại JAR
- Nếu chạy bằng JDK: có script console để chạy đoạn Java trong instance
- Xem [docs/INJECTION.md](docs/INJECTION.md) và [docs/HOOKING.md](docs/HOOKING.md)

### 🤖 Tích Hợp AI (MCP)
- MCP server nhúng sẵn cho phép AI client (vd. Claude Code) khám phá và viết script cho game đang chạy
- Chụp màn hình, gửi phím/chạm, bắt gói tin, và (khi có JDK) biên dịch & chạy Java trong instance
- Tắt mặc định, chỉ nghe trên localhost, yêu cầu token
- Xem [docs/MCP.md](docs/MCP.md) để biết cách cài đặt và danh sách tool

### ⚡ Hiệu Năng
- Caching bytecode để khởi động nhanh
- Quản lý bộ nhớ thông minh với cleanup đầy đủ
- Hỗ trợ đa nền tảng (Windows, macOS, Linux)

## Yêu Cầu

- Java 8 trở lên (dùng JDK thay vì JRE để có script console và MCP `run_script`)
- File MicroEmulator JAR ([Tải về](https://sourceforge.net/projects/microemulator/files/microemulator/2.0.4/))
- File ứng dụng J2ME (.jar hoặc .jad)

## Cài Đặt

### Từ Release
1. Tải file JAR mới nhất từ [Releases](https://github.com/kitakeyos-dev/j2me-microemulator-launcher/releases)
2. Chạy: `java -jar j2me-microemulator-launcher.jar`

### Từ Source
```bash
git clone https://github.com/kitakeyos-dev/j2me-microemulator-launcher.git
cd j2me-microemulator-launcher
mvn package
java -jar target/j2me-microemulator-launcher-*-jar-with-dependencies.jar
```

## Hướng Dẫn Sử Dụng

Cửa sổ gồm **Thư viện** bên trái; bên phải là **Workspace** (các instance đang chạy) và
các tab công cụ (Network, Dev, MCP log, Hệ thống).

1. **Thêm game**: **+ Thêm game**, hoặc kéo thả file .jar/.jad vào cửa sổ. Profile đầu tiên được tạo sẵn.
2. **Chạy**: double-click profile (hoặc chọn rồi nhấn Enter / **▶ Chạy**). Profile đang chạy được đánh dấu
   trong thư viện; chạy lại profile đó sẽ đưa thẻ của nó lên trước.
3. **Thêm profile**: chuột phải game ▸ **Tạo profile…** hoặc **Chạy N clone…** (kèm danh sách proxy,
   mỗi clone một proxy). Chuột phải profile để **Sửa…**, **Nhân bản**, **Xoá**.
4. **Emulator**: `microemulator.jar` đi kèm được cấu hình tự động; thêm emulator khác trong
   **Cài đặt ▸ Giả lập** rồi chọn cho từng profile.
5. **Mạng**: Tab Network để xem kết nối, gói tin và luật chuyển hướng; proxy đặt theo từng profile.

## Thư Mục Dữ Liệu

```
./data/
├── j2me_launcher.properties    # Cài đặt
├── j2me_apps.properties        # Danh sách game
├── emulators.properties        # Emulators
├── profiles.json               # Profile (mật khẩu proxy lưu dạng văn bản thường)
├── plugins.json                # Plugin gắn với game
├── network_rules.properties    # Luật chuyển hướng
├── apps/                       # Bản sao file JAR/JAD
├── icons/                      # Icon game
├── rms/<profile id>/           # Dữ liệu lưu của từng profile
├── screenshots/                # Ảnh chụp màn hình
└── emulators/                  # Bản sao emulator JAR
```

## Giấy Phép

MIT License - xem file [LICENSE](LICENSE).

## Lời Cảm Ơn

- Xây dựng bằng Java Swing cho GUI
- Sử dụng MicroEmulator cho J2ME emulation
- Lấy cảm hứng từ nhu cầu hồi sinh các ứng dụng Java mobile cũ