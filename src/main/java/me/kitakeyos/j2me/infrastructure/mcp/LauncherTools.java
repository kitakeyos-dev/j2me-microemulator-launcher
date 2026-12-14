package me.kitakeyos.j2me.infrastructure.mcp;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import me.kitakeyos.j2me.domain.emulator.model.EmulatorInstance;
import me.kitakeyos.j2me.domain.emulator.service.EmulatorRuntime;
import me.kitakeyos.j2me.domain.network.model.ConnectionLog;
import me.kitakeyos.j2me.domain.network.model.PacketLog;
import me.kitakeyos.j2me.domain.network.service.NetworkService;
import me.kitakeyos.j2me.infrastructure.injection.ScriptRunner;
import me.kitakeyos.j2me.infrastructure.mcp.McpTool.ToolException;

import javax.imageio.ImageIO;
import javax.swing.JComponent;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * The tool set the launcher exposes over MCP.
 */
public final class LauncherTools {

    private static final int MAX_TIMEOUT_MS = 120_000;

    private LauncherTools() {
    }

    public static List<McpTool> create(ScriptRunner runner) {
        List<McpTool> tools = new ArrayList<>();

        tools.add(new McpTool("list_instances",
                "List running emulator instances with their id, game and profile name, state, MIDlet JAR, "
                        + "display size, speed and packet-capture flag. Instance ids are required by every other tool.",
                "{\"type\":\"object\",\"properties\":{}}",
                args -> listInstances()));

        tools.add(new McpTool("list_classes",
                "List class names inside the MIDlet JAR of an instance (J2ME games are often obfuscated: "
                        + "a, b, c...). Use describe_class next.",
                "{\"type\":\"object\",\"properties\":{"
                        + "\"instanceId\":{\"type\":\"integer\"},"
                        + "\"filter\":{\"type\":\"string\",\"description\":\"case-insensitive substring\"},"
                        + "\"limit\":{\"type\":\"integer\",\"default\":500}},"
                        + "\"required\":[\"instanceId\"]}",
                args -> listClasses(McpTool.requireInt(args, "instanceId"),
                        McpTool.optString(args, "filter", ""), McpTool.optInt(args, "limit", 500))));

        tools.add(new McpTool("describe_class",
                "Reflect a class as loaded in the running game: superclass, interfaces, fields (with current "
                        + "values of static fields), constructors and methods.",
                "{\"type\":\"object\",\"properties\":{"
                        + "\"instanceId\":{\"type\":\"integer\"},"
                        + "\"className\":{\"type\":\"string\"},"
                        + "\"staticValues\":{\"type\":\"boolean\",\"default\":true}},"
                        + "\"required\":[\"instanceId\",\"className\"]}",
                args -> describeClass(McpTool.requireInt(args, "instanceId"),
                        McpTool.requireString(args, "className"), McpTool.optBool(args, "staticValues", true))));

        // Only advertised when it can work: compiling needs a JDK
        if (ScriptRunner.isCompilerAvailable()) {
        tools.add(new McpTool("run_script",
                "Compile and run Java code inside a running instance (same JVM as the game). "
                        + "Default form is a method BODY with these in scope: ctx (InjectionContext), "
                        + "app (MIDlet ClassLoader), log (log.info/success/warn/error), print(o), cls(name), "
                        + "get(target, field), stopped() (true once the user stops it), "
                        + "set(target, field, value), call(target, method, args...), fields(target). "
                        + "target = an object, a Class, or a class-name String (for statics); private members "
                        + "and superclasses are handled. Game classes (also default-package) and the MIDP API "
                        + "can be used directly. Optionally 'return x;' to report a value. java.util.* and "
                        + "java.lang.reflect.* are imported. Alternatively pass a full source of a public class "
                        + "implementing me.kitakeyos.j2me.domain.injection.model.InjectionEntry. "
                        + "Example body: Object c = get(\"GameCanvas\", \"instance\"); return fields(c);",
                "{\"type\":\"object\",\"properties\":{"
                        + "\"instanceId\":{\"type\":\"integer\"},"
                        + "\"code\":{\"type\":\"string\"},"
                        + "\"timeoutMs\":{\"type\":\"integer\",\"default\":10000,\"maximum\":" + MAX_TIMEOUT_MS + "}},"
                        + "\"required\":[\"instanceId\",\"code\"]}",
                args -> {
                    EmulatorInstance inst = instance(McpTool.requireInt(args, "instanceId"));
                    long timeout = Math.max(100, Math.min(MAX_TIMEOUT_MS, McpTool.optInt(args, "timeoutMs", 10_000)));
                    try {
                        ScriptRunner.Result r = runner.run(inst, McpTool.requireString(args, "code"), timeout);
                        return r.failed ? McpTool.error(r.text) : McpTool.text(r.text);
                    } catch (ScriptRunner.ScriptException e) {
                        return McpTool.error(e.getMessage());
                    }
                }));
        }

        tools.add(new McpTool("screenshot",
                "Capture the current screen of an instance as a PNG image. Coordinates in this image "
                        + "(at scale 1) are the ones tap expects.",
                "{\"type\":\"object\",\"properties\":{"
                        + "\"instanceId\":{\"type\":\"integer\"},"
                        + "\"scale\":{\"type\":\"integer\",\"default\":1,\"minimum\":1,\"maximum\":4}},"
                        + "\"required\":[\"instanceId\"]}",
                args -> screenshot(McpTool.requireInt(args, "instanceId"),
                        Math.max(1, Math.min(4, McpTool.optInt(args, "scale", 1))))));

        tools.add(new McpTool("send_key",
                "Send a key to an instance. key: UP, DOWN, LEFT, RIGHT, FIRE (=SELECT/OK), SOFT1 (left soft key), "
                        + "SOFT2 (right soft key), 0-9, STAR, POUND, CLEAR, any single character, or a raw "
                        + "java.awt KeyEvent name like VK_SPACE. action: press (down+up, default), down, up.",
                "{\"type\":\"object\",\"properties\":{"
                        + "\"instanceId\":{\"type\":\"integer\"},"
                        + "\"key\":{\"type\":\"string\"},"
                        + "\"action\":{\"type\":\"string\",\"enum\":[\"press\",\"down\",\"up\"],\"default\":\"press\"},"
                        + "\"holdMs\":{\"type\":\"integer\",\"default\":80},"
                        + "\"repeat\":{\"type\":\"integer\",\"default\":1,\"maximum\":50}},"
                        + "\"required\":[\"instanceId\",\"key\"]}",
                args -> sendKey(McpTool.requireInt(args, "instanceId"), McpTool.requireString(args, "key"),
                        McpTool.optString(args, "action", "press"),
                        Math.max(0, Math.min(5000, McpTool.optInt(args, "holdMs", 80))),
                        Math.max(1, Math.min(50, McpTool.optInt(args, "repeat", 1))))));

        tools.add(new McpTool("tap",
                "Click/tap at (x, y) on an instance's device panel, in screenshot pixel coordinates (scale 1).",
                "{\"type\":\"object\",\"properties\":{"
                        + "\"instanceId\":{\"type\":\"integer\"},"
                        + "\"x\":{\"type\":\"integer\"},\"y\":{\"type\":\"integer\"}},"
                        + "\"required\":[\"instanceId\",\"x\",\"y\"]}",
                args -> tap(McpTool.requireInt(args, "instanceId"),
                        McpTool.requireInt(args, "x"), McpTool.requireInt(args, "y"))));

        tools.add(new McpTool("set_packet_capture",
                "Turn packet capture on or off for an instance. Needed before get_packets returns data.",
                "{\"type\":\"object\",\"properties\":{"
                        + "\"instanceId\":{\"type\":\"integer\"},"
                        + "\"enabled\":{\"type\":\"boolean\"}},"
                        + "\"required\":[\"instanceId\",\"enabled\"]}",
                args -> {
                    int id = McpTool.requireInt(args, "instanceId");
                    instance(id);
                    if (McpTool.optBool(args, "enabled", true)) {
                        NetworkService.getInstance().enableTapping(id);
                    } else {
                        NetworkService.getInstance().disableTapping(id);
                    }
                    return McpTool.text("Packet capture for #" + id + ": "
                            + NetworkService.getInstance().isTappingEnabled(id));
                }));

        tools.add(new McpTool("get_packets",
                "Return the most recent captured packets (oldest first), optionally for one instance. "
                        + "Each packet has seq, time, instance, socket, direction (IN/OUT), host:port, length "
                        + "and hex data (truncated to maxBytes). Pass afterSeq to fetch only newer packets.",
                "{\"type\":\"object\",\"properties\":{"
                        + "\"instanceId\":{\"type\":\"integer\"},"
                        + "\"limit\":{\"type\":\"integer\",\"default\":50,\"maximum\":1000},"
                        + "\"afterSeq\":{\"type\":\"integer\"},"
                        + "\"maxBytes\":{\"type\":\"integer\",\"default\":512}},"
                        + "\"required\":[]}",
                args -> getPackets(McpTool.optInteger(args, "instanceId"),
                        Math.max(1, Math.min(1000, McpTool.optInt(args, "limit", 50))),
                        McpTool.optInteger(args, "afterSeq"),
                        Math.max(0, Math.min(65536, McpTool.optInt(args, "maxBytes", 512))))));

        tools.add(new McpTool("get_connections",
                "Return recent socket connection attempts (original/actual host, proxy, success, error).",
                "{\"type\":\"object\",\"properties\":{"
                        + "\"instanceId\":{\"type\":\"integer\"},"
                        + "\"limit\":{\"type\":\"integer\",\"default\":50}},"
                        + "\"required\":[]}",
                args -> getConnections(McpTool.optInteger(args, "instanceId"),
                        Math.max(1, Math.min(1000, McpTool.optInt(args, "limit", 50))))));

        return tools;
    }

