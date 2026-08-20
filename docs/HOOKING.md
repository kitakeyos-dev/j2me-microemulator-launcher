# Runtime Method Hooking (@Hook / @Apply)

## 1. Giới thiệu (Overview)

Tính năng **Runtime Method Hooking** cho phép can thiệp (intercept), theo dõi tham số, thay đổi logic hoặc thay thế hoàn toàn bất kỳ phương thức nào của MIDlet/Game Java J2ME lúc runtime mà không cần chỉnh sửa trực tiếp file JAR của game.

---

## 2. Kiến trúc & Nguyên lý hoạt động (Architecture)

### A. Mô hình Rename-and-Trampoline
Cơ chế sử dụng thư viện **ASM** để biến đổi bytecode khi MIDlet nạp class (`MIDletClassLoader`):

```
┌─────────────────────────────────────────────────────────────┐
│ 1. User Hook JAR: @Hook("acc1.ReadMessenge")                │
│    @Apply(method = "GD", descriptor = "(Lacc1/Message;)...")│
└──────────────────────────┬──────────────────────────────────┘
                           │ (Nạp qua HookJarLoader)
                           ▼
┌─────────────────────────────────────────────────────────────┐
│ 2. InMemoryHookRegistry (Lưu danh sách MethodInterceptor)   │
└──────────────────────────┬──────────────────────────────────┘
                           │ (Game nạp class qua MIDletClassLoader)
                           ▼
┌─────────────────────────────────────────────────────────────┐
│ 3. HookClassVisitor (ASM Transform):                        │
│    - Đổi tên method gốc: GD(...) -> private synthetic GD$orig│
│    - Sinh trampoline method: GD(...) gọi HookDispatcher     │
└──────────────────────────┬──────────────────────────────────┘
                           │ (Game gọi GD())
                           ▼
┌─────────────────────────────────────────────────────────────┐
│ 4. HookDispatcher.dispatch(...)                             │
│    - Tạo HookInvocation                                     │
│    - Gắn active MIDletClassLoader                           │
│    - Chuyển tiếp vào hàm @Apply                             │
│    - inv.proceed() gọi lại $orig qua Reflection             │
└─────────────────────────────────────────────────────────────┘
```

1. **Đổi tên hàm gốc**: Hàm gốc được đổi tên thành `<tên_hàm>$orig` và chuyển sang `private synthetic`.
2. **Sinh hàm Trampoline**: Sinh hàm mới trùng tên và descriptor, thực hiện gom tham số vào `Object[]` và gọi `HookDispatcher.dispatch(...)`.
3. **Dynamic ClassLoader Delegation**: `DynamicHookClassLoader` tự động ủy quyền sang `MIDletClassLoader` khi hook code cần truy cập class game (`acc1.Message`, `acc1.Class_DW`...).

---

## 3. Tạo một Project Hook riêng

### A. Cấu trúc thư mục
```
my-hook-project/
├── pom.xml
├── build.bat
├── lib/
│   ├── J2MELauncher-1.0.3.jar
│   └── MyGame.jar
└── src/main/java/my/custom/hook/
    └── GameHook.java
```

### B. Cấu hình `pom.xml`
```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 http://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>

    <groupId>my.custom.hook</groupId>
    <artifactId>my-hook</artifactId>
    <version>1.0.0</version>
    <packaging>jar</packaging>

    <properties>
        <maven.compiler.source>1.8</maven.compiler.source>
        <maven.compiler.target>1.8</maven.compiler.target>
        <project.build.sourceEncoding>UTF-8</project.build.sourceEncoding>
    </properties>

    <dependencies>
        <!-- Dependency chứa Annotations @Hook, @Apply, HookInvocation -->
        <dependency>
            <groupId>me.kitakeyos.j2me</groupId>
            <artifactId>J2MELauncher</artifactId>
            <version>1.0.3</version>
            <scope>system</scope>
            <systemPath>${project.basedir}/lib/J2MELauncher-1.0.3.jar</systemPath>
        </dependency>

        <!-- Dependency chứa các Class của Game (để code Typed) -->
        <dependency>
            <groupId>game</groupId>
            <artifactId>my-game</artifactId>
            <version>1.0.0</version>
            <scope>system</scope>
            <systemPath>${project.basedir}/lib/MyGame.jar</systemPath>
        </dependency>
    </dependencies>
</project>
```

---

## 4. Hướng dẫn viết Hook

### A. Các Annotation & Interface

