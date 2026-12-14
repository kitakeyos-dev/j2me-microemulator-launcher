package me.kitakeyos.j2me.presentation.tools;

import me.kitakeyos.j2me.presentation.common.component.Icons;
import me.kitakeyos.j2me.application.AppContext;
import me.kitakeyos.j2me.domain.application.model.J2meApplication;
import me.kitakeyos.j2me.domain.emulator.model.EmulatorInstance;
import me.kitakeyos.j2me.domain.network.model.ConnectionLog;
import me.kitakeyos.j2me.domain.network.model.PacketLog;
import me.kitakeyos.j2me.domain.network.model.ProxySettings;
import me.kitakeyos.j2me.domain.network.model.RedirectionRule;
import me.kitakeyos.j2me.domain.network.model.RouteContext;
import me.kitakeyos.j2me.domain.network.model.SocketRoute;
import me.kitakeyos.j2me.domain.network.service.NetworkChangeListener;
import me.kitakeyos.j2me.domain.profile.model.Profile;
import me.kitakeyos.j2me.presentation.common.component.Theme;
import me.kitakeyos.j2me.presentation.common.dialog.MessageDialog;
import me.kitakeyos.j2me.presentation.common.i18n.Messages;
import me.kitakeyos.j2me.presentation.library.ProxyEditor;

import javax.swing.*;
import javax.swing.table.AbstractTableModel;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Connections, packets, redirect rules and proxies, in one place.
 */
public class NetworkPanel extends JPanel {

    private final AppContext ctx;

    // dirty flags, flushed by a timer so a busy game does not flood the EDT
    private volatile boolean connectionsDirty = true;
    private volatile boolean packetsDirty = true;

    private final JComboBox<Object> connFilter = new JComboBox<>();
    private final ConnectionModel connections = new ConnectionModel();
    private final JTable connTable = new JTable(connections);

    private final JComboBox<Object> packetFilter = new JComboBox<>();
    private final JCheckBox capture = new JCheckBox(Messages.get("net.packets.capture"));
    private final PacketModel packets = new PacketModel();
    private final JTable packetTable = new JTable(packets);
    private final JTextArea packetDetail = new JTextArea(6, 60);

    private final RuleModel rules = new RuleModel();
    private final JTable ruleTable = new JTable(rules);

    private final ProxyModel proxies = new ProxyModel();
    private final JTable proxyTable = new JTable(proxies);
    private final JLabel proxyResult = new JLabel(" ");

    public NetworkPanel(AppContext ctx) {
        super(new BorderLayout());
        this.ctx = ctx;

        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab(Messages.get("net.tab.connections"), connectionsTab());
        tabs.addTab(Messages.get("net.tab.packets"), packetsTab());
        tabs.addTab(Messages.get("net.tab.rules"), rulesTab());
        tabs.addTab(Messages.get("net.tab.proxies"), proxiesTab());
        add(tabs, BorderLayout.CENTER);

        ctx.network.addListener(new NetworkChangeListener() {
            @Override
            public void onRulesChanged() {
                SwingUtilities.invokeLater(rules::reload);
            }

            @Override
            public void onLogAdded(ConnectionLog log) {
                connectionsDirty = true;
            }

            @Override
            public void onLogsCleared() {
                connectionsDirty = true;
            }

            @Override
            public void onPacketLogAdded(PacketLog log) {
                packetsDirty = true;
            }

            @Override
            public void onPacketLogsCleared() {
                packetsDirty = true;
            }
        });
        ctx.profiles.addListener(() -> SwingUtilities.invokeLater(() -> {
            proxies.reload();
            rules.fireTableDataChanged();
        }));
        ctx.instances.addInstanceChangeListener(() -> SwingUtilities.invokeLater(this::refreshFilters));

        new Timer(500, e -> {
            if (connectionsDirty) {
                connectionsDirty = false;
                connections.reload();
                proxies.fireTableDataChanged();
            }
            if (packetsDirty) {
                packetsDirty = false;
                packets.reload();
            }
        }).start();

        refreshFilters();
        rules.reload();
        proxies.reload();
    }

    // ===== Connections =====

