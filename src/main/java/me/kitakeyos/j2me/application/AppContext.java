package me.kitakeyos.j2me.application;

import me.kitakeyos.j2me.application.config.ApplicationConfig;
import me.kitakeyos.j2me.application.emulator.LaunchService;
import me.kitakeyos.j2me.domain.application.model.J2meApplication;
import me.kitakeyos.j2me.domain.application.service.ApplicationService;
import me.kitakeyos.j2me.domain.emulator.model.EmulatorConfig;
import me.kitakeyos.j2me.domain.emulator.model.EmulatorInstance;
import me.kitakeyos.j2me.domain.emulator.repository.EmulatorConfigRepository;
import me.kitakeyos.j2me.domain.emulator.service.EmulatorRuntime;
import me.kitakeyos.j2me.domain.emulator.service.InstanceCleanupStep;
import me.kitakeyos.j2me.domain.emulator.service.InstanceLifecycleManager;
import me.kitakeyos.j2me.domain.emulator.service.InstanceManager;
import me.kitakeyos.j2me.domain.emulator.service.cleanup.EmulatorExitStep;
import me.kitakeyos.j2me.domain.emulator.service.cleanup.GraphicsCleanupStep;
import me.kitakeyos.j2me.domain.emulator.service.cleanup.NetworkCleanupStep;
import me.kitakeyos.j2me.domain.emulator.service.cleanup.PluginCleanupStep;
import me.kitakeyos.j2me.domain.emulator.service.cleanup.RegistryRemovalStep;
import me.kitakeyos.j2me.domain.emulator.service.cleanup.ResourceCleanupStep;
import me.kitakeyos.j2me.domain.emulator.service.cleanup.SpeedCleanupStep;
import me.kitakeyos.j2me.domain.emulator.service.cleanup.UiComponentCleanupStep;
import me.kitakeyos.j2me.domain.graphics.service.GraphicsOptimizationService;
import me.kitakeyos.j2me.domain.injection.service.ScriptConsole;
import me.kitakeyos.j2me.domain.monitoring.SystemMetrics;
import me.kitakeyos.j2me.domain.network.model.RouteContext;
import me.kitakeyos.j2me.domain.network.service.NetworkService;
import me.kitakeyos.j2me.domain.plugin.service.PluginManager;
import me.kitakeyos.j2me.domain.profile.model.Profile;
import me.kitakeyos.j2me.domain.profile.service.ProfileService;
import me.kitakeyos.j2me.domain.speed.service.SpeedService;
import me.kitakeyos.j2me.infrastructure.bytecode.PaintThrottleConfig;
import me.kitakeyos.j2me.infrastructure.emulator.cleanup.BytecodeCacheEvictionStep;
import me.kitakeyos.j2me.infrastructure.emulator.cleanup.ClassLoaderCleanupStep;
import me.kitakeyos.j2me.infrastructure.emulator.cleanup.HookStateCleanupStep;
import me.kitakeyos.j2me.infrastructure.emulator.cleanup.MediaCleanupStep;
import me.kitakeyos.j2me.infrastructure.emulator.cleanup.ThreadTerminationStep;
import me.kitakeyos.j2me.infrastructure.emulator.cleanup.TransformedJarCleanupStep;
import me.kitakeyos.j2me.infrastructure.hook.InMemoryHookRegistry;
import me.kitakeyos.j2me.infrastructure.injection.ScriptRunner;
import me.kitakeyos.j2me.infrastructure.input.InputSynchronizerImpl;
import me.kitakeyos.j2me.infrastructure.mcp.LauncherTools;
import me.kitakeyos.j2me.infrastructure.mcp.McpServer;
import me.kitakeyos.j2me.infrastructure.monitoring.SystemMonitorService;
import me.kitakeyos.j2me.infrastructure.network.PlainSocketOpener;
import me.kitakeyos.j2me.infrastructure.persistence.application.ApplicationRepositoryImpl;
import me.kitakeyos.j2me.infrastructure.persistence.emulator.EmulatorConfigRepositoryImpl;
import me.kitakeyos.j2me.infrastructure.persistence.network.PropertiesNetworkRuleRepository;
import me.kitakeyos.j2me.infrastructure.persistence.network.RedirectionRuleCodec;
import me.kitakeyos.j2me.infrastructure.persistence.profile.JsonProfileRepository;
import me.kitakeyos.j2me.infrastructure.plugin.JarPluginManager;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.logging.Logger;

/**
 * The composition root: the only place that names both a port and its
 * implementation. The UI gets this object and goes through it.
 */
public final class AppContext {

    private static final Logger logger = Logger.getLogger(AppContext.class.getName());

    public final ApplicationConfig config;
    public final ApplicationService apps;
    public final EmulatorConfigRepository emulators;
    public final ProfileService profiles;
    public final PluginManager plugins;
    public final InstanceManager instances;
    public final LaunchService launcher;
    public final NetworkService network = NetworkService.getInstance();
    public final ScriptConsole scripts = new ScriptRunner();
    public final SystemMetrics metrics = new SystemMonitorService();

    private final List<Consumer<String>> mcpLogListeners = new CopyOnWriteArrayList<>();
    private McpServer mcpServer;

