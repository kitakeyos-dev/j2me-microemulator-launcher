# J2ME MicroEmulator Launcher

[English](README.md) | [Tiếng Việt](README_VI.md)

## Giới Thiệu

J2ME MicroEmulator Launcher là ứng dụng desktop mạnh mẽ cho phép chạy và quản lý nhiều instance ứng dụng J2ME (Java 2 Micro Edition) sử dụng MicroEmulator. Được xây dựng với caching bytecode tiên tiến và quản lý bộ nhớ tối ưu để khởi động nhanh và hoạt động mượt mà.

## Tính Năng

### 📱 Quản Lý Ứng Dụng
- Cài đặt thông minh với tự động trích xuất metadata từ JAR/JAD manifests
- Sao chép file để tránh mất dữ liệu
- Cache icon để hiển thị tức thì

### 🖥️ Hỗ Trợ Đa Instance
- Chạy không giới hạn số lượng emulator instances cùng lúc
- Tùy chỉnh kích thước màn hình (rộng 128-800px, cao 128-1000px)
- Đồng bộ input có chọn lọc giữa các instance với hỗ trợ kéo thả
- Điều khiển từng instance riêng lẻ

### ⚙️ Quản Lý Emulator
- Cài đặt và quản lý nhiều emulator JAR
- Cấu hình kích thước màn hình mặc định cho từng emulator
- Chọn emulator từ dropdown khi tạo instances
- Tự động tạo emulator mặc định từ `microemulator.jar`

### 🌐 Network Monitor
- **Ghi Log Kết Nối**: Theo dõi tất cả kết nối socket với timestamp
- **Chuyển Hướng Host/Port**: Chuyển hướng kết nối từ host:port này sang host:port khác
- **Hỗ Trợ Proxy**: SOCKS và HTTP proxy với xác thực (username/password)
- **Lọc Theo Instance**: Áp dụng rules cho tất cả instances hoặc instance cụ thể
- **Tự Động Lưu**: Rules được tự động lưu và load

### 🔌 Java Injection
- Nạp file JAR bên ngoài để thực thi code lên các instance đang chạy
- Truy cập trực tiếp MIDlet classes qua classloader chain tùy chỉnh
- Hệ thống logging tích hợp với output real-time
- Hỗ trợ hot-reload cho phát triển nhanh
- Xem [docs/INJECTION.md](docs/INJECTION.md) để biết thêm chi tiết

### 🤖 Tích Hợp AI (MCP)
- MCP server nhúng sẵn cho phép AI client (vd. Claude Code) khám phá và viết script cho game đang chạy
- Biên dịch & chạy Java trong instance, chụp màn hình, gửi phím/chạm, bắt gói tin
- Tắt mặc định, chỉ nghe trên localhost, yêu cầu token
- Xem [docs/MCP.md](docs/MCP.md) để biết cách cài đặt và danh sách tool

### ⚡ Hiệu Năng
- Caching bytecode để khởi động nhanh
- Quản lý bộ nhớ thông minh với cleanup đầy đủ
- Hỗ trợ đa nền tảng (Windows, macOS, Linux)

## Yêu Cầu

- Java Runtime Environment (JRE) 8 trở lên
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

### Thiết Lập Lần Đầu
1. Vào tab **Emulators**
2. Emulator mặc định `microemulator.jar` đã được tự động cấu hình
3. Để thêm emulator khác, nhập tên, chọn file JAR, và click **Add Emulator**

### Quản Lý Ứng Dụng
1. Vào tab **Applications**
2. Click **Add Application** để cài file .jar hoặc .jad
3. Ứng dụng được tự động lưu và còn lại sau khi khởi động lại

### Chạy Instances
1. Vào tab **Instances**
2. Chọn ứng dụng và emulator từ dropdown
3. Đặt số lượng instances và kích thước màn hình (tự động từ emulator defaults)
4. Click **Create & Run**

### Network Monitor
1. Click nút **Network Monitor** trong tab Instances
2. **Connection Logs**: Xem tất cả kết nối
3. **Redirection Rules**: Thêm rules chuyển hướng host:port
4. **Proxy Rules**: Cấu hình SOCKS/HTTP proxy với xác thực tùy chọn
5. Rules được tự động lưu và load khi khởi động

## Thư Mục Dữ Liệu

```
./data/
├── j2me_launcher.properties    # Cấu hình chính
├── j2me_apps.properties        # Danh sách ứng dụng
├── emulators.properties        # Cấu hình emulators
├── network_rules.properties    # Rules redirection/proxy
├── apps/                       # Files JAR/JAD đã sao chép
├── icons/                      # Icons ứng dụng
└── rms/                        # Dữ liệu theo instance
```

## Giấy Phép

MIT License - xem file [LICENSE](LICENSE).

## Lời Cảm Ơn

- Xây dựng bằng Java Swing cho GUI
- Sử dụng MicroEmulator cho J2ME emulation
- Lấy cảm hứng từ nhu cầu hồi sinh các ứng dụng Java mobile cũ