    // ===== Instances =====

    private static EmulatorInstance instance(int id) throws ToolException {
        EmulatorInstance inst = EmulatorRuntime.lookup().findInstance(id);
        if (inst == null || inst.getState() != EmulatorInstance.InstanceState.RUNNING) {
            throw new ToolException("No running instance #" + id + ". Call list_instances.");
        }
        return inst;
    }

    private static JsonObject listInstances() {
        JsonArray arr = new JsonArray();
        for (EmulatorInstance i : EmulatorRuntime.lookup().getRunningInstances()) {
            JsonObject o = new JsonObject();
            o.addProperty("instanceId", i.getInstanceId());
            o.addProperty("game", i.getAppName());
            o.addProperty("profile", i.getProfileName());
            o.addProperty("state", String.valueOf(i.getState()));
            o.addProperty("midletJar", i.getJ2meFilePath());
            o.addProperty("microemulatorJar", i.getMicroemulatorPath());
            o.addProperty("display", i.getDisplayWidth() + "x" + i.getDisplayHeight());
            o.addProperty("speed", i.getSpeedMultiplier());
            o.addProperty("graphicsEnabled", i.isGraphicsEnabled());
            o.addProperty("packetCapture", NetworkService.getInstance().isTappingEnabled(i.getInstanceId()));
            o.addProperty("scriptReady", i.getAppClassLoader() != null);
            arr.add(o);
        }
        if (arr.size() == 0) {
            return McpTool.text("No running instances. Start a profile from the launcher's library.");
        }
        return McpTool.json(arr);
    }

