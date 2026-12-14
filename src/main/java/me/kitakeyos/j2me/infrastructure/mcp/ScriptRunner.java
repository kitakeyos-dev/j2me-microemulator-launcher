package me.kitakeyos.j2me.infrastructure.mcp;

import me.kitakeyos.j2me.domain.emulator.model.EmulatorInstance;
import me.kitakeyos.j2me.domain.injection.model.InjectionEntry;
import me.kitakeyos.j2me.domain.injection.model.InjectionLogger;
import me.kitakeyos.j2me.infrastructure.thread.XThread;

import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.FileObject;
import javax.tools.ForwardingJavaFileManager;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileManager;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Compiles Java source in memory and runs it inside a running emulator instance.
 * <p>
 * Two input forms:
 * <ul>
 *   <li><b>Snippet</b> (default): a method body. It sees {@code app} (the MIDlet ClassLoader),
 *   {@code log} ({@link InjectionLogger}) and reflection helpers ({@code cls}, {@code get}, {@code set},
 *   {@code call}, {@code fields}, {@code print}); an optional {@code return x;} is reported as the result.</li>
 *   <li><b>Full class</b>: any source declaring a class that implements {@link InjectionEntry}.</li>
 * </ul>
 * The MIDlet JAR and MicroEmulator JAR are on the compile classpath, so game classes (including
 * default-package obfuscated ones) can be referenced directly. The script runs on an {@link XThread}
 * bound to the instance, so speed control and shutdown treat it like the game's own threads.
 */
public class ScriptRunner {

    private static final String SNIPPET_CLASS = "McpScript";
    private static final Pattern PACKAGE = Pattern.compile("^\\s*package\\s+([\\w.]+)\\s*;", Pattern.MULTILINE);
    private static final Pattern PUBLIC_CLASS = Pattern.compile("public\\s+(?:final\\s+)?class\\s+(\\w+)");
    private static final AtomicInteger RUN_COUNTER = new AtomicInteger();

