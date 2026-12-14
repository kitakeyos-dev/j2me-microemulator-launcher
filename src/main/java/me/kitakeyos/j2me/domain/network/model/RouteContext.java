package me.kitakeyos.j2me.domain.network.model;

/**
 * Who is connecting: the game and profile behind an instance, and the proxy
 * that profile uses. Rules are scoped by these instead of by the transient
 * instance number.
 */
public final class RouteContext {

    public static final RouteContext NONE = new RouteContext(null, null, null);

    private final String appId;
    private final String profileId;
    private final ProxySettings proxy;

    public RouteContext(String appId, String profileId, ProxySettings proxy) {
        this.appId = appId;
        this.profileId = profileId;
        this.proxy = proxy;
    }

    public String getAppId() {
        return appId;
    }

    public String getProfileId() {
        return profileId;
    }

    public ProxySettings getProxy() {
        return proxy;
    }
}
