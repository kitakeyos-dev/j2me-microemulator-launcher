package me.kitakeyos.j2me.application.emulator;

import me.kitakeyos.j2me.domain.application.model.J2meApplication;
import me.kitakeyos.j2me.domain.application.service.ApplicationService;
import me.kitakeyos.j2me.domain.emulator.model.EmulatorConfig;
import me.kitakeyos.j2me.domain.emulator.model.EmulatorInstance;
import me.kitakeyos.j2me.domain.emulator.repository.EmulatorConfigRepository;
import me.kitakeyos.j2me.domain.emulator.service.EmulatorRuntime;
import me.kitakeyos.j2me.domain.emulator.service.InstanceManager;
import me.kitakeyos.j2me.domain.plugin.service.PluginManager;
import me.kitakeyos.j2me.domain.profile.model.Profile;
import me.kitakeyos.j2me.domain.profile.service.ProfileService;

import javax.swing.SwingUtilities;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Runs profiles: one instance per profile at a time.
 * <p>
 * Listeners are called on the EDT.
 */
public class LaunchService {

    private static final Logger logger = Logger.getLogger(LaunchService.class.getName());

    public interface Listener {
        /** A profile's instance was created and is starting. */
        default void onStarting(EmulatorInstance instance) {
        }

        default void onStarted(EmulatorInstance instance) {
        }

        /** Start failed; the instance is already cleaned up. */
        default void onFailed(EmulatorInstance instance, String message) {
        }

        /** Stopped by the user, by stopAll, or by the game exiting. */
        default void onStopped(EmulatorInstance instance) {
        }
    }

    private final InstanceManager instances;
    private final ApplicationService apps;
    private final EmulatorConfigRepository emulators;
    private final ProfileService profiles;
    private final PluginManager plugins;
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();
    private final Set<EmulatorInstance> stopping = ConcurrentHashMap.newKeySet();
    private final ExecutorService pool = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "launcher");
        t.setDaemon(true);
        return t;
    });

    public LaunchService(InstanceManager instances, ApplicationService apps, EmulatorConfigRepository emulators,
            ProfileService profiles, PluginManager plugins) {
        this.instances = instances;
        this.apps = apps;
        this.emulators = emulators;
        this.profiles = profiles;
        this.plugins = plugins;
    }

    public void addListener(Listener listener) {
        listeners.add(listener);
    }

    public boolean isRunning(String profileId) {
        return instances.findByProfile(profileId) != null;
    }

    /**
     * Start a profile, unless it is already running.
     *
     * @return the new instance, or null when the profile was already running
     * @throws IllegalStateException when its game or every emulator is missing
     */
    public synchronized EmulatorInstance launch(Profile profile) {
        if (isRunning(profile.getId())) {
            return null;
        }
        J2meApplication app = apps.getApplicationById(profile.getAppId());
        if (app == null) {
            throw new IllegalStateException("Game not installed");
        }
        EmulatorConfig emulator = emulatorFor(profile);
        if (emulator == null) {
            throw new IllegalStateException("No valid emulator: check Settings → Emulators");
        }

        EmulatorInstance instance = new EmulatorInstance(instances.getNextInstanceId(), emulator.getJarPath(),
                app.getFilePath(), profile.getDisplayWidth(), profile.getDisplayHeight(), profile.isFullDisplay());
        instance.bindProfile(app.getId(), app.getName(), profile.getId(), profile.getName(),
                profiles.dataDirectory(profile));
        instances.addInstance(instance);
        instance.setSpeedMultiplier(profile.getSpeed());
        plugins.installHooks(instance);
        fire(l -> l.onStarting(instance));

        pool.submit(() -> {
            try {
                EmulatorLauncher.startEmulatorInstance(instance, null);
                SwingUtilities.invokeLater(() -> {
                    instances.notifyInstanceStarted(instance);
                    fire(l -> l.onStarted(instance));
                });
            } catch (Throwable e) {
                logger.log(Level.WARNING, "Instance #" + instance.getInstanceId() + " failed to start", e);
                // Releases the ID and everything the half-started instance holds
                EmulatorRuntime.lifecycle().forceShutdown(instance);
                String message = rootMessage(e);
                SwingUtilities.invokeLater(() -> fire(l -> l.onFailed(instance, message)));
            }
        });
        return instance;
    }

    /**
     * Stop one instance in the background. Repeated calls are ignored: the
     * emulator's own exit, run during shutdown, comes back here.
     */
    public void stop(EmulatorInstance instance) {
        if (!stopping.add(instance)) {
            return;
        }
        instances.notifyInstanceStopping(instance);
        pool.submit(() -> {
            try {
                instance.shutdown();
            } finally {
                stopping.remove(instance);
                stopped(instance);
            }
        });
    }

    public void stopAll() {
        for (EmulatorInstance instance : instances.getInstances()) {
            stop(instance);
        }
    }

    private void stopped(EmulatorInstance instance) {
        Set<Integer> synced = new HashSet<>(instances.getSyncedInstanceIds());
        if (synced.remove(instance.getInstanceId())) {
            instances.setSyncedInstanceIds(synced);
        }
        SwingUtilities.invokeLater(() -> fire(l -> l.onStopped(instance)));
    }

    /** The profile's emulator, or the first valid one when it is gone. */
    private EmulatorConfig emulatorFor(Profile profile) {
        EmulatorConfig fallback = null;
        for (EmulatorConfig e : emulators.getAll()) {
            if (!e.isValid()) {
                continue;
            }
            if (e.getId().equals(profile.getEmulatorId())) {
                return e;
            }
            if (fallback == null) {
                fallback = e;
            }
        }
        return fallback;
    }

    private static String rootMessage(Throwable e) {
        Throwable t = e;
        while (t.getCause() != null && t.getCause() != t) {
            t = t.getCause();
        }
        return t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName();
    }

    private void fire(java.util.function.Consumer<Listener> event) {
        for (Listener l : listeners) {
            try {
                event.accept(l);
            } catch (RuntimeException e) {
                logger.log(Level.WARNING, "Launch listener failed", e);
            }
        }
    }
}
