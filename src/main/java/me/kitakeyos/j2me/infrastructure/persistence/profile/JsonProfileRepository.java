package me.kitakeyos.j2me.infrastructure.persistence.profile;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import me.kitakeyos.j2me.domain.profile.model.Profile;
import me.kitakeyos.j2me.domain.profile.repository.ProfileRepository;

import java.io.File;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Stream;

/**
 * Profiles in {@code data/profiles.json}; each profile's MicroEmulator home
 * (its RMS saves) in {@code data/rms/<profileId>}.
 */
public class JsonProfileRepository implements ProfileRepository {

    private static final Logger logger = Logger.getLogger(JsonProfileRepository.class.getName());

    private final File file;
    private final File rmsRoot;
    private final Gson gson = new GsonBuilder().setPrettyPrinting().create();

    public JsonProfileRepository(File dataDirectory) {
        this.file = new File(dataDirectory, "profiles.json");
        this.rmsRoot = new File(dataDirectory, "rms");
    }

    @Override
    public List<Profile> loadAll() {
        if (!file.isFile()) {
            return Collections.emptyList();
        }
        try (Reader r = Files.newBufferedReader(file.toPath(), StandardCharsets.UTF_8)) {
            List<Profile> list = gson.fromJson(r, new TypeToken<List<Profile>>() { }.getType());
            return list == null ? Collections.<Profile>emptyList() : list;
        } catch (Exception e) {
            logger.log(Level.WARNING, "Cannot read " + file, e);
            return Collections.emptyList();
        }
    }

    @Override
    public void saveAll(List<Profile> profiles) {
        try (Writer w = Files.newBufferedWriter(file.toPath(), StandardCharsets.UTF_8)) {
            gson.toJson(profiles, w);
        } catch (IOException e) {
            logger.log(Level.WARNING, "Cannot save " + file, e);
        }
    }

    @Override
    public File dataDirectory(String profileId) {
        return new File(rmsRoot, profileId);
    }

    @Override
    public void deleteData(String profileId) {
        Path dir = dataDirectory(profileId).toPath();
        if (!Files.isDirectory(dir)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(dir)) {
            walk.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
        } catch (IOException e) {
            logger.log(Level.WARNING, "Cannot delete " + dir, e);
        }
    }
}