    private static final String SNIPPET_PREFIX =
            "import java.util.*;\n"
            + "import java.lang.reflect.*;\n"
            + "import me.kitakeyos.j2me.domain.injection.model.*;\n"
            + "public class " + SNIPPET_CLASS + " implements InjectionEntry {\n"
            + "  private ClassLoader app; private InjectionLogger log;\n"
            + "  public void execute(ClassLoader app, InjectionLogger log) {\n"
            + "    this.app = app; this.log = log;\n"
            + "    try { Object r = run(); if (r != null) log.success(\"result: \" + str(r)); }\n"
            + "    catch (RuntimeException e) { throw e; } catch (Exception e) { throw new RuntimeException(e); }\n"
            + "  }\n"
            + "  private Object run() throws Exception {\n"
            // if (true) keeps the trailing 'return null' reachable whether or not the body returns
            + "    if (true) {\n";
    private static final String SNIPPET_SUFFIX =
            "\n    }\n"
            + "    return null;\n"
            + "  }\n"
            + "  Class<?> cls(String name) throws Exception { return Class.forName(name, true, app); }\n"
            + "  static Field field(Class<?> c, String name) throws NoSuchFieldException {\n"
            + "    for (Class<?> k = c; k != null; k = k.getSuperclass()) {\n"
            + "      try { Field f = k.getDeclaredField(name); f.setAccessible(true); return f; }\n"
            + "      catch (NoSuchFieldException ignored) {}\n"
            + "    }\n"
            + "    throw new NoSuchFieldException(c.getName() + \".\" + name);\n"
            + "  }\n"
            + "  /** target: an instance, a Class (static), or a class name String (static). */\n"
            + "  Object get(Object target, String name) throws Exception {\n"
            + "    Class<?> c = owner(target); return field(c, name).get(target instanceof Class || target instanceof String ? null : target);\n"
            + "  }\n"
            + "  void set(Object target, String name, Object value) throws Exception {\n"
            + "    Class<?> c = owner(target); field(c, name).set(target instanceof Class || target instanceof String ? null : target, value);\n"
            + "  }\n"
            + "  /** Calls the first method with this name and argument count (searching superclasses). */\n"
            + "  Object call(Object target, String name, Object... args) throws Exception {\n"
            + "    Object recv = target instanceof Class || target instanceof String ? null : target;\n"
            + "    for (Class<?> k = owner(target); k != null; k = k.getSuperclass()) {\n"
            + "      for (Method m : k.getDeclaredMethods()) {\n"
            + "        if (m.getName().equals(name) && m.getParameterTypes().length == args.length) {\n"
            + "          m.setAccessible(true);\n"
            + "          try { return m.invoke(recv, args); }\n"
            + "          catch (InvocationTargetException e) { if (e.getCause() instanceof Exception) throw (Exception) e.getCause(); throw e; }\n"
            + "        }\n"
            + "      }\n"
            + "    }\n"
            + "    throw new NoSuchMethodException(owner(target).getName() + \".\" + name + \"/\" + args.length);\n"
            + "  }\n"
            + "  /** Lists the fields of an object (or the static fields of a Class / class name) with their values. */\n"
            + "  String fields(Object target) throws Exception {\n"
            + "    StringBuilder sb = new StringBuilder(); boolean statics = target instanceof Class || target instanceof String;\n"
            + "    for (Class<?> k = owner(target); k != null && k != Object.class; k = k.getSuperclass()) {\n"
            + "      for (Field f : k.getDeclaredFields()) {\n"
            + "        if (Modifier.isStatic(f.getModifiers()) != statics) continue;\n"
            + "        f.setAccessible(true);\n"
            + "        sb.append(k.getName()).append('.').append(f.getName()).append(\" : \").append(f.getType().getSimpleName())\n"
            + "          .append(\" = \").append(str(f.get(statics ? null : target))).append('\\n');\n"
            + "      }\n"
            + "    }\n"
            + "    return sb.toString();\n"
            + "  }\n"
            + "  void print(Object o) { log.info(str(o)); }\n"
            + "  private Class<?> owner(Object t) throws Exception {\n"
            + "    return t instanceof Class ? (Class<?>) t : t instanceof String ? cls((String) t) : t.getClass();\n"
            + "  }\n"
            + "  static String str(Object o) {\n"
            + "    if (o == null) return \"null\";\n"
            + "    if (o instanceof Object[]) return Arrays.deepToString((Object[]) o);\n"
            + "    if (o instanceof int[]) return Arrays.toString((int[]) o);\n"
            + "    if (o instanceof byte[]) return Arrays.toString((byte[]) o);\n"
            + "    if (o instanceof short[]) return Arrays.toString((short[]) o);\n"
            + "    if (o instanceof long[]) return Arrays.toString((long[]) o);\n"
            + "    if (o instanceof char[]) return Arrays.toString((char[]) o);\n"
            + "    if (o instanceof boolean[]) return Arrays.toString((boolean[]) o);\n"
            + "    if (o instanceof float[]) return Arrays.toString((float[]) o);\n"
            + "    if (o instanceof double[]) return Arrays.toString((double[]) o);\n"
            + "    String s = String.valueOf(o); return s.length() > 2000 ? s.substring(0, 2000) + \"...\" : s;\n"
            + "  }\n"
            + "}\n";
    private static final int SNIPPET_LINE_OFFSET = countLines(SNIPPET_PREFIX);

    /** Thrown for compile errors and unusable environments; message is meant for the AI client. */
    public static class ScriptException extends Exception {
        public ScriptException(String message) {
            super(message);
        }
    }

    /** Transcript of a run; failed when the script threw or timed out. */
    public static final class Result {
        public final String text;
        public final boolean failed;

        Result(String text, boolean failed) {
            this.text = text;
            this.failed = failed;
        }
    }

    public static boolean isCompilerAvailable() {
        return ToolProvider.getSystemJavaCompiler() != null;
    }

    /**
     * Compile and run. Returns the log transcript; never blocks longer than {@code timeoutMs}.
     */
    public Result run(EmulatorInstance instance, String source, long timeoutMs) throws ScriptException {
        ClassLoader appClassLoader = instance.getAppClassLoader();
        if (appClassLoader == null) {
            throw new ScriptException("Instance #" + instance.getInstanceId() + " has no MIDlet class loader yet");
        }

        boolean fullClass = source.contains("InjectionEntry") && PUBLIC_CLASS.matcher(source).find();
        String className;
        String unit;
        if (fullClass) {
            Matcher cm = PUBLIC_CLASS.matcher(source);
            cm.find();
            Matcher pm = PACKAGE.matcher(source);
            className = (pm.find() ? pm.group(1) + "." : "") + cm.group(1);
            unit = source;
        } else {
            className = SNIPPET_CLASS;
            unit = SNIPPET_PREFIX + source + SNIPPET_SUFFIX;
        }

        Map<String, byte[]> classes = compile(className, unit, classpathFor(instance), fullClass ? 0 : SNIPPET_LINE_OFFSET);
        return execute(instance, appClassLoader, classes, className, timeoutMs);
    }

