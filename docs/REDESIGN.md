# Kế hoạch redesign UX/UI

> Trạng thái: **đã triển khai** (cả 3 giai đoạn, làm thẳng trạng thái cuối, bỏ qua bản vá trên UI cũ).
> Cập nhật: 2026-12-14. Ghi chú lệch so với kế hoạch ở cuối mục 10.

## 1. Vấn đề gốc

UI hiện tại được dựng theo **kiến trúc code**, không theo **việc người dùng cần làm**: mỗi tab tương ứng một layer/service
(Applications, Emulators, Instances, Injection). Hệ quả: việc chính — "chạy game" — phải đi qua nhiều tab, còn các
thao tác ít dùng lại chiếm chỗ cố định.

Mục tiêu redesign:

- Chạy một game (hoặc nhiều clone) trong **1 cú click** từ thư viện.
- Dữ liệu save gắn với một **danh tính ổn định** do người dùng đặt tên, không phải số thứ tự ngẫu nhiên.
- Mỗi thông tin xuất hiện ở **một chỗ**, mỗi sự kiện phản hồi qua **một kênh**.

## 2. Lỗi thiết kế gây hại thật (ưu tiên cao)

| # | Vấn đề | Vị trí | Hậu quả |
|---|---|---|---|
| A1 | Đổi ngôn ngữ gọi `rebuildUI()` → `clearAllInstances()` | `SettingsDialog.show`, `MainApplication.rebuildUI` | Tắt toàn bộ game đang chạy không cảnh báo. Chuỗi `settings.restartRequired` có sẵn nhưng không dùng |
| A2 | RMS lưu tại `data/rms/<instanceId>`, ID tái cấp phát qua `InstanceIdPool` | `SystemCallHandler.initMEHomePath` | Không chọn được "chạy acc A"; slot save phụ thuộc ID được cấp; nhiều game dùng chung slot #1 |
| A3 | Instance khởi động lỗi vẫn nằm trong `InstanceManager`, ID không trả về pool | `InstancesPanel.runSingleInstance`, `EmulatorLauncher.startEmulatorInstance` | Rò rỉ instance, các ID sau bị lệch → lệch luôn save (A2) |
| A4 | Mỗi instance lỗi bật một modal | `InstancesPanel.runSingleInstance` | Tạo 10 instance lỗi = 10 hộp thoại |
| A5 | Không có trạng thái "đang khởi động" | `InstancesPanel.addEmulatorInstanceTab` chỉ gọi khi RUNNING | Màn hình trống cho tới khi chạy xong, không biết đang chạy hay đã chết |
| A6 | Stop All không xác nhận | `InstancesPanel.stopAllInstances` | Click nhầm mất toàn bộ phiên |
| A7 | Regenerate token lưu ngay, kể cả khi Cancel | `SettingsDialog.show` | Hành vi Cancel sai kỳ vọng |

## 3. Kiến trúc thông tin hiện tại

| Màn | Vấn đề |
|---|---|
| Tab **Applications** | Chỉ có Remove, không có **Run**. Muốn chạy phải sang tab Instances và chọn lại app từ combo |
| Tab **Emulators** | Cấu hình 1 lần nhưng chiếm tab chính. Form thêm emulator chiếm nửa trên màn hình. Hiển thị đường dẫn clone nội bộ |
| Tab **Instances** | Header trộn 3 nhóm: tham số launch (app, số lượng, size, speed, Full Display), tuỳ chọn runtime toàn cục (sync, scale, tắt graphics, FPS, idle), công cụ (Network/System Monitor). Không phân biệt cái nào áp dụng lúc nào |
| Tab **Injection** | Gộp 3 tính năng khác nhau: chạy InjectionEntry, hook (chỉ áp dụng cho instance mở **sau**), log MCP. 6 nút xếp dọc. Nút "Refresh Instances" thừa vì đã có listener |
| Menu **Settings → Settings** | Menu một mục trùng tên |

## 4. Vấn đề UX chi tiết

**Card instance**
- Tiêu đề chỉ "Instance #N", không có tên game → chạy 2 game không phân biệt được.
- Speed / Stop / Screenshot đều giấu trong menu "Actions".
- Checkbox "Disable All Graphics" và mục "Disable Graphics" từng instance không đồng bộ trạng thái.

