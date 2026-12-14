package me.kitakeyos.j2me.domain.injection.model;

/**
 * A running entry or script.
 */
public interface ExecutionHandle {

    /** Ask it to stop: sets {@link InjectionContext#isStopRequested()} and interrupts its thread. */
    void stop();

    boolean isRunning();
}
