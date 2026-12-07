package me.kitakeyos.j2me.domain.application.service;

import me.kitakeyos.j2me.domain.application.model.J2meApplication;
import me.kitakeyos.j2me.domain.application.repository.ApplicationRepository;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Service for managing installed J2ME applications.
 * This is a Domain service that uses the ApplicationRepository interface
 * for persistence operations (Dependency Inversion Principle).
 */
public class ApplicationService {

    private final List<J2meApplication> applications;
    private final ApplicationRepository repository;
    private final List<ApplicationChangeListener> listeners;

    public ApplicationService(ApplicationRepository repository) {
        // COW: apps are installed on a background thread while the UI reads the list
        this.applications = new CopyOnWriteArrayList<>();
        this.repository = repository;
        this.listeners = new CopyOnWriteArrayList<>();

        loadApplications();
    }

    /**
     * Add a new application from file
     */
    public J2meApplication addApplication(File file) throws IOException {
        if (file == null || !file.exists()) {
            throw new FileNotFoundException("File not found: " + file);
        }

        // Read application info via repository
        J2meApplication app = repository.readApplicationInfo(file);

        // Check if already installed. The stored path is the cloned "<uuid>.jar", so compare
        // manifest identity + original file size (fileSize is recorded from the source file).
        String fileName = file.getName();
        Optional<J2meApplication> existing = applications.stream()
                .filter(a -> a.getFileSize() == app.getFileSize()
                        && Objects.equals(a.getName(), app.getName())
                        && Objects.equals(a.getVendor(), app.getVendor())
                        && Objects.equals(a.getVersion(), app.getVersion()))
                .findFirst();

        if (existing.isPresent()) {
            throw new IllegalArgumentException("Application already installed: " + existing.get().getName());
        }

        // Copy/clone the JAR/JAD file to apps directory via repository
        String fileExtension = fileName.substring(fileName.lastIndexOf('.'));
        String clonedFileName = app.getId() + fileExtension;

        try {
            File clonedFile = repository.copyFileToAppsDirectory(file, clonedFileName);

            // Transform JAR for speed control (inject SpeedHelper class)
            if (clonedFileName.toLowerCase().endsWith(".jar")) {
                try {
                    java.nio.file.Path transformedJar = me.kitakeyos.j2me.infrastructure.bytecode.JarTransformer
                            .transformJar(
                                    clonedFile.toPath());
                    // Delete original and rename transformed
                    java.nio.file.Files.delete(clonedFile.toPath());
                    java.nio.file.Files.move(transformedJar, clonedFile.toPath());
                } catch (Exception e) {
                    // Log but don't fail - speed control just won't work
                    java.util.logging.Logger.getLogger(getClass().getName())
                            .warning("JAR transformation failed: " + e.getMessage() + " - speed control may not work");
                }
            }

            app.setFilePath(clonedFile.getAbsolutePath());
        } catch (IOException e) {
            throw new IOException("Failed to copy application file: " + e.getMessage(), e);
        }

        // Save icon to disk if available via repository
        try {
            repository.saveIcon(app);
        } catch (IOException e) {
            // Ignore icon save errors
            app.setIconPath(null);
        }

        applications.add(app);
        saveApplications();
        notifyApplicationAdded(app);

        return app;
    }

    /**
     * Remove an application
     */
    public boolean removeApplication(String appId) {
        Optional<J2meApplication> app = applications.stream()
                .filter(a -> a.getId().equals(appId))
                .findFirst();

        if (app.isPresent()) {
            J2meApplication application = app.get();

            // Delete files via repository
            repository.deleteApplicationFiles(application);

            applications.remove(application);
            saveApplications();
            notifyApplicationRemoved(application);
            return true;
        }

        return false;
    }

    /**
     * Get all installed applications
     */
    public List<J2meApplication> getApplications() {
        return new ArrayList<>(applications);
    }

    /**
     * Get application by ID
     */
    public J2meApplication getApplicationById(String id) {
        return applications.stream()
                .filter(app -> app.getId().equals(id))
                .findFirst()
                .orElse(null);
    }

    /**
     * Get application count
     */
    public int getApplicationCount() {
        return applications.size();
    }

    /**
     * Save applications via repository
     */
    private void saveApplications() {
        repository.saveAllApplications(applications);
    }

    /**
     * Load applications via repository
     */
    private void loadApplications() {
        List<J2meApplication> loaded = repository.loadAllApplications();
        applications.clear();
        applications.addAll(loaded);
    }

    // Listener management

    public void addApplicationChangeListener(ApplicationChangeListener listener) {
        listeners.add(listener);
    }

    public void removeApplicationChangeListener(ApplicationChangeListener listener) {
        listeners.remove(listener);
    }

    private void notifyApplicationAdded(J2meApplication app) {
        for (ApplicationChangeListener listener : listeners) {
            listener.onApplicationAdded(app);
        }
    }

    private void notifyApplicationRemoved(J2meApplication app) {
        for (ApplicationChangeListener listener : listeners) {
            listener.onApplicationRemoved(app);
        }
    }

    /**
     * Listener interface for application changes
     */
    public interface ApplicationChangeListener {
        void onApplicationAdded(J2meApplication app);

        void onApplicationRemoved(J2meApplication app);
    }
}