**Launch**
- Không nhớ lựa chọn (app, emulator, size, speed, số lượng) giữa các lần mở.
- Đổi emulator ghi đè size người dùng vừa nhập.
- "Full Display Mode" nằm trong nhóm Options nhưng chỉ có tác dụng lúc tạo instance.

**Sync input**
- Phải mở dialog modal, tick danh sách "Instance #N". Tự nhiên hơn: toggle ngay trên card.

**Network**
- Nhập tay "Instance ID (-1 for all)" vào text field.
- Luật gắn với instance ID tạm thời (xem A2).
- Bật packet capture ở menu instance, xem packet ở dialog khác.
- Mỗi lần bấm mở thêm một dialog mới.

**Phản hồi**
- Một hành động thường vừa toast, vừa status bar, đôi khi thêm modal. Đổi speed cũng toast.
- Status bar INFO dùng `Color.BLUE` thuần.

**Hiển thị**
- Nút có kích thước cố định 130–140px → dễ cắt chữ tiếng Việt.
- Màu hardcode, không theo theme/LAF.
- `InjectionPanel` parse chuỗi `"Instance #"` để tìm instance — mong manh.
- Chuỗi `settings.microemu.*` trong `messages*.properties` không còn dùng.

## 5. Khái niệm mới: Profile

**Profile** = một instance có tên, được lưu lại:

| Thuộc tính | Ghi chú |
|---|---|
| Tên | Do người dùng đặt, ví dụ "Acc chính", "Clone 1" |
| Ứng dụng | Tham chiếu `J2meApplication` |
| Emulator | Mặc định: emulator mặc định |
| Kích thước màn hình | Mặc định lấy từ emulator |
| Speed mặc định | |
| Full Display Mode | Giữ lại; là tham số launch nên thuộc profile thay vì nằm trong nhóm Options toàn cục |
| Thư mục RMS | `data/rms/profile-<uuid>/` — cố định suốt vòng đời profile |
| Luật network | Áp dụng theo profile thay vì instance ID |

**Instance** chỉ còn là trạng thái *đang chạy* của một profile. Instance ID vẫn tồn tại nội bộ (classloader, bytecode),
nhưng người dùng không còn phải quan tâm.

Khái niệm này giải quyết cùng lúc: A2, luật network theo ID tạm, và việc không nhớ lựa chọn launch.

## 6. Injection, Hook và Script

### 6.1 Hiện trạng: ba cơ chế, ba hợp đồng khác nhau

| | Injection (JAR `InjectionEntry`) | Hook (JAR `@Hook`) | MCP `run_script` |
|---|---|---|---|
| Đầu vào | JAR đã biên dịch | JAR đã biên dịch | Mã nguồn Java, biên dịch trong bộ nhớ |
| Có hiệu lực | Ngay, trên instance đang chạy | Lúc class được load → chỉ instance khởi động **sau** | Ngay |
| Thread | `new Thread` thường | Thread của game | `XThread` (chết cùng instance, có timeout) |
| Phạm vi | 1 instance chọn trong combo, game nào cũng được | Luôn mọi instance **của mọi game**, dù `HookLookup` hỗ trợ theo instance | 1 instance |
| Gắn với game | Không | Không | Không |
| Lưu qua lần mở app | Không | Không | Không |
| Dừng được | Không | Chỉ "Clear all" | Timeout |

Người dùng phải tự hiểu ba mô hình này. UI đặt cả ba vào chung một tab mà không giải thích khác biệt.

### 6.2 Vấn đề

