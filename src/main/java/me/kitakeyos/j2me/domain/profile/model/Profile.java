package me.kitakeyos.j2me.domain.profile.model;

import me.kitakeyos.j2me.domain.network.model.ProxySettings;

import java.util.UUID;

/**
 * A named, saved way to run one game: which emulator, at what size and speed,
 * through which proxy. Its save data (RMS) has its own folder, so "Main
 * account" stays "Main account" whatever instance number it happens to get.
 */
public class Profile {

    private String id;
    private String appId;
    private String name;
    private String emulatorId; // null = first available emulator
    private int displayWidth = 240;
    private int displayHeight = 320;
    private double speed = 1.0;
    private boolean fullDisplay;
    private ProxySettings proxy; // null = direct
    private long createdAt;

    public Profile() {
        // for Gson
    }

    public Profile(String appId, String name) {
        this.id = UUID.randomUUID().toString();
        this.appId = appId;
        this.name = name;
        this.createdAt = System.currentTimeMillis();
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

    public String getEmulatorId() {
        return emulatorId;
    }

    public void setEmulatorId(String emulatorId) {
        this.emulatorId = emulatorId;
    }

    public int getDisplayWidth() {
        return displayWidth;
    }

    public void setDisplayWidth(int displayWidth) {
        this.displayWidth = displayWidth;
    }

    public int getDisplayHeight() {
        return displayHeight;
    }

    public void setDisplayHeight(int displayHeight) {
        this.displayHeight = displayHeight;
    }

    public double getSpeed() {
        return speed;
    }

    public void setSpeed(double speed) {
        this.speed = speed;
    }

    public boolean isFullDisplay() {
        return fullDisplay;
    }

    public void setFullDisplay(boolean fullDisplay) {
        this.fullDisplay = fullDisplay;
    }

    public ProxySettings getProxy() {
        return proxy;
    }

    public void setProxy(ProxySettings proxy) {
        this.proxy = proxy;
    }

    public long getCreatedAt() {
        return createdAt;
    }

    /** A copy with a new id and name: same game, same settings, its own save data. */
    public Profile duplicate(String newName) {
        Profile copy = new Profile(appId, newName);
        copy.emulatorId = emulatorId;
        copy.displayWidth = displayWidth;
        copy.displayHeight = displayHeight;
        copy.speed = speed;
        copy.fullDisplay = fullDisplay;
        copy.proxy = proxy;
        return copy;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Profile && id.equals(((Profile) o).id);
    }

    @Override
    public int hashCode() {
        return id.hashCode();
    }

    @Override
    public String toString() {
        return name;
    }
}
