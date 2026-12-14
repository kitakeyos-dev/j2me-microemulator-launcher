package me.kitakeyos.j2me.presentation.library;

import me.kitakeyos.j2me.domain.network.model.ConnectionLog;
import me.kitakeyos.j2me.domain.network.model.ProxySettings;
import me.kitakeyos.j2me.domain.network.service.NetworkService;
import me.kitakeyos.j2me.presentation.common.component.Theme;
import me.kitakeyos.j2me.presentation.common.i18n.Messages;

import javax.swing.*;
import java.awt.*;
import java.util.List;

/**
 * Edits one optional proxy, with a connection test.
 */
public class ProxyEditor extends JPanel {

    private final JComboBox<String> type = new JComboBox<>(new String[] {
            Messages.get("proxy.none"), "SOCKS5", "HTTP" });
    private final JTextField host = new JTextField(16);
    private final JSpinner port = new JSpinner(new SpinnerNumberModel(1080, 1, 65535, 1));
    private final JTextField user = new JTextField(10);
    private final JPasswordField password = new JPasswordField(10);
    private final JTextField testTarget = new JTextField(16);
    private final JLabel testResult = new JLabel(" ");

    public ProxyEditor(ProxySettings proxy) {
        super(new GridBagLayout());
        port.setEditor(new JSpinner.NumberEditor(port, "#"));
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(2, 0, 2, 6);
        c.anchor = GridBagConstraints.WEST;
        c.fill = GridBagConstraints.HORIZONTAL;

        c.gridy = 0;
        add(type, c);
        add(host, c);
        add(new JLabel(":"), c);
        add(port, c);

        c.gridy = 1;
        add(new JLabel(Messages.get("proxy.user")), c);
        add(user, c);
        c.gridwidth = 2;
        add(password, c);
        c.gridwidth = 1;

        c.gridy = 2;
        JButton test = new JButton(Messages.get("proxy.test"));
        test.addActionListener(e -> runTest());
        add(test, c);
        add(testTarget, c);
        c.gridwidth = 2;
        add(testResult, c);

        c.gridy = 3;
        c.gridx = 0;
        c.gridwidth = 4;
        JLabel warning = new JLabel(Messages.get("proxy.plaintext"));
        warning.setForeground(Theme.muted());
        add(warning, c);

        type.addActionListener(e -> updateEnabled());
        testTarget.setText(defaultTestTarget());
        if (proxy != null) {
            type.setSelectedIndex(proxy.getType() == ProxySettings.Type.HTTP ? 2 : 1);
            host.setText(proxy.getHost());
            port.setValue(proxy.getPort());
            user.setText(proxy.getUsername() == null ? "" : proxy.getUsername());
            password.setText(proxy.getPassword() == null ? "" : proxy.getPassword());
        }
        updateEnabled();
    }

    /**
     * @return the proxy, or null for none
     * @throws IllegalArgumentException when a proxy is chosen but has no host
     */
    public ProxySettings getProxy() {
        if (type.getSelectedIndex() == 0) {
            return null;
        }
        String h = host.getText().trim();
        if (h.isEmpty()) {
            throw new IllegalArgumentException(Messages.get("proxy.error.host"));
        }
        String u = user.getText().trim();
        return new ProxySettings(type.getSelectedIndex() == 2 ? ProxySettings.Type.HTTP : ProxySettings.Type.SOCKS,
                h, (Integer) port.getValue(), u.isEmpty() ? null : u,
                u.isEmpty() ? null : new String(password.getPassword()));
    }

    private void updateEnabled() {
        boolean on = type.getSelectedIndex() != 0;
        for (JComponent c : new JComponent[] { host, port, user, password, testTarget }) {
            c.setEnabled(on);
        }
    }

    private void runTest() {
        ProxySettings proxy;
        String[] target = testTarget.getText().trim().split(":");
        int targetPort;
        try {
            proxy = getProxy();
            targetPort = target.length == 2 ? Integer.parseInt(target[1]) : 80;
        } catch (RuntimeException e) {
            show(e.getMessage(), Theme.ERROR);
            return;
        }
        if (proxy == null) {
            return;
        }
        show(Messages.get("proxy.testing"), Theme.muted());
        new SwingWorker<Long, Void>() {
            @Override
            protected Long doInBackground() throws Exception {
                return NetworkService.getInstance().testProxy(proxy, target[0], targetPort);
            }

            @Override
            protected void done() {
                try {
                    show(Messages.get("proxy.testOk", get()), Theme.OK);
                } catch (Exception e) {
                    Throwable cause = e.getCause() != null ? e.getCause() : e;
                    show(Messages.get("proxy.testFailed", cause.getMessage()), Theme.ERROR);
                }
            }
        }.execute();
    }

    private void show(String text, Color color) {
        testResult.setText(text);
        testResult.setForeground(color);
    }

    /** The latest destination a game connected to, else a well-known host. */
    public static String defaultTestTarget() {
        List<ConnectionLog> logs = NetworkService.getInstance().getConnectionLogs();
        if (!logs.isEmpty()) {
            ConnectionLog last = logs.get(logs.size() - 1);
            return last.getOriginalHost() + ":" + last.getOriginalPort();
        }
        return "example.com:80";
    }
}
