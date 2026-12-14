package me.kitakeyos.j2me.infrastructure.thread;

/**
 * Thrown inside a game thread whose instance was shut down, to unwind it (the role ThreadDeath played
 * before Thread.stop() was removed). An Error, so the usual {@code catch (Exception e)} in game loops
 * does not swallow it.
 */
public class InstanceTerminatedError extends Error {

    public InstanceTerminatedError() {
        super("Emulator instance terminated", null, false, false); // no stack trace: it is control flow
    }
}
