package me.kitakeyos.j2me.presentation.library;

import me.kitakeyos.j2me.application.AppContext;
import me.kitakeyos.j2me.application.emulator.LaunchService;
import me.kitakeyos.j2me.domain.application.model.J2meApplication;
import me.kitakeyos.j2me.domain.application.service.ApplicationService;
import me.kitakeyos.j2me.domain.emulator.model.EmulatorInstance;
import me.kitakeyos.j2me.domain.network.model.ProxySettings;
import me.kitakeyos.j2me.domain.plugin.model.Plugin;
import me.kitakeyos.j2me.domain.plugin.model.PluginDetails;
import me.kitakeyos.j2me.domain.profile.model.Profile;
import me.kitakeyos.j2me.presentation.common.component.Icons;
import me.kitakeyos.j2me.presentation.common.component.StatusBar;
import me.kitakeyos.j2me.presentation.common.component.Theme;
import me.kitakeyos.j2me.presentation.common.component.ToastNotification;
import me.kitakeyos.j2me.presentation.common.dialog.MessageDialog;
import me.kitakeyos.j2me.presentation.common.i18n.Messages;

import javax.swing.*;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeCellRenderer;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;
import java.awt.*;
import java.awt.datatransfer.DataFlavor;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The installed games, each with its profiles and plugins.
 */
public class LibraryPanel extends JPanel implements LaunchService.Listener {

    private final AppContext ctx;
    private final StatusBar statusBar;
    private final DefaultMutableTreeNode root = new DefaultMutableTreeNode();
    private final DefaultTreeModel model = new DefaultTreeModel(root);
    private final JTree tree = new JTree(model);
    private final JButton addButton = new JButton(Messages.get("lib.add"));
    private final JButton runButton = Icons.on(new JButton(Messages.get("lib.run")), Icons.play(Theme.OK));
    private final Map<String, Icon> icons = new HashMap<>();

