package me.kitakeyos.j2me.presentation.tools;

import me.kitakeyos.j2me.presentation.common.component.Icons;
import me.kitakeyos.j2me.application.AppContext;
import me.kitakeyos.j2me.application.emulator.LaunchService;
import me.kitakeyos.j2me.domain.emulator.model.EmulatorInstance;
import me.kitakeyos.j2me.domain.injection.model.ExecutionHandle;
import me.kitakeyos.j2me.domain.injection.model.InjectionLogger;
import me.kitakeyos.j2me.domain.plugin.model.EntryRef;
import me.kitakeyos.j2me.presentation.common.component.Theme;
import me.kitakeyos.j2me.presentation.common.i18n.Messages;

import javax.swing.*;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;

/**
 * Run plugin entries and scripts on an instance, and read their logs.
 */
public class DevPanel extends JPanel implements LaunchService.Listener {

    private static final int MAX_LOG_LINES = 5000;
    private static final int MAX_HISTORY = 20;

    private final AppContext ctx;
    private final JComboBox<EmulatorInstance> target = new JComboBox<>();
    private final JComboBox<EntryRef> entries = new JComboBox<>();
    private final JButton runEntry = Icons.on(new JButton(Messages.get("dev.runEntry")), Icons.play(Theme.OK));
    private final DefaultListModel<Execution> running = new DefaultListModel<>();
    private final JList<Execution> runningList = new JList<>(running);
    private final JComboBox<Object> logFilter = new JComboBox<>();
    private final JTextArea log = new JTextArea();
    private final List<LogLine> lines = new ArrayList<>();
    private final JTextArea editor = new JTextArea(8, 40);
    private final JComboBox<String> history = new JComboBox<>();

