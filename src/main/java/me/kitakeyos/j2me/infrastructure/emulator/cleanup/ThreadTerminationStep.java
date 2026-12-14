package me.kitakeyos.j2me.infrastructure.emulator.cleanup;

import me.kitakeyos.j2me.domain.emulator.model.EmulatorInstance;
import me.kitakeyos.j2me.domain.emulator.service.InstanceCleanupStep;
import me.kitakeyos.j2me.infrastructure.thread.XThread;

/**
 * Flips the kill switch on every instance thread. Must run before the resource step interrupts and joins
 * them: the interrupt then wakes each thread inside a ThreadControl sleep/wait, where it dies instead of
 * looping on (Thread.stop() is unavailable on JDK 20+).
 */
public class ThreadTerminationStep implements InstanceCleanupStep {

    @Override
    public String name() {
        return "thread-termination";
    }

    @Override
    public void clean(EmulatorInstance instance) {
        for (Thread t : instance.getResourceManager().getThreads()) {
            if (t instanceof XThread && t != Thread.currentThread()) {
                ((XThread) t).terminate();
            }
        }
    }
}