    // ===== Compile =====

    private Map<String, byte[]> compile(String className, String source, String classpath, int lineOffset)
            throws ScriptException {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) {
            throw new ScriptException("No Java compiler available: start the launcher with a JDK (not a JRE).");
        }
        DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
        StandardJavaFileManager std = compiler.getStandardFileManager(diagnostics, Locale.ROOT, StandardCharsets.UTF_8);
        final Map<String, ByteArrayOutputStream> output = new HashMap<>();

        JavaFileManager fm = new ForwardingJavaFileManager<StandardJavaFileManager>(std) {
            @Override
            public JavaFileObject getJavaFileForOutput(Location location, final String name, JavaFileObject.Kind kind,
                                                       FileObject sibling) {
                return new SimpleJavaFileObject(URI.create("mem:///" + name.replace('.', '/') + kind.extension), kind) {
                    @Override
                    public OutputStream openOutputStream() {
                        ByteArrayOutputStream bos = new ByteArrayOutputStream();
                        output.put(name, bos);
                        return bos;
                    }
                };
            }
        };

        JavaFileObject unit = new SimpleJavaFileObject(
                URI.create("string:///" + className.replace('.', '/') + JavaFileObject.Kind.SOURCE.extension),
                JavaFileObject.Kind.SOURCE) {
            @Override
            public CharSequence getCharContent(boolean ignoreEncodingErrors) {
                return source;
            }
        };

        List<String> options = Arrays.asList("-classpath", classpath, "-proc:none", "-g", "-nowarn",
                "-encoding", "UTF-8");
        StringWriter compilerOut = new StringWriter();
        boolean ok = compiler.getTask(new PrintWriter(compilerOut), fm, diagnostics, options, null,
                Collections.singletonList(unit)).call();

        if (!ok) {
            StringBuilder sb = new StringBuilder("Compilation failed:\n");
            for (Diagnostic<? extends JavaFileObject> d : diagnostics.getDiagnostics()) {
                if (d.getKind() != Diagnostic.Kind.ERROR) {
                    continue;
                }
                long line = d.getLineNumber() - lineOffset;
                sb.append("line ").append(line).append(": ").append(d.getMessage(Locale.ROOT)).append('\n');
            }
            throw new ScriptException(sb.toString().trim());
        }

