package me.kitakeyos.j2me.domain.network.service;

import me.kitakeyos.j2me.domain.network.model.ConnectionLog;
import me.kitakeyos.j2me.domain.network.model.RouteContext;
import me.kitakeyos.j2me.domain.network.model.SocketRoute;
import me.kitakeyos.j2me.domain.network.model.SocketRule;
import me.kitakeyos.j2me.domain.network.repository.RouteContextResolver;
import me.kitakeyos.j2me.domain.network.repository.SocketOpener;

import java.io.IOException;
import java.net.Socket;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Resolves an outbound connection through the rule pipeline and the
 * profile's proxy, opens it, and records the attempt.
 */
public class SocketConnector {

    private final NetworkRuleStore ruleStore;
    private final NetworkActivityLog activityLog;
    private final SocketOpener opener;
    private final RouteContextResolver contexts;

    public SocketConnector(NetworkRuleStore ruleStore, NetworkActivityLog activityLog, SocketOpener opener,
            RouteContextResolver contexts) {
        this.ruleStore = ruleStore;
        this.activityLog = activityLog;
        this.opener = opener;
        this.contexts = contexts;
    }

    /**
     * Open a connection for a MIDlet, applying every configured rule.
     * The attempt is logged whether it succeeds or fails.
     */
    public Socket connect(int instanceId, String host, int port) throws IOException {
        SocketRoute route = resolve(instanceId, host, port);
        boolean success = false;
        String errorMessage = null;
        try {
            Socket socket = opener.open(route);
            success = true;
            return socket;
        } catch (IOException e) {
            errorMessage = e.getMessage();
            throw e;
        } finally {
            log(route, success, errorMessage);
        }
    }

    void log(SocketRoute route, boolean success, String errorMessage) {
        activityLog.addConnectionLog(new ConnectionLog(
                route.getInstanceId(), route.getProfileId(), route.getRequestedHost(), route.getRequestedPort(),
                route.getTargetHost(), route.getTargetPort(),
                route.getProxyDescription(), success, errorMessage));
    }

    /**
     * Run the rule pipeline over a fresh route without opening anything.
     */
    public SocketRoute resolve(int instanceId, String host, int port) {
        return resolve(instanceId, contexts.resolve(instanceId), host, port);
    }

    /**
     * Preview what a connection from the given game/profile would do.
     */
    public SocketRoute resolve(int instanceId, RouteContext context, String host, int port) {
        SocketRoute route = new SocketRoute(instanceId, context, host, port);
        List<SocketRule> ordered = new ArrayList<>(ruleStore.getRules());
        ordered.sort(Comparator.comparingInt(SocketRule::order)); // stable: list order within a group
        Set<String> settledGroups = new HashSet<>();
        for (SocketRule rule : ordered) {
            if (settledGroups.contains(rule.group())) {
                continue;
            }
            if (rule.matches(route)) {
                rule.apply(route);
                settledGroups.add(rule.group());
            }
        }
        if (context.getProxy() != null) {
            route.useProxy(context.getProxy());
        }
        return route;
    }

    SocketOpener opener() {
        return opener;
    }
}
