package me.kitakeyos.j2me.presentation.workspace;

import me.kitakeyos.j2me.presentation.common.component.Icons;
import me.kitakeyos.j2me.application.AppContext;
import me.kitakeyos.j2me.application.emulator.LaunchService;
import me.kitakeyos.j2me.domain.emulator.model.EmulatorInstance;
import me.kitakeyos.j2me.domain.graphics.service.GraphicsOptimizationService;
import me.kitakeyos.j2me.domain.network.model.ConnectionLog;
import me.kitakeyos.j2me.domain.network.service.NetworkChangeListener;
import me.kitakeyos.j2me.domain.plugin.model.EntryRef;
import me.kitakeyos.j2me.domain.profile.model.Profile;
import me.kitakeyos.j2me.presentation.common.component.ScrollablePanel;
import me.kitakeyos.j2me.presentation.common.component.StatusBar;
import me.kitakeyos.j2me.presentation.common.component.Theme;
import me.kitakeyos.j2me.presentation.common.dialog.MessageDialog;
import me.kitakeyos.j2me.presentation.common.i18n.Messages;
import me.kitakeyos.j2me.presentation.common.layout.WrapLayout;

import javax.swing.*;
import java.awt.*;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;

/**
 * The running instances, as cards, with the controls that act on all of them.
 */
public class WorkspacePanel extends JPanel implements LaunchService.Listener {

    private final AppContext ctx;
    private final StatusBar statusBar;
    private final BiConsumer<EmulatorInstance, EntryRef> runEntry;
    private final ScrollablePanel cards = new ScrollablePanel(new WrapLayout(FlowLayout.LEFT, 10, 10));
    private final JLabel empty = new JLabel(Messages.get("ws.empty"), SwingConstants.CENTER);
    private final JToggleButton syncButton =
            Icons.on(new JToggleButton(Messages.get("ws.sync")), Icons.sync(Theme.text()));
    /** Profiles to start again once their instance has stopped. */
    private final Set<String> restarting = new HashSet<>();
    private boolean graphicsOff;