    // ===== Classes =====

    private static JsonObject listClasses(int id, String filter, int limit) throws Exception {
        EmulatorInstance inst = instance(id);
        String jar = inst.getJ2meFilePath();
        if (jar == null || !jar.toLowerCase(Locale.ROOT).endsWith(".jar")) {
            throw new ToolException("Instance #" + id + " was not started from a JAR: " + jar);
        }
        String f = filter.toLowerCase(Locale.ROOT);
        List<String> names = new ArrayList<>();
        int total = 0;
        try (JarFile jf = new JarFile(jar)) {
            for (Enumeration<JarEntry> e = jf.entries(); e.hasMoreElements(); ) {
                String n = e.nextElement().getName();
                if (!n.endsWith(".class") || n.startsWith("j2me_speed_helper/")) {
                    continue;
                }
                String cn = n.substring(0, n.length() - 6).replace('/', '.');
                if (!f.isEmpty() && !cn.toLowerCase(Locale.ROOT).contains(f)) {
                    continue;
                }
                total++;
                if (names.size() < limit) {
                    names.add(cn);
                }
            }
        }
        names.sort(null);
        StringBuilder sb = new StringBuilder();
        sb.append(total).append(" class(es)").append(total > names.size() ? ", showing " + names.size() : "")
                .append(":\n");
        for (String n : names) {
            sb.append(n).append('\n');
        }
        return McpTool.text(sb.toString().trim());
    }

