package me.kitakeyos.j2me.infrastructure.thread;

/**
 * Runtime replacements for the blocking calls in MIDlet code ({@code Thread.sleep}, {@code Thread.yield},
 * {@code Object.wait}), wired in by {@link me.kitakeyos.j2me.infrastructure.bytecode.ThreadControlVisitor}.
 * <p>
 * They behave like the originals (sleep also applies the instance speed multiplier, replacing the
 * install-time SpeedHelper) but first check the thread's kill switch, which is how a stopped instance's
 * threads actually die now that Thread.stop() is gone.
 */
public final class ThreadControl {

    private ThreadControl() {
    }

    public static void sleep(long millis) throws InterruptedException {
        XThread x = current();
        if (x != null) {
            x.checkTerminated();
            double m = x.getSpeedMultiplier();
            if (m > 0 && m != 1.0) {
                millis = (long) (millis / m);
            }
        }
        try {
            if (millis > 0) {
                Thread.sleep(millis);
            }
        } finally {
            // terminate() interrupts: the thread wakes here and must die rather than return to the game
            if (x != null) {
                x.checkTerminated();
            }
        }
    }

    public static void yieldThread() {
        XThread x = current();
        if (x != null) {
            x.checkTerminated();
        }
        Thread.yield();
    }

    public static void waitOn(Object monitor) throws InterruptedException {
        XThread x = current();
        if (x != null) {
            x.checkTerminated();
        }
        try {
            monitor.wait();
        } finally {
            if (x != null) {
                x.checkTerminated();
            }
        }
    }

    public static void waitOn(Object monitor, long millis) throws InterruptedException {
        XThread x = current();
        if (x != null) {
            x.checkTerminated();
        }
        try {
            monitor.wait(millis);
        } finally {
            if (x != null) {
                x.checkTerminated();
            }
        }
    }

    private static XThread current() {
        Thread t = Thread.currentThread();
        return t instanceof XThread ? (XThread) t : null;
    }
}