| # | Vấn đề | Vị trí |
|---|---|---|
| I1 | Entry chạy trên `new Thread` thường: không bị dừng khi instance dừng, không timeout, không có nút Stop. Script vòng lặp giữ classloader của instance → rò rỉ bộ nhớ. MCP đã dùng `XThread` — không nhất quán | `InjectionPanel.executeEntry` |
| I2 | Classloader thực thi bị đóng ngay khi `execute()` trả về (try-with-resources). Script tạo thread, listener hay callback sẽ gặp `NoClassDefFoundError` khi chúng load class mới về sau | `InjectionService.execute` |
| I3 | `InjectionEntry.execute(ClassLoader, InjectionLogger)` không cho biết instance nào, không có handle tới MIDlet / Display / Canvas → mọi script phải tự reflection tìm static field | `InjectionEntry` |
| I4 | Chỉ một JAR injection tại một thời điểm; mất khi tắt app; phải bấm Reload tay | `InjectionService` |
| I5 | Class không load được bị bỏ qua im lặng (log mức `fine`). Người dùng chỉ thấy "No InjectionEntry classes found" mà không biết lý do | `InjectionService.loadJar` |
| I6 | Hook: UI không có danh sách hook đang hoạt động (chỉ vài dòng log), không gỡ từng JAR, không cho biết instance nào đã/chưa có hook | `InjectionPanel.browseAndLoadHooks` |
| I7 | `ScriptRunner` (biên dịch Java trong bộ nhớ) đã có nhưng chỉ AI dùng được qua MCP; người dùng không có ô viết script nhanh | `infrastructure/mcp/ScriptRunner` |
| I8 | Một textarea log chung cho mọi instance, mọi entry, cả MCP | `InjectionPanel` |
| I9 | Plugin là thứ viết riêng cho **một game** (tham chiếu tên class, field của game đó), nhưng launcher coi nó là toàn cục. Game J2ME thường bị obfuscate thành class `a`, `b`, `c` trong default package → hook `@Hook("a")` viết cho game A sẽ được cài luôn vào class `a` của game B khi game B khởi động. Entry cũng chạy được trên instance của game sai mà không có cảnh báo | `HookJarLoader` (luôn `ALL_INSTANCES`), `InjectionPanel` |

### 6.3 Đề xuất

- **Plugin thuộc về một game** = một JAR chứa entry và/hoặc hook, gắn với đúng một ứng dụng đã cài. Danh sách plugin
  được lưu (`data/plugins.properties`); mỗi plugin có bật/tắt, phạm vi trong game đó (mọi profile / một số profile),
  tự reload khi file JAR thay đổi. Hook chỉ được cài vào instance của game sở hữu plugin; entry chỉ hiện trên card
  của game đó.
- **Phân định game và launcher**:

  | Thuộc về game (quản lý trong Thư viện, dưới tên game) | Thuộc về launcher (Settings / ngăn công cụ) |
  |---|---|
  | Plugin: entry, hook | MCP server (bật/tắt, port, token) và log MCP |
  | Script đã lưu cho game đó | Script console (chạy trên instance đang chọn — instance đã xác định game) |
  | Luật redirect đặc thù server của game | Proxy pool, luật network áp cho mọi game |

  Script MCP cũng chạy trên một instance cụ thể nên luôn biết nó đang chạm vào game nào; chỉ bản thân MCP server là
  của launcher.
- **Hook** trong plugin áp dụng cho instance khởi động sau. Card của instance đang chạy hiện dấu "cần khởi động lại để
  áp dụng hook" kèm nút khởi động lại.
- **Chạy entry** từ menu ⋯ của card ("Chạy ▸ <entry>"), luôn qua cùng đường với `ScriptRunner`: chạy trên `XThread`,
  có trạng thái "đang chạy" và nút Stop. Classloader sống theo vòng đời instance, đóng ở bước cleanup thay vì ngay
  sau `execute()`.
- **`InjectionContext`**: hợp đồng mới `execute(InjectionContext ctx)` gồm instance ID, app classloader, logger và vài
  helper (tìm static field, Displayable hiện tại, gửi phím, chụp màn hình — các thứ MCP tools đã làm được). Thay hẳn
  `InjectionEntry` cũ, không cần adapter vì chưa có người dùng.
- **Tự phát hiện trình biên dịch.** Chỉ những tính năng biên dịch mã nguồn mới cần JDK: Script console và MCP
  `run_script`. Plugin (JAR đã biên dịch), hook, entry chạy được trên JRE.
  - Kiểm tra đã có sẵn: `ScriptRunner.isCompilerAvailable()` (`ToolProvider.getSystemJavaCompiler() != null`), kiểm
    một lần lúc khởi động. Java 8 JRE nằm trong thư mục JDK cũng được nhận vì `ToolProvider` tự tìm `lib/tools.jar`.
  - Không có compiler → ẩn Script console, và **không đăng ký** `run_script` trong `tools/list` (hiện tool vẫn được
    quảng bá cho AI rồi mới báo lỗi khi gọi). Settings ghi một dòng: "Chạy bằng JDK để bật Script console".
  - Mở rộng (tuỳ chọn): nếu launcher chạy bằng JRE nhưng máy có JDK (`JAVA_HOME`, `javac` trong `PATH`), đề nghị
    "Khởi động lại bằng JDK này".
  - Phương án thay thế: thêm Eclipse ECJ (implement `javax.tools.JavaCompiler`, ~3 MB) → Script console chạy được trên
    mọi JRE, bỏ hẳn yêu cầu JDK. Đổi lại fat JAR to hơn.