    public WorkspacePanel(AppContext ctx, StatusBar statusBar, BiConsumer<EmulatorInstance, EntryRef> runEntry,
            Runnable openSettings) {
        super(new BorderLayout());
        this.ctx = ctx;
        this.statusBar = statusBar;
        this.runEntry = runEntry;

        JButton stopAll = Icons.on(new JButton(Messages.get("ws.stopAll")), Icons.stop(Theme.ERROR));
        stopAll.addActionListener(e -> stopAll());

        syncButton.setToolTipText(Messages.get("ws.sync.tooltip"));
        syncButton.addActionListener(e -> ctx.instances.setInputSynchronizationEnabled(syncButton.isSelected()));
        JCheckBox scale = new JCheckBox(Messages.get("ws.scaleInput"), ctx.instances.isInputScaleBySize());
        scale.setToolTipText(Messages.get("ws.scaleInput.tooltip"));
        scale.addActionListener(e -> ctx.instances.setInputScaleBySize(scale.isSelected()));

        JButton performance = Icons.on(new JButton(Messages.get("ws.performance")), Icons.dropDown(Theme.text()));
        performance.setHorizontalTextPosition(SwingConstants.LEADING); // chevron after the text
        performance.addActionListener(e -> performancePopup().show(performance, 0, performance.getHeight()));

        JButton settings = Icons.on(new JButton(Messages.get("ws.settings")), Icons.gear(Theme.text()));
        settings.addActionListener(e -> openSettings.run());

        JPanel toolbar = new JPanel(new BorderLayout());
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 4));
        left.add(stopAll);
        left.add(syncButton);
        left.add(scale);
        left.add(performance);
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 4));
        right.add(settings);
        toolbar.add(left, BorderLayout.CENTER);
        toolbar.add(right, BorderLayout.EAST);

        empty.setForeground(Theme.muted());
        cards.add(empty);
        cards.addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override
            public void componentResized(java.awt.event.ComponentEvent e) {
                empty.setPreferredSize(new Dimension(Math.max(cards.getWidth() - 30, 100), 60));
                cards.revalidate();
            }
        });
        JScrollPane scroll = new JScrollPane(cards);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(BorderFactory.createEmptyBorder());

        add(toolbar, BorderLayout.NORTH);
        add(scroll, BorderLayout.CENTER);

        ctx.launcher.addListener(this);
        ctx.plugins.addListener(() -> SwingUtilities.invokeLater(() -> {
            for (InstanceCard card : cardList()) {
                card.updatePluginHint();
            }
        }));
        ctx.network.addListener(new NetworkChangeListener() {
            @Override
            public void onLogAdded(ConnectionLog log) {
                SwingUtilities.invokeLater(() -> {
                    InstanceCard card = cardOf(log.getInstanceId());
                    if (card != null) {
                        card.updateNetwork();
                    }
                });
            }
        });
        ctx.profiles.addListener(() -> SwingUtilities.invokeLater(() -> {
            for (InstanceCard card : cardList()) {
                card.updateNetwork(); // proxy may have been edited
            }
        }));
        updateStatus();
    }

    // ===== Launch events =====

    @Override
    public void onStarting(EmulatorInstance instance) {
        InstanceCard card = new InstanceCard(ctx, this, instance, runEntry);
        cards.add(card, insertIndex(instance));
        empty.setVisible(false);
        refreshCards();
    }

    @Override
    public void onStarted(EmulatorInstance instance) {
        InstanceCard card = cardOf(instance);
        if (card != null) {
            if (graphicsOff) {
                GraphicsOptimizationService.getInstance().setGraphicsEnabled(instance, false);
            }
            card.showRunning();
            refreshCards();
        }
    }

    @Override
    public void onFailed(EmulatorInstance instance, String message) {
        InstanceCard card = cardOf(instance);
        if (card != null) {
            card.showError(message);
            refreshCards();
        }
    }

    @Override
    public void onStopped(EmulatorInstance instance) {
        InstanceCard card = cardOf(instance);
        if (card != null) {
            removeCard(card);
        }
        if (restarting.remove(instance.getProfileId())) {
            Profile profile = ctx.profiles.get(instance.getProfileId());
            if (profile != null) {
                launch(profile);
            }
        }
    }

    // ===== Card actions =====

    void retry(InstanceCard card) {
        removeCard(card);
        Profile profile = ctx.profiles.get(card.instance.getProfileId());
        if (profile != null) {
            launch(profile);
        }
    }

    void restart(EmulatorInstance instance) {
        restarting.add(instance.getProfileId());
        ctx.launcher.stop(instance);
    }

    void removeCard(InstanceCard card) {
        cards.remove(card);
        empty.setVisible(cardList().isEmpty());
        refreshCards();
    }

    void setSynced(EmulatorInstance instance, boolean synced) {
        Set<Integer> ids = new HashSet<>(ctx.instances.getSyncedInstanceIds());
        if (synced) {
            ids.add(instance.getInstanceId());
        } else {
            ids.remove(instance.getInstanceId());
        }
        ctx.instances.setSyncedInstanceIds(ids);
        refreshCards();
    }

    private void launch(Profile profile) {
        try {
            ctx.launcher.launch(profile);
        } catch (IllegalStateException e) {
            MessageDialog.showError(this, Messages.get("common.error"), e.getMessage());
        }
    }

    private void stopAll() {
        int n = ctx.instances.getInstances().size();
        if (n == 0) {
            return;
        }
        if (JOptionPane.showConfirmDialog(this, Messages.get("ws.stopAll.confirm", n), Messages.get("common.confirm"),
                JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE) == JOptionPane.YES_OPTION) {
            restarting.clear();
            ctx.launcher.stopAll();
        }
    }

    private JPopupMenu performancePopup() {
        JSpinner fps = new JSpinner(new SpinnerNumberModel(ctx.config.getMaxPaintFps(), 5, 60, 5));
        fps.setToolTipText(Messages.get("ws.perf.fps.tooltip"));
        JSpinner idle = new JSpinner(new SpinnerNumberModel(ctx.config.getIdleSleepSeconds(), 0, 3600, 10));
        idle.setToolTipText(Messages.get("ws.perf.idle.tooltip"));
        Runnable apply = () -> ctx.applyPerformance((Integer) fps.getValue(), (Integer) idle.getValue());
        fps.addChangeListener(e -> apply.run());
        idle.addChangeListener(e -> apply.run());

        JCheckBox noGraphics = new JCheckBox(Messages.get("ws.perf.noGraphics"), graphicsOff);
        noGraphics.setToolTipText(Messages.get("ws.perf.noGraphics.tooltip"));
        noGraphics.addActionListener(e -> {
            graphicsOff = noGraphics.isSelected();
            for (EmulatorInstance i : ctx.instances.getRunningInstances()) {
                GraphicsOptimizationService.getInstance().setGraphicsEnabled(i, !graphicsOff);
            }
        });

        JPanel panel = new JPanel(new GridBagLayout());
        panel.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(3, 3, 3, 3);
        c.anchor = GridBagConstraints.WEST;
        c.gridy = 0;
        panel.add(new JLabel(Messages.get("ws.perf.fps")), c);
        panel.add(fps, c);
        c.gridy = 1;
        panel.add(new JLabel(Messages.get("ws.perf.idle")), c);
        panel.add(idle, c);
        c.gridy = 2;
        c.gridwidth = 2;
        panel.add(noGraphics, c);

        JPopupMenu popup = new JPopupMenu();
        popup.add(panel);
        return popup;
    }

    // ===== Cards =====

    private void refreshCards() {
        Set<Integer> synced = ctx.instances.getSyncedInstanceIds();
        for (InstanceCard card : cardList()) {
            card.setSyncedLook(card.isSyncedIn(synced));
        }
        cards.revalidate();
        cards.repaint();
        updateStatus();
    }

    private void updateStatus() {
        int running = ctx.instances.getRunningInstances().size();
        int all = ctx.instances.getInstances().size();
        statusBar.setInfo(all == 0 ? Messages.get("ws.status.none")
                : Messages.get("ws.status", running, all - running));
    }

    private List<InstanceCard> cardList() {
        List<InstanceCard> list = new java.util.ArrayList<>();
        for (Component c : cards.getComponents()) {
            if (c instanceof InstanceCard) {
                list.add((InstanceCard) c);
            }
        }
        return list;
    }

    private InstanceCard cardOf(EmulatorInstance instance) {
        for (InstanceCard card : cardList()) {
            if (card.instance == instance) {
                return card;
            }
        }
        return null;
    }

    private InstanceCard cardOf(int instanceId) {
        for (InstanceCard card : cardList()) {
            if (card.instance.getInstanceId() == instanceId
                    && card.instance.getState() == EmulatorInstance.InstanceState.RUNNING) {
                return card;
            }
        }
        return null;
    }

    /** Cards stay in library order: by game, then profile name. */
    private int insertIndex(EmulatorInstance instance) {
        Component[] components = cards.getComponents();
        for (int i = 0; i < components.length; i++) {
            if (components[i] instanceof InstanceCard) {
                EmulatorInstance other = ((InstanceCard) components[i]).instance;
                if (other.getDisplayName().compareToIgnoreCase(instance.getDisplayName()) > 0) {
                    return i;
                }
            }
        }
        return components.length;
    }
}
