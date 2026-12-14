package me.kitakeyos.j2me.infrastructure.plugin;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import me.kitakeyos.j2me.domain.emulator.model.EmulatorInstance;
import me.kitakeyos.j2me.domain.hook.annotation.Hook;
import me.kitakeyos.j2me.domain.hook.repository.HookRegistrar;
import me.kitakeyos.j2me.domain.injection.model.ExecutionHandle;
import me.kitakeyos.j2me.domain.injection.model.InjectionEntry;
import me.kitakeyos.j2me.domain.injection.model.InjectionLogger;
import me.kitakeyos.j2me.domain.plugin.model.EntryRef;
import me.kitakeyos.j2me.domain.plugin.model.Plugin;
import me.kitakeyos.j2me.domain.plugin.model.PluginDetails;
import me.kitakeyos.j2me.domain.plugin.service.PluginManager;
import me.kitakeyos.j2me.infrastructure.hook.AnnotationHookScanner;
import me.kitakeyos.j2me.infrastructure.hook.HookDispatcher;
import me.kitakeyos.j2me.infrastructure.injection.EntryRunner;

import java.io.File;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.lang.reflect.Modifier;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Plugins kept in {@code data/plugins.json}, read from their JARs.
 * <p>
 * Each JAR is copied to a temp file before loading so the original stays
 * unlocked (Windows) and can be rebuilt; a rebuilt JAR is noticed by polling
 * and read again. Each (plugin, instance) pair gets its own classloader, so
 * hook and entry state never leaks between instances, and it lives until the
 * instance stops.
 */
public final class JarPluginManager implements PluginManager {

    private static final Logger logger = Logger.getLogger(JarPluginManager.class.getName());
    private static final long POLL_SECONDS = 2;

    private final File storeFile;
    private final HookRegistrar hooks;
    private final Gson gson = new GsonBuilder().setPrettyPrinting().create();

    private final Map<String, Loaded> plugins = new LinkedHashMap<>();
    /** Every loader created for an instance, closed when it stops. */
    private final Map<Integer, List<URLClassLoader>> instanceLoaders = new HashMap<>();
    /** Loader used to run entries: key pluginId#instanceId. */
    private final Map<String, PluginClassLoader> entryLoaders = new HashMap<>();
    private final Map<Integer, List<ExecutionHandle>> running = new HashMap<>();
    /** Hook set of each instance when it started: "pluginId@stamp" list. */
    private final Map<Integer, List<String>> installedHooks = new HashMap<>();
    private final List<Runnable> listeners = new CopyOnWriteArrayList<>();

