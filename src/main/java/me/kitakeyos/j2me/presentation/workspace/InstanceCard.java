package me.kitakeyos.j2me.presentation.workspace;

import me.kitakeyos.j2me.application.AppContext;
import me.kitakeyos.j2me.domain.emulator.model.EmulatorInstance;
import me.kitakeyos.j2me.domain.graphics.service.GraphicsOptimizationService;
import me.kitakeyos.j2me.domain.network.model.ConnectionLog;
import me.kitakeyos.j2me.domain.network.model.ProxySettings;
import me.kitakeyos.j2me.domain.plugin.model.EntryRef;
import me.kitakeyos.j2me.domain.profile.model.Profile;
import me.kitakeyos.j2me.presentation.common.component.Icons;
import me.kitakeyos.j2me.presentation.common.component.Theme;
import me.kitakeyos.j2me.presentation.common.component.ToastNotification;
import me.kitakeyos.j2me.presentation.common.dialog.MessageDialog;
import me.kitakeyos.j2me.presentation.common.format.Speeds;
import me.kitakeyos.j2me.presentation.common.i18n.Messages;

import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;

/**
 * One instance on the workspace: starting, running or failed.
 */
class InstanceCard extends JPanel {

    private final AppContext ctx;
    private final WorkspacePanel workspace;
    private final BiConsumer<EmulatorInstance, EntryRef> runEntry;
    final EmulatorInstance instance;

    private final JPanel header = new JPanel(new BorderLayout(6, 0));
    private final JLabel title = new JLabel();
    private final JLabel status = new JLabel();
    private final JToggleButton sync = Icons.on(new JToggleButton(), Icons.sync(Theme.text()));
    private final JComboBox<Double> speed;
    private final JButton more = Icons.on(new JButton(), Icons.more(Theme.text()));
    private final JPanel restartHint = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
    private final JPanel body = new JPanel(new GridBagLayout());

    InstanceCard(AppContext ctx, WorkspacePanel workspace, EmulatorInstance instance,
            BiConsumer<EmulatorInstance, EntryRef> runEntry) {
        super(new BorderLayout());
        this.ctx = ctx;
        this.workspace = workspace;
        this.instance = instance;
        this.runEntry = runEntry;
        setBorder(BorderFactory.createLineBorder(Theme.border()));

        title.setText(instance.getDisplayName());
        title.setFont(title.getFont().deriveFont(Font.BOLD));
        status.setFont(status.getFont().deriveFont(status.getFont().getSize2D() - 1f));

        speed = Speeds.combo(instance.getSpeedMultiplier());
        speed.setToolTipText(Messages.get("card.speed.tooltip"));
        speed.addActionListener(e -> changeSpeed());
        sync.setToolTipText(Messages.get("card.sync.tooltip"));
        sync.addActionListener(e -> workspace.setSynced(instance, sync.isSelected()));
        more.setToolTipText(Messages.get("card.more.tooltip"));
        more.addActionListener(e -> buildMenu().show(more, 0, more.getHeight()));

        title.setToolTipText(instance.getDisplayName()); // the label truncates to the screen width
        compact(sync);
        compact(more);
        JPanel controls = new JPanel(new FlowLayout(FlowLayout.RIGHT, 2, 0));
        controls.setOpaque(false);
        controls.add(speed);
        controls.add(sync);
        controls.add(more);
        // Title on its own line; status and controls share the second, so the header fits a 128px screen
        header.add(title, BorderLayout.NORTH);
        header.add(status, BorderLayout.CENTER);
        header.add(controls, BorderLayout.EAST);
        header.setBorder(BorderFactory.createEmptyBorder(3, 6, 3, 3));

        JLabel hint = new JLabel(Messages.get("card.restartHint"));
        hint.setForeground(Theme.WARN);
        JButton restart = Icons.on(new JButton(Messages.get("card.restart")), Icons.retry(Theme.text()));
        restart.addActionListener(e -> workspace.restart(instance));
        restartHint.add(hint);
        restartHint.add(restart);
        restartHint.setVisible(false);

        JPanel top = new JPanel(new BorderLayout());
        top.add(header, BorderLayout.NORTH);
        top.add(restartHint, BorderLayout.SOUTH);
        add(top, BorderLayout.NORTH);
        add(body, BorderLayout.CENTER);

        showStarting();
    }

    // ===== States =====

