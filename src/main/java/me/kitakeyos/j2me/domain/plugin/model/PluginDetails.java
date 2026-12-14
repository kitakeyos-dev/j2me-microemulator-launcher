package me.kitakeyos.j2me.domain.plugin.model;

import java.util.ArrayList;
import java.util.List;

/**
 * What a plugin JAR contained the last time it was read.
 */
public final class PluginDetails {

    public static final PluginDetails EMPTY = new PluginDetails(null);

    /** Class names implementing InjectionEntry. */
    public final List<String> entries = new ArrayList<>();
    /** "class → target" for each @Hook class. */
    public final List<String> hooks = new ArrayList<>();
    /** "class: reason" for classes that could not be loaded. */
    public final List<String> skipped = new ArrayList<>();
    /** Why the JAR could not be read at all, or null. */
    public final String error;

    public PluginDetails(String error) {
        this.error = error;
    }

    public boolean hasHooks() {
        return !hooks.isEmpty();
    }
}