    public JarPluginManager(File storeFile, HookRegistrar hooks) {
        this.storeFile = storeFile;
        this.hooks = hooks;
        for (Plugin p : loadStore()) {
            plugins.put(p.getId(), read(p));
        }
        ScheduledExecutorService poller = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "plugin-watch");
            t.setDaemon(true);
            return t;
        });
        poller.scheduleWithFixedDelay(this::reloadChanged, POLL_SECONDS, POLL_SECONDS, TimeUnit.SECONDS);
    }

    // ===== Catalog =====

    @Override
    public synchronized List<Plugin> forApp(String appId) {
        List<Plugin> result = new ArrayList<>();
        for (Loaded l : plugins.values()) {
            if (l.plugin.getAppId().equals(appId)) {
                result.add(l.plugin);
            }
        }
        return result;
    }

    @Override
    public Plugin add(String appId, File jar) throws IOException {
        if (!jar.isFile()) {
            throw new IOException("File not found: " + jar);
        }
        String name = jar.getName().replaceFirst("(?i)\\.jar$", "");
        Plugin plugin = new Plugin(appId, name, jar.getAbsolutePath());
        Loaded loaded = read(plugin);
        synchronized (this) {
            plugins.put(plugin.getId(), loaded);
            saveStore();
        }
        fireChanged();
        return plugin;
    }

    @Override
    public void remove(String pluginId) {
        synchronized (this) {
            if (plugins.remove(pluginId) == null) {
                return;
            }
            saveStore();
        }
        fireChanged();
    }

    @Override
    public void removeForApp(String appId) {
        for (Plugin p : forApp(appId)) {
            remove(p.getId());
        }
    }

    @Override
    public void update(Plugin plugin) {
        synchronized (this) {
            saveStore();
        }
        fireChanged();
    }

    @Override
    public synchronized PluginDetails details(String pluginId) {
        Loaded l = plugins.get(pluginId);
        return l == null ? PluginDetails.EMPTY : l.details;
    }

    // ===== Entries =====

    @Override
    public synchronized List<EntryRef> entriesFor(EmulatorInstance instance) {
        List<EntryRef> result = new ArrayList<>();
        for (Loaded l : plugins.values()) {
            if (l.plugin.appliesTo(instance.getAppId(), instance.getProfileId())) {
                for (String cls : l.details.entries) {
                    result.add(new EntryRef(l.plugin.getId(), l.plugin.getName(), cls));
                }
            }
        }
        return result;
    }

    @Override
    public ExecutionHandle runEntry(EmulatorInstance instance, EntryRef entry, InjectionLogger log, Runnable onDone)
            throws Exception {
        int id = instance.getInstanceId();
        Class<?> cls;
        synchronized (this) {
            Loaded l = plugins.get(entry.pluginId);
            if (l == null || l.copy == null) {
                throw new IllegalStateException("Plugin is not loaded: " + entry.pluginName);
            }
            String key = entry.pluginId + "#" + id;
            PluginClassLoader loader = entryLoaders.get(key);
            if (loader == null || loader.copy != l.copy) {
                // first run, or the JAR was rebuilt since: older loaders stay until the instance stops
                loader = newLoader(l.copy, instance);
                entryLoaders.put(key, loader);
            }
            cls = loader.loadClass(entry.className);
        }
        ExecutionHandle[] self = new ExecutionHandle[1];
        ExecutionHandle handle = EntryRunner.start(instance, cls, log, failure -> {
            synchronized (JarPluginManager.this) {
                List<ExecutionHandle> list = running.get(id);
                if (list != null) {
                    list.remove(self[0]);
                }
            }
            onDone.run();
        });
        self[0] = handle;
        synchronized (this) {
            running.computeIfAbsent(id, k -> new ArrayList<>()).add(handle);
        }
        return handle;
    }

    // ===== Hooks =====

    @Override
    public void installHooks(EmulatorInstance instance) {
        int id = instance.getInstanceId();
        List<String> installed = new ArrayList<>();
        synchronized (this) {
            for (Loaded l : plugins.values()) {
                if (!l.plugin.appliesTo(instance.getAppId(), instance.getProfileId()) || !l.details.hasHooks()) {
                    continue;
                }
                installed.add(l.plugin.getId() + "@" + l.stamp);
                PluginClassLoader loader = newLoader(l.copy, instance);
                AnnotationHookScanner scanner = new AnnotationHookScanner(hooks);
                for (String hook : l.details.hooks) {
                    String className = hook.substring(0, hook.indexOf(' '));
                    try {
                        scanner.register(id, loader.loadClass(className));
                    } catch (Exception | LinkageError e) {
                        logger.log(Level.WARNING, "Hook " + className + " of " + l.plugin.getName()
                                + " not installed on #" + id, e);
                    }
                }
            }
            installedHooks.put(id, installed);
        }
    }

    @Override
    public synchronized boolean needsRestart(EmulatorInstance instance) {
        List<String> installed = installedHooks.get(instance.getInstanceId());
        if (installed == null) {
            return false;
        }
        List<String> now = new ArrayList<>();
        for (Loaded l : plugins.values()) {
            if (l.plugin.appliesTo(instance.getAppId(), instance.getProfileId()) && l.details.hasHooks()) {
                now.add(l.plugin.getId() + "@" + l.stamp);
            }
        }
        return !now.equals(installed);
    }

    @Override
    public void release(int instanceId) {
        List<ExecutionHandle> handles;
        List<URLClassLoader> loaders;
        synchronized (this) {
            handles = running.remove(instanceId);
            loaders = instanceLoaders.remove(instanceId);
            installedHooks.remove(instanceId);
            entryLoaders.keySet().removeIf(k -> k.endsWith("#" + instanceId));
        }
        hooks.clear(instanceId);
        if (handles != null) {
            for (ExecutionHandle h : handles) {
                h.stop();
            }
        }
        if (loaders != null) {
            for (URLClassLoader l : loaders) {
                try {
                    l.close();
                } catch (IOException ignored) {
                    // temp copy, deleted on exit
                }
            }
        }
    }

    @Override
    public void addListener(Runnable listener) {
        listeners.add(listener);
    }

    // ===== Reading JARs =====

    private Loaded read(Plugin plugin) {
        File jar = new File(plugin.getJarPath());
        if (!jar.isFile()) {
            return new Loaded(plugin, null, 0, new PluginDetails("File not found: " + jar.getPath()));
        }
        long stamp = jar.lastModified() ^ jar.length();
        File copy;
        try {
            copy = File.createTempFile("plugin_", ".jar");
            copy.deleteOnExit();
            Files.copy(jar.toPath(), copy.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            return new Loaded(plugin, null, stamp, new PluginDetails("Cannot read: " + e.getMessage()));
        }

        PluginDetails details = new PluginDetails(null);
        try (URLClassLoader scan = new URLClassLoader(new URL[] { copy.toURI().toURL() },
                getClass().getClassLoader())) {
            for (String className : classNames(copy)) {
                Class<?> c;
                try {
                    c = scan.loadClass(className);
                } catch (ClassNotFoundException | LinkageError e) {
                    details.skipped.add(className + ": " + e);
                    continue;
                }
                if (c.isInterface() || Modifier.isAbstract(c.getModifiers())) {
                    continue;
                }
                if (InjectionEntry.class.isAssignableFrom(c)) {
                    if (hasNoArgConstructor(c)) {
                        details.entries.add(className);
                    } else {
                        details.skipped.add(className + ": no public no-argument constructor");
                    }
                }
                Hook hook = c.getAnnotation(Hook.class);
                if (hook != null) {
                    details.hooks.add(className + " → " + hook.value());
                }
            }
        } catch (IOException e) {
            return new Loaded(plugin, copy, stamp, new PluginDetails("Cannot read: " + e.getMessage()));
        }
        Collections.sort(details.entries);
        logger.info("Plugin " + plugin.getName() + ": " + details.entries.size() + " entr(ies), "
                + details.hooks.size() + " hook class(es), " + details.skipped.size() + " skipped");
        return new Loaded(plugin, copy, stamp, details);
    }

    private static boolean hasNoArgConstructor(Class<?> c) {
        try {
            return Modifier.isPublic(c.getConstructor().getModifiers());
        } catch (NoSuchMethodException e) {
            return false;
        }
    }

    private static List<String> classNames(File jar) throws IOException {
        List<String> names = new ArrayList<>();
        try (JarFile jf = new JarFile(jar)) {
            Enumeration<JarEntry> entries = jf.entries();
            while (entries.hasMoreElements()) {
                String n = entries.nextElement().getName();
                if (n.endsWith(".class") && !n.contains("$") && !n.startsWith("META-INF/")) {
                    names.add(n.substring(0, n.length() - 6).replace('/', '.'));
                }
            }
        }
        return names;
    }

    private void reloadChanged() {
        List<Plugin> changed = new ArrayList<>();
        synchronized (this) {
            for (Loaded l : plugins.values()) {
                File jar = new File(l.plugin.getJarPath());
                long stamp = jar.isFile() ? jar.lastModified() ^ jar.length() : 0;
                if (stamp != l.stamp) {
                    changed.add(l.plugin);
                }
            }
        }
        if (changed.isEmpty()) {
            return;
        }
        for (Plugin p : changed) {
            Loaded fresh = read(p);
            synchronized (this) {
                if (plugins.containsKey(p.getId())) {
                    plugins.put(p.getId(), fresh);
                }
            }
            logger.info("Reloaded plugin " + p.getName());
        }
        fireChanged();
    }

    private synchronized PluginClassLoader newLoader(File copy, EmulatorInstance instance) {
        try {
            PluginClassLoader loader = new PluginClassLoader(copy, getClass().getClassLoader(), instance);
            instanceLoaders.computeIfAbsent(instance.getInstanceId(), k -> new ArrayList<>()).add(loader);
            return loader;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    // ===== Store =====

    private List<Plugin> loadStore() {
        if (!storeFile.isFile()) {
            return Collections.emptyList();
        }
        try (Reader r = Files.newBufferedReader(storeFile.toPath(), StandardCharsets.UTF_8)) {
            List<Plugin> list = gson.fromJson(r, new TypeToken<List<Plugin>>() { }.getType());
            return list == null ? Collections.<Plugin>emptyList() : list;
        } catch (Exception e) {
            logger.log(Level.WARNING, "Cannot read " + storeFile, e);
            return Collections.emptyList();
        }
    }

    private void saveStore() {
        List<Plugin> list = new ArrayList<>();
        for (Loaded l : plugins.values()) {
            list.add(l.plugin);
        }
        try (Writer w = Files.newBufferedWriter(storeFile.toPath(), StandardCharsets.UTF_8)) {
            gson.toJson(list, w);
        } catch (IOException e) {
            logger.log(Level.WARNING, "Cannot save " + storeFile, e);
        }
    }

    private void fireChanged() {
        for (Runnable l : listeners) {
            l.run();
        }
    }

    private static final class Loaded {
        final Plugin plugin;
        final File copy;
        final long stamp;
        final PluginDetails details;

        Loaded(Plugin plugin, File copy, long stamp, PluginDetails details) {
            this.plugin = plugin;
            this.copy = copy;
            this.stamp = stamp;
            this.details = details;
        }
    }

    /**
     * Plugin classes first; launcher and JDK classes from the launcher; game
     * classes from the instance's MIDlet loader (or, while the game is still
     * starting, the loader of the hooked call).
     */
    private static final class PluginClassLoader extends URLClassLoader {

        final File copy;
        private final ClassLoader launcher;
        private final EmulatorInstance instance;

        PluginClassLoader(File copy, ClassLoader launcher, EmulatorInstance instance) throws IOException {
            super(new URL[] { copy.toURI().toURL() }, launcher);
            this.copy = copy;
            this.launcher = launcher;
            this.instance = instance;
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            synchronized (getClassLoadingLock(name)) {
                Class<?> c = findLoadedClass(name);
                if (c == null) {
                    if (isLauncherSide(name)) {
                        c = launcher.loadClass(name);
                    } else {
                        try {
                            c = findClass(name);
                        } catch (ClassNotFoundException e) {
                            c = gameLoader().loadClass(name);
                        }
                    }
                }
                if (resolve) {
                    resolveClass(c);
                }
                return c;
            }
        }

        private ClassLoader gameLoader() {
            ClassLoader app = instance.getAppClassLoader();
            if (app == null) {
                app = HookDispatcher.getActiveClassLoader();
            }
            return app != null ? app : launcher;
        }

        private static boolean isLauncherSide(String name) {
            return name.startsWith("java.") || name.startsWith("sun.") || name.startsWith("jdk.")
                    || name.startsWith("me.kitakeyos.") || name.startsWith("org.objectweb.asm.")
                    || (name.startsWith("javax.") && !name.startsWith("javax.microedition."));
        }
    }
}