    private static JsonObject describeClass(int id, String className, boolean staticValues) throws Exception {
        EmulatorInstance inst = instance(id);
        Class<?> c;
        try {
            c = Class.forName(className, false, inst.getAppClassLoader());
        } catch (ClassNotFoundException e) {
            throw new ToolException("Class not found in instance #" + id + ": " + className);
        }

        StringBuilder sb = new StringBuilder();
        sb.append(Modifier.toString(c.getModifiers())).append(c.isInterface() ? " " : " class ").append(c.getName());
        if (c.getSuperclass() != null && c.getSuperclass() != Object.class) {
            sb.append(" extends ").append(c.getSuperclass().getName());
        }
        if (c.getInterfaces().length > 0) {
            sb.append(" implements ");
            for (int i = 0; i < c.getInterfaces().length; i++) {
                sb.append(i > 0 ? ", " : "").append(c.getInterfaces()[i].getName());
            }
        }
        sb.append("\n\nFields:\n");
        for (Field fld : c.getDeclaredFields()) {
            sb.append("  ").append(Modifier.toString(fld.getModifiers())).append(' ')
                    .append(fld.getType().getTypeName()).append(' ').append(fld.getName());
            if (staticValues && Modifier.isStatic(fld.getModifiers())) {
                try {
                    fld.setAccessible(true);
                    sb.append(" = ").append(valueString(fld.get(null)));
                } catch (Throwable t) {
                    sb.append(" = <").append(t.getClass().getSimpleName()).append('>');
                }
            }
            sb.append('\n');
        }
        sb.append("\nConstructors:\n");
        for (Constructor<?> k : c.getDeclaredConstructors()) {
            sb.append("  ").append(Modifier.toString(k.getModifiers())).append(' ').append(c.getSimpleName())
                    .append(params(k.getParameterTypes())).append('\n');
        }
        sb.append("\nMethods:\n");
        for (Method m : c.getDeclaredMethods()) {
            sb.append("  ").append(Modifier.toString(m.getModifiers())).append(' ')
                    .append(m.getReturnType().getTypeName()).append(' ').append(m.getName())
                    .append(params(m.getParameterTypes())).append('\n');
        }
        return McpTool.text(sb.toString());
    }

    private static String params(Class<?>[] types) {
        StringBuilder sb = new StringBuilder("(");
        for (int i = 0; i < types.length; i++) {
            sb.append(i > 0 ? ", " : "").append(types[i].getTypeName());
        }
        return sb.append(')').toString();
    }

