package me.kitakeyos.j2me.domain.network.service;

import me.kitakeyos.j2me.domain.network.model.ConnectionLog;
import me.kitakeyos.j2me.domain.network.model.PacketLog;
import me.kitakeyos.j2me.domain.network.model.ProxySettings;
import me.kitakeyos.j2me.domain.network.model.RedirectionRule;
import me.kitakeyos.j2me.domain.network.model.RouteContext;
import me.kitakeyos.j2me.domain.network.model.SocketRoute;
import me.kitakeyos.j2me.domain.network.model.SocketRule;
import me.kitakeyos.j2me.domain.network.model.SocketTap;
import me.kitakeyos.j2me.domain.network.repository.NetworkRuleRepository;
import me.kitakeyos.j2me.domain.network.repository.RouteContextResolver;
import me.kitakeyos.j2me.domain.network.repository.SocketOpener;

import java.io.IOException;
import java.net.Socket;
import java.net.URL;
import java.net.URLConnection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;

/**
 * Facade over the network stack: rules, connection log, packet taps and the
 * connection path used by instrumented MicroEmulator code.
 */
public class NetworkService {

    private static final Logger logger = Logger.getLogger(NetworkService.class.getName());

    public static final int MAX_LOG_SIZE = NetworkActivityLog.MAX_LOG_SIZE;
    public static final int MAX_PACKET_LOG_SIZE = NetworkActivityLog.MAX_PACKET_LOG_SIZE;

    private static final NetworkService INSTANCE = new NetworkService();

    private final NetworkEvents events = new NetworkEvents();
    private final NetworkActivityLog activityLog = new NetworkActivityLog(events);
    private final SocketTapRegistry tapRegistry = new SocketTapRegistry();

    private volatile NetworkRuleStore ruleStore;
    private volatile SocketConnector connector;

    private NetworkService() {
        // Usable before configure(): rules are in memory only and connections go straight out.
        configure(new InMemoryRuleRepository(), new DirectSocketOpener(), id -> RouteContext.NONE);
    }

    public static NetworkService getInstance() {
        return INSTANCE;
    }

    public void configure(NetworkRuleRepository repository, SocketOpener opener, RouteContextResolver contexts) {
        this.ruleStore = new NetworkRuleStore(repository, events);
        this.connector = new SocketConnector(ruleStore, activityLog, opener, contexts);
        try {
            ruleStore.load();
        } catch (RuntimeException e) {
            logger.severe("Failed to load network rules: " + e.getMessage());
        }
    }

    public NetworkRuleStore rules() {
        return ruleStore;
    }

    public NetworkActivityLog activity() {
        return activityLog;
    }

    // === Redirection Rules ===

    public void addRedirectionRule(RedirectionRule rule) {
        ruleStore.addRule(rule);
    }

    public void removeRedirectionRule(RedirectionRule rule) {
        ruleStore.removeRule(rule);
    }

    public List<RedirectionRule> getRedirectionRules() {
        return ruleStore.getRedirectionRules();
    }

    /** Persist an edit made to a rule object already in the store. */
    public void ruleChanged() {
        ruleStore.ruleChanged();
    }

    public void moveRule(SocketRule rule, int delta) {
        ruleStore.move(rule, delta);
    }

    // === Connection Logs ===

    public List<ConnectionLog> getConnectionLogs() {
        return activityLog.getConnectionLogs();
    }

    public void clearConnectionLogs() {
        activityLog.clearConnectionLogs();
    }

    /** Most recent connection attempt of an instance, or null. */
    public ConnectionLog getLastConnection(int instanceId) {
        List<ConnectionLog> logs = activityLog.getConnectionLogs();
        for (int i = logs.size() - 1; i >= 0; i--) {
            if (logs.get(i).getInstanceId() == instanceId) {
                return logs.get(i);
            }
        }
        return null;
    }

    // === Tapping Control (per-instance on/off) ===

    public void enableTapping(int instanceId) {
        tapRegistry.enableTapping(instanceId);
    }

    public void disableTapping(int instanceId) {
        tapRegistry.disableTapping(instanceId);
    }

    public boolean isTappingEnabled(int instanceId) {
        return tapRegistry.isTappingEnabled(instanceId);
    }

    // === Packet Logs ===

