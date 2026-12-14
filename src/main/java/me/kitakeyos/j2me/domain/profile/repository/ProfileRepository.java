package me.kitakeyos.j2me.domain.profile.repository;

import me.kitakeyos.j2me.domain.profile.model.Profile;

import java.io.File;
import java.util.List;

/**
 * Stores profiles and owns their data folders.
 */
public interface ProfileRepository {

    List<Profile> loadAll();

    void saveAll(List<Profile> profiles);

    /** The profile's MicroEmulator home (RMS lives here). */
    File dataDirectory(String profileId);

    /** Delete the profile's save data. */
    void deleteData(String profileId);
}