- **Script console** trong ngăn Dev: ô soạn đoạn Java, chạy bằng `ScriptRunner` (cần compiler; không có thì ẩn và
  giải thích), giữ lịch sử.
- **Log** theo instance, lọc được; MCP có log riêng.
- **Discovery** liệt kê cả class bị bỏ qua kèm lý do.

## 7. Network: Redirect và Proxy

### 7.1 Vấn đề

| # | Vấn đề | Vị trí | Mức độ |
|---|---|---|---|
| N1 | Credential proxy đặt qua `Authenticator.setDefault` — **toàn process**. Nhiều instance dùng proxy có tài khoản khác nhau sẽ ghi đè lẫn nhau; kết nối có thể xác thực bằng tài khoản của proxy khác | `PlainSocketOpener.installCredentials` | Cao — phá đúng use-case "mỗi clone một proxy" |
| N2 | Proxy HTTP dùng `new Socket(Proxy.HTTP)` (CONNECT tunnel). Từ JDK 8u111, Basic auth cho tunneling bị tắt mặc định (`jdk.http.auth.tunneling.disabledSchemes`) → HTTP proxy có mật khẩu nhiều khả năng không hoạt động. **Cần kiểm chứng** | `PlainSocketOpener.open` | Cao |
| N3 | Chỉ chặn constructor `new Socket(String, int)`. Các đường khác (constructor khác, `new Socket()` + `connect()`, có thể cả `http://` qua `HttpURLConnection`) đi thẳng, không qua redirect/proxy/log → người dùng tưởng đang đi qua proxy. **Cần kiểm chứng phạm vi** | `SystemCallInterceptor` | Cao |
| N4 | Phạm vi luật là instance ID số, nhập tay "-1 for all" → sai khi ID đổi (xem A2) | `NetworkMonitorDialog`, `SocketRule.getInstanceId` | Trung bình |
| N5 | Proxy không có điều kiện khớp: áp cho mọi kết nối của instance. Nhiều proxy cùng phạm vi thì cái đầu danh sách thắng; UI không cho sắp thứ tự, không cho thấy proxy nào đang thắng | `ProxyRule.matches`, `SocketConnector.resolve` | Trung bình |
| N6 | Redirect chỉ khớp chính xác host + port: không wildcard (`*.domain`, mọi port), không khớp IP với hostname tương ứng | `RedirectionRule.matches` | Trung bình |
| N7 | Mật khẩu proxy lưu plaintext trong `network_rules.properties` | `ProxyRuleCodec` | Trung bình |
| N8 | Không có nút test proxy; lỗi chỉ thấy trong log kết nối; card instance không hiện proxy đang dùng | UI | Trung bình |
| N9 | Checkbox Enabled ánh xạ theo chỉ số hàng sang danh sách luật → bật/tắt nhầm luật nếu danh sách thay đổi giữa lúc đó | `NetworkMonitorDialog` | Thấp |
| N10 | Đổi luật chỉ áp cho kết nối mới, kết nối đang mở giữ nguyên — UI không nói | UI | Thấp |

### 7.2 Đề xuất

- **Proxy là thuộc tính của Profile.** Thêm "proxy pool": dán danh sách `host:port[:user:pass]`, khi tạo N clone thì
  gán vòng tròn mỗi clone một proxy.
- **Xác thực theo từng kết nối**: SOCKS5 tự bắt tay username/password trong opener; HTTP tự gửi `CONNECT` kèm
  `Proxy-Authorization`. Bỏ `Authenticator.setDefault`.
- **Badge proxy trên card**: tên/địa chỉ proxy, trạng thái kết nối gần nhất (OK / lỗi).
- **Nút Test** mỗi proxy: thử kết nối tới một đích (mặc định: đích gần nhất trong log), báo độ trễ hoặc lỗi.
- **Luật redirect**: phạm vi chọn bằng combo (Tất cả / profile); khớp host có wildcard, port "bất kỳ"; thứ tự kéo thả.
- **Xem trước đường đi**: nhập host:port → hiện kết nối sẽ đi thế nào (`SocketConnector.resolve` đã có sẵn cho việc này).
- **Phạm vi chặn**: mở rộng interception cho các cách mở socket còn lại; phần nào chưa chặn được thì ghi rõ trong UI.
- **Mật khẩu**: ẩn khi hiển thị; cảnh báo rằng nó được lưu dạng plaintext (mã hoá bằng khoá cục bộ không thật sự bảo
  vệ được).
