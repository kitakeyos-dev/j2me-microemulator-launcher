package me.kitakeyos.j2me.presentation.settings;

import me.kitakeyos.j2me.application.AppContext;
import me.kitakeyos.j2me.application.config.ApplicationConfig;
import me.kitakeyos.j2me.domain.emulator.model.EmulatorConfig;
import me.kitakeyos.j2me.presentation.common.component.Theme;
import me.kitakeyos.j2me.presentation.common.component.ToastNotification;
import me.kitakeyos.j2me.presentation.common.dialog.MessageDialog;
import me.kitakeyos.j2me.presentation.common.i18n.Messages;

import javax.swing.*;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.io.File;
import java.io.IOException;

/**
 * Launcher settings, by section. Nothing is saved until OK, except the emulator
 * list, which is managed in place.
 */
public final class SettingsDialog extends JDialog {

    private static final String[] LANGUAGE_NAMES = { "English", "Tiếng Việt" };
    private static final String[] LANGUAGE_CODES = { "en", "vi" };

    private final AppContext ctx;
    private final ApplicationConfig config;

    // General
    private final JComboBox<String> language = new JComboBox<>(LANGUAGE_NAMES);
    private final JCheckBox toasts = new JCheckBox();
    // Performance
    private final JSpinner fps;
    private final JSpinner idle;
    // MCP
    private final JCheckBox mcpEnabled = new JCheckBox();
    private final JSpinner mcpPort;
    private final JTextField token = new JTextField(30);
    // Emulators
    private final DefaultListModel<EmulatorConfig> emulatorModel = new DefaultListModel<>();
    private final JList<EmulatorConfig> emulatorList = new JList<>(emulatorModel);

    private boolean saved;