| Annotation / Interface | Mục đích |
|---|---|
| `@Hook("package.ClassName")` | Đặt trên class, chỉ định class MIDlet mục tiêu (dùng dấu chấm `.` hoặc `/`). |
| `@Apply(method = "...", descriptor = "...")` | Đặt trên method hook. `method`: tên hàm, `descriptor`: JVM descriptor (nếu để trống sẽ match mọi overload). |
| `HookInvocation` | Chứa context gọi hàm (`getArguments()`, `getTarget()`, `proceed()`, `getInstanceId()`). |

### B. Mẫu 1: Giám sát và sửa tham số (Around Advice)
```java
package my.custom.hook;

import me.kitakeyos.j2me.domain.hook.annotation.Apply;
import me.kitakeyos.j2me.domain.hook.annotation.Hook;
import me.kitakeyos.j2me.domain.hook.model.HookInvocation;

@Hook("acc1.GameCanvas")
public class CanvasHook {

    @Apply(method = "keyPressed", descriptor = "(I)V")
    public Object onKeyPressed(HookInvocation inv) throws Throwable {
        int keyCode = (Integer) inv.getArguments()[0];
        System.out.println("[Hook] Key pressed: " + keyCode);

        // Thay đổi tham số nếu cần
        if (keyCode == -1) {
            inv.getArguments()[0] = -2;
        }

        // Tiếp tục gọi hàm gốc
        return inv.proceed();
    }
}
```

### C. Mẫu 2: Thay thế hoàn toàn hàm gốc (Replace Method)
```java
package my.custom.hook;

import me.kitakeyos.j2me.domain.hook.annotation.Apply;
import me.kitakeyos.j2me.domain.hook.annotation.Hook;
import me.kitakeyos.j2me.domain.hook.model.HookInvocation;

import acc1.Class_DW;
import acc1.Message;
import java.io.DataInputStream;

@Hook("acc1.ReadMessenge")
public class ReadMessageHook {

    @Apply(method = "GD", descriptor = "(Lacc1/Message;)Lacc1/Class_DW;")
    public Object onGD(HookInvocation inv) throws Throwable {
        Message msg = (Message) inv.getArguments()[0];
        Class_DW result = null;

        try {
            DataInputStream dis = msg.reader();
            short id = dis.readShort();
            String name = dis.readUTF();
            String desc = dis.readUTF();
            short shortVal = dis.readShort();
            byte len = dis.readByte();
            short[] shortArray = new short[len];
            for (int i = 0; i < len; i++) {
                shortArray[i] = dis.readShort();
            }

            result = new Class_DW(id, shortVal, name, desc, shortArray);
            result.CG = true;
            result.AA(result.info);

            System.out.println("[Hook onGD] Đã đọc Class_DW: ID=" + id + ", Name=" + name);
        } catch (Exception e) {
            e.printStackTrace();
        }

        // Trả về kết quả mới mà không gọi inv.proceed()
        return result;
    }
}
```

---

## 5. Quy trình sử dụng trên Launcher

1. **Build JAR Hook**:
   ```bash
   mvn clean package
   ```
2. **Nạp Hook vào Launcher**:
   - Mở J2ME Launcher -> chuyển sang tab **Injection**.
   - Bấm nút **Load Hooks** (hoặc **Nạp Hook**) -> Chọn file `.jar` vừa build.
   - Console sẽ hiển thị thông báo đã nạp thành công các class hook.
3. **Chạy Instance Game**:
   - Bấm **Start Instance** game.
   - Khi game nạp các class tương ứng, launcher sẽ tự động hook vào bytecode.
   - Khi game gọi đến hàm mục tiêu, code hook của bạn sẽ được kích hoạt.
4. **Xóa Hook**:
   - Bấm **Clear Hooks** trên giao diện để hủy toàn bộ hook đang đăng ký.

---

## 6. Lưu ý quan trọng (Best Practices)

> [!IMPORTANT]
> **Thứ tự thực hiện**: Vì bytecode được biến đổi lúc class được nạp vào bộ nhớ lần đầu (`ClassLoader.findClass`), bạn phải **bấm "Load Hooks" TRƯỚC KHI bấm "Start Instance"**. Nếu instance đã chạy trước đó, hãy Stop và Start lại.

> [!TIP]
> **Hỗ trợ Code Typed**: Nhờ `DynamicHookClassLoader`, bạn có thể `import` và khởi tạo trực tiếp các class của Game (`acc1.Message`, `acc1.Item`, v.v.) bên trong Hook mà không bị lỗi `NoClassDefFoundError`.
