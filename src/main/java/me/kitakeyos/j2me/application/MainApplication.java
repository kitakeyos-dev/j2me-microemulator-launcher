package me.kitakeyos.j2me.application;

import me.kitakeyos.j2me.application.config.ApplicationConfig;
import me.kitakeyos.j2me.presentation.common.component.StatusBar;
import me.kitakeyos.j2me.presentation.common.i18n.Messages;
import me.kitakeyos.j2me.presentation.library.LibraryPanel;
import me.kitakeyos.j2me.presentation.settings.SettingsDialog;
import me.kitakeyos.j2me.presentation.tools.DevPanel;
import me.kitakeyos.j2me.presentation.tools.McpPanel;
import me.kitakeyos.j2me.presentation.tools.NetworkPanel;
import me.kitakeyos.j2me.presentation.tools.SystemPanel;
import me.kitakeyos.j2me.presentation.workspace.WorkspacePanel;

import javax.swing.*;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;

/**
 * The launcher window: library on the left, running instances in the middle,
 * tools below. Services come from {@link AppContext}.
 */
public class MainApplication extends JFrame {

    static {
        // Set system Look and Feel BEFORE any Swing component is created
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ignored) {
        }
    }

    public static final MainApplication INSTANCE = new MainApplication();

    private final AppContext ctx;

    public MainApplication() {
        ctx = new AppContext();
        Messages.loadBundle(ctx.config.getLanguage());

        setTitle(Messages.get("app.title"));
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setSize(1280, 860);
        setLocationRelativeTo(null);
        loadAppIcons();

        // No painting for canvases nobody can see; idle tracking for paint sleeping
        addWindowStateListener(e -> AppContext.setWindowMinimized((e.getNewState() & Frame.ICONIFIED) != 0));
        Toolkit.getDefaultToolkit().addAWTEventListener(e -> AppContext.userActive(),
                AWTEvent.MOUSE_EVENT_MASK | AWTEvent.MOUSE_MOTION_EVENT_MASK | AWTEvent.KEY_EVENT_MASK);

        StatusBar statusBar = new StatusBar();
        DevPanel dev = new DevPanel(ctx);
        McpPanel mcp = new McpPanel(ctx, () -> openSettings("mcp"));
        JTabbedPane tools = new JTabbedPane();
        tools.addTab(Messages.get("tools.network"), new NetworkPanel(ctx));
        tools.addTab(Messages.get("tools.dev"), dev);
        tools.addTab(Messages.get("tools.mcp"), mcp);
        tools.addTab(Messages.get("tools.system"), new SystemPanel(ctx.metrics));
        tools.setMinimumSize(new Dimension(0, 0));

        WorkspacePanel workspace = new WorkspacePanel(ctx, statusBar, (instance, entry) -> {
            tools.setSelectedComponent(dev);
            dev.run(instance, entry);
        }, () -> {
            openSettings("general");
            mcp.refreshStatus();
        });
        LibraryPanel library = new LibraryPanel(ctx, statusBar);
        library.setMinimumSize(new Dimension(180, 0));

        JSplitPane center = new JSplitPane(JSplitPane.VERTICAL_SPLIT, workspace, tools);
        center.setResizeWeight(1.0);
        center.setOneTouchExpandable(true);
        center.setDividerLocation(560);
        JSplitPane main = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, library, center);
        main.setDividerLocation(260);
        main.setOneTouchExpandable(true);

        getContentPane().add(main, BorderLayout.CENTER);
        getContentPane().add(statusBar, BorderLayout.SOUTH);
    }

    private void openSettings(String section) {
        SettingsDialog.show(this, ctx, section);
    }

    private void loadAppIcons() {
        List<Image> icons = new ArrayList<>();
        for (int size : new int[] { 16, 32, 48, 64, 128, 256 }) {
            java.net.URL url = getClass().getClassLoader().getResource("icons/icon_" + size + ".png");
            if (url != null) {
                icons.add(new ImageIcon(url).getImage());
            }
        }
        if (!icons.isEmpty()) {
            setIconImages(icons);
        }
    }

    public ApplicationConfig getApplicationConfig() {
        return ctx.config;
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> INSTANCE.setVisible(true));
    }
}
