package me.kitakeyos.j2me.presentation.common.component;

import javax.swing.UIManager;
import java.awt.Color;

/**
 * The few colors the UI sets itself; everything else comes from the look and feel.
 */
public final class Theme {

    public static final Color OK = new Color(0x2E7D32);
    public static final Color WARN = new Color(0xB26A00);
    public static final Color ERROR = new Color(0xC62828);
    public static final Color ACCENT = new Color(0x1565C0);
    public static final Color ON_ACCENT = Color.WHITE;

    private Theme() {
    }

    /** Secondary text. */
    public static Color muted() {
        Color c = UIManager.getColor("Label.disabledForeground");
        return c != null ? c : Color.GRAY;
    }

    public static Color text() {
        Color c = UIManager.getColor("Label.foreground");
        return c != null ? c : Color.BLACK;
    }

    public static Color border() {
        Color c = UIManager.getColor("Separator.foreground");
        return c != null ? c : Color.LIGHT_GRAY;
    }
}