        Map<String, byte[]> classes = new HashMap<>();
        for (Map.Entry<String, ByteArrayOutputStream> e : output.entrySet()) {
            classes.put(e.getKey(), e.getValue().toByteArray());
        }
        return classes;
    }

    /**
     * Launcher classes (InjectionEntry etc.), MicroEmulator (MIDP API) and the MIDlet JAR.
     */
    private static String classpathFor(EmulatorInstance instance) {
        Set<String> entries = new LinkedHashSet<>();
        try {
            entries.add(new File(ScriptRunner.class.getProtectionDomain().getCodeSource().getLocation().toURI())
                    .getPath());
        } catch (Exception ignored) {
            // fall back to java.class.path below
        }
        entries.addAll(Arrays.asList(System.getProperty("java.class.path", "").split(File.pathSeparator)));
        if (instance.getMicroemulatorPath() != null) {
            entries.add(instance.getMicroemulatorPath());
        }
        String midlet = instance.getJ2meFilePath();
        if (midlet != null && midlet.toLowerCase(Locale.ROOT).endsWith(".jar")) {
            entries.add(midlet);
        }
        entries.remove("");
        return String.join(File.pathSeparator, entries);
    }

    // ===== Execute =====

    private Result execute(EmulatorInstance instance, ClassLoader appClassLoader, Map<String, byte[]> classes,
                           String className, long timeoutMs) throws ScriptException {
        final List<String> transcript = Collections.synchronizedList(new ArrayList<String>());
        final InjectionLogger logger = new InjectionLogger(entry -> transcript.add(entry.toString()));
        final ClassLoader loader = new ScriptClassLoader(classes, ScriptRunner.class.getClassLoader(), appClassLoader);
        final AtomicReference<Throwable> failure = new AtomicReference<>();

        Class<?> cls;
        try {
            cls = loader.loadClass(className);
        } catch (ClassNotFoundException e) {
            throw new ScriptException("Compiled class not found: " + className);
        }
        if (!InjectionEntry.class.isAssignableFrom(cls)) {
            throw new ScriptException(className + " does not implement " + InjectionEntry.class.getName());
        }
        final Class<?> entryClass = cls;

        Thread worker = new XThread(() -> {
            try {
                InjectionEntry entry = (InjectionEntry) entryClass.getDeclaredConstructor().newInstance();
                entry.execute(appClassLoader, logger);
            } catch (Throwable t) {
                failure.set(t);
            }
        }, "mcp-script-" + RUN_COUNTER.incrementAndGet(), instance.getInstanceId());
        worker.setDaemon(true);
        worker.setContextClassLoader(loader);
        worker.start();

        try {
            worker.join(timeoutMs);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }

        boolean failed = true;
        StringBuilder sb = new StringBuilder();
        synchronized (transcript) {
            for (String line : transcript) {
                sb.append(line).append('\n');
            }
        }
        if (worker.isAlive()) {
            worker.interrupt();
            sb.append("[TIMEOUT] Script still running after ").append(timeoutMs)
                    .append(" ms; interrupted (it may keep running if it ignores interrupts).");
        } else if (failure.get() != null) {
            // Unwrap the snippet's checked-exception wrapper and reflective wrappers
            Throwable t = failure.get();
            while (t.getCause() != null && (t.getClass() == RuntimeException.class
                    || t instanceof java.lang.reflect.InvocationTargetException)) {
                t = t.getCause();
            }
            StringWriter sw = new StringWriter();
            t.printStackTrace(new PrintWriter(sw));
            sb.append("[EXCEPTION] ").append(trimStack(sw.toString()));
        } else {
            failed = false;
            if (sb.length() == 0) {
                sb.append("(script finished with no output)");
            }
        }
        return new Result(sb.toString().trim(), failed);
    }

    private static String trimStack(String stack) {
        String[] lines = stack.split("\r?\n");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(lines.length, 15); i++) {
            sb.append(lines[i]).append('\n');
        }
        if (lines.length > 15) {
            sb.append("\t... ").append(lines.length - 15).append(" more\n");
        }
        return sb.toString();
    }

    private static int countLines(String s) {
        int n = 0;
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) == '\n') {
                n++;
            }
        }
        return n;
    }

    /**
     * Script classes first; launcher/JDK classes from the launcher; everything else (game classes,
     * MIDP API) from the MIDlet loader, so the script sees the exact classes the running game uses.
     */
    static final class ScriptClassLoader extends ClassLoader {
        private final Map<String, byte[]> classes;
        private final ClassLoader launcher;
        private final ClassLoader app;

        ScriptClassLoader(Map<String, byte[]> classes, ClassLoader launcher, ClassLoader app) {
            super(launcher);
            this.classes = classes;
            this.launcher = launcher;
            this.app = app;
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            synchronized (getClassLoadingLock(name)) {
                Class<?> c = findLoadedClass(name);
                if (c == null) {
                    byte[] bytes = classes.get(name);
                    if (bytes != null) {
                        c = defineClass(name, bytes, 0, bytes.length);
                    } else if (isLauncherSide(name)) {
                        c = launcher.loadClass(name);
                    } else {
                        try {
                            c = app.loadClass(name);
                        } catch (ClassNotFoundException e) {
                            c = launcher.loadClass(name);
                        }
                    }
                }
                if (resolve) {
                    resolveClass(c);
                }
                return c;
            }
        }

        private static boolean isLauncherSide(String name) {
            return name.startsWith("java.") || name.startsWith("sun.") || name.startsWith("jdk.")
                    || name.startsWith("me.kitakeyos.")
                    || (name.startsWith("javax.") && !name.startsWith("javax.microedition."));
        }
    }
}