    public void addPacketLog(PacketLog log) {
        if (!tapRegistry.isTappingEnabled(log.getInstanceId())) {
            return;
        }
        activityLog.addPacketLog(log);
    }

    public List<PacketLog> getPacketLogs() {
        return activityLog.getPacketLogs();
    }

    public void clearPacketLogs() {
        activityLog.clearPacketLogs();
    }

    public long getTotalBytesSent() {
        return activityLog.getTotalBytesSent();
    }

    public long getTotalBytesReceived() {
        return activityLog.getTotalBytesReceived();
    }

    // === Socket Taps (stream-based data access) ===

    public SocketTap getOrCreateTap(int socketId, int instanceId, String host, int port) {
        return tapRegistry.getOrCreateTap(socketId, instanceId, host, port);
    }

    public SocketTap getTap(int socketId) {
        return tapRegistry.getTap(socketId);
    }

    public List<SocketTap> getTapsByInstance(int instanceId) {
        return tapRegistry.getTapsByInstance(instanceId);
    }

    public Map<Integer, SocketTap> getAllTaps() {
        return tapRegistry.getAllTaps();
    }

    public void removeTap(int socketId) {
        tapRegistry.removeTap(socketId);
    }

    public void removeInstanceData(int instanceId) {
        activityLog.removeInstanceData(instanceId);
        tapRegistry.closeTapsOf(instanceId);
        logger.info("Cleaned up network data for instance #" + instanceId);
    }

    // === Connections ===

    /** socket:// connections of a MIDlet. */
    public Socket createSocket(int instanceId, String host, int port) throws IOException {
        return connector.connect(instanceId, host, port);
    }

    /**
     * http:// and https:// connections of a MIDlet. Redirection rules match the
     * URL's host and port; the profile's proxy is applied. The connection
     * itself is lazy, so the log records that it was routed, not that it
     * reached the server.
     */
    public URLConnection openUrlConnection(int instanceId, URL url) throws IOException {
        String protocol = url.getProtocol();
        if (!"http".equalsIgnoreCase(protocol) && !"https".equalsIgnoreCase(protocol)) {
            return url.openConnection();
        }
        int port = url.getPort() != -1 ? url.getPort() : url.getDefaultPort();
        SocketRoute route = connector.resolve(instanceId, url.getHost(), port);
        URL target = route.isRedirected()
                ? new URL(protocol, route.getTargetHost(), route.getTargetPort(), url.getFile())
                : url;
        try {
            URLConnection connection = connector.opener().openUrl(target, route.getProxy());
            connector.log(route, true, null);
            return connection;
        } catch (IOException e) {
            connector.log(route, false, e.getMessage());
            throw e;
        }
    }

    /** What a connection from this game/profile to host:port would do, without opening it. */
    public SocketRoute previewRoute(RouteContext context, String host, int port) {
        return connector.resolve(-1, context, host, port);
    }

    /**
     * Connect to {@code host:port} through {@code proxy} and close again.
     *
     * @return round-trip time of the connect in milliseconds
     * @throws IOException with the proxy's or the network's error
     */
    public long testProxy(ProxySettings proxy, String host, int port) throws IOException {
        SocketRoute route = new SocketRoute(-1, RouteContext.NONE, host, port);
        route.useProxy(proxy);
        long start = System.nanoTime();
        try (Socket ignored = connector.opener().open(route)) {
            return (System.nanoTime() - start) / 1_000_000L;
        }
    }

    // === Listeners ===

    public void addListener(NetworkChangeListener listener) {
        events.addListener(listener);
    }

    public void removeListener(NetworkChangeListener listener) {
        events.removeListener(listener);
    }

    private static class InMemoryRuleRepository implements NetworkRuleRepository {
        @Override
        public List<SocketRule> loadAll() {
            return Collections.emptyList();
        }

        @Override
        public void saveAll(List<SocketRule> rules) {
        }
    }

    private static class DirectSocketOpener implements SocketOpener {
        @Override
        public Socket open(SocketRoute route) throws IOException {
            return new Socket(route.getTargetHost(), route.getTargetPort());
        }

        @Override
        public URLConnection openUrl(URL url, ProxySettings proxy) throws IOException {
            return url.openConnection();
        }
    }
}
