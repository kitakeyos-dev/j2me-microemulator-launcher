package me.kitakeyos.j2me.domain.network.model;

import java.util.regex.Pattern;

/**
 * Sends connections to {@code hostPattern:port} somewhere else.
 * <ul>
 *   <li>{@code hostPattern} may use {@code *} as a wildcard ({@code *.example.com}).</li>
 *   <li>{@code port} 0 matches any port; {@code targetPort} 0 keeps the requested port.</li>
 *   <li>Scope: every connection, one game ({@code scopeAppId}) or one profile ({@code scopeProfileId}).</li>
 * </ul>
 * Matched against the requested address, so chained rules cannot bounce a
 * connection through a second hop.
 */
public class RedirectionRule implements SocketRule {

    public static final String GROUP = "address";
    public static final int ORDER = 100;

    private String hostPattern;
    private int port;
    private String targetHost;
    private int targetPort;
    private String scopeAppId;     // null = every game
    private String scopeProfileId; // null = every profile of the scope game
    private boolean enabled = true;

    private transient Pattern compiled;

    public RedirectionRule(String hostPattern, int port, String targetHost, int targetPort) {
        setHostPattern(hostPattern);
        this.port = port;
        this.targetHost = targetHost;
        this.targetPort = targetPort;
    }

    public String getHostPattern() {
        return hostPattern;
    }

    public void setHostPattern(String hostPattern) {
        this.hostPattern = hostPattern.trim();
        StringBuilder regex = new StringBuilder();
        String[] parts = this.hostPattern.split("\\*", -1);
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) {
                regex.append(".*");
            }
            regex.append(Pattern.quote(parts[i]));
        }
        this.compiled = Pattern.compile(regex.toString(), Pattern.CASE_INSENSITIVE);
    }

    public int getPort() {
        return port;
    }

    public void setPort(int port) {
        this.port = port;
    }

    public String getTargetHost() {
        return targetHost;
    }

    public void setTargetHost(String targetHost) {
        this.targetHost = targetHost;
    }

    public int getTargetPort() {
        return targetPort;
    }

    public void setTargetPort(int targetPort) {
        this.targetPort = targetPort;
    }

    public String getScopeAppId() {
        return scopeAppId;
    }

    public String getScopeProfileId() {
        return scopeProfileId;
    }

    /**
     * @param appId     null for every game
     * @param profileId null for every profile of {@code appId}
     */
    public void setScope(String appId, String profileId) {
        this.scopeAppId = appId;
        this.scopeProfileId = appId == null ? null : profileId;
    }

    @Override
    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    @Override
    public String group() {
        return GROUP;
    }

    @Override
    public int order() {
        return ORDER;
    }

    public boolean matchesHost(String host) {
        return host != null && compiled.matcher(host).matches();
    }

    public boolean inScope(String appId, String profileId) {
        if (scopeAppId != null && !scopeAppId.equals(appId)) {
            return false;
        }
        return scopeProfileId == null || scopeProfileId.equals(profileId);
    }

    @Override
    public boolean matches(SocketRoute route) {
        return enabled
                && inScope(route.getAppId(), route.getProfileId())
                && (port == 0 || port == route.getRequestedPort())
                && matchesHost(route.getRequestedHost());
    }

    @Override
    public void apply(SocketRoute route) {
        route.redirectTo(targetHost, targetPort == 0 ? route.getRequestedPort() : targetPort);
    }

    @Override
    public String toString() {
        return hostPattern + ":" + (port == 0 ? "*" : String.valueOf(port)) + " -> " + targetHost + ":"
                + (targetPort == 0 ? "*" : String.valueOf(targetPort));
    }
}
