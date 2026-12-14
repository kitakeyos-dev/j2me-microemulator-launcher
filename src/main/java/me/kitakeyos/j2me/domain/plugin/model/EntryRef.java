package me.kitakeyos.j2me.domain.plugin.model;

/**
 * One runnable entry of a plugin.
 */
public final class EntryRef {

    public final String pluginId;
    public final String pluginName;
    public final String className;

    public EntryRef(String pluginId, String pluginName, String className) {
        this.pluginId = pluginId;
        this.pluginName = pluginName;
        this.className = className;
    }

    public String simpleName() {
        return className.substring(className.lastIndexOf('.') + 1);
    }

    @Override
    public String toString() {
        return pluginName + " ▸ " + simpleName();
    }
}
