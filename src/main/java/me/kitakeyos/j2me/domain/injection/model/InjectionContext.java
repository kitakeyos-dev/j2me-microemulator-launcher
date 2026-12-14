package me.kitakeyos.j2me.domain.injection.model;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;

/**
 * What an {@link InjectionEntry} gets: the instance it runs in, the game's
 * classes, a log, and reflection helpers that reach private members and
 * walk superclasses.
 * <p>
 * Helper targets are an object, a {@code Class} (static members) or a class
 * name {@code String} (static members, resolved in the game's classloader).
 */
public class InjectionContext {

    private final int instanceId;
    private final String appName;
    private final String profileName;
    private final ClassLoader appClassLoader;
    private final InjectionLogger log;
    private volatile boolean stopRequested;

    public InjectionContext(int instanceId, String appName, String profileName, ClassLoader appClassLoader,
            InjectionLogger log) {
        this.instanceId = instanceId;
        this.appName = appName;
        this.profileName = profileName;
        this.appClassLoader = appClassLoader;
        this.log = log;
    }

    public int instanceId() {
        return instanceId;
    }

    public String appName() {
        return appName;
    }

    public String profileName() {
        return profileName;
    }

    /** The MIDlet's classloader: the exact classes the running game uses. */
    public ClassLoader appClassLoader() {
        return appClassLoader;
    }

    public InjectionLogger log() {
        return log;
    }

    /** True once the user pressed Stop or the instance is shutting down. Long loops should check it. */
    public boolean isStopRequested() {
        return stopRequested || Thread.currentThread().isInterrupted();
    }

    public void requestStop() {
        stopRequested = true;
    }

    // === Reflection helpers ===

    public Class<?> cls(String name) throws ClassNotFoundException {
        return Class.forName(name, true, appClassLoader);
    }

    public Object get(Object target, String field) throws Exception {
        return field(owner(target), field).get(receiver(target));
    }

    public void set(Object target, String field, Object value) throws Exception {
        field(owner(target), field).set(receiver(target), value);
    }

    /** Call the first method with this name and argument count, searching superclasses. */
    public Object call(Object target, String method, Object... args) throws Exception {
        for (Class<?> k = owner(target); k != null; k = k.getSuperclass()) {
            for (Method m : k.getDeclaredMethods()) {
                if (m.getName().equals(method) && m.getParameterTypes().length == args.length) {
                    m.setAccessible(true);
                    try {
                        return m.invoke(receiver(target), args);
                    } catch (InvocationTargetException e) {
                        if (e.getCause() instanceof Exception) {
                            throw (Exception) e.getCause();
                        }
                        throw e;
                    }
                }
            }
        }
        throw new NoSuchMethodException(owner(target).getName() + "." + method + "/" + args.length);
    }

    /** The fields of an object (or the static fields of a class) with their values, one per line. */
    public String fields(Object target) throws Exception {
        StringBuilder sb = new StringBuilder();
        boolean statics = target instanceof Class || target instanceof String;
        for (Class<?> k = owner(target); k != null && k != Object.class; k = k.getSuperclass()) {
            for (Field f : k.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers()) != statics) {
                    continue;
                }
                f.setAccessible(true);
                sb.append(k.getName()).append('.').append(f.getName()).append(" : ")
                        .append(f.getType().getSimpleName()).append(" = ")
                        .append(str(f.get(statics ? null : target))).append('\n');
            }
        }
        return sb.toString();
    }

    public void print(Object o) {
        log.info(str(o));
    }

    /** Readable form of any value, arrays included; long strings are cut. */
    public static String str(Object o) {
        if (o == null) {
            return "null";
        }
        String s;
        if (o instanceof Object[]) {
            s = Arrays.deepToString((Object[]) o);
        } else if (o instanceof int[]) {
            s = Arrays.toString((int[]) o);
        } else if (o instanceof byte[]) {
            s = Arrays.toString((byte[]) o);
        } else if (o instanceof short[]) {
            s = Arrays.toString((short[]) o);
        } else if (o instanceof long[]) {
            s = Arrays.toString((long[]) o);
        } else if (o instanceof char[]) {
            s = Arrays.toString((char[]) o);
        } else if (o instanceof boolean[]) {
            s = Arrays.toString((boolean[]) o);
        } else if (o instanceof float[]) {
            s = Arrays.toString((float[]) o);
        } else if (o instanceof double[]) {
            s = Arrays.toString((double[]) o);
        } else {
            s = String.valueOf(o);
        }
        return s.length() > 2000 ? s.substring(0, 2000) + "..." : s;
    }

    private static Field field(Class<?> c, String name) throws NoSuchFieldException {
        for (Class<?> k = c; k != null; k = k.getSuperclass()) {
            try {
                Field f = k.getDeclaredField(name);
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException ignored) {
                // try the superclass
            }
        }
        throw new NoSuchFieldException(c.getName() + "." + name);
    }

    private Class<?> owner(Object target) throws ClassNotFoundException {
        if (target instanceof Class) {
            return (Class<?>) target;
        }
        return target instanceof String ? cls((String) target) : target.getClass();
    }

    private static Object receiver(Object target) {
        return target instanceof Class || target instanceof String ? null : target;
    }
}
