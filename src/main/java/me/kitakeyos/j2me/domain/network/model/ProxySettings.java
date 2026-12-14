package me.kitakeyos.j2me.domain.network.model;

import java.util.Objects;

/**
 * An outbound proxy: where to tunnel a profile's connections through.
 * Immutable; a profile holds at most one.
 */
public final class ProxySettings {

    public enum Type {
        SOCKS,
        HTTP
    }

    private final Type type;
    private final String host;
    private final int port;
    private final String username; // null or empty = no authentication
    private final String password;

    public ProxySettings(Type type, String host, int port, String username, String password) {
        this.type = Objects.requireNonNull(type, "type");
        this.host = Objects.requireNonNull(host, "host").trim();
        this.port = port;
        this.username = username == null || username.isEmpty() ? null : username;
        this.password = this.username == null ? null : password;
    }

    public Type getType() {
        return type;
    }

    public String getHost() {
        return host;
    }

    public int getPort() {
        return port;
    }

    public String getUsername() {
        return username;
    }

    public String getPassword() {
        return password;
    }

    public boolean hasAuthentication() {
        return username != null;
    }

    /** Short label for logs and badges; never includes the password. */
    public String describe() {
        return type + " " + host + ":" + port + (hasAuthentication() ? " (" + username + ")" : "");
    }

    /**
     * Parse one proxy-pool line: {@code host:port} or {@code host:port:user:pass}.
     *
     * @return the proxy, or null for a blank or malformed line
     */
    public static ProxySettings parse(String line, Type type) {
        if (line == null) {
            return null;
        }
        String[] parts = line.trim().split(":", 4);
        if (parts.length != 2 && parts.length != 4 || parts[0].isEmpty()) {
            return null;
        }
        int port;
        try {
            port = Integer.parseInt(parts[1].trim());
        } catch (NumberFormatException e) {
            return null;
        }
        if (port < 1 || port > 65535) {
            return null;
        }
        return parts.length == 4
                ? new ProxySettings(type, parts[0], port, parts[2], parts[3])
                : new ProxySettings(type, parts[0], port, null, null);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof ProxySettings)) {
            return false;
        }
        ProxySettings that = (ProxySettings) o;
        return port == that.port && type == that.type && host.equals(that.host)
                && Objects.equals(username, that.username) && Objects.equals(password, that.password);
    }

    @Override
    public int hashCode() {
        return Objects.hash(type, host, port, username);
    }

    @Override
    public String toString() {
        return describe();
    }
}