- Bảng luật dùng model theo đối tượng thay vì chỉ số hàng; ghi chú "áp dụng cho kết nối mới".

## 8. Bố cục đề xuất

```
┌ Thư viện ──────┬ Workspace ───────────────────────────────────────┐
│ [icon] Game A  │ [▶ Chạy ▾] [■ Dừng hết] [⇄ Sync] [⚡ Hiệu năng ▾]  │
│   • Acc chính ▶│ ┌──────────┐ ┌──────────┐ ┌──────────────┐        │
│   • Clone 1  ▶ │ │GameA·Acc │ │GameA·C1  │ │ Đang khởi    │        │
│ [icon] Game B  │ │ 2x ⇄ ⋯   │ │ 1x   ⋯   │ │ động...      │        │
│ + Thêm game    │ │  [màn]   │ │  [màn]   │ │ ✖ Lỗi: … [↻] │        │
│                │ └──────────┘ └──────────┘ └──────────────┘        │
├────────────────┴───────────────────────────────────────────────────┤
│ Ngăn công cụ (thu gọn được): Network | Dev | MCP log | System      │
└────────────────────────────────────────────────────────────────────┘
```

**Thư viện (trái)**
- Danh sách game, mở rộng ra các profile và plugin của game đó. Nút ▶ trên từng profile.
- Chuột phải game: "Chạy N clone mới", "Tạo profile", "Xoá". Kéo thả JAR/JAD vào để cài.

**Workspace (giữa)**
- Toolbar: Chạy (split button), Dừng hết (có xác nhận), Sync mode, popover Hiệu năng (FPS, idle sleep, tắt graphics).
- Card: tên game · tên profile · trạng thái (khởi động / chạy / lỗi + Thử lại) · chip speed · toggle sync · menu ⋯
  (Screenshot, Packet capture, Dừng).
- Lỗi khởi động hiển thị trên card, không modal.

**Ngăn công cụ (dưới, thu gọn được)**
- **Network**: một panel duy nhất gồm luật, proxy, log kết nối, packet. Lọc theo profile; bật packet capture ngay tại
  đó. Chi tiết ở mục 7.
- **Dev**: Script console và log theo instance. Plugin quản lý trong Thư viện (dưới game), không ở đây. Chọn target
  bằng đối tượng instance, không parse chuỗi. Chi tiết ở mục 6.
- **MCP log**: tách khỏi log Injection.
- **System**: RAM/CPU/threads (thay dialog System Monitor).

**Settings** (dialog có mục bên trái)
- Chung: ngôn ngữ — hỏi xác nhận hoặc áp dụng sau khi khởi động lại, không giết instance.
- Emulator: chuyển từ tab Emulators sang đây.
- Hiệu năng mặc định.
- AI / MCP.

## 9. Quy tắc phản hồi

| Loại sự kiện | Kênh |
|---|---|
| Trạng thái thụ động (số instance, đang cài…) | Status bar |
| Hoàn thành tác vụ bất đồng bộ (cài xong, screenshot đã lưu) | Toast |
| Thay đổi đồng bộ người dùng vừa thấy (đổi speed, bật toggle) | Không thông báo — UI tự phản ánh |
| Lỗi của một instance | Trên card |
| Cần người dùng quyết định (xoá, dừng hết, đổi ngôn ngữ) | Modal |

## 10. Lộ trình

### Giai đoạn 1 — Vá lỗi nhóm A (không đổi bố cục)

- [x] A1: Đổi ngôn ngữ không giết instance (dùng `settings.restartRequired` hoặc hỏi trước khi rebuild).
- [x] A3: Gỡ instance lỗi khỏi `InstanceManager` và trả ID về pool.
- [x] A4/A5: Card placeholder trạng thái "đang khởi động"; lỗi hiển thị trên card thay vì modal.
- [x] A6: Xác nhận Stop All.
- [x] A7: Regenerate token chỉ lưu khi OK.
- [x] Tên game trên tiêu đề card.
- [x] ~~Nhớ lựa chọn launch trong `ApplicationConfig`~~ — thay bằng Profile.
- [x] Đồng bộ trạng thái graphics toàn cục / từng instance.
- [x] Xoá chuỗi i18n không dùng.
- [x] N1/N2: Xác thực proxy theo từng kết nối (SOCKS5 tự bắt tay, HTTP `CONNECT` + `Proxy-Authorization`), bỏ
      `Authenticator.setDefault`. Trước đó: viết test tái hiện hai instance khác credential.