    public DevPanel(AppContext ctx) {
        super(new BorderLayout(6, 6));
        this.ctx = ctx;
        setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));

        ListCellRenderer<Object> instanceRenderer = instanceRenderer();
        target.setRenderer(instanceRenderer);
        target.addActionListener(e -> refreshEntries());
        runEntry.addActionListener(e -> {
            EmulatorInstance i = (EmulatorInstance) target.getSelectedItem();
            EntryRef entry = (EntryRef) entries.getSelectedItem();
            if (i != null && entry != null) {
                run(i, entry);
            }
        });

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        top.add(new JLabel(Messages.get("dev.target")));
        top.add(target);
        top.add(new JLabel(Messages.get("dev.entry")));
        top.add(entries);
        top.add(runEntry);

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, scriptConsole(), logArea());
        split.setResizeWeight(0.5);
        split.setBorder(null);

        add(top, BorderLayout.NORTH);
        add(split, BorderLayout.CENTER);

        ctx.launcher.addListener(this);
        ctx.plugins.addListener(() -> SwingUtilities.invokeLater(this::refreshEntries));
        refreshTargets();
    }

    // ===== Layout =====

    private JComponent scriptConsole() {
        JPanel panel = new JPanel(new BorderLayout(4, 4));
        panel.setBorder(BorderFactory.createTitledBorder(Messages.get("dev.console")));
        if (!ctx.scripts.isAvailable()) {
            JLabel note = new JLabel("<html>" + Messages.get("dev.console.noJdk") + "</html>");
            note.setForeground(Theme.muted());
            panel.add(note, BorderLayout.NORTH);
            return panel;
        }
        editor.setFont(new Font(Font.MONOSPACED, Font.PLAIN, editor.getFont().getSize()));
        editor.setTabSize(4);
        editor.setText("// " + Messages.get("dev.console.example") + "\nreturn fields(\"GameCanvas\");");
        JButton run = Icons.on(new JButton(Messages.get("dev.console.run")), Icons.play(Theme.OK));
        run.setToolTipText(Messages.get("dev.console.run.tooltip"));
        run.addActionListener(e -> runScript());
        editor.getInputMap().put(KeyStroke.getKeyStroke("control ENTER"), "run");
        editor.getActionMap().put("run", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                runScript();
            }
        });
        history.setPrototypeDisplayValue("xxxxxxxxxxxxxxxxxxxxxxxxxxxxxx");
        history.addActionListener(e -> {
            if (history.getSelectedIndex() > 0) {
                editor.setText((String) history.getSelectedItem());
            }
        });
        history.addItem(Messages.get("dev.console.history"));

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        buttons.add(run);
        buttons.add(history);
        JLabel help = new JLabel(Messages.get("dev.console.help"));
        help.setForeground(Theme.muted());

        panel.add(new JScrollPane(editor), BorderLayout.CENTER);
        JPanel south = new JPanel(new BorderLayout());
        south.add(buttons, BorderLayout.NORTH);
        south.add(help, BorderLayout.SOUTH);
        panel.add(south, BorderLayout.SOUTH);
        return panel;
    }

    private JComponent logArea() {
        log.setEditable(false);
        log.setFont(new Font(Font.MONOSPACED, Font.PLAIN, log.getFont().getSize()));
        logFilter.setRenderer(instanceRenderer());
        logFilter.addActionListener(e -> renderLog());
        JButton clear = new JButton(Messages.get("common.clear"));
        clear.addActionListener(e -> {
            lines.clear();
            renderLog();
        });
        JButton stop = Icons.on(new JButton(Messages.get("dev.stop")), Icons.stop(Theme.ERROR));
        stop.addActionListener(e -> {
            for (Execution x : runningList.getSelectedValuesList()) {
                x.handle.stop();
            }
        });
        runningList.setVisibleRowCount(3);

        JPanel head = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        head.add(new JLabel(Messages.get("dev.log.show")));
        head.add(logFilter);
        head.add(clear);

        JPanel runningPanel = new JPanel(new BorderLayout(4, 0));
        runningPanel.add(new JLabel(Messages.get("dev.running")), BorderLayout.WEST);
        runningPanel.add(new JScrollPane(runningList), BorderLayout.CENTER);
        runningPanel.add(stop, BorderLayout.EAST);

        JPanel panel = new JPanel(new BorderLayout(4, 4));
        panel.setBorder(BorderFactory.createTitledBorder(Messages.get("dev.log")));
        panel.add(head, BorderLayout.NORTH);
        panel.add(new JScrollPane(log), BorderLayout.CENTER);
        panel.add(runningPanel, BorderLayout.SOUTH);
        return panel;
    }

    // ===== Running =====

    /** Run a plugin entry; also used by the instance cards. */
    public void run(EmulatorInstance instance, EntryRef entry) {
        String label = instance.getDisplayName() + " ▸ " + entry.simpleName();
        start(instance, label, (logger, onDone) -> ctx.plugins.runEntry(instance, entry, logger, onDone));
    }

    private void runScript() {
        EmulatorInstance instance = (EmulatorInstance) target.getSelectedItem();
        String source = editor.getText();
        if (instance == null || source.trim().isEmpty()) {
            return;
        }
        remember(source);
        start(instance, instance.getDisplayName() + " ▸ " + Messages.get("dev.script"),
                (logger, onDone) -> ctx.scripts.start(instance, source, logger, onDone));
    }

    private interface Starter {
        ExecutionHandle start(InjectionLogger logger, Runnable onDone) throws Exception;
    }

    private void start(EmulatorInstance instance, String label, Starter starter) {
        int id = instance.getInstanceId();
        InjectionLogger logger = new InjectionLogger(entry -> SwingUtilities.invokeLater(
                () -> append(instance, entry.toString())));
        Execution[] self = new Execution[1];
        append(instance, "▶ " + label);
        try {
            ExecutionHandle handle = starter.start(logger, () -> SwingUtilities.invokeLater(() -> {
                append(instance, "■ " + label);
                if (self[0] != null) {
                    running.removeElement(self[0]);
                }
            }));
            self[0] = new Execution(label, handle);
            if (handle.isRunning()) {
                running.addElement(self[0]);
            }
        } catch (Exception e) {
            append(instance, "[ERROR] " + e.getMessage());
        }
        selectLogOf(id);
    }

    private void remember(String source) {
        for (int i = 1; i < history.getItemCount(); i++) {
            if (source.equals(history.getItemAt(i))) {
                history.removeItemAt(i);
                break;
            }
        }
        history.insertItemAt(source, 1);
        if (history.getItemCount() > MAX_HISTORY + 1) {
            history.removeItemAt(history.getItemCount() - 1);
        }
        history.setSelectedIndex(0);
    }

    // ===== Log =====

    private void append(EmulatorInstance instance, String text) {
        lines.add(new LogLine(instance, text));
        if (lines.size() > MAX_LOG_LINES) {
            lines.subList(0, lines.size() - MAX_LOG_LINES).clear();
            renderLog();
            return;
        }
        if (matches(instance)) {
            log.append(prefix(instance) + text + "\n");
            log.setCaretPosition(log.getDocument().getLength());
        }
    }

    private void renderLog() {
        StringBuilder sb = new StringBuilder();
        for (LogLine l : lines) {
            if (matches(l.instance)) {
                sb.append(prefix(l.instance)).append(l.text).append('\n');
            }
        }
        log.setText(sb.toString());
    }

    private boolean matches(EmulatorInstance instance) {
        Object f = logFilter.getSelectedItem();
        return !(f instanceof EmulatorInstance) || f == instance;
    }

    private String prefix(EmulatorInstance instance) {
        return logFilter.getSelectedItem() instanceof EmulatorInstance ? "" : "[" + instance.getDisplayName() + "] ";
    }

    private void selectLogOf(int instanceId) {
        Object f = logFilter.getSelectedItem();
        if (f instanceof EmulatorInstance && ((EmulatorInstance) f).getInstanceId() != instanceId) {
            logFilter.setSelectedIndex(0);
        }
    }

    // ===== Targets =====

    @Override
    public void onStarted(EmulatorInstance instance) {
        refreshTargets();
    }

    @Override
    public void onStopped(EmulatorInstance instance) {
        refreshTargets();
    }

    private void refreshTargets() {
        Object selected = target.getSelectedItem();
        Object filter = logFilter.getSelectedItem();
        target.removeAllItems();
        logFilter.removeAllItems();
        logFilter.addItem(Messages.get("dev.log.all"));
        for (EmulatorInstance i : ctx.instances.getRunningInstances()) {
            target.addItem(i);
            logFilter.addItem(i);
        }
        if (selected != null) {
            target.setSelectedItem(selected);
        }
        if (filter instanceof EmulatorInstance) {
            logFilter.setSelectedItem(filter);
        }
        refreshEntries();
    }

    private void refreshEntries() {
        entries.removeAllItems();
        EmulatorInstance i = (EmulatorInstance) target.getSelectedItem();
        if (i != null) {
            for (EntryRef e : ctx.plugins.entriesFor(i)) {
                entries.addItem(e);
            }
        }
        runEntry.setEnabled(entries.getItemCount() > 0);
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

    private static final class LogLine {
        final EmulatorInstance instance;
        final String text;

        LogLine(EmulatorInstance instance, String text) {
            this.instance = instance;
            this.text = text;
        }
    }

    private static final class Execution {
        final String label;
        final ExecutionHandle handle;

        Execution(String label, ExecutionHandle handle) {
            this.label = label;
            this.handle = handle;
        }

        @Override
        public String toString() {
            return label;
        }
    }
}
