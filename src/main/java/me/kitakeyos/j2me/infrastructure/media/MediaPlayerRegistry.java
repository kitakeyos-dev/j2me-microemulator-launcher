package me.kitakeyos.j2me.infrastructure.media;

import me.kitakeyos.j2me.infrastructure.classloader.EmulatorClassLoader;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

/**
 * Tracks every MMAPI {@code Player} MicroEmulator creates, per instance, so shutdown can close them.
 * <p>
 * MIDI and sampled playback run on Java Sound's own threads, which are not instance threads; without an
 * explicit {@code close()} a game's music keeps playing after its instance is gone.
 * {@link me.kitakeyos.j2me.infrastructure.bytecode.MediaPlayerTrackingVisitor} injects the
 * {@link #register} call into the player constructors.
 */
public final class MediaPlayerRegistry {

    private static final Logger logger = Logger.getLogger(MediaPlayerRegistry.class.getName());

    // Weak: a player the game dropped must stay collectable
    private static final Map<Integer, Set<Object>> PLAYERS = new ConcurrentHashMap<>();

    private MediaPlayerRegistry() {
    }

    /**
     * Called from injected bytecode at the end of each player constructor. Must never throw.
     */
    public static void register(Object player) {
        try {
            ClassLoader loader = player.getClass().getClassLoader();
            if (!(loader instanceof EmulatorClassLoader)) {
                return;
            }
            int instanceId = ((EmulatorClassLoader) loader).getInstanceId();
            Set<Object> set = PLAYERS.computeIfAbsent(instanceId,
                    k -> Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<Object, Boolean>())));
            set.add(player);
        } catch (Throwable ignored) {
            // never break the game's player creation
        }
    }

    /**
     * Close every live player of the instance and forget them.
     *
     * @return how many players were closed
     */
    public static int closeAll(int instanceId) {
        Set<Object> set = PLAYERS.remove(instanceId);
        if (set == null) {
            return 0;
        }
        List<Object> players;
        synchronized (set) {
            players = new ArrayList<>(set);
        }
        int closed = 0;
        for (Object p : players) {
            try {
                Method close = p.getClass().getMethod("close");
                close.setAccessible(true); // player classes are package-private
                close.invoke(p);
                closed++;
            } catch (Throwable t) {
                logger.fine("Could not close player " + p.getClass().getName() + ": " + t);
            }
        }
        logger.info("Closed " + closed + " media player(s) for instance #" + instanceId);
        return closed;
    }
}