    public LibraryPanel(AppContext ctx, StatusBar statusBar) {
        super(new BorderLayout());
        this.ctx = ctx;
        this.statusBar = statusBar;
        // Every game needs a profile to run (games can lose theirs: deleted, or data from older builds)
        for (J2meApplication app : ctx.apps.getApplications()) {
            if (ctx.profiles.forApp(app.getId()).isEmpty()) {
                ctx.profiles.create(app.getId(), Messages.get("lib.defaultProfile"), ctx.defaultEmulator());
            }
        }

        tree.setRootVisible(false);
        tree.setShowsRootHandles(true);
        tree.setRowHeight(0);
        tree.setCellRenderer(new Renderer());
        ToolTipManager.sharedInstance().registerComponent(tree);
        tree.setToggleClickCount(0); // double-click runs a profile instead of folding
        tree.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                maybePopup(e);
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                maybePopup(e);
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                Profile target = actionAt(e);
                if (target != null) {
                    toggle(target);
                } else if (e.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(e)) {
                    runSelected();
                }
            }
        });
        tree.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "run");
        tree.getActionMap().put("run", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                runSelected();
            }
        });
        tree.addTreeSelectionListener(e -> runButton.setEnabled(selectedProfileOrDefault() != null));

        addButton.setToolTipText(Messages.get("lib.add.tooltip"));
        addButton.addActionListener(e -> chooseAndInstall());
        runButton.setToolTipText(Messages.get("lib.run.tooltip"));
        runButton.addActionListener(e -> runSelected());
        runButton.setEnabled(false);

        JPanel toolbar = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 4));
        toolbar.add(addButton);
        toolbar.add(runButton);

        add(toolbar, BorderLayout.NORTH);
        add(new JScrollPane(tree), BorderLayout.CENTER);
        JLabel hint = new JLabel(Messages.get("lib.hint"));
        hint.setForeground(Theme.muted());
        hint.setBorder(BorderFactory.createEmptyBorder(4, 6, 4, 6));
        add(hint, BorderLayout.SOUTH);

        TransferHandler dropJars = new TransferHandler() {
            @Override
            public boolean canImport(TransferSupport support) {
                return support.isDataFlavorSupported(DataFlavor.javaFileListFlavor);
            }

            @Override
            @SuppressWarnings("unchecked")
            public boolean importData(TransferSupport support) {
                try {
                    install((List<File>) support.getTransferable().getTransferData(DataFlavor.javaFileListFlavor));
                    return true;
                } catch (Exception e) {
                    return false;
                }
            }
        };
        setTransferHandler(dropJars);
        tree.setTransferHandler(dropJars);

        ctx.apps.addApplicationChangeListener(new ApplicationService.ApplicationChangeListener() {
            @Override
            public void onApplicationAdded(J2meApplication app) {
                refreshLater();
            }

            @Override
            public void onApplicationRemoved(J2meApplication app) {
                refreshLater();
            }
        });
        ctx.profiles.addListener(this::refreshLater);
        ctx.plugins.addListener(this::refreshLater);
        ctx.launcher.addListener(this);
        refresh();
    }

    // ===== Tree =====

    private void refreshLater() {
        SwingUtilities.invokeLater(this::refresh);
    }

    private void refresh() {
        Object selected = selectedObject();
        root.removeAllChildren();
        for (J2meApplication app : ctx.apps.getApplications()) {
            DefaultMutableTreeNode game = new DefaultMutableTreeNode(app);
            for (Profile p : ctx.profiles.forApp(app.getId())) {
                game.add(new DefaultMutableTreeNode(p, false));
            }
            for (Plugin p : ctx.plugins.forApp(app.getId())) {
                game.add(new DefaultMutableTreeNode(p, false));
            }
            root.add(game);
        }
        model.reload();
        for (int i = 0; i < tree.getRowCount(); i++) {
            tree.expandRow(i);
        }
        if (selected != null) {
            select(selected);
        }
        runButton.setEnabled(selectedProfileOrDefault() != null);
        statusBar.setInfo(Messages.get("lib.status", root.getChildCount()));
    }

    private void select(Object userObject) {
        for (int i = 0; i < tree.getRowCount(); i++) {
            TreePath path = tree.getPathForRow(i);
            Object o = ((DefaultMutableTreeNode) path.getLastPathComponent()).getUserObject();
            if (sameItem(o, userObject)) {
                tree.setSelectionPath(path);
                return;
            }
        }
    }

    private static boolean sameItem(Object a, Object b) {
        if (a instanceof Plugin && b instanceof Plugin) {
            return ((Plugin) a).getId().equals(((Plugin) b).getId());
        }
        return a.equals(b);
    }

    private Object selectedObject() {
        TreePath path = tree.getSelectionPath();
        return path == null ? null : ((DefaultMutableTreeNode) path.getLastPathComponent()).getUserObject();
    }

    /** Selected profile, or the first profile of the selected game. */
    private Profile selectedProfileOrDefault() {
        Object o = selectedObject();
        if (o instanceof Profile) {
            return (Profile) o;
        }
        if (o instanceof J2meApplication) {
            List<Profile> profiles = ctx.profiles.forApp(((J2meApplication) o).getId());
            return profiles.isEmpty() ? null : profiles.get(0);
        }
        return null;
    }

    private J2meApplication appOf(String appId) {
        return ctx.apps.getApplicationById(appId);
    }

    // ===== Launch events: the running state of a profile row =====

    /** Re-measure the profile's row: its text and button change, so repaint() alone would clip it. */
    private void profileChanged(String profileId) {
        java.util.Enumeration<?> e = root.depthFirstEnumeration();
        while (e.hasMoreElements()) {
            DefaultMutableTreeNode node = (DefaultMutableTreeNode) e.nextElement();
            Object o = node.getUserObject();
            if (o instanceof Profile && ((Profile) o).getId().equals(profileId)) {
                model.nodeChanged(node);
            }
        }
    }

    @Override
    public void onStarting(EmulatorInstance instance) {
        profileChanged(instance.getProfileId());
    }

    @Override
    public void onStarted(EmulatorInstance instance) {
        profileChanged(instance.getProfileId());
    }

    @Override
    public void onFailed(EmulatorInstance instance, String message) {
        profileChanged(instance.getProfileId());
    }

    @Override
    public void onStopped(EmulatorInstance instance) {
        profileChanged(instance.getProfileId());
    }

    // ===== Actions =====

    private void runSelected() {
        Object o = selectedObject();
        if (o instanceof Plugin) {
            showDetails((Plugin) o);
            return;
        }
        Profile profile = selectedProfileOrDefault();
        if (profile != null) {
            run(profile);
        }
    }

    private static final int ACTION_WIDTH = 22;

    /** The profile whose ▶/■ button is under the mouse, if any. */
    private Profile actionAt(MouseEvent e) {
        if (!SwingUtilities.isLeftMouseButton(e) || e.getClickCount() != 1) {
            return null;
        }
        TreePath path = tree.getPathForLocation(e.getX(), e.getY());
        if (path == null) {
            return null;
        }
        Object o = ((DefaultMutableTreeNode) path.getLastPathComponent()).getUserObject();
        Rectangle r = tree.getPathBounds(path);
        return o instanceof Profile && r != null && e.getX() >= r.x + r.width - ACTION_WIDTH ? (Profile) o : null;
    }

    private void toggle(Profile profile) {
        EmulatorInstance running = ctx.instances.findByProfile(profile.getId());
        if (running != null) {
            ctx.launcher.stop(running);
        } else {
            run(profile);
        }
    }

    private void run(Profile profile) {
        try {
            ctx.launcher.launch(profile); // null when already running: its card is on screen anyway
        } catch (IllegalStateException e) {
            MessageDialog.showError(this, Messages.get("common.error"), e.getMessage());
        }
    }

    private void maybePopup(MouseEvent e) {
        if (!e.isPopupTrigger()) {
            return;
        }
        TreePath path = tree.getPathForLocation(e.getX(), e.getY());
        if (path == null) {
            return;
        }
        tree.setSelectionPath(path);
        Object o = ((DefaultMutableTreeNode) path.getLastPathComponent()).getUserObject();
        JPopupMenu menu = new JPopupMenu();
        if (o instanceof J2meApplication) {
            gameMenu(menu, (J2meApplication) o);
        } else if (o instanceof Profile) {
            profileMenu(menu, (Profile) o);
        } else if (o instanceof Plugin) {
            pluginMenu(menu, (Plugin) o);
        }
        menu.show(tree, e.getX(), e.getY());
    }

    private void gameMenu(JPopupMenu menu, J2meApplication app) {
        item(menu, Messages.get("lib.game.newProfile"), () -> newProfile(app));
        item(menu, Messages.get("lib.game.clones"), () -> runClones(app));
        item(menu, Messages.get("lib.game.addPlugin"), () -> addPlugin(app));
        menu.addSeparator();
        item(menu, Messages.get("lib.game.remove"), () -> removeGame(app));
    }

    private void profileMenu(JPopupMenu menu, Profile profile) {
        EmulatorInstance running = ctx.instances.findByProfile(profile.getId());
        if (running == null) {
            item(menu, Messages.get("lib.profile.run"), () -> run(profile));
        } else {
            item(menu, Messages.get("lib.profile.stop"), () -> ctx.launcher.stop(running));
        }
        item(menu, Messages.get("lib.profile.edit"), () -> editProfile(profile));
        item(menu, Messages.get("lib.profile.duplicate"), () -> {
            Profile copy = profile.duplicate(ctx.profiles.nextName(profile.getAppId(), profile.getName()));
            ctx.profiles.add(copy);
            select(copy);
        });
        menu.addSeparator();
        item(menu, Messages.get("lib.profile.delete"), () -> {
            if (confirm(Messages.get("lib.profile.delete.confirm", profile.getName()))) {
                ctx.removeProfile(profile);
            }
        });
    }

    private void pluginMenu(JPopupMenu menu, Plugin plugin) {
        JCheckBoxMenuItem enabled = new JCheckBoxMenuItem(Messages.get("lib.plugin.enabled"), plugin.isEnabled());
        enabled.addActionListener(e -> {
            plugin.setEnabled(enabled.isSelected());
            ctx.plugins.update(plugin);
        });
        menu.add(enabled);
        item(menu, Messages.get("lib.plugin.scope"), () -> editScope(plugin));
        item(menu, Messages.get("lib.plugin.details"), () -> showDetails(plugin));
        menu.addSeparator();
        item(menu, Messages.get("lib.plugin.remove"), () -> {
            if (confirm(Messages.get("lib.plugin.remove.confirm", plugin.getName()))) {
                ctx.plugins.remove(plugin.getId());
            }
        });
    }

    private static void item(JPopupMenu menu, String text, Runnable action) {
        JMenuItem item = new JMenuItem(text);
        item.addActionListener(e -> action.run());
        menu.add(item);
    }

    private boolean confirm(String message) {
        return JOptionPane.showConfirmDialog(this, message, Messages.get("common.confirm"),
                JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE) == JOptionPane.YES_OPTION;
    }

    // ----- Games -----

    private void chooseAndInstall() {
        JFileChooser chooser = new JFileChooser();
        chooser.setFileFilter(new FileNameExtensionFilter(Messages.get("lib.fileFilter"), "jar", "jad"));
        chooser.setMultiSelectionEnabled(true);
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            install(Arrays.asList(chooser.getSelectedFiles()));
        }
    }

    private void install(List<File> files) {
        List<File> games = new ArrayList<>();
        for (File f : files) {
            String n = f.getName().toLowerCase();
            if (f.isFile() && (n.endsWith(".jar") || n.endsWith(".jad"))) {
                games.add(f);
            }
        }
        if (games.isEmpty()) {
            return;
        }
        addButton.setEnabled(false);
        statusBar.setInfo(Messages.get("lib.installing", games.size()));
        String firstProfile = Messages.get("lib.defaultProfile");
        new SwingWorker<List<String>, Void>() {
            private final List<String> added = new ArrayList<>();

            @Override
            protected List<String> doInBackground() {
                List<String> errors = new ArrayList<>();
                for (File f : games) {
                    try {
                        added.add(ctx.install(f, firstProfile).getName());
                    } catch (Exception e) {
                        errors.add(f.getName() + ": " + e.getMessage());
                    }
                }
                return errors;
            }

            @Override
            protected void done() {
                addButton.setEnabled(true);
                refresh();
                if (!added.isEmpty()) {
                    ToastNotification.showSuccess(Messages.get("lib.installed", String.join(", ", added)));
                }
                try {
                    List<String> errors = get();
                    if (!errors.isEmpty()) {
                        MessageDialog.showError(LibraryPanel.this, Messages.get("common.error"),
                                Messages.get("lib.installFailed", String.join("\n", errors)));
                    }
                } catch (Exception ignored) {
                    // doInBackground collects its own errors
                }
            }
        }.execute();
    }

    private void removeGame(J2meApplication app) {
        if (confirm(Messages.get("lib.game.remove.confirm", app.getName()))) {
            ctx.uninstall(app);
        }
    }

    // ----- Profiles -----

    private void newProfile(J2meApplication app) {
        Profile profile = ctx.profiles.create(app.getId(),
                ctx.profiles.nextName(app.getId(), Messages.get("lib.profileBase")), ctx.defaultEmulator());
        select(profile);
        editProfile(profile);
    }

    private void editProfile(Profile profile) {
        if (ProfileDialog.edit(this, profile, ctx.emulators.getAll())) {
            ctx.profiles.update(profile);
        }
    }

    /** Make N new profiles from the game's first one, one proxy each from a pool, and start them. */
    private void runClones(J2meApplication app) {
        List<Profile> existing = ctx.profiles.forApp(app.getId());
        Profile template = selectedObject() instanceof Profile ? (Profile) selectedObject()
                : existing.isEmpty() ? null : existing.get(0);

        JSpinner count = new JSpinner(new SpinnerNumberModel(2, 1, 100, 1));
        JTextField base = new JTextField(Messages.get("lib.cloneBase"), 12);
        JComboBox<String> type = new JComboBox<>(new String[] { "SOCKS5", "HTTP" });
        JTextArea pool = new JTextArea(6, 28);
        JLabel help = new JLabel(Messages.get("lib.clones.poolHelp"));
        help.setForeground(Theme.muted());

        JPanel form = new JPanel(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(4, 4, 4, 4);
        c.anchor = GridBagConstraints.WEST;
        c.fill = GridBagConstraints.HORIZONTAL;
        ProfileDialog.row(form, c, Messages.get("lib.clones.count"), count);
        ProfileDialog.row(form, c, Messages.get("lib.clones.base"), base);
        ProfileDialog.row(form, c, Messages.get("lib.clones.proxyType"), type);
        ProfileDialog.row(form, c, Messages.get("lib.clones.pool"), new JScrollPane(pool));
        ProfileDialog.row(form, c, "", help);

        if (JOptionPane.showConfirmDialog(this, form, Messages.get("lib.clones.title", app.getName()),
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) {
            return;
        }
        ProxySettings.Type proxyType = type.getSelectedIndex() == 1 ? ProxySettings.Type.HTTP
                : ProxySettings.Type.SOCKS;
        List<ProxySettings> proxies = new ArrayList<>();
        List<String> bad = new ArrayList<>();
        for (String line : pool.getText().split("\\r?\\n")) {
            if (line.trim().isEmpty()) {
                continue;
            }
            ProxySettings p = ProxySettings.parse(line, proxyType);
            if (p == null) {
                bad.add(line.trim());
            } else {
                proxies.add(p);
            }
        }
        if (!bad.isEmpty()) {
            MessageDialog.showError(this, Messages.get("common.error"),
                    Messages.get("lib.clones.badProxy", String.join("\n", bad)));
            return;
        }

        String baseName = base.getText().trim().isEmpty() ? Messages.get("lib.cloneBase") : base.getText().trim();
        int n = (Integer) count.getValue();
        for (int i = 0; i < n; i++) {
            String name = ctx.profiles.nextName(app.getId(), baseName);
            Profile clone;
            if (template != null) {
                clone = template.duplicate(name);
                ctx.profiles.add(clone);
            } else {
                clone = ctx.profiles.create(app.getId(), name, ctx.defaultEmulator());
            }
            if (!proxies.isEmpty()) {
                clone.setProxy(proxies.get(i % proxies.size()));
                ctx.profiles.update(clone);
            }
            run(clone);
        }
    }

    // ----- Plugins -----

    private void addPlugin(J2meApplication app) {
        JFileChooser chooser = new JFileChooser();
        chooser.setFileFilter(new FileNameExtensionFilter(Messages.get("lib.pluginFilter"), "jar"));
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        try {
            Plugin plugin = ctx.plugins.add(app.getId(), chooser.getSelectedFile());
            refresh();
            select(plugin);
            showDetails(plugin);
        } catch (Exception e) {
            MessageDialog.showError(this, Messages.get("common.error"), e.getMessage());
        }
    }

    private void editScope(Plugin plugin) {
        List<Profile> profiles = ctx.profiles.forApp(plugin.getAppId());
        JRadioButton all = new JRadioButton(Messages.get("lib.plugin.scope.all"), plugin.getProfileIds().isEmpty());
        JRadioButton some = new JRadioButton(Messages.get("lib.plugin.scope.some"), !plugin.getProfileIds().isEmpty());
        ButtonGroup group = new ButtonGroup();
        group.add(all);
        group.add(some);
        JPanel list = new JPanel(new GridLayout(0, 1));
        List<JCheckBox> boxes = new ArrayList<>();
        for (Profile p : profiles) {
            JCheckBox box = new JCheckBox(p.getName(), plugin.getProfileIds().contains(p.getId()));
            box.setBorder(BorderFactory.createEmptyBorder(0, 20, 0, 0));
            boxes.add(box);
            list.add(box);
        }
        Runnable sync = () -> boxes.forEach(b -> b.setEnabled(some.isSelected()));
        all.addActionListener(e -> sync.run());
        some.addActionListener(e -> sync.run());
        sync.run();

        JPanel panel = new JPanel(new BorderLayout());
        JPanel top = new JPanel(new GridLayout(0, 1));
        top.add(all);
        top.add(some);
        panel.add(top, BorderLayout.NORTH);
        panel.add(new JScrollPane(list), BorderLayout.CENTER);
        JLabel note = new JLabel(Messages.get("lib.plugin.scope.note"));
        note.setForeground(Theme.muted());
        panel.add(note, BorderLayout.SOUTH);

        if (JOptionPane.showConfirmDialog(this, panel, Messages.get("lib.plugin.scope.title", plugin.getName()),
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) {
            return;
        }
        List<String> ids = new ArrayList<>();
        if (some.isSelected()) {
            for (int i = 0; i < boxes.size(); i++) {
                if (boxes.get(i).isSelected()) {
                    ids.add(profiles.get(i).getId());
                }
            }
        }
        plugin.setProfileIds(ids);
        ctx.plugins.update(plugin);
    }

    private void showDetails(Plugin plugin) {
        PluginDetails d = ctx.plugins.details(plugin.getId());
        StringBuilder sb = new StringBuilder();
        sb.append(plugin.getJarPath()).append("\n\n");
        if (d.error != null) {
            sb.append(Messages.get("lib.plugin.error", d.error)).append("\n\n");
        }
        section(sb, Messages.get("lib.plugin.entries"), d.entries);
        section(sb, Messages.get("lib.plugin.hooks"), d.hooks);
        section(sb, Messages.get("lib.plugin.skipped"), d.skipped);
        sb.append(Messages.get("lib.plugin.reloadNote"));
        JTextArea text = new JTextArea(sb.toString(), 16, 60);
        text.setEditable(false);
        text.setFont(new Font(Font.MONOSPACED, Font.PLAIN, text.getFont().getSize()));
        JOptionPane.showMessageDialog(this, new JScrollPane(text), plugin.getName(), JOptionPane.PLAIN_MESSAGE);
    }

    private static void section(StringBuilder sb, String title, List<String> lines) {
        sb.append(title).append(" (").append(lines.size()).append(")\n");
        for (String l : lines) {
            sb.append("  ").append(l).append('\n');
        }
        sb.append('\n');
    }

    // ===== Rendering =====

    private Icon gameIcon(J2meApplication app) {
        return icons.computeIfAbsent(app.getId(), id -> {
            Image img = app.getIcon();
            if (img == null) {
                BufferedImage blank = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
                Graphics2D g = blank.createGraphics();
                g.setColor(Theme.muted());
                g.fillRoundRect(4, 1, 8, 14, 3, 3);
                g.dispose();
                img = blank;
            }
            return new ImageIcon(img.getScaledInstance(16, 16, Image.SCALE_SMOOTH));
        });
    }

    private final class Renderer extends DefaultTreeCellRenderer {
        /** Profile rows: the label, then a ▶/■ button at the right end (hit-tested in {@link #actionAt}). */
        private final JPanel profileRow = new JPanel(new BorderLayout(6, 0)) {
            @Override
            public String getToolTipText(MouseEvent e) {
                return e.getX() >= getWidth() - ACTION_WIDTH ? actionTip : Renderer.this.getToolTipText();
            }
        };
        private final JLabel action = new JLabel();
        private String actionTip;

        Renderer() {
            profileRow.setOpaque(false);
            action.setPreferredSize(new Dimension(ACTION_WIDTH, Icons.SIZE));
            action.setHorizontalAlignment(SwingConstants.CENTER);
        }

        @Override
        public Component getTreeCellRendererComponent(JTree tree, Object value, boolean sel, boolean expanded,
                boolean leaf, int row, boolean hasFocus) {
            super.getTreeCellRendererComponent(tree, value, sel, expanded, leaf, row, hasFocus);
            Object o = ((DefaultMutableTreeNode) value).getUserObject();
            setToolTipText(null);
            if (o instanceof J2meApplication) {
                J2meApplication app = (J2meApplication) o;
                setText(app.getName() + (app.getVersion() != null ? "  " + app.getVersion() : ""));
                setIcon(gameIcon(app));
                setToolTipText(app.getVendor());
            } else if (o instanceof Profile) {
                Profile p = (Profile) o;
                EmulatorInstance running = ctx.instances.findByProfile(p.getId());
                boolean up = running != null && running.getState() == EmulatorInstance.InstanceState.RUNNING;
                setText(p.getName() + (running == null ? ""
                        : "  " + Messages.get(up ? "lib.running" : "lib.starting")));
                setIcon(Icons.profile(running != null ? Theme.OK : Theme.muted()));
                if (running != null && !sel) {
                    setForeground(Theme.OK);
                }
                setToolTipText(p.getDisplayWidth() + "×" + p.getDisplayHeight()
                        + (p.getProxy() != null ? " · " + p.getProxy().describe() : ""));
                action.setIcon(running != null ? Icons.stop(Theme.ERROR) : Icons.play(Theme.OK));
                actionTip = Messages.get(running != null ? "lib.profile.stop" : "lib.profile.run");
                profileRow.removeAll();
                profileRow.add(this, BorderLayout.CENTER);
                profileRow.add(action, BorderLayout.EAST);
                return profileRow;
            } else if (o instanceof Plugin) {
                Plugin p = (Plugin) o;
                PluginDetails d = ctx.plugins.details(p.getId());
                setText(p.getName() + (p.isEnabled() ? "" : "  (" + Messages.get("lib.plugin.off") + ")"));
                Color color = d.error != null ? Theme.ERROR : p.isEnabled() ? Theme.text() : Theme.muted();
                setIcon(Icons.plugin(color));
                if (!sel) {
                    setForeground(color);
                }
                setToolTipText(d.error != null ? d.error
                        : Messages.get("lib.plugin.summary", d.entries.size(), d.hooks.size()));
            }
            return this;
        }
    }
}
