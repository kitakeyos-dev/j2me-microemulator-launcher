package me.kitakeyos.j2me.domain.emulator.service.cleanup;

import me.kitakeyos.j2me.domain.emulator.model.EmulatorInstance;
import me.kitakeyos.j2me.domain.emulator.service.InstanceCleanupStep;
import me.kitakeyos.j2me.domain.plugin.service.PluginManager;

/**
 * Stops the instance's plugin entries and drops its hooks and plugin classloaders.
 * After the game's threads are gone, so no running entry still needs its loader.
 */
public class PluginCleanupStep implements InstanceCleanupStep {

    private final PluginManager plugins;

    public PluginCleanupStep(PluginManager plugins) {
        this.plugins = plugins;
    }

    @Override
    public String name() {
        return "plugins";
    }

    @Override
    public void clean(EmulatorInstance instance) {
        plugins.release(instance.getInstanceId());
    }
}
