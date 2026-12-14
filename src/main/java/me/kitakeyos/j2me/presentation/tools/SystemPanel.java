package me.kitakeyos.j2me.presentation.tools;

import me.kitakeyos.j2me.domain.monitoring.SystemMetrics;
import me.kitakeyos.j2me.presentation.common.component.Theme;
import me.kitakeyos.j2me.presentation.common.i18n.Messages;

import javax.swing.*;
import java.awt.*;

/**
 * Memory, CPU and threads of the launcher process. Updates only while shown.
 */
public class SystemPanel extends JPanel {

    private final SystemMetrics metrics;
    private final JLabel heap = new JLabel();
    private final JProgressBar heapBar = new JProgressBar(0, 100);
    private final JLabel nonHeap = new JLabel();
    private final JLabel cpu = new JLabel();
    private final JProgressBar cpuBar = new JProgressBar(0, 100);
    private final JLabel threads = new JLabel();
    private final JLabel physical = new JLabel();

    public SystemPanel(SystemMetrics metrics) {
        super(new FlowLayout(FlowLayout.LEFT));
        this.metrics = metrics;
        heapBar.setStringPainted(true);
        cpuBar.setStringPainted(true);

        JPanel grid = new JPanel(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(3, 6, 3, 6);
        c.anchor = GridBagConstraints.WEST;
        c.fill = GridBagConstraints.HORIZONTAL;
        row(grid, c, Messages.get("sys.heap"), heap, heapBar);
        row(grid, c, Messages.get("sys.nonHeap"), nonHeap, null);
        row(grid, c, Messages.get("sys.cpu"), cpu, cpuBar);
        row(grid, c, Messages.get("sys.threads"), threads, null);
        row(grid, c, Messages.get("sys.physical"), physical, null);
        JButton gc = new JButton(Messages.get("sys.gc"));
        gc.setToolTipText(Messages.get("sys.gc.tooltip"));
        gc.addActionListener(e -> {
            System.gc();
            update();
        });
        c.gridy++;
        c.gridx = 1;
        grid.add(gc, c);
        add(grid);

        Timer timer = new Timer(1000, e -> {
            if (isShowing()) {
                update();
            }
        });
        timer.setInitialDelay(0);
        timer.start();
    }

    private static void row(JPanel grid, GridBagConstraints c, String label, JLabel value, JProgressBar bar) {
        c.gridy++;
        c.gridx = 0;
        JLabel l = new JLabel(label);
        l.setFont(l.getFont().deriveFont(Font.BOLD));
        grid.add(l, c);
        c.gridx = 1;
        grid.add(value, c);
        if (bar != null) {
            c.gridx = 2;
            grid.add(bar, c);
        }
    }

    private void update() {
        long used = metrics.getUsedHeapMemory();
        long max = metrics.getMaxHeapMemory();
        heap.setText(String.format("%d / %d MB", used >> 20, max >> 20));
        setBar(heapBar, max > 0 ? (int) (used * 100 / max) : 0);
        nonHeap.setText((metrics.getUsedNonHeapMemory() >> 20) + " MB");

        double load = metrics.getProcessCpuLoad();
        if (load >= 0) {
            cpu.setText(String.format("%.1f%%", load));
            setBar(cpuBar, (int) load);
        } else {
            cpu.setText(Messages.get("common.na"));
            setBar(cpuBar, 0);
        }
        threads.setText(String.valueOf(metrics.getThreadCount()));
        long total = metrics.getTotalPhysicalMemory();
        physical.setText(total > 0
                ? String.format("%.1f / %.1f GB", (total - metrics.getFreePhysicalMemory()) / 1073741824.0,
                        total / 1073741824.0)
                : Messages.get("common.na"));
    }

    private static void setBar(JProgressBar bar, int percent) {
        bar.setValue(percent);
        bar.setString(percent + "%");
        bar.setForeground(percent > 80 ? Theme.ERROR : Theme.OK);
    }
}