    public AppContext() {
        config = new ApplicationConfig();
        PaintThrottleConfig.setFps(config.getMaxPaintFps());
        PaintThrottleConfig.setIdleTimeoutSeconds(config.getIdleSleepSeconds());

        apps = new ApplicationService(new ApplicationRepositoryImpl(config));
        emulators = new EmulatorConfigRepositoryImpl(config);
        profiles = new ProfileService(new JsonProfileRepository(config.getDataDirectory()));
        plugins = new JarPluginManager(new File(config.getDataDirectory(), "plugins.json"),
                InMemoryHookRegistry.getInstance());

        instances = new InstanceManager();
        instances.setInputSynchronizer(new InputSynchronizerImpl(instances));
        launcher = new LaunchService(instances, apps, emulators, profiles, plugins);

        network.configure(
                new PropertiesNetworkRuleRepository(config,
                        Collections.singletonList(new RedirectionRuleCodec())),
                new PlainSocketOpener(),
                this::routeContext);

        EmulatorRuntime.bind(instances, launcher::stop, new InstanceLifecycleManager(cleanupPipeline()));

        if (config.isMcpEnabled()) {
            try {
                applyMcpSettings();
            } catch (IOException e) {
                logger.warning("MCP server failed to start: " + e.getMessage());
            }
        }
    }

    /** Network identity of an instance: its profile, read at connect time so proxy edits apply to new connections. */
    private RouteContext routeContext(int instanceId) {
        EmulatorInstance instance = instances.findInstance(instanceId);
        if (instance == null || instance.getProfileId() == null) {
            return RouteContext.NONE;
        }
        Profile profile = profiles.get(instance.getProfileId());
        return new RouteContext(instance.getAppId(), instance.getProfileId(),
                profile != null ? profile.getProxy() : null);
    }

    /**
     * The teardown sequence, in execution order. Graphics must be restored
     * before the classloader closes, the emulator's own exit must fire before
     * threads are force-stopped, and the registry entry must outlive the exit
     * step so threads spawned during shutdown can still find their instance.
     */
    private List<InstanceCleanupStep> cleanupPipeline() {
        List<InstanceCleanupStep> steps = new ArrayList<>();
        steps.add(new GraphicsCleanupStep(GraphicsOptimizationService.getInstance()));
        steps.add(new SpeedCleanupStep(SpeedService.getInstance()));
        steps.add(new EmulatorExitStep());
        // After the game's own destroyApp (which may close players itself), before threads are stopped
        steps.add(new MediaCleanupStep());
        // Kill switch before ResourceCleanupStep's interrupt+join, so woken game threads die
        steps.add(new ThreadTerminationStep());
        steps.add(new ResourceCleanupStep());
        // Entries are dead by now: their classloaders can close
        steps.add(new PluginCleanupStep(plugins));
        steps.add(new ClassLoaderCleanupStep());
        steps.add(new TransformedJarCleanupStep());
        steps.add(new NetworkCleanupStep(network));
        steps.add(new HookStateCleanupStep());
        steps.add(new RegistryRemovalStep(instances));
        steps.add(new UiComponentCleanupStep());
        steps.add(new BytecodeCacheEvictionStep(instances));
        return steps;
    }

    // ===== Games =====

    /** Install a JAR/JAD and give it a first profile. Runs on any thread. */
    public J2meApplication install(File file, String firstProfileName) throws IOException {
        J2meApplication app = apps.addApplication(file);
        profiles.create(app.getId(), firstProfileName, defaultEmulator());
        return app;
    }

    /** Stop the game's instances and remove it with its profiles (and saves), plugins and network rules. */
    public void uninstall(J2meApplication app) {
        for (EmulatorInstance i : instances.getInstances()) {
            if (app.getId().equals(i.getAppId())) {
                launcher.stop(i);
            }
        }
        profiles.removeForApp(app.getId());
        plugins.removeForApp(app.getId());
        network.rules().removeRulesForApp(app.getId());
        apps.removeApplication(app.getId());
    }

    public void removeProfile(Profile profile) {
        EmulatorInstance running = instances.findByProfile(profile.getId());
        if (running != null) {
            launcher.stop(running);
        }
        network.rules().removeRulesForProfile(profile.getId());
        profiles.remove(profile.getId());
    }

    /** First valid emulator, or null. */
    public EmulatorConfig defaultEmulator() {
        for (EmulatorConfig e : emulators.getAll()) {
            if (e.isValid()) {
                return e;
            }
        }
        return null;
    }

    // ===== Performance =====

    public void applyPerformance(int maxFps, int idleSleepSeconds) {
        config.setMaxPaintFps(maxFps);
        config.setIdleSleepSeconds(idleSleepSeconds);
        config.saveConfiguration();
        PaintThrottleConfig.setFps(maxFps);
        PaintThrottleConfig.setIdleTimeoutSeconds(idleSleepSeconds);
    }

    /** Drop every paint while the launcher window is minimized. */
    public static void setWindowMinimized(boolean minimized) {
        PaintThrottleConfig.windowMinimized = minimized;
    }

    /** User activity, for idle-based paint sleeping. */
    public static void userActive() {
        PaintThrottleConfig.lastActivityMs = System.currentTimeMillis();
    }

    // ===== MCP =====

    /**
     * Start, restart or stop the MCP server to match the config.
     *
     * @return the endpoint URL when running, or null when disabled
     */
    public synchronized String applyMcpSettings() throws IOException {
        if (mcpServer != null) {
            mcpServer.stop();
            mcpServer = null;
        }
        if (!config.isMcpEnabled()) {
            return null;
        }
        McpServer server = new McpServer(LauncherTools.create((ScriptRunner) scripts), config.getMcpToken(),
                line -> {
                    for (Consumer<String> l : mcpLogListeners) {
                        l.accept(line);
                    }
                });
        server.start(config.getMcpPort());
        mcpServer = server;
        return mcpUrl();
    }

    public String mcpUrl() {
        return "http://127.0.0.1:" + config.getMcpPort() + McpServer.PATH;
    }

    public synchronized boolean isMcpRunning() {
        return mcpServer != null && mcpServer.isRunning();
    }

    /** Every MCP tool call, as a line; called on the server's threads. */
    public void addMcpLogListener(Consumer<String> listener) {
        mcpLogListeners.add(listener);
    }
}
