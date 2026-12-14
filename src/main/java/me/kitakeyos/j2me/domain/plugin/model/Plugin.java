package me.kitakeyos.j2me.domain.plugin.model;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * A JAR of entries and/or hooks written for one game.
 * <p>
 * The JAR is used from where the user keeps it (not copied), so rebuilding it
 * reloads the plugin.
 */
public class Plugin {

    private String id;
    private String appId;
    private String name;
    private String jarPath;
    private boolean enabled = true;
    /** Profiles it applies to; empty = every profile of the game. */
    private List<String> profileIds = new ArrayList<>();

    public Plugin() {
        // for Gson
    }

    public Plugin(String appId, String name, String jarPath) {
        this.id = UUID.randomUUID().toString();
        this.appId = appId;
        this.name = name;
        this.jarPath = jarPath;
    }

    public String getId() {
        return id;
    }

    public String getAppId() {
        return appId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getJarPath() {
        return jarPath;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public List<String> getProfileIds() {
        if (profileIds == null) {
            profileIds = new ArrayList<>();
        }
        return profileIds;
    }

    public void setProfileIds(List<String> profileIds) {
        this.profileIds = new ArrayList<>(profileIds);
    }

    /** Enabled and in scope for this profile of its game. */
    public boolean appliesTo(String appId, String profileId) {
        return enabled && this.appId.equals(appId)
                && (getProfileIds().isEmpty() || getProfileIds().contains(profileId));
    }

    @Override
    public String toString() {
        return name;
    }
}