    private void showStarting() {
        setRunningControls(false);
        status.setText(Messages.get("card.starting")); status.setIcon(null);
        status.setForeground(Theme.muted());
        JLabel wait = new JLabel(Messages.get("card.starting"), SwingConstants.CENTER);
        wait.setForeground(Theme.muted());
        setBody(wait, placeholderSize());
    }

    void showRunning() {
        setRunningControls(true);
        JComponent display = instance.getEmulatorDisplay();
        if (display != null) {
            setBody(display, null);
        }
        updateNetwork();
        updatePluginHint();
    }

    void showError(String message) {
        setRunningControls(false);
        status.setText(Messages.get("card.failed")); status.setIcon(null);
        status.setForeground(Theme.ERROR);

        JLabel text = new JLabel("<html><body style='width:" + Math.max(160, instance.getDisplayWidth() - 40)
                + "px'>" + escape(message) + "</body></html>");
        text.setForeground(Theme.ERROR);
        JButton retry = Icons.on(new JButton(Messages.get("card.retry")), Icons.retry(Theme.text()));
        retry.addActionListener(e -> workspace.retry(this));
        JButton close = new JButton(Messages.get("card.close"));
        close.addActionListener(e -> workspace.removeCard(this));
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.CENTER, 4, 0));
        buttons.add(retry);
        buttons.add(close);
        JPanel panel = new JPanel(new BorderLayout(0, 8));
        panel.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        panel.add(text, BorderLayout.CENTER);
        panel.add(buttons, BorderLayout.SOUTH);
        setBody(panel, placeholderSize());
    }

    private void setRunningControls(boolean running) {
        speed.setEnabled(running);
        sync.setEnabled(running);
        more.setEnabled(running);
    }

    private void setBody(JComponent c, Dimension size) {
        body.removeAll();
        if (size != null) {
            c.setPreferredSize(size);
        }
        body.add(c); // GridBagLayout: kept at its own size and centred
        revalidate();
        repaint();
    }

    /** The card is as wide as the screen; the header follows (title truncates) unless the controls need more. */
    @Override
    public Dimension getPreferredSize() {
        Dimension d = super.getPreferredSize();
        Insets in = getInsets();
        int screen = body.getPreferredSize().width;
        int controls = ((BorderLayout) header.getLayout()).getLayoutComponent(BorderLayout.EAST)
                .getPreferredSize().width + 50;
        d.width = Math.max(screen, controls) + in.left + in.right;
        return d;
    }

    private static void compact(AbstractButton b) {
        b.setMargin(new Insets(1, 5, 1, 5));
        b.setFocusable(false);
    }

    private Dimension placeholderSize() {
        return new Dimension(Math.max(200, instance.getDisplayWidth()), Math.max(120, instance.getDisplayHeight()));
    }

    // ===== Live info =====

    /** Proxy in use and how the latest connection went. */
    void updateNetwork() {
        if (instance.getState() != EmulatorInstance.InstanceState.RUNNING) {
            return;
        }
        Profile profile = ctx.profiles.get(instance.getProfileId());
        ProxySettings proxy = profile != null ? profile.getProxy() : null;
        String route = proxy != null ? proxy.getType() + " " + proxy.getHost() + ":" + proxy.getPort()
                : Messages.get("card.direct");
        ConnectionLog last = ctx.network.getLastConnection(instance.getInstanceId());
        if (last != null && !java.util.Objects.equals(last.getProfileId(), instance.getProfileId())) {
            last = null; // an earlier instance that had this ID
        }
        if (last == null) {
            status.setText(Messages.get("card.running") + " · " + route);
            status.setIcon(Icons.dot(Theme.OK));
            status.setForeground(Theme.OK);
            status.setToolTipText(null);
        } else if (last.isSuccess()) {
            status.setText(route);
            status.setIcon(Icons.check(Theme.OK));
            status.setForeground(Theme.OK);
            status.setToolTipText(last.getOriginalHost() + ":" + last.getOriginalPort());
        } else {
            status.setText(route);
            status.setIcon(Icons.cross(Theme.ERROR));
            status.setForeground(Theme.ERROR);
            status.setToolTipText(last.getOriginalHost() + ":" + last.getOriginalPort() + " — "
                    + last.getErrorMessage());
        }
    }

    void updatePluginHint() {
        boolean needed = instance.getState() == EmulatorInstance.InstanceState.RUNNING
                && ctx.plugins.needsRestart(instance);
        if (restartHint.isVisible() != needed) {
            restartHint.setVisible(needed);
            revalidate();
        }
    }

    void setSyncedLook(boolean synced) {
        sync.setSelected(synced);
        header.setOpaque(synced);
        header.setBackground(synced ? Theme.ACCENT : null);
        title.setForeground(synced ? Theme.ON_ACCENT : Theme.text());
        repaint();
    }

    // ===== Actions =====

    private void changeSpeed() {
        Double value = (Double) speed.getSelectedItem();
        if (value == null || instance.getState() != EmulatorInstance.InstanceState.RUNNING) {
            return;
        }
        instance.setSpeedMultiplier(value);
        Profile profile = ctx.profiles.get(instance.getProfileId());
        if (profile != null && profile.getSpeed() != value) {
            profile.setSpeed(value); // remembered for the next start
            ctx.profiles.update(profile);
        }
    }

    /** Built when opened, so it always shows current state. */
    private JPopupMenu buildMenu() {
        JPopupMenu menu = new JPopupMenu();

        List<EntryRef> entries = ctx.plugins.entriesFor(instance);
        JMenu run = new JMenu(Messages.get("card.menu.run"));
        if (entries.isEmpty()) {
            JMenuItem none = new JMenuItem(Messages.get("card.menu.noEntries"));
            none.setEnabled(false);
            run.add(none);
        }
        for (EntryRef entry : entries) {
            JMenuItem item = new JMenuItem(entry.toString());
            item.addActionListener(e -> runEntry.accept(instance, entry));
            run.add(item);
        }
        menu.add(run);
        menu.addSeparator();

        JMenuItem shot = new JMenuItem(Messages.get("card.menu.screenshot"));
        shot.addActionListener(e -> screenshot());
        menu.add(shot);

        JCheckBoxMenuItem capture = new JCheckBoxMenuItem(Messages.get("card.menu.capture"),
                ctx.network.isTappingEnabled(instance.getInstanceId()));
        capture.setToolTipText(Messages.get("card.menu.capture.tooltip"));
        capture.addActionListener(e -> {
            if (capture.isSelected()) {
                ctx.network.enableTapping(instance.getInstanceId());
            } else {
                ctx.network.disableTapping(instance.getInstanceId());
            }
        });
        menu.add(capture);

        JCheckBoxMenuItem graphics = new JCheckBoxMenuItem(Messages.get("card.menu.noGraphics"),
                !instance.isGraphicsEnabled());
        graphics.setToolTipText(Messages.get("card.menu.noGraphics.tooltip"));
        graphics.addActionListener(e -> GraphicsOptimizationService.getInstance()
                .setGraphicsEnabled(instance, !graphics.isSelected()));
        menu.add(graphics);

        menu.addSeparator();
        JMenuItem restart = new JMenuItem(Messages.get("card.restart"));
        restart.addActionListener(e -> workspace.restart(instance));
        menu.add(restart);
        JMenuItem stop = new JMenuItem(Messages.get("card.menu.stop"));
        stop.addActionListener(e -> {
            setRunningControls(false);
            status.setText(Messages.get("card.stopping")); status.setIcon(null);
            status.setForeground(Theme.muted());
            ctx.launcher.stop(instance);
        });
        menu.add(stop);
        return menu;
    }

    private void screenshot() {
        JComponent display = instance.getDevicePanel();
        if (display == null || display.getWidth() <= 0 || display.getHeight() <= 0) {
            MessageDialog.showError(this, Messages.get("common.error"),
                    Messages.get("card.screenshot.failed", Messages.get("common.na")));
            return;
        }
        BufferedImage image = new BufferedImage(display.getWidth(), display.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        try {
            display.paint(g);
        } finally {
            g.dispose();
        }
        File dir = new File(ctx.config.getDataDirectory(), "screenshots");
        String name = (instance.getDisplayName() + "-" + new SimpleDateFormat("yyyyMMdd-HHmmss").format(new Date()))
                .replaceAll("[^\\p{L}\\p{N}._-]+", "_") + ".png";
        File file = new File(dir, name);
        try {
            if (!dir.isDirectory() && !dir.mkdirs()) {
                throw new IOException("cannot create " + dir);
            }
            ImageIO.write(image, "png", file);
            ToastNotification.showSuccess(Messages.get("card.screenshot.saved", file.getPath()));
        } catch (IOException ex) {
            MessageDialog.showError(this, Messages.get("common.error"),
                    Messages.get("card.screenshot.failed", ex.getMessage()));
        }
    }

    boolean isSyncedIn(Set<Integer> synced) {
        return synced.contains(instance.getInstanceId());
    }

    private static String escape(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
