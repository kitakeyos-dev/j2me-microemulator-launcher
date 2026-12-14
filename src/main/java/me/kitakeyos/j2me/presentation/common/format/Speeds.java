package me.kitakeyos.j2me.presentation.common.format;

import javax.swing.JComboBox;

/**
 * The speed multipliers offered in the UI.
 */
public final class Speeds {

    public static final Double[] VALUES = { 0.5, 1.0, 2.0, 3.0, 5.0, 10.0, 20.0 };

    private Speeds() {
    }

    public static String label(double speed) {
        return (speed == Math.rint(speed) ? String.valueOf((long) speed) : String.valueOf(speed)) + "x";
    }

    /** A combo of {@link #VALUES} showing "2x", with {@code selected} (or 1x) chosen. */
    public static JComboBox<Double> combo(double selected) {
        JComboBox<Double> combo = new JComboBox<>(VALUES);
        combo.setRenderer(new javax.swing.DefaultListCellRenderer() {
            @Override
            public java.awt.Component getListCellRendererComponent(javax.swing.JList<?> list, Object value,
                    int index, boolean isSelected, boolean cellHasFocus) {
                return super.getListCellRendererComponent(list, value instanceof Double ? label((Double) value)
                        : value, index, isSelected, cellHasFocus);
            }
        });
        combo.setSelectedItem(1.0);
        for (Double v : VALUES) {
            if (Math.abs(v - selected) < 0.01) {
                combo.setSelectedItem(v);
            }
        }
        return combo;
    }
}