    private static String valueString(Object v) {
        if (v == null) {
            return "null";
        }
        if (v.getClass().isArray()) {
            int len = java.lang.reflect.Array.getLength(v);
            StringBuilder sb = new StringBuilder(v.getClass().getComponentType().getTypeName())
                    .append('[').append(len).append("] {");
            for (int i = 0; i < Math.min(len, 16); i++) {
                sb.append(i > 0 ? ", " : "").append(String.valueOf(java.lang.reflect.Array.get(v, i)));
            }
            return sb.append(len > 16 ? ", ...}" : "}").toString();
        }
        String s = String.valueOf(v);
        return s.length() > 200 ? s.substring(0, 197) + "..." : s;
    }

    // ===== Screen & input =====

    private static JComponent display(EmulatorInstance inst) throws ToolException {
        JComponent panel = inst.getDevicePanel();
        if (panel == null || panel.getWidth() <= 0 || panel.getHeight() <= 0) {
            throw new ToolException("Instance #" + inst.getInstanceId() + " has no visible display");
        }
        return panel;
    }

    private static JsonObject screenshot(int id, int scale) throws Exception {
        EmulatorInstance inst = instance(id);
        JComponent panel = display(inst);
        AtomicReference<BufferedImage> img = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            BufferedImage image = new BufferedImage(panel.getWidth() * scale, panel.getHeight() * scale,
                    BufferedImage.TYPE_INT_RGB);
            Graphics2D g = image.createGraphics();
            try {
                g.scale(scale, scale);
                panel.paint(g);
            } finally {
                g.dispose();
            }
            img.set(image);
        });
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        ImageIO.write(img.get(), "png", bos);
        return McpTool.image(Base64.getEncoder().encodeToString(bos.toByteArray()),
                "Instance #" + id + " screen " + panel.getWidth() + "x" + panel.getHeight()
                        + (scale > 1 ? " (image scaled x" + scale + ")" : ""));
    }

    private static final Map<String, Integer> KEY_NAMES = new HashMap<>();

    static {
        KEY_NAMES.put("UP", KeyEvent.VK_UP);
        KEY_NAMES.put("DOWN", KeyEvent.VK_DOWN);
        KEY_NAMES.put("LEFT", KeyEvent.VK_LEFT);
        KEY_NAMES.put("RIGHT", KeyEvent.VK_RIGHT);
        KEY_NAMES.put("FIRE", KeyEvent.VK_ENTER);
        KEY_NAMES.put("SELECT", KeyEvent.VK_ENTER);
        KEY_NAMES.put("OK", KeyEvent.VK_ENTER);
        KEY_NAMES.put("ENTER", KeyEvent.VK_ENTER);
        KEY_NAMES.put("SOFT1", KeyEvent.VK_F1);
        KEY_NAMES.put("LEFT_SOFT", KeyEvent.VK_F1);
        KEY_NAMES.put("SOFT2", KeyEvent.VK_F2);
        KEY_NAMES.put("RIGHT_SOFT", KeyEvent.VK_F2);
        KEY_NAMES.put("CLEAR", KeyEvent.VK_BACK_SPACE);
        KEY_NAMES.put("BACKSPACE", KeyEvent.VK_BACK_SPACE);
        KEY_NAMES.put("STAR", KeyEvent.VK_MULTIPLY);
        KEY_NAMES.put("POUND", KeyEvent.VK_NUMBER_SIGN);
    }

    /** Resolves a key name to {keyCode, keyChar}. */
    private static int[] resolveKey(String key) throws ToolException {
        String k = key.trim();
        String upper = k.toUpperCase(Locale.ROOT);
        if (KEY_NAMES.containsKey(upper)) {
            int code = KEY_NAMES.get(upper);
            char ch = "STAR".equals(upper) ? '*' : "POUND".equals(upper) ? '#' : KeyEvent.CHAR_UNDEFINED;
            return new int[]{code, ch};
        }
        if (upper.startsWith("VK_")) {
            try {
                return new int[]{KeyEvent.class.getField(upper).getInt(null), KeyEvent.CHAR_UNDEFINED};
            } catch (ReflectiveOperationException e) {
                throw new ToolException("Unknown key: " + key);
            }
        }
        if (k.length() == 1) {
            char ch = k.charAt(0);
            if (ch == '*') {
                return new int[]{KeyEvent.VK_MULTIPLY, ch};
            }
            if (ch == '#') {
                return new int[]{KeyEvent.VK_NUMBER_SIGN, ch};
            }
            int code = KeyEvent.getExtendedKeyCodeForChar(ch);
            return new int[]{code == KeyEvent.VK_UNDEFINED ? 0 : code, ch};
        }
        throw new ToolException("Unknown key: " + key);
    }

    private static JsonObject sendKey(int id, String key, String action, int holdMs, int repeat) throws Exception {
        EmulatorInstance inst = instance(id);
        JComponent panel = display(inst);
        int[] k = resolveKey(key);
        boolean down = !"up".equals(action);
        boolean up = !"down".equals(action);
        for (int r = 0; r < repeat; r++) {
            if (down) {
                dispatchKey(panel, KeyEvent.KEY_PRESSED, k[0], (char) k[1]);
                if (k[1] != KeyEvent.CHAR_UNDEFINED) {
                    dispatchKey(panel, KeyEvent.KEY_TYPED, KeyEvent.VK_UNDEFINED, (char) k[1]);
                }
            }
            if (down && up && holdMs > 0) {
                Thread.sleep(holdMs);
            }
            if (up) {
                dispatchKey(panel, KeyEvent.KEY_RELEASED, k[0], (char) k[1]);
            }
            if (r + 1 < repeat) {
                Thread.sleep(Math.max(holdMs, 50));
            }
        }
        return McpTool.text("Sent " + key + " (" + action + (repeat > 1 ? " x" + repeat : "") + ") to #" + id);
    }

    /**
     * Delivers straight to the KeyListeners in the device panel's tree. Component.dispatchEvent would
     * route the event through the KeyboardFocusManager, which retargets it to the focus owner and drops
     * it when the emulator window is not focused (the usual case while an AI drives it).
     */
    private static void dispatchKey(Component root, int id, int code, char ch) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            // Only the outermost listening component (the device panel in MicroEmulator), so a key is
            // never handled twice when children listen too (e.g. input-sync adapters).
            Component target = firstKeyListening(root);
            if (target == null) {
                root.dispatchEvent(new KeyEvent(root, id, System.currentTimeMillis(), 0, code, ch));
                return;
            }
            KeyEvent e = new KeyEvent(target, id, System.currentTimeMillis(), 0, code, ch);
            for (java.awt.event.KeyListener l : target.getKeyListeners()) {
                switch (id) {
                    case KeyEvent.KEY_PRESSED:
                        l.keyPressed(e);
                        break;
                    case KeyEvent.KEY_RELEASED:
                        l.keyReleased(e);
                        break;
                    default:
                        l.keyTyped(e);
                }
            }
        });
    }

    private static Component firstKeyListening(Component c) {
        if (c.getKeyListeners().length > 0) {
            return c;
        }
        if (c instanceof java.awt.Container) {
            for (Component child : ((java.awt.Container) c).getComponents()) {
                Component found = firstKeyListening(child);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static JsonObject tap(int id, int x, int y) throws Exception {
        EmulatorInstance inst = instance(id);
        JComponent panel = display(inst);
        if (x < 0 || y < 0 || x >= panel.getWidth() || y >= panel.getHeight()) {
            throw new ToolException("Point (" + x + "," + y + ") outside display " + panel.getWidth() + "x"
                    + panel.getHeight());
        }
        for (int type : new int[]{MouseEvent.MOUSE_PRESSED, MouseEvent.MOUSE_RELEASED, MouseEvent.MOUSE_CLICKED}) {
            SwingUtilities.invokeAndWait(() -> {
                Component target = SwingUtilities.getDeepestComponentAt(panel, x, y);
                if (target == null) {
                    target = panel;
                }
                Point p = SwingUtilities.convertPoint(panel, x, y, target);
                target.dispatchEvent(new MouseEvent(target, type, System.currentTimeMillis(),
                        type == MouseEvent.MOUSE_PRESSED ? InputEvent.BUTTON1_DOWN_MASK : 0,
                        p.x, p.y, 1, false, MouseEvent.BUTTON1));
            });
            if (type == MouseEvent.MOUSE_PRESSED) {
                Thread.sleep(60);
            }
        }
        return McpTool.text("Tapped (" + x + "," + y + ") on #" + id);
    }

    // ===== Network =====

    private static JsonObject getPackets(Integer instanceId, int limit, Integer afterSeq, int maxBytes) {
        // seq = position in the bounded log; stable until the log is trimmed or cleared
        List<PacketLog> all = NetworkService.getInstance().getPacketLogs();
        List<Integer> picked = new ArrayList<>();
        for (int i = all.size() - 1; i >= 0 && picked.size() < limit; i--) {
            if (afterSeq != null && i <= afterSeq) {
                break;
            }
            if (instanceId == null || all.get(i).getInstanceId() == instanceId) {
                picked.add(i);
            }
        }
        JsonArray arr = new JsonArray();
        for (int j = picked.size() - 1; j >= 0; j--) {
            int seq = picked.get(j);
            PacketLog p = all.get(seq);
            JsonObject o = new JsonObject();
            o.addProperty("seq", seq);
            o.addProperty("time", p.getFormattedTimestamp());
            o.addProperty("instanceId", p.getInstanceId());
            o.addProperty("socketId", p.getSocketId());
            o.addProperty("direction", String.valueOf(p.getDirection()));
            o.addProperty("endpoint", p.getHost() + ":" + p.getPort());
            o.addProperty("length", p.getLength());
            byte[] data = p.getData();
            o.addProperty("hex", hex(data, maxBytes));
            arr.add(o);
        }
        JsonObject r = new JsonObject();
        r.addProperty("totalInLog", all.size());
        r.add("packets", arr);
        if (arr.size() == 0 && instanceId != null && !NetworkService.getInstance().isTappingEnabled(instanceId)) {
            r.addProperty("hint", "Packet capture is off for #" + instanceId + "; call set_packet_capture first.");
        }
        return McpTool.json(r);
    }

    private static String hex(byte[] data, int maxBytes) {
        if (data == null) {
            return "";
        }
        int n = Math.min(data.length, maxBytes);
        StringBuilder sb = new StringBuilder(n * 2 + 8);
        for (int i = 0; i < n; i++) {
            sb.append(Character.forDigit((data[i] >> 4) & 0xF, 16)).append(Character.forDigit(data[i] & 0xF, 16));
        }
        if (data.length > n) {
            sb.append("...");
        }
        return sb.toString();
    }

    private static JsonObject getConnections(Integer instanceId, int limit) {
        List<ConnectionLog> all = NetworkService.getInstance().getConnectionLogs();
        List<ConnectionLog> picked = new ArrayList<>();
        for (int i = all.size() - 1; i >= 0 && picked.size() < limit; i--) {
            if (instanceId == null || all.get(i).getInstanceId() == instanceId) {
                picked.add(0, all.get(i));
            }
        }
        JsonArray arr = new JsonArray();
        for (ConnectionLog c : picked) {
            JsonObject o = new JsonObject();
            o.addProperty("time", c.getFormattedTimestamp());
            o.addProperty("instanceId", c.getInstanceId());
            o.addProperty("original", c.getOriginalHost() + ":" + c.getOriginalPort());
            o.addProperty("actual", c.getActualHost() + ":" + c.getActualPort());
            o.addProperty("proxy", c.getProxyInfo());
            o.addProperty("success", c.isSuccess());
            o.addProperty("error", c.getErrorMessage());
            arr.add(o);
        }
        return McpTool.json(arr);
    }
}