    private JComponent connectionsTab() {
        connFilter.setRenderer(instanceRenderer());
        connFilter.addActionListener(e -> connections.reload());
        JButton clear = new JButton(Messages.get("common.clear"));
        clear.addActionListener(e -> ctx.network.clearConnectionLogs());
        JButton toRule = new JButton(Messages.get("net.conn.toRule"));
        toRule.setToolTipText(Messages.get("net.conn.toRule.tooltip"));
        toRule.addActionListener(e -> {
            int row = connTable.getSelectedRow();
            if (row < 0) {
                return;
            }
            ConnectionLog log = connections.rows.get(connTable.convertRowIndexToModel(row));
            Profile profile = log.getProfileId() != null ? ctx.profiles.get(log.getProfileId()) : null;
            RedirectionRule rule = new RedirectionRule(log.getOriginalHost(), log.getOriginalPort(),
                    log.getOriginalHost(), log.getOriginalPort());
            if (profile != null) {
                rule.setScope(profile.getAppId(), null);
            }
            if (editRule(rule)) {
                ctx.network.addRedirectionRule(rule);
            }
        });
        connTable.setAutoCreateRowSorter(true);

        JPanel bar = bar(new JLabel(Messages.get("net.filter")), connFilter, clear, toRule);
        JPanel panel = new JPanel(new BorderLayout());
        panel.add(bar, BorderLayout.NORTH);
        panel.add(new JScrollPane(connTable), BorderLayout.CENTER);
        return panel;
    }

    private final class ConnectionModel extends AbstractTableModel {
        final List<ConnectionLog> rows = new ArrayList<>();
        private final String[] columns = {
                Messages.get("net.col.time"), Messages.get("net.col.profile"), Messages.get("net.col.requested"),
                Messages.get("net.col.actual"), Messages.get("net.col.proxy"), Messages.get("net.col.result") };

        void reload() {
            rows.clear();
            Object f = connFilter.getSelectedItem();
            for (ConnectionLog log : ctx.network.getConnectionLogs()) {
                if (!(f instanceof EmulatorInstance) || sameSource((EmulatorInstance) f, log.getInstanceId(),
                        log.getProfileId())) {
                    rows.add(log);
                }
            }
            fireTableDataChanged();
        }

        @Override
        public int getRowCount() {
            return rows.size();
        }

        @Override
        public int getColumnCount() {
            return columns.length;
        }

        @Override
        public String getColumnName(int c) {
            return columns[c];
        }

        @Override
        public Object getValueAt(int r, int c) {
            ConnectionLog log = rows.get(r);
            switch (c) {
                case 0:
                    return log.getFormattedTimestamp();
                case 1:
                    return profileLabel(log.getProfileId(), log.getInstanceId());
                case 2:
                    return log.getOriginalHost() + ":" + log.getOriginalPort();
                case 3:
                    return log.wasRedirected() ? log.getActualHost() + ":" + log.getActualPort() : "";
                case 4:
                    return log.getProxyInfo() == null ? "" : log.getProxyInfo();
                default:
                    return log.isSuccess() ? "OK" : Messages.get("net.failed", log.getErrorMessage());
            }
        }
    }

    // ===== Packets =====

