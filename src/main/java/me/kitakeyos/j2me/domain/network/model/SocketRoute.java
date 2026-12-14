package me.kitakeyos.j2me.domain.network.model;

/**
 * Where one outbound connection actually goes: the address the game asked
 * for, the address after redirection rules, and the proxy (if any).
 */
public class SocketRoute {

    private final int instanceId;
    private final String appId;
    private final String profileId;
    private final String requestedHost;
    private final int requestedPort;

    private String targetHost;
    private int targetPort;
    private ProxySettings proxy;

    public SocketRoute(int instanceId, RouteContext context, String requestedHost, int requestedPort) {
        this.instanceId = instanceId;
        this.appId = context.getAppId();
        this.profileId = context.getProfileId();
        this.requestedHost = requestedHost;
        this.requestedPort = requestedPort;
        this.targetHost = requestedHost;
        this.targetPort = requestedPort;
    }

    public int getInstanceId() {
        return instanceId;
    }

    public String getAppId() {
        return appId;
    }

    public String getProfileId() {
        return profileId;
    }

    public String getRequestedHost() {
        return requestedHost;
    }

    public int getRequestedPort() {
        return requestedPort;
    }

    public String getTargetHost() {
        return targetHost;
    }

    public int getTargetPort() {
        return targetPort;
    }

    public void redirectTo(String host, int port) {
        this.targetHost = host;
        this.targetPort = port;
    }

    public ProxySettings getProxy() {
        return proxy;
    }

    public boolean hasProxy() {
        return proxy != null;
    }

    public String getProxyDescription() {
        return proxy == null ? null : proxy.describe();
    }

    public void useProxy(ProxySettings proxy) {
        this.proxy = proxy;
    }

    public boolean isRedirected() {
        return targetPort != requestedPort || !targetHost.equals(requestedHost);
    }

    @Override
    public String toString() {
        return String.format("SocketRoute{#%d %s:%d -> %s:%d%s}",
                instanceId, requestedHost, requestedPort, targetHost, targetPort,
                hasProxy() ? " via " + proxy.describe() : "");
    }
}
