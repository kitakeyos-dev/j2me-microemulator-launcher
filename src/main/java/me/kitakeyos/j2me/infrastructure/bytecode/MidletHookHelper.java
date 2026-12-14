package me.kitakeyos.j2me.infrastructure.bytecode;

import me.kitakeyos.j2me.domain.hook.repository.HookLookup;
import me.kitakeyos.j2me.infrastructure.hook.InMemoryHookRegistry;
import org.objectweb.asm.ClassVisitor;

import java.util.logging.Logger;

/**
 * Helper invoked by patched MicroEmulator ClassPreprocessor to wrap
 * the class visitor chain with HookClassVisitor for MIDlet classes.
 */
public final class MidletHookHelper {

    private static final Logger logger = Logger.getLogger(MidletHookHelper.class.getName());

    private MidletHookHelper() {
    }

    public static ClassVisitor wrap(ClassVisitor cv) {
        // Always: lets a stopped instance's game threads be killed at their next sleep/wait/yield
        cv = new ThreadControlVisitor(cv);
        HookLookup lookup = InMemoryHookRegistry.getInstance();
        if (lookup.hasAnyHooks(HookLookup.ALL_INSTANCES)) {
            ModificationTracker tracker = new ModificationTracker();
            logger.fine("Wrapping MIDlet visitor with HookClassVisitor");
            return new HookClassVisitor(cv, HookLookup.ALL_INSTANCES, tracker, lookup);
        }
        return cv;
    }
}
