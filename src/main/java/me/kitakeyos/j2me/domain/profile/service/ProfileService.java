package me.kitakeyos.j2me.domain.profile.service;

import me.kitakeyos.j2me.domain.emulator.model.EmulatorConfig;
import me.kitakeyos.j2me.domain.profile.model.Profile;
import me.kitakeyos.j2me.domain.profile.repository.ProfileRepository;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Profiles of every installed game.
 */
public class ProfileService {

    private final ProfileRepository repository;
    private final List<Profile> profiles = new CopyOnWriteArrayList<>();
    private final List<Runnable> listeners = new CopyOnWriteArrayList<>();

    public ProfileService(ProfileRepository repository) {
        this.repository = repository;
        profiles.addAll(repository.loadAll());
    }

    public List<Profile> forApp(String appId) {
        List<Profile> result = new ArrayList<>();
        for (Profile p : profiles) {
            if (p.getAppId().equals(appId)) {
                result.add(p);
            }
        }
        return result;
    }

    public Profile get(String id) {
        for (Profile p : profiles) {
            if (p.getId().equals(id)) {
                return p;
            }
        }
        return null;
    }

    /**
     * New profile for a game, sized from the emulator's defaults.
     *
     * @param emulator may be null
     */
    public Profile create(String appId, String name, EmulatorConfig emulator) {
        Profile profile = new Profile(appId, name);
        if (emulator != null) {
            profile.setEmulatorId(emulator.getId());
            profile.setDisplayWidth(emulator.getDefaultDisplayWidth());
            profile.setDisplayHeight(emulator.getDefaultDisplayHeight());
        }
        add(profile);
        return profile;
    }

    public void add(Profile profile) {
        profiles.add(profile);
        persist();
    }

    /** Persist edits made to a profile object held by this service. */
    public void update(Profile profile) {
        if (profiles.contains(profile)) {
            persist();
        }
    }

    public void remove(String profileId) {
        Profile p = get(profileId);
        if (p != null) {
            profiles.remove(p);
            repository.deleteData(profileId);
            persist();
        }
    }

    /** Drop every profile (and its save data) of an uninstalled game. */
    public void removeForApp(String appId) {
        boolean changed = false;
        for (Profile p : forApp(appId)) {
            profiles.remove(p);
            repository.deleteData(p.getId());
            changed = true;
        }
        if (changed) {
            persist();
        }
    }

    /** "base 1", "base 2", … — the first not already used by the game. */
    public String nextName(String appId, String base) {
        List<Profile> existing = forApp(appId);
        for (int n = 1; ; n++) {
            String candidate = base + " " + n;
            boolean taken = false;
            for (Profile p : existing) {
                if (p.getName().equalsIgnoreCase(candidate)) {
                    taken = true;
                    break;
                }
            }
            if (!taken) {
                return candidate;
            }
        }
    }

    public File dataDirectory(Profile profile) {
        return repository.dataDirectory(profile.getId());
    }

    public void addListener(Runnable listener) {
        listeners.add(listener);
    }

    private void persist() {
        repository.saveAll(new ArrayList<>(profiles));
        for (Runnable l : listeners) {
            l.run();
        }
    }
}