- [x] N3: Kiểm kê các đường mở kết nối không qua `SystemCallInterceptor`; chặn thêm hoặc ghi rõ giới hạn.
- [x] N9: Bảng luật ánh xạ theo đối tượng, không theo chỉ số hàng.
- [x] I1/I2: Entry chạy trên `XThread` (dùng chung đường với `ScriptRunner`), có Stop; classloader đóng ở cleanup của
      instance.
- [x] I5: Báo class bị bỏ qua khi load JAR injection, kèm lý do.
- [x] Chỉ đăng ký MCP `run_script` khi `ScriptRunner.isCompilerAvailable()`.

### Giai đoạn 2 — Profile

- [x] Model + repository `Profile` (`data/profiles.json`, Gson).
- [x] RMS theo profile; luật network theo profile (N4).
- [x] Proxy là thuộc tính profile; proxy pool gán vòng tròn khi tạo N clone.
- [x] Nút ▶ / double-click trên Thư viện chạy profile.
- [x] Plugin gắn với game (I9), được lưu (bật/tắt, phạm vi profile, tự reload khi JAR đổi) — gộp JAR injection và
      JAR hook. Hook đăng ký theo game thay vì `ALL_INSTANCES`.

### Giai đoạn 3 — Bố cục mới

- [x] Cửa sổ chính: Thư viện + Workspace + Ngăn công cụ.
- [x] Gộp Network Monitor và System Monitor vào ngăn công cụ.
- [x] Tách Injection thành Dev (Plugin / Script console) và MCP log; log lọc theo instance.
- [x] `InjectionContext` thay `InjectionEntry`.
- [x] Network: badge proxy trên card, nút Test proxy, wildcard + thứ tự cho redirect, xem trước đường đi.
- [x] Chuyển Emulators vào Settings.
- [x] Bỏ kích thước nút cố định, bỏ màu hardcode.

### Ghi chú triển khai

- Giai đoạn 1 không vá trên các panel cũ: các panel cũ bị xoá và thay thẳng bằng bố cục giai đoạn 3.
- `AppContext` (application) là composition root; UI chỉ nhận `AppContext`. `LaunchService` chạy/dừng profile.
- Hook: class MIDlet được viết lại với instance ALL, `HookDispatcher` tìm instance thật lúc gọi; interceptor đăng ký
  theo từng instance khi khởi động và gỡ khi dừng.
- N3: đã chặn thêm `URL.openConnection()`. Không route: UDP (`datagram://`), kết nối emulator tự mở ngoài code game.
  SOCKS qua `URL.openConnection` không gửi username/password (giới hạn của Java).
- Chưa làm: tool MCP vẫn tham chiếu instance theo ID (đã thêm game/profile vào `list_instances`); ECJ cho script
  console không thêm — console bị ẩn khi chạy bằng JRE.
- Màu của `ToastNotification` giữ bảng màu riêng; phần còn lại dùng `Theme`.

## 11. Rủi ro và câu hỏi mở

- **Không migrate dữ liệu**: chưa có người dùng, nên `data/rms/<n>`, luật network theo instance ID và hợp đồng
  `InjectionEntry` được thay thẳng, không giữ tương thích ngược.
- **MCP** đang tham chiếu instance theo ID (`LauncherTools`): đổi tool sang tham số profile khi có Profile.
- **Đổi ngôn ngữ nóng**: rebuild UI mà giữ instance đòi hỏi tách display component khỏi panel cũ — có thể chọn
  phương án đơn giản là yêu cầu khởi động lại.
- **N2, N3 chưa được kiểm chứng** bằng chạy thực tế — cần test trước khi sửa, có thể mức độ thấp hơn ghi ở trên.
- **`InjectionContext`**: sau khi phát hành, helper nào đưa vào hợp đồng công khai sẽ phải giữ ổn định cho JAR của
  người dùng; nên bắt đầu ít và dùng lại phần MCP tools đã có.
- **Script console cần JDK**: phần lớn người dùng chạy bằng JRE — tính năng sẽ bị ẩn với họ. Cần chọn: chấp nhận ẩn,
  hay thêm ECJ để luôn bật (xem 6.3).