    private JComponent packetsTab() {
        packetFilter.setRenderer(instanceRenderer());
        packetFilter.addActionListener(e -> {
            Object f = packetFilter.getSelectedItem();
            capture.setEnabled(f instanceof EmulatorInstance);
            capture.setSelected(f instanceof EmulatorInstance
                    && ctx.network.isTappingEnabled(((EmulatorInstance) f).getInstanceId()));
            packets.reload();
        });
        capture.setToolTipText(Messages.get("net.packets.capture.tooltip"));
        capture.addActionListener(e -> {
            Object f = packetFilter.getSelectedItem();
            if (f instanceof EmulatorInstance) {
                int id = ((EmulatorInstance) f).getInstanceId();
                if (capture.isSelected()) {
                    ctx.network.enableTapping(id);
                } else {
                    ctx.network.disableTapping(id);
                }
            }
        });
        JButton clear = new JButton(Messages.get("common.clear"));
        clear.addActionListener(e -> ctx.network.clearPacketLogs());

        packetDetail.setEditable(false);
        packetDetail.setFont(new Font(Font.MONOSPACED, Font.PLAIN, packetDetail.getFont().getSize()));
        packetTable.getSelectionModel().addListSelectionListener(e -> {
            int row = packetTable.getSelectedRow();
            packetDetail.setText(row < 0 ? "" : hexDump(packets.rows.get(row).getData()));
            packetDetail.setCaretPosition(0);
        });

        JPanel bar = bar(new JLabel(Messages.get("net.filter")), packetFilter, capture, clear);
        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, new JScrollPane(packetTable),
                new JScrollPane(packetDetail));
        split.setResizeWeight(0.6);
        JPanel panel = new JPanel(new BorderLayout());
        panel.add(bar, BorderLayout.NORTH);
        panel.add(split, BorderLayout.CENTER);
        return panel;
    }

    private final class PacketModel extends AbstractTableModel {
        final List<PacketLog> rows = new ArrayList<>();
        private final String[] columns = {
                Messages.get("net.col.time"), Messages.get("net.col.instance"), Messages.get("net.col.dir"),
                Messages.get("net.col.endpoint"), Messages.get("net.col.size"), Messages.get("net.col.data") };

        void reload() {
            rows.clear();
            Object f = packetFilter.getSelectedItem();
            for (PacketLog p : ctx.network.getPacketLogs()) {
                if (!(f instanceof EmulatorInstance) || ((EmulatorInstance) f).getInstanceId() == p.getInstanceId()) {
                    rows.add(p);
                }
            }
            fireTableDataChanged();
        }

        @Override
        public int getRowCount() {
            return rows.size();
        }

        @Override
        public int getColumnCount() {
            return columns.length;
        }

        @Override
        public String getColumnName(int c) {
            return columns[c];
        }

        @Override
        public Object getValueAt(int r, int c) {
            PacketLog p = rows.get(r);
            switch (c) {
                case 0:
                    return p.getFormattedTimestamp();
                case 1:
                    return "#" + p.getInstanceId();
                case 2:
                    return p.getDirection();
                case 3:
                    return p.getHost() + ":" + p.getPort();
                case 4:
                    return p.getLength();
                default:
                    return p.getAsciiPreview();
            }
        }
    }

    static String hexDump(byte[] data) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < data.length; i += 16) {
            sb.append(String.format("%04X  ", i));
            StringBuilder ascii = new StringBuilder();
            for (int j = 0; j < 16; j++) {
                if (i + j < data.length) {
                    int b = data[i + j] & 0xFF;
                    sb.append(String.format("%02X ", b));
                    ascii.append(b >= 32 && b < 127 ? (char) b : '.');
                } else {
                    sb.append("   ");
                }
            }
            sb.append(' ').append(ascii).append('\n');
        }
        return sb.toString();
    }

    // ===== Redirect rules =====

    private JComponent rulesTab() {
        ruleTable.getColumnModel().getColumn(0).setMaxWidth(50);
        JButton add = new JButton(Messages.get("common.add"));
        add.addActionListener(e -> {
            RedirectionRule rule = new RedirectionRule("", 0, "", 0);
            if (editRule(rule)) {
                ctx.network.addRedirectionRule(rule);
            }
        });
        JButton edit = new JButton(Messages.get("common.edit"));
        edit.addActionListener(e -> {
            RedirectionRule rule = selectedRule();
            if (rule != null && editRule(rule)) {
                ctx.network.ruleChanged();
            }
        });
        JButton remove = new JButton(Messages.get("common.remove"));
        remove.addActionListener(e -> {
            RedirectionRule rule = selectedRule();
            if (rule != null) {
                ctx.network.removeRedirectionRule(rule);
            }
        });
        JButton up = Icons.on(new JButton(), Icons.arrowUp(Theme.text()));
        up.setToolTipText(Messages.get("net.rules.up"));
        up.addActionListener(e -> move(-1));
        JButton down = Icons.on(new JButton(), Icons.arrowDown(Theme.text()));
        down.setToolTipText(Messages.get("net.rules.down"));
        down.addActionListener(e -> move(1));
        JLabel note = new JLabel(Messages.get("net.rules.note"));
        note.setForeground(Theme.muted());

        JPanel panel = new JPanel(new BorderLayout());
        panel.add(bar(add, edit, remove, up, down, note), BorderLayout.NORTH);
        panel.add(new JScrollPane(ruleTable), BorderLayout.CENTER);
        panel.add(previewBar(), BorderLayout.SOUTH);
        return panel;
    }

    private RedirectionRule selectedRule() {
        int row = ruleTable.getSelectedRow();
        return row < 0 ? null : rules.rows.get(row);
    }

    private void move(int delta) {
        RedirectionRule rule = selectedRule();
        if (rule == null) {
            return;
        }
        ctx.network.moveRule(rule, delta);
        int index = rules.rows.indexOf(rule);
        if (index >= 0) {
            ruleTable.setRowSelectionInterval(index, index);
        }
    }

    /** "Where would host:port from this profile go?" */
    private JComponent previewBar() {
        JComboBox<Scope> from = new JComboBox<>(scopes(false).toArray(new Scope[0]));
        from.addPopupMenuListener(new javax.swing.event.PopupMenuListener() {
            @Override
            public void popupMenuWillBecomeVisible(javax.swing.event.PopupMenuEvent e) {
                Object selected = from.getSelectedItem();
                from.setModel(new DefaultComboBoxModel<>(scopes(false).toArray(new Scope[0])));
                for (int i = 0; i < from.getItemCount(); i++) {
                    if (from.getItemAt(i).toString().equals(String.valueOf(selected))) {
                        from.setSelectedIndex(i);
                    }
                }
            }

            @Override
            public void popupMenuWillBecomeInvisible(javax.swing.event.PopupMenuEvent e) {
            }

            @Override
            public void popupMenuCanceled(javax.swing.event.PopupMenuEvent e) {
            }
        });
        JTextField address = new JTextField(ProxyEditor.defaultTestTarget(), 18);
        JLabel result = new JLabel(" ");
        JButton go = new JButton(Messages.get("net.preview.go"));
        go.addActionListener(e -> {
            Scope s = (Scope) from.getSelectedItem();
            String[] hp = address.getText().trim().split(":");
            int port;
            try {
                port = hp.length == 2 ? Integer.parseInt(hp[1]) : 80;
            } catch (NumberFormatException ex) {
                result.setText(Messages.get("net.preview.bad"));
                return;
            }
            Profile profile = s != null && s.profileId != null ? ctx.profiles.get(s.profileId) : null;
            RouteContext context = s == null ? RouteContext.NONE
                    : new RouteContext(s.appId, s.profileId, profile != null ? profile.getProxy() : null);
            SocketRoute route = ctx.network.previewRoute(context, hp[0], port);
            result.setText("→ " + route.getTargetHost() + ":" + route.getTargetPort()
                    + (route.hasProxy() ? "  " + Messages.get("net.preview.via", route.getProxyDescription())
                    : "  " + Messages.get("net.preview.direct")));
        });
        return bar(new JLabel(Messages.get("net.preview")), from, address, go, result);
    }

    private boolean editRule(RedirectionRule rule) {
        JComboBox<Scope> scope = new JComboBox<>(scopes(true).toArray(new Scope[0]));
        for (int i = 0; i < scope.getItemCount(); i++) {
            Scope s = scope.getItemAt(i);
            if (Objects.equals(s.appId, rule.getScopeAppId())
                    && Objects.equals(s.profileId, rule.getScopeProfileId())) {
                scope.setSelectedIndex(i);
            }
        }
        JTextField host = new JTextField(rule.getHostPattern(), 18);
        JSpinner port = new JSpinner(new SpinnerNumberModel(rule.getPort(), 0, 65535, 1));
        port.setEditor(new JSpinner.NumberEditor(port, "#"));
        JTextField targetHost = new JTextField(rule.getTargetHost(), 18);
        JSpinner targetPort = new JSpinner(new SpinnerNumberModel(rule.getTargetPort(), 0, 65535, 1));
        targetPort.setEditor(new JSpinner.NumberEditor(targetPort, "#"));
        JCheckBox enabled = new JCheckBox(Messages.get("net.rules.enabled"), rule.isEnabled());
        JLabel help = new JLabel(Messages.get("net.rules.help"));
        help.setForeground(Theme.muted());

        JPanel form = new JPanel(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(3, 3, 3, 3);
        c.anchor = GridBagConstraints.WEST;
        c.fill = GridBagConstraints.HORIZONTAL;
        row(form, c, Messages.get("net.rules.scope"), scope);
        row(form, c, Messages.get("net.rules.host"), host);
        row(form, c, Messages.get("net.rules.port"), port);
        row(form, c, Messages.get("net.rules.targetHost"), targetHost);
        row(form, c, Messages.get("net.rules.targetPort"), targetPort);
        row(form, c, "", enabled);
        row(form, c, "", help);

        while (JOptionPane.showConfirmDialog(this, form, Messages.get("net.rules.title"),
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) == JOptionPane.OK_OPTION) {
            if (host.getText().trim().isEmpty() || targetHost.getText().trim().isEmpty()) {
                MessageDialog.showError(this, Messages.get("common.error"), Messages.get("net.rules.error"));
                continue;
            }
            Scope s = (Scope) scope.getSelectedItem();
            rule.setScope(s == null ? null : s.appId, s == null ? null : s.profileId);
            rule.setHostPattern(host.getText());
            rule.setPort((Integer) port.getValue());
            rule.setTargetHost(targetHost.getText().trim());
            rule.setTargetPort((Integer) targetPort.getValue());
            rule.setEnabled(enabled.isSelected());
            return true;
        }
        return false;
    }

    private final class RuleModel extends AbstractTableModel {
        final List<RedirectionRule> rows = new ArrayList<>();
        private final String[] columns = {
                Messages.get("net.col.on"), Messages.get("net.col.scope"), Messages.get("net.col.match"),
                Messages.get("net.col.target") };

        void reload() {
            rows.clear();
            rows.addAll(ctx.network.getRedirectionRules());
            fireTableDataChanged();
        }

        @Override
        public int getRowCount() {
            return rows.size();
        }

        @Override
        public int getColumnCount() {
            return columns.length;
        }

        @Override
        public String getColumnName(int c) {
            return columns[c];
        }

        @Override
        public Class<?> getColumnClass(int c) {
            return c == 0 ? Boolean.class : String.class;
        }

        @Override
        public boolean isCellEditable(int r, int c) {
            return c == 0;
        }

        @Override
        public void setValueAt(Object value, int r, int c) {
            RedirectionRule rule = rows.get(r); // the object, not an index into another list
            rule.setEnabled(Boolean.TRUE.equals(value));
            ctx.network.ruleChanged();
        }

        @Override
        public Object getValueAt(int r, int c) {
            RedirectionRule rule = rows.get(r);
            switch (c) {
                case 0:
                    return rule.isEnabled();
                case 1:
                    return scopeLabel(rule.getScopeAppId(), rule.getScopeProfileId());
                case 2:
                    return rule.getHostPattern() + ":" + (rule.getPort() == 0 ? "*" : rule.getPort());
                default:
                    return rule.getTargetHost() + ":" + (rule.getTargetPort() == 0 ? "*" : rule.getTargetPort());
            }
        }
    }

    // ===== Proxies =====

    private JComponent proxiesTab() {
        JTextField target = new JTextField(ProxyEditor.defaultTestTarget(), 18);
        JButton test = new JButton(Messages.get("net.proxies.test"));
        test.addActionListener(e -> {
            int row = proxyTable.getSelectedRow();
            if (row < 0) {
                return;
            }
            Profile p = proxies.rows.get(row);
            ProxySettings proxy = p.getProxy();
            if (proxy == null) {
                return;
            }
            String[] hp = target.getText().trim().split(":");
            int port = hp.length == 2 ? parsePort(hp[1]) : 80;
            proxyResult.setText(Messages.get("proxy.testing"));
            proxyResult.setForeground(Theme.muted());
            new SwingWorker<Long, Void>() {
                @Override
                protected Long doInBackground() throws Exception {
                    return ctx.network.testProxy(proxy, hp[0], port);
                }

                @Override
                protected void done() {
                    try {
                        proxyResult.setText(p.getName() + ": " + Messages.get("proxy.testOk", get()));
                        proxyResult.setForeground(Theme.OK);
                    } catch (Exception ex) {
                        Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                        proxyResult.setText(p.getName() + ": " + Messages.get("proxy.testFailed", cause.getMessage()));
                        proxyResult.setForeground(Theme.ERROR);
                    }
                }
            }.execute();
        });
        JLabel note = new JLabel(Messages.get("net.proxies.note"));
        note.setForeground(Theme.muted());

        JPanel panel = new JPanel(new BorderLayout());
        panel.add(bar(test, new JLabel(Messages.get("net.proxies.target")), target, proxyResult), BorderLayout.NORTH);
        panel.add(new JScrollPane(proxyTable), BorderLayout.CENTER);
        panel.add(bar(note), BorderLayout.SOUTH);
        return panel;
    }

    private static int parsePort(String s) {
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return 80;
        }
    }

    private final class ProxyModel extends AbstractTableModel {
        final List<Profile> rows = new ArrayList<>();
        private final String[] columns = {
                Messages.get("net.col.profile"), Messages.get("net.col.proxy"), Messages.get("net.col.last") };

        void reload() {
            rows.clear();
            for (J2meApplication app : ctx.apps.getApplications()) {
                for (Profile p : ctx.profiles.forApp(app.getId())) {
                    if (p.getProxy() != null) {
                        rows.add(p);
                    }
                }
            }
            fireTableDataChanged();
        }

        @Override
        public int getRowCount() {
            return rows.size();
        }

        @Override
        public int getColumnCount() {
            return columns.length;
        }

        @Override
        public String getColumnName(int c) {
            return columns[c];
        }

        @Override
        public Object getValueAt(int r, int c) {
            Profile p = rows.get(r);
            switch (c) {
                case 0:
                    return profileLabel(p.getId(), -1);
                case 1:
                    return p.getProxy().describe();
                default:
                    ConnectionLog last = lastOf(p.getId());
                    return last == null ? "" : last.isSuccess() ? "OK " + last.getFormattedTimestamp()
                            : Messages.get("net.failed", last.getErrorMessage());
            }
        }
    }

    private ConnectionLog lastOf(String profileId) {
        List<ConnectionLog> logs = ctx.network.getConnectionLogs();
        for (int i = logs.size() - 1; i >= 0; i--) {
            if (profileId.equals(logs.get(i).getProfileId())) {
                return logs.get(i);
            }
        }
        return null;
    }

    // ===== Shared =====

    private void refreshFilters() {
        for (JComboBox<Object> combo : java.util.Arrays.asList(connFilter, packetFilter)) {
            Object selected = combo.getSelectedItem();
            combo.removeAllItems();
            combo.addItem(Messages.get("net.filter.all"));
            for (EmulatorInstance i : ctx.instances.getInstances()) {
                combo.addItem(i);
            }
            if (selected instanceof EmulatorInstance) {
                combo.setSelectedItem(selected);
            }
        }
    }

    private static boolean sameSource(EmulatorInstance i, int instanceId, String profileId) {
        return i.getInstanceId() == instanceId && Objects.equals(i.getProfileId(), profileId);
    }

    private String profileLabel(String profileId, int instanceId) {
        Profile p = profileId == null ? null : ctx.profiles.get(profileId);
        if (p == null) {
            return instanceId >= 0 ? "#" + instanceId : "";
        }
        J2meApplication app = ctx.apps.getApplicationById(p.getAppId());
        return (app != null ? app.getName() + " · " : "") + p.getName();
    }

    private String scopeLabel(String appId, String profileId) {
        if (appId == null) {
            return Messages.get("net.scope.all");
        }
        J2meApplication app = ctx.apps.getApplicationById(appId);
        String game = app != null ? app.getName() : "?";
        if (profileId == null) {
            return Messages.get("net.scope.game", game);
        }
        Profile p = ctx.profiles.get(profileId);
        return game + " · " + (p != null ? p.getName() : "?");
    }

    /** All / each game / each profile. */
    private List<Scope> scopes(boolean includeAll) {
        List<Scope> list = new ArrayList<>();
        if (includeAll) {
            list.add(new Scope(null, null, Messages.get("net.scope.all")));
        }
        for (J2meApplication app : ctx.apps.getApplications()) {
            if (includeAll) {
                list.add(new Scope(app.getId(), null, Messages.get("net.scope.game", app.getName())));
            }
            for (Profile p : ctx.profiles.forApp(app.getId())) {
                list.add(new Scope(app.getId(), p.getId(), app.getName() + " · " + p.getName()));
            }
        }
        return list;
    }

    private static final class Scope {
        final String appId;
        final String profileId;
        final String label;

        Scope(String appId, String profileId, String label) {
            this.appId = appId;
            this.profileId = profileId;
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    private static JPanel bar(JComponent... components) {
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 3));
        for (JComponent c : components) {
            bar.add(c);
        }
        return bar;
    }

    private static void row(JPanel form, GridBagConstraints c, String label, JComponent field) {
        c.gridy++;
        c.gridx = 0;
        c.weightx = 0;
        form.add(new JLabel(label), c);
        c.gridx = 1;
        c.weightx = 1;
        form.add(field, c);
    }

    private static ListCellRenderer<Object> instanceRenderer() {
        return new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                    boolean isSelected, boolean cellHasFocus) {
                Object shown = value instanceof EmulatorInstance ? ((EmulatorInstance) value).getDisplayName()
                        : value;
                return super.getListCellRendererComponent(list, shown, index, isSelected, cellHasFocus);
            }
        };
    }
}
