package me.kitakeyos.j2me.domain.network.service;

import me.kitakeyos.j2me.domain.network.model.ConnectionLog;
import me.kitakeyos.j2me.domain.network.model.PacketLog;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Bounded history of connection attempts and captured packets, plus the
 * running byte totals derived from them.
 * <p>
 * Totals are kept as atomics because packets are logged from MIDlet threads
 * while the monitor UI reads them from the EDT.
 */
public class NetworkActivityLog {

    public static final int MAX_LOG_SIZE = 1000;
    public static final int MAX_PACKET_LOG_SIZE = 5000;

    // Bounded FIFOs guarded by their own monitor: O(1) add/trim per packet,
    // where CopyOnWriteArrayList copied the whole array twice once full.
    private final Deque<ConnectionLog> connectionLogs = new ArrayDeque<>();
    private final Deque<PacketLog> packetLogs = new ArrayDeque<>();

    private final AtomicLong totalBytesSent = new AtomicLong();
    private final AtomicLong totalBytesReceived = new AtomicLong();

    private final NetworkEvents events;

    public NetworkActivityLog(NetworkEvents events) {
        this.events = events;
    }

    // === Connection logs ===

    public void addConnectionLog(ConnectionLog log) {
        synchronized (connectionLogs) {
            connectionLogs.addLast(log);
            trim(connectionLogs, MAX_LOG_SIZE);
        }
        events.fireLogAdded(log);
    }

    /** Snapshot copy, safe to iterate while logging continues. */
    public List<ConnectionLog> getConnectionLogs() {
        synchronized (connectionLogs) {
            return new ArrayList<>(connectionLogs);
        }
    }

    public void clearConnectionLogs() {
        synchronized (connectionLogs) {
            connectionLogs.clear();
        }
        events.fireLogsCleared();
    }

    // === Packet logs ===

    /**
     * Record a captured packet and fold its length into the running totals.
     * Callers are responsible for checking that capture is enabled.
     */
    public void addPacketLog(PacketLog log) {
        synchronized (packetLogs) {
            packetLogs.addLast(log);
            counterFor(log).addAndGet(log.getLength());
            trim(packetLogs, MAX_PACKET_LOG_SIZE);
        }
        events.firePacketLogAdded(log);
    }

    /** Snapshot copy, safe to iterate while logging continues. */
    public List<PacketLog> getPacketLogs() {
        synchronized (packetLogs) {
            return new ArrayList<>(packetLogs);
        }
    }

    public void clearPacketLogs() {
        synchronized (packetLogs) {
            packetLogs.clear();
            totalBytesSent.set(0);
            totalBytesReceived.set(0);
        }
        events.firePacketLogsCleared();
    }

    public long getTotalBytesSent() {
        return totalBytesSent.get();
    }

    public long getTotalBytesReceived() {
        return totalBytesReceived.get();
    }

    /**
     * Forget everything recorded for one instance, rolling its bytes back out
     * of the totals so the displayed figures stay consistent.
     */
    public void removeInstanceData(int instanceId) {
        synchronized (connectionLogs) {
            connectionLogs.removeIf(log -> log.getInstanceId() == instanceId);
        }

        synchronized (packetLogs) {
            for (PacketLog log : packetLogs) {
                if (log.getInstanceId() == instanceId) {
                    counterFor(log).addAndGet(-log.getLength());
                }
            }
            packetLogs.removeIf(log -> log.getInstanceId() == instanceId);
        }
    }

    private AtomicLong counterFor(PacketLog log) {
        return log.getDirection() == PacketLog.Direction.OUT ? totalBytesSent : totalBytesReceived;
    }

    private static void trim(Deque<?> log, int maxSize) {
        while (log.size() > maxSize) {
            log.removeFirst();
        }
    }
}
