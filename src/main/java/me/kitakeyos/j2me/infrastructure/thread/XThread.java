package me.kitakeyos.j2me.infrastructure.thread;

import me.kitakeyos.j2me.domain.emulator.model.EmulatorInstance;
import me.kitakeyos.j2me.domain.emulator.service.EmulatorRuntime;
import me.kitakeyos.j2me.domain.speed.model.SpeedAdjustable;
import me.kitakeyos.j2me.domain.speed.service.SpeedService;

import java.util.logging.Logger;

@SuppressWarnings("unused")
public class XThread extends Thread implements SpeedAdjustable {

    private static final Logger logger = Logger.getLogger(XThread.class.getName());

    /**
     * Sentinel char embedded in Thread.getName() to carry the current speed
     * multiplier across the classloader boundary to the injected SpeedHelper.
     * SOH (U+0001) is vanishingly unlikely to appear in any real thread name.
     */
    public static final char SPEED_MARKER = '\u0001';

    private final int instanceId;
    // Kill switch: set when the instance shuts down, checked by ThreadControl at every sleep/wait/yield
    private volatile boolean terminated;
    private boolean deathDelivered; // only touched by this thread
    // Base (user-visible) thread name, without the encoded speed suffix.
    private volatile String baseName;
    private volatile double speedMultiplier = 1.0;

    public XThread(String name, int instanceId) {
        super(name);
        this.instanceId = instanceId;
        this.baseName = name;
        initSpeedFromService();
        addToEmulatorInstance();
    }

    public XThread(Runnable target, String name, int instanceId) {
        super(target, name);
        this.instanceId = instanceId;
        this.baseName = name;
        initSpeedFromService();
        addToEmulatorInstance();
    }

    private void initSpeedFromService() {
        this.speedMultiplier = SpeedService.getInstance().getSpeedMultiplier(instanceId);
        applyEncodedName();
        setUncaughtExceptionHandler(QUIET_ON_TERMINATE);
    }

    /** Dying by the kill switch is expected; anything else is reported as usual. */
    private static final UncaughtExceptionHandler QUIET_ON_TERMINATE = (t, e) -> {
        if (e instanceof InstanceTerminatedError) {
            logger.fine("Thread " + t.getName() + " terminated with its instance");
            return;
        }
        UncaughtExceptionHandler fallback = Thread.getDefaultUncaughtExceptionHandler();
        if (fallback != null) {
            fallback.uncaughtException(t, e);
        } else {
            t.getThreadGroup().uncaughtException(t, e);
        }
    };

    /**
     * Reached from instrumented MIDlet bytecode, so the owning instance has to
     * be resolved through the runtime seam rather than injected.
     */
    private void addToEmulatorInstance() {
        EmulatorInstance instance = EmulatorRuntime.lookup().findInstance(instanceId);
        if (instance != null) {
            instance.addThread(this);
        } else {
            logger.info("Emulator Instance Not Found");
        }
    }

    public int getInstanceId() {
        return instanceId;
    }

    /**
     * Mark this thread for death and wake it. Thread.stop() no longer exists (JDK 20+), so the thread dies
     * at its next sleep/wait/yield instead; see {@link #checkTerminated()}.
     */
    public void terminate() {
        terminated = true;
        interrupt();
    }

    public boolean isTerminated() {
        return terminated;
    }

    /**
     * Called on this thread by ThreadControl. The first time after {@link #terminate()} it throws
     * {@link InstanceTerminatedError}, which unwinds the game loop and ends the thread. If the game swallows
     * it (catch Throwable inside its loop) the thread is parked forever instead, so it can never spin.
     */
    void checkTerminated() {
        if (!terminated || Thread.currentThread() != this) {
            return;
        }
        if (!deathDelivered) {
            deathDelivered = true;
            throw new InstanceTerminatedError();
        }
        for (;;) {
            Thread.interrupted(); // a pending interrupt would make park() return immediately
            java.util.concurrent.locks.LockSupport.park(this);
        }
    }

    @Override
    public double getSpeedMultiplier() {
        return speedMultiplier;
    }

    /**
     * Called by SpeedService when the user changes instance speed. Re-encodes
     * the thread name so the next SpeedHelper.sleep() call picks up the new
     * value without any lock or map lookup.
     */
    @Override
    public void setSpeedMultiplier(double multiplier) {
        this.speedMultiplier = multiplier;
        applyEncodedName();
    }

    /**
     * When speed is 1.0 we leave the name untouched (no marker, no parsing on
     * the sleep hot path). Only instances with a real override pay the
     * encoding cost.
     */
    private void applyEncodedName() {
        double m = this.speedMultiplier;
        String name = this.baseName;
        if (m == 1.0) {
            super.setName(name);
        } else {
            int milli = (int) (m * 1000.0 + 0.5);
            if (milli <= 0) {
                milli = 1;
            }
            super.setName(name + SPEED_MARKER + milli);
        }
    }
}
