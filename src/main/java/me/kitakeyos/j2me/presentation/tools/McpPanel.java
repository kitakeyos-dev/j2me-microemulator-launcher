package me.kitakeyos.j2me.presentation.tools;

import me.kitakeyos.j2me.application.AppContext;
import me.kitakeyos.j2me.presentation.common.component.Theme;
import me.kitakeyos.j2me.presentation.common.i18n.Messages;

import javax.swing.*;
import java.awt.*;
import java.text.SimpleDateFormat;
import java.util.Date;

/**
 * What AI clients do through the MCP server.
 */
public class McpPanel extends JPanel {

    private final AppContext ctx;
    private final JLabel status = new JLabel();
    private final JTextArea log = new JTextArea();

    public McpPanel(AppContext ctx, Runnable openSettings) {
        super(new BorderLayout(4, 4));
        this.ctx = ctx;
        setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));
        log.setEditable(false);
        log.setFont(new Font(Font.MONOSPACED, Font.PLAIN, log.getFont().getSize()));

        JButton clear = new JButton(Messages.get("common.clear"));
        clear.addActionListener(e -> log.setText(""));
        JButton settings = new JButton(Messages.get("mcp.settings"));
        settings.addActionListener(e -> openSettings.run());

        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        bar.add(status);
        bar.add(settings);
        bar.add(clear);
        add(bar, BorderLayout.NORTH);
        add(new JScrollPane(log), BorderLayout.CENTER);

        ctx.addMcpLogListener(line -> SwingUtilities.invokeLater(() -> {
            log.append("[" + new SimpleDateFormat("HH:mm:ss").format(new Date()) + "] " + line + "\n");
            log.setCaretPosition(log.getDocument().getLength());
        }));
        refreshStatus();
    }

    public void refreshStatus() {
        boolean running = ctx.isMcpRunning();
        status.setText(running ? Messages.get("mcp.running", ctx.mcpUrl()) : Messages.get("mcp.stopped"));
        status.setForeground(running ? Theme.OK : Theme.muted());
    }
}
