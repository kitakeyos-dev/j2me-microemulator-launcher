package me.kitakeyos.j2me.infrastructure.injection;

import me.kitakeyos.j2me.domain.emulator.model.EmulatorInstance;
import me.kitakeyos.j2me.domain.injection.model.ExecutionHandle;
import me.kitakeyos.j2me.domain.injection.model.InjectionContext;
import me.kitakeyos.j2me.domain.injection.model.InjectionEntry;
import me.kitakeyos.j2me.domain.injection.model.InjectionLogger;
import me.kitakeyos.j2me.infrastructure.thread.InstanceTerminatedError;
import me.kitakeyos.j2me.infrastructure.thread.XThread;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.lang.reflect.InvocationTargetException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * Runs an {@link InjectionEntry} on an {@link XThread} of its instance, so it is
 * stopped with the instance and follows its speed. Plugin entries and scripts
 * both go through here.
 */
public final class EntryRunner {

    private static final AtomicInteger COUNTER = new AtomicInteger();

    private EntryRunner() {
    }

    /**
     * @param onDone gets the failure, or null when the entry returned or was stopped
     */
    public static ExecutionHandle start(EmulatorInstance instance, Class<?> entryClass, InjectionLogger log,
            Consumer<Throwable> onDone) {
        ClassLoader app = instance.getAppClassLoader();
        if (app == null) {
            throw new IllegalStateException("Instance #" + instance.getInstanceId() + " has not finished starting");
        }
        if (!InjectionEntry.class.isAssignableFrom(entryClass)) {
            throw new IllegalArgumentException(entryClass.getName() + " does not implement InjectionEntry");
        }
        InjectionContext ctx = new InjectionContext(instance.getInstanceId(), instance.getAppName(),
                instance.getProfileName(), app, log);

        XThread worker = new XThread(() -> {
            Throwable failure = null;
            try {
                InjectionEntry entry = (InjectionEntry) entryClass.getDeclaredConstructor().newInstance();
                entry.execute(ctx);
            } catch (InstanceTerminatedError e) {
                throw e; // instance stopped under it
            } catch (Throwable t) {
                Throwable cause = unwrap(t);
                if (cause instanceof InterruptedException) {
                    log.warn("Stopped");
                } else {
                    failure = cause;
                    log.error(stackTrace(cause));
                }
            } finally {
                onDone.accept(failure);
            }
        }, "entry-" + entryClass.getSimpleName() + "-" + COUNTER.incrementAndGet(), instance.getInstanceId());
        worker.setDaemon(true);
        worker.setContextClassLoader(entryClass.getClassLoader());
        worker.start();

        return new ExecutionHandle() {
            @Override
            public void stop() {
                ctx.requestStop();
                worker.interrupt();
            }

            @Override
            public boolean isRunning() {
                return worker.isAlive();
            }
        };
    }

    /** Strip reflective and checked-exception wrappers. */
    private static Throwable unwrap(Throwable t) {
        while (t.getCause() != null && (t.getClass() == RuntimeException.class
                || t instanceof InvocationTargetException)) {
            t = t.getCause();
        }
        return t;
    }

    static String stackTrace(Throwable t) {
        StringWriter sw = new StringWriter();
        t.printStackTrace(new PrintWriter(sw));
        String[] lines = sw.toString().split("\r?\n");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(lines.length, 15); i++) {
            sb.append(lines[i]).append('\n');
        }
        if (lines.length > 15) {
            sb.append("\t... ").append(lines.length - 15).append(" more");
        }
        return sb.toString().trim();
    }
}