    private SettingsDialog(Frame owner, AppContext ctx, String section) {
        super(owner, Messages.get("settings.title"), true);
        this.ctx = ctx;
        this.config = ctx.config;
        fps = new JSpinner(new SpinnerNumberModel(config.getMaxPaintFps(), 5, 60, 5));
        idle = new JSpinner(new SpinnerNumberModel(config.getIdleSleepSeconds(), 0, 3600, 10));
        mcpPort = new JSpinner(new SpinnerNumberModel(config.getMcpPort(), 1024, 65535, 1));
        mcpPort.setEditor(new JSpinner.NumberEditor(mcpPort, "#"));

        String[] names = { Messages.get("settings.general"), Messages.get("settings.emulators"),
                Messages.get("settings.performance"), Messages.get("settings.mcp") };
        CardLayout cards = new CardLayout();
        JPanel pages = new JPanel(cards);
        pages.add(general(), names[0]);
        pages.add(emulators(), names[1]);
        pages.add(performance(), names[2]);
        pages.add(mcp(), names[3]);

        JList<String> nav = new JList<>(names);
        nav.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        nav.addListSelectionListener(e -> cards.show(pages, nav.getSelectedValue()));
        nav.setSelectedIndex(Math.max(0, java.util.Arrays.asList("general", "emulators", "performance", "mcp")
                .indexOf(section)));
        nav.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));

        JButton ok = new JButton(Messages.get("common.ok"));
        ok.addActionListener(e -> {
            if (save()) {
                saved = true;
                dispose();
            }
        });
        JButton cancel = new JButton(Messages.get("common.cancel"));
        cancel.addActionListener(e -> dispose());
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        buttons.add(ok);
        buttons.add(cancel);
        getRootPane().setDefaultButton(ok);

        JPanel content = new JPanel(new BorderLayout(8, 8));
        content.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        content.add(new JScrollPane(nav), BorderLayout.WEST);
        content.add(pages, BorderLayout.CENTER);
        content.add(buttons, BorderLayout.SOUTH);
        setContentPane(content);
        pack();
        setMinimumSize(new Dimension(620, 380));
        setLocationRelativeTo(owner);
    }

    /**
     * @param section general, emulators, performance or mcp
     * @return true when saved
     */
    public static boolean show(Frame owner, AppContext ctx, String section) {
        SettingsDialog d = new SettingsDialog(owner, ctx, section);
        d.setVisible(true);
        return d.saved;
    }

    // ===== Pages =====

    private JPanel general() {
        int current = java.util.Arrays.asList(LANGUAGE_CODES).indexOf(config.getLanguage());
        language.setSelectedIndex(Math.max(0, current));
        toasts.setText(Messages.get("settings.toasts"));
        toasts.setSelected(config.isToastNotificationsEnabled());
        JPanel p = form();
        GridBagConstraints c = constraints();
        row(p, c, Messages.get("settings.language"), language);
        row(p, c, "", note(Messages.get("settings.language.note")));
        row(p, c, "", toasts);
        return top(p);
    }

    private JPanel emulators() {
        emulatorList.setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                    boolean isSelected, boolean cellHasFocus) {
                EmulatorConfig e = (EmulatorConfig) value;
                String text = e.getName() + "  —  " + e.getDefaultDisplayWidth() + "×" + e.getDefaultDisplayHeight()
                        + (e.isValid() ? "" : "  ⚠ " + Messages.get("settings.emu.missing"));
                Component r = super.getListCellRendererComponent(list, text, index, isSelected, cellHasFocus);
                if (!e.isValid() && !isSelected) {
                    r.setForeground(Theme.ERROR);
                }
                return r;
            }
        });
        reloadEmulators();
        JButton add = new JButton(Messages.get("common.add"));
        add.addActionListener(e -> editEmulator(null));
        JButton edit = new JButton(Messages.get("common.edit"));
        edit.addActionListener(e -> {
            EmulatorConfig selected = emulatorList.getSelectedValue();
            if (selected != null) {
                editEmulator(selected);
            }
        });
        JButton remove = new JButton(Messages.get("common.remove"));
        remove.addActionListener(e -> {
            EmulatorConfig selected = emulatorList.getSelectedValue();
            if (selected != null && JOptionPane.showConfirmDialog(this,
                    Messages.get("settings.emu.remove.confirm", selected.getName()), Messages.get("common.confirm"),
                    JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION) {
                ctx.emulators.remove(selected.getId());
                reloadEmulators();
            }
        });
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        buttons.add(add);
        buttons.add(edit);
        buttons.add(remove);
        JPanel p = new JPanel(new BorderLayout(4, 4));
        p.add(new JScrollPane(emulatorList), BorderLayout.CENTER);
        JPanel south = new JPanel(new BorderLayout());
        south.add(buttons, BorderLayout.NORTH);
        south.add(note(Messages.get("settings.emu.note")), BorderLayout.SOUTH);
        p.add(south, BorderLayout.SOUTH);
        return p;
    }

    private JPanel performance() {
        fps.setToolTipText(Messages.get("ws.perf.fps.tooltip"));
        idle.setToolTipText(Messages.get("ws.perf.idle.tooltip"));
        JPanel p = form();
        GridBagConstraints c = constraints();
        row(p, c, Messages.get("ws.perf.fps"), fps);
        row(p, c, Messages.get("ws.perf.idle"), idle);
        row(p, c, "", note(Messages.get("settings.perf.note")));
        return top(p);
    }

    private JPanel mcp() {
        mcpEnabled.setText(Messages.get("settings.mcp.enable"));
        mcpEnabled.setSelected(config.isMcpEnabled());
        token.setText(config.getMcpToken());
        token.setEditable(false);
        JButton regenerate = new JButton(Messages.get("settings.mcp.regenerate"));
        regenerate.setToolTipText(Messages.get("settings.mcp.regenerate.tooltip"));
        regenerate.addActionListener(e -> token.setText(ApplicationConfig.newMcpToken()));
        JButton copy = new JButton(Messages.get("settings.mcp.copyCommand"));
        copy.addActionListener(e -> {
            String cmd = "claude mcp add --transport http j2me http://127.0.0.1:" + mcpPort.getValue()
                    + "/mcp --header \"Authorization: Bearer " + token.getText() + "\"";
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(cmd), null);
            ToastNotification.showInfo(Messages.get("settings.mcp.copied"));
        });
        JPanel tokenRow = new JPanel(new BorderLayout(4, 0));
        tokenRow.add(token, BorderLayout.CENTER);
        tokenRow.add(regenerate, BorderLayout.EAST);

        JLabel status = new JLabel(ctx.isMcpRunning() ? Messages.get("mcp.running", ctx.mcpUrl())
                : Messages.get("mcp.stopped"));
        JLabel warning = new JLabel("<html><body style='width:340px'>" + Messages.get("settings.mcp.warning")
                + (ctx.scripts.isAvailable() ? "" : "<br><br>" + Messages.get("settings.mcp.noCompiler"))
                + "</body></html>");
        warning.setForeground(Theme.WARN);

        JPanel p = form();
        GridBagConstraints c = constraints();
        row(p, c, "", mcpEnabled);
        row(p, c, "", warning);
        row(p, c, Messages.get("settings.mcp.port"), mcpPort);
        row(p, c, Messages.get("settings.mcp.token"), tokenRow);
        row(p, c, "", copy);
        row(p, c, "", status);
        return top(p);
    }

    // ===== Emulators =====

    private void reloadEmulators() {
        emulatorModel.clear();
        for (EmulatorConfig e : ctx.emulators.getAll()) {
            emulatorModel.addElement(e);
        }
    }

    private void editEmulator(EmulatorConfig existing) {
        JTextField name = new JTextField(existing == null ? "" : existing.getName(), 20);
        JTextField jar = new JTextField(existing == null ? "" : existing.getJarPath(), 24);
        JButton browse = new JButton(Messages.get("common.browse"));
        browse.addActionListener(e -> {
            JFileChooser chooser = new JFileChooser();
            chooser.setFileFilter(new FileNameExtensionFilter(Messages.get("settings.emu.jarFilter"), "jar"));
            if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
                jar.setText(chooser.getSelectedFile().getAbsolutePath());
            }
        });
        JSpinner width = new JSpinner(new SpinnerNumberModel(existing == null ? 240
                : existing.getDefaultDisplayWidth(), 128, 800, 1));
        JSpinner height = new JSpinner(new SpinnerNumberModel(existing == null ? 320
                : existing.getDefaultDisplayHeight(), 128, 1000, 1));
        JPanel jarRow = new JPanel(new BorderLayout(4, 0));
        jarRow.add(jar, BorderLayout.CENTER);
        jarRow.add(browse, BorderLayout.EAST);
        JPanel size = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        size.add(width);
        size.add(new JLabel("×"));
        size.add(height);

        JPanel p = form();
        GridBagConstraints c = constraints();
        row(p, c, Messages.get("settings.emu.name"), name);
        row(p, c, Messages.get("settings.emu.jar"), jarRow);
        row(p, c, Messages.get("settings.emu.size"), size);

        while (JOptionPane.showConfirmDialog(this, p, Messages.get("settings.emulators"),
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) == JOptionPane.OK_OPTION) {
            String n = name.getText().trim();
            String path = jar.getText().trim();
            if (n.isEmpty() || path.isEmpty()) {
                MessageDialog.showError(this, Messages.get("common.error"), Messages.get("settings.emu.error"));
                continue;
            }
            try {
                // keep our own copy, so moving the original does not break it
                String stored = existing != null && path.equals(existing.getJarPath()) ? path
                        : ctx.emulators.cloneJarFile(new File(path).getAbsolutePath());
                EmulatorConfig config = existing != null ? existing
                        : new EmulatorConfig(n, stored, (Integer) width.getValue(), (Integer) height.getValue());
                config.setName(n);
                config.setJarPath(stored);
                config.setDefaultDisplayWidth((Integer) width.getValue());
                config.setDefaultDisplayHeight((Integer) height.getValue());
                ctx.emulators.save(config);
                reloadEmulators();
                return;
            } catch (IOException ex) {
                MessageDialog.showError(this, Messages.get("common.error"),
                        Messages.get("settings.emu.copyFailed", ex.getMessage()));
            }
        }
    }

    // ===== Save =====

    private boolean save() {
        String newLanguage = LANGUAGE_CODES[language.getSelectedIndex()];
        boolean languageChanged = !newLanguage.equals(config.getLanguage());
        config.setLanguage(newLanguage);
        config.setToastNotificationsEnabled(toasts.isSelected());

        boolean mcpChanged = mcpEnabled.isSelected() != config.isMcpEnabled()
                || (Integer) mcpPort.getValue() != config.getMcpPort()
                || !token.getText().equals(config.getMcpToken());
        config.setMcpEnabled(mcpEnabled.isSelected());
        config.setMcpPort((Integer) mcpPort.getValue());
        config.setMcpToken(token.getText());
        // also saves the config
        ctx.applyPerformance((Integer) fps.getValue(), (Integer) idle.getValue());

        if (mcpChanged) {
            try {
                String url = ctx.applyMcpSettings();
                ToastNotification.showInfo(url != null ? Messages.get("mcp.running", url)
                        : Messages.get("mcp.stopped"));
            } catch (IOException e) {
                MessageDialog.showError(this, Messages.get("common.error"),
                        Messages.get("settings.mcp.startFailed", e.getMessage()));
            }
        }
        if (languageChanged) {
            // Rebuilding the UI would take the running games with it: apply on next start
            MessageDialog.showInfo(this, Messages.get("settings.title"), Messages.get("settings.restartRequired"));
        }
        return true;
    }

    // ===== Layout helpers =====

    private static JPanel form() {
        return new JPanel(new GridBagLayout());
    }

    private static GridBagConstraints constraints() {
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(4, 4, 4, 4);
        c.anchor = GridBagConstraints.WEST;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.gridy = -1;
        return c;
    }

    private static void row(JPanel p, GridBagConstraints c, String label, JComponent field) {
        c.gridy++;
        c.gridx = 0;
        c.weightx = 0;
        p.add(new JLabel(label), c);
        c.gridx = 1;
        c.weightx = 1;
        p.add(field, c);
    }

    /** Keep a form at the top of its page. */
    private static JPanel top(JPanel form) {
        JPanel wrapper = new JPanel(new BorderLayout());
        wrapper.add(form, BorderLayout.NORTH);
        return wrapper;
    }

    private static JLabel note(String text) {
        JLabel l = new JLabel("<html><body style='width:340px'>" + text + "</body></html>");
        l.setForeground(Theme.muted());
        return l;
    }
}
