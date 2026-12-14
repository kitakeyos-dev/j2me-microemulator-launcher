package me.kitakeyos.j2me.domain.plugin.service;

import me.kitakeyos.j2me.domain.emulator.model.EmulatorInstance;
import me.kitakeyos.j2me.domain.injection.model.ExecutionHandle;
import me.kitakeyos.j2me.domain.injection.model.InjectionLogger;
import me.kitakeyos.j2me.domain.plugin.model.EntryRef;
import me.kitakeyos.j2me.domain.plugin.model.Plugin;
import me.kitakeyos.j2me.domain.plugin.model.PluginDetails;

import java.io.File;
import java.io.IOException;
import java.util.List;

/**
 * Plugins of the installed games: their JARs, entries and hooks.
 */
public interface PluginManager {

    List<Plugin> forApp(String appId);

    /** Add a JAR to a game; it is read right away. */
    Plugin add(String appId, File jar) throws IOException;

    void remove(String pluginId);

    void removeForApp(String appId);

    /** Persist a changed name, enabled flag or profile scope. */
    void update(Plugin plugin);

    PluginDetails details(String pluginId);

    /** Entries of the enabled plugins that apply to this instance's game and profile. */
    List<EntryRef> entriesFor(EmulatorInstance instance);

    /** Start an entry on a thread of the instance. */
    ExecutionHandle runEntry(EmulatorInstance instance, EntryRef entry, InjectionLogger log, Runnable onDone)
            throws Exception;

    /** Register the hooks that apply to this instance. Must run before it starts. */
    void installHooks(EmulatorInstance instance);

    /** True when the hooks that apply to this running instance changed since it started. */
    boolean needsRestart(EmulatorInstance instance);

    /** Stop the instance's entries and drop its hooks and classloaders. */
    void release(int instanceId);

    /** Notified (on any thread) when plugins are added, removed, changed or reloaded. */
    void addListener(Runnable listener);
}
