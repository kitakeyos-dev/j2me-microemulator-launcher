package me.kitakeyos.j2me.infrastructure.injection;

import me.kitakeyos.j2me.domain.emulator.model.EmulatorInstance;
import me.kitakeyos.j2me.domain.injection.model.InjectionEntry;
import me.kitakeyos.j2me.domain.injection.model.InjectionLogger;
import me.kitakeyos.j2me.domain.injection.model.ExecutionHandle;
import me.kitakeyos.j2me.domain.injection.service.ScriptConsole;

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
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Compiles Java source in memory and runs it inside a running emulator instance.
 * <p>
 * Two input forms:
 * <ul>
 *   <li><b>Snippet</b> (default): a method body. It sees {@code ctx} ({@link
 *   me.kitakeyos.j2me.domain.injection.model.InjectionContext}), {@code app} (the MIDlet ClassLoader),
 *   {@code log} and the helpers {@code cls}, {@code get}, {@code set}, {@code call}, {@code fields},
 *   {@code print}, {@code stopped()}; an optional {@code return x;} is reported as the result.</li>
 *   <li><b>Full class</b>: any source declaring a class that implements {@link InjectionEntry}.</li>
 * </ul>
 * The MIDlet JAR and MicroEmulator JAR are on the compile classpath, so game classes (including
 * default-package obfuscated ones) can be referenced directly. It runs through {@link EntryRunner}, like
 * plugin entries.
 */
public class ScriptRunner implements ScriptConsole {

    private static final String SNIPPET_CLASS = "McpScript";
    private static final Pattern PACKAGE = Pattern.compile("^\\s*package\\s+([\\w.]+)\\s*;", Pattern.MULTILINE);
    private static final Pattern PUBLIC_CLASS = Pattern.compile("public\\s+(?:final\\s+)?class\\s+(\\w+)");

    private static final String SNIPPET_PREFIX =
            "import java.util.*;\n"
            + "import java.lang.reflect.*;\n"
            + "import me.kitakeyos.j2me.domain.injection.model.*;\n"
            + "public class " + SNIPPET_CLASS + " implements InjectionEntry {\n"
            + "  private InjectionContext ctx; private ClassLoader app; private InjectionLogger log;\n"
            + "  public void execute(InjectionContext ctx) throws Exception {\n"
            + "    this.ctx = ctx; this.app = ctx.appClassLoader(); this.log = ctx.log();\n"
            + "    Object r = run(); if (r != null) log.success(\"result: \" + str(r));\n"
            + "  }\n"
            + "  private Object run() throws Exception {\n"
            // if (true) keeps the trailing 'return null' reachable whether or not the body returns
            + "    if (true) {\n";
    private static final String SNIPPET_SUFFIX =
            "\n    }\n"
            + "    return null;\n"
            + "  }\n"
            + "  Class<?> cls(String n) throws Exception { return ctx.cls(n); }\n"
            + "  Object get(Object t, String n) throws Exception { return ctx.get(t, n); }\n"
            + "  void set(Object t, String n, Object v) throws Exception { ctx.set(t, n, v); }\n"
            + "  Object call(Object t, String n, Object... a) throws Exception { return ctx.call(t, n, a); }\n"
            + "  String fields(Object t) throws Exception { return ctx.fields(t); }\n"
            + "  void print(Object o) { ctx.print(o); }\n"
            + "  boolean stopped() { return ctx.isStopRequested(); }\n"
            + "  static String str(Object o) { return InjectionContext.str(o); }\n"
            + "}\n";
    private static final int SNIPPET_LINE_OFFSET = countLines(SNIPPET_PREFIX);

    /** Thrown for compile errors and unusable environments; the message is shown as is. */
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

    @Override
    public boolean isAvailable() {
        return isCompilerAvailable();
    }

    @Override
    public ExecutionHandle start(EmulatorInstance instance, String source, InjectionLogger log, Runnable onDone)
            throws ScriptException {
        return start(instance, source, log, failure -> onDone.run());
    }

    /**
     * Compile and run, for MCP: returns the log transcript and never blocks longer than {@code timeoutMs}.
     */
    public Result run(EmulatorInstance instance, String source, long timeoutMs) throws ScriptException {
        List<String> transcript = Collections.synchronizedList(new ArrayList<String>());
        InjectionLogger log = new InjectionLogger(entry -> transcript.add(entry.toString()));
        AtomicReference<Throwable> failure = new AtomicReference<>();
        CountDownLatch done = new CountDownLatch(1);

        ExecutionHandle handle = start(instance, source, log, t -> {
            failure.set(t);
            done.countDown();
        });
        boolean finished;
        try {
            finished = done.await(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            finished = false;
        }

        StringBuilder sb = new StringBuilder();
        synchronized (transcript) {
            for (String line : transcript) {
                sb.append(line).append('\n');
            }
        }
        if (!finished) {
            handle.stop();
            sb.append("[TIMEOUT] Script still running after ").append(timeoutMs)
                    .append(" ms; interrupted (it may keep running if it ignores interrupts).");
            return new Result(sb.toString().trim(), true);
        }
        if (sb.length() == 0) {
            sb.append("(script finished with no output)");
        }
        return new Result(sb.toString().trim(), failure.get() != null);
    }

    private ExecutionHandle start(EmulatorInstance instance, String source, InjectionLogger log,
            Consumer<Throwable> onDone) throws ScriptException {
        ClassLoader appClassLoader = instance.getAppClassLoader();
        if (appClassLoader == null) {
            throw new ScriptException("Instance #" + instance.getInstanceId() + " has not finished starting");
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

        Map<String, byte[]> classes = compile(className, unit, classpathFor(instance),
                fullClass ? 0 : SNIPPET_LINE_OFFSET);
        ClassLoader loader = new ScriptClassLoader(classes, ScriptRunner.class.getClassLoader(), appClassLoader);
        Class<?> cls;
        try {
            cls = loader.loadClass(className);
        } catch (ClassNotFoundException e) {
            throw new ScriptException("Compiled class not found: " + className);
        }
        if (!InjectionEntry.class.isAssignableFrom(cls)) {
            throw new ScriptException(className + " does not implement " + InjectionEntry.class.getName());
        }
        return EntryRunner.start(instance, cls, log, onDone);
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
