package me.kitakeyos.j2me.infrastructure.emulator.cleanup;

import me.kitakeyos.j2me.domain.emulator.model.EmulatorInstance;
import me.kitakeyos.j2me.domain.emulator.service.InstanceCleanupStep;
import me.kitakeyos.j2me.infrastructure.media.MediaPlayerRegistry;

/**
 * Closes the instance's MMAPI players. MIDI/sampled audio plays on Java Sound threads that outlive the
 * instance, so without this the game's music keeps playing after the instance is stopped.
 */
public class MediaCleanupStep implements InstanceCleanupStep {

    @Override
    public String name() {
        return "media";
    }

    @Override
    public void clean(EmulatorInstance instance) {
        MediaPlayerRegistry.closeAll(instance.getInstanceId());
    }
}
