package me.kitakeyos.j2me.presentation.common.dialog;

import me.kitakeyos.j2me.application.MainApplication;
import me.kitakeyos.j2me.application.config.ApplicationConfig;
import me.kitakeyos.j2me.presentation.common.component.ToastNotification;
import me.kitakeyos.j2me.presentation.common.i18n.Messages;

import javax.swing.*;
import java.awt.*;
import java.awt.datatransfer.StringSelection;

/**
 * Settings dialog: language and the MCP (AI integration) server.
 * Uses JOptionPane to avoid custom styling issues.
 */
public class SettingsDialog {

    private static final String[] LANGUAGE_NAMES = {"English", "Tiếng Việt"};
    private static final String[] LANGUAGE_CODES = {"en", "vi"};

    /**
     * Show the settings dialog.
     */
    public static void show(Frame parent, ApplicationConfig config) {
        MainApplication app = MainApplication.INSTANCE;

        String currentLang = config.getLanguage();
        int currentIndex = 0;
        for (int i = 0; i < LANGUAGE_CODES.length; i++) {
            if (LANGUAGE_CODES[i].equals(currentLang)) {
                currentIndex = i;
                break;
            }
        }

        JComboBox<String> languageComboBox = new JComboBox<>(LANGUAGE_NAMES);
        languageComboBox.setSelectedIndex(currentIndex);

        // ---- MCP section ----
        boolean wasEnabled = config.isMcpEnabled();
        int oldPort = config.getMcpPort();
        String[] token = {config.getMcpToken()};
        String oldToken = token[0];

        JCheckBox mcpEnabled = new JCheckBox(Messages.get("settings.mcp.enable"), wasEnabled);
        JSpinner mcpPort = new JSpinner(new SpinnerNumberModel(oldPort, 1024, 65535, 1));
        mcpPort.setEditor(new JSpinner.NumberEditor(mcpPort, "#"));
        JTextField tokenField = new JTextField(token[0], 28);
        tokenField.setEditable(false);
        JButton regenerate = new JButton(Messages.get("settings.mcp.regenerate"));
        regenerate.addActionListener(e -> {
            token[0] = config.regenerateMcpToken();
            tokenField.setText(token[0]);
        });
        JButton copyCommand = new JButton(Messages.get("settings.mcp.copyCommand"));
        copyCommand.addActionListener(e -> {
            String url = "http://127.0.0.1:" + mcpPort.getValue() + "/mcp";
            String cmd = "claude mcp add --transport http j2me " + url
                    + " --header \"Authorization: Bearer " + token[0] + "\"";
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(cmd), null);
            ToastNotification.showInfo(Messages.get("settings.mcp.copied"));
        });

        JLabel status = new JLabel(app.isMcpRunning()
                ? Messages.get("settings.mcp.running", app.getMcpUrl())
                : Messages.get("settings.mcp.stopped"));
        JLabel warning = new JLabel("<html><body style='width:360px'>" + Messages.get("settings.mcp.warning")
                + (app.isScriptCompilerAvailable() ? "" : "<br><b>" + Messages.get("settings.mcp.noCompiler") + "</b>")
                + "</body></html>");
        warning.setForeground(new Color(0xB0_5000));

        JPanel panel = new JPanel(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(4, 4, 4, 4);
        c.anchor = GridBagConstraints.WEST;
        c.fill = GridBagConstraints.HORIZONTAL;

        row(panel, c, 0, new JLabel(Messages.get("settings.language")), languageComboBox);

        c.gridx = 0;
        c.gridy = 1;
        c.gridwidth = 2;
        JLabel mcpTitle = new JLabel(Messages.get("settings.mcp.title"));
        mcpTitle.setFont(mcpTitle.getFont().deriveFont(Font.BOLD));
        mcpTitle.setBorder(BorderFactory.createEmptyBorder(10, 0, 0, 0));
        panel.add(mcpTitle, c);
        c.gridy = 2;
        panel.add(mcpEnabled, c);
        c.gridy = 3;
        panel.add(warning, c);
        c.gridwidth = 1;

        row(panel, c, 4, new JLabel(Messages.get("settings.mcp.port")), mcpPort);
        JPanel tokenRow = new JPanel(new BorderLayout(4, 0));
        tokenRow.add(tokenField, BorderLayout.CENTER);
        tokenRow.add(regenerate, BorderLayout.EAST);
        row(panel, c, 5, new JLabel(Messages.get("settings.mcp.token")), tokenRow);
        row(panel, c, 6, new JLabel(""), copyCommand);
        row(panel, c, 7, new JLabel(""), status);

        int result = JOptionPane.showConfirmDialog(
                parent, panel, Messages.get("settings.title"),
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);

        boolean tokenChanged = !token[0].equals(oldToken); // regenerate saves immediately, even on Cancel
        if (result != JOptionPane.OK_OPTION) {
            if (tokenChanged && app.isMcpRunning()) {
                restartMcp(parent, app);
            }
            return;
        }

        boolean enabled = mcpEnabled.isSelected();
        int port = (Integer) mcpPort.getValue();
        if (enabled != wasEnabled || port != oldPort || tokenChanged) {
            config.setMcpEnabled(enabled);
            config.setMcpPort(port);
            config.saveConfiguration();
            restartMcp(parent, app);
        }

        String newLanguage = LANGUAGE_CODES[languageComboBox.getSelectedIndex()];
        if (!newLanguage.equals(currentLang)) {
            config.setLanguage(newLanguage);
            config.saveConfiguration();
            Messages.loadBundle(newLanguage);
            app.rebuildUI();
        }
    }

    private static void restartMcp(Frame parent, MainApplication app) {
        try {
            String url = app.applyMcpSettings();
            ToastNotification.showInfo(url != null
                    ? Messages.get("settings.mcp.running", url)
                    : Messages.get("settings.mcp.stopped"));
        } catch (Exception e) {
            MessageDialog.showError(parent, Messages.get("common.error"),
                    Messages.get("settings.mcp.startFailed", e.getMessage()));
        }
    }

    private static void row(JPanel panel, GridBagConstraints c, int y, JComponent label, JComponent field) {
        c.gridy = y;
        c.gridx = 0;
        c.weightx = 0;
        panel.add(label, c);
        c.gridx = 1;
        c.weightx = 1;
        panel.add(field, c);
    }
}
