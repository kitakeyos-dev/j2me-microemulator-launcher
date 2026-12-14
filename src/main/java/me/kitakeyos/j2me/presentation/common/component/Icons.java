package me.kitakeyos.j2me.presentation.common.component;

import javax.swing.Icon;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;

/**
 * Small icons drawn with Java2D, so they look the same on every OS and font
 * (Unicode symbols such as ▶ or ⚙ depend on the font and may show as boxes or colour emoji).
 */
public final class Icons {

    public static final int SIZE = 14;

    private Icons() {
    }

    public static Icon play(Color color) {
        return new Painted(color) {
            @Override
            void paint(Graphics2D g) {
                Path2D p = new Path2D.Float();
                p.moveTo(4, 2.5);
                p.lineTo(11.5, 7);
                p.lineTo(4, 11.5);
                p.closePath();
                g.fill(p);
            }
        };
    }

    public static Icon stop(Color color) {
        return new Painted(color) {
            @Override
            void paint(Graphics2D g) {
                g.fill(new RoundRectangle2D.Float(3.5f, 3.5f, 7, 7, 2, 2));
            }
        };
    }

    /** Three dots: "more actions". */
    public static Icon more(Color color) {
        return new Painted(color) {
            @Override
            void paint(Graphics2D g) {
                for (int i = 0; i < 3; i++) {
                    g.fill(new Ellipse2D.Float(1.5f + i * 4, 5.5f, 3, 3));
                }
            }
        };
    }

    /** Two opposite arrows: input sync. */
    public static Icon sync(Color color) {
        return new Painted(color) {
            @Override
            void paint(Graphics2D g) {
                g.setStroke(new BasicStroke(1.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.draw(new Line2D.Float(2, 5, 11.5f, 5));
                g.draw(polyline(9, 2.5f, 11.5f, 5, 9, 7.5f));
                g.draw(new Line2D.Float(12, 9.5f, 2.5f, 9.5f));
                g.draw(polyline(5, 7, 2.5f, 9.5f, 5, 12));
            }
        };
    }

    /** A circular arrow: retry / restart. */
    public static Icon retry(Color color) {
        return new Painted(color) {
            @Override
            void paint(Graphics2D g) {
                g.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.draw(new Arc2D.Float(2.5f, 2.5f, 9, 9, 60, 280, Arc2D.OPEN));
                Path2D head = new Path2D.Float();
                head.moveTo(8.2, 0.8);
                head.lineTo(12.2, 3.2);
                head.lineTo(8.2, 5.6);
                head.closePath();
                g.fill(head);
            }
        };
    }

    /** A gear: settings. */
    public static Icon gear(Color color) {
        return new Painted(color) {
            @Override
            void paint(Graphics2D g) {
                g.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER));
                for (int i = 0; i < 8; i++) {
                    double a = Math.PI / 4 * i;
                    g.draw(new Line2D.Double(7 + Math.cos(a) * 4, 7 + Math.sin(a) * 4,
                            7 + Math.cos(a) * 6.2, 7 + Math.sin(a) * 6.2));
                }
                g.setStroke(new BasicStroke(1.8f));
                g.draw(new Ellipse2D.Float(3.6f, 3.6f, 6.8f, 6.8f));
            }
        };
    }

    public static Icon arrowUp(Color color) {
        return triangle(color, 2.5f, 10, 7, 3.5f, 11.5f, 10);
    }

    public static Icon arrowDown(Color color) {
        return triangle(color, 2.5f, 4, 7, 10.5f, 11.5f, 4);
    }

    /** Small downward chevron for buttons that open a popup. */
    public static Icon dropDown(Color color) {
        return triangle(color, 4, 5.5f, 7, 9, 10, 5.5f);
    }

    public static Icon check(Color color) {
        return new Painted(color) {
            @Override
            void paint(Graphics2D g) {
                g.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.draw(polyline(2.5f, 7.5f, 5.5f, 10.5f, 11.5f, 3.5f));
            }
        };
    }

    public static Icon cross(Color color) {
        return new Painted(color) {
            @Override
            void paint(Graphics2D g) {
                g.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.draw(new Line2D.Float(3.5f, 3.5f, 10.5f, 10.5f));
                g.draw(new Line2D.Float(10.5f, 3.5f, 3.5f, 10.5f));
            }
        };
    }

    public static Icon dot(Color color) {
        return new Painted(color) {
            @Override
            void paint(Graphics2D g) {
                g.fill(new Ellipse2D.Float(4, 4, 6, 6));
            }
        };
    }

    public static Icon warning(Color color) {
        return new Painted(color) {
            @Override
            void paint(Graphics2D g) {
                Path2D p = new Path2D.Float();
                p.moveTo(7, 1.5);
                p.lineTo(13, 12.5);
                p.lineTo(1, 12.5);
                p.closePath();
                g.fill(p);
                g.setColor(Color.WHITE);
                g.fill(new RoundRectangle2D.Float(6.3f, 5, 1.4f, 4.2f, 1, 1));
                g.fill(new Ellipse2D.Float(6.25f, 10, 1.5f, 1.5f));
            }
        };
    }

    private static Icon triangle(Color color, float x1, float y1, float x2, float y2, float x3, float y3) {
        return new Painted(color) {
            @Override
            void paint(Graphics2D g) {
                Path2D p = new Path2D.Float();
                p.moveTo(x1, y1);
                p.lineTo(x2, y2);
                p.lineTo(x3, y3);
                p.closePath();
                g.fill(p);
            }
        };
    }

    private static Path2D polyline(float... xy) {
        Path2D p = new Path2D.Float();
        p.moveTo(xy[0], xy[1]);
        for (int i = 2; i < xy.length; i += 2) {
            p.lineTo(xy[i], xy[i + 1]);
        }
        return p;
    }

    /** A person: head and shoulders. */
    public static Icon profile(Color color) {
        return new Painted(color) {
            @Override
            void paint(Graphics2D g) {
                g.fill(new Ellipse2D.Float(4.5f, 1.5f, 5, 5));
                Path2D body = new Path2D.Float();
                body.moveTo(2, 13);
                body.curveTo(2, 8, 12, 8, 12, 13);
                body.closePath();
                g.fill(body);
            }
        };
    }

    /** A puzzle-ish block for plugins. */
    public static Icon plugin(Color color) {
        return new Painted(color) {
            @Override
            void paint(Graphics2D g) {
                g.setStroke(new BasicStroke(1.4f));
                g.draw(new RoundRectangle2D.Float(2.5f, 4.5f, 9, 7, 2, 2));
                g.fill(new RoundRectangle2D.Float(4.5f, 1.5f, 2, 3, 1, 1));
                g.fill(new RoundRectangle2D.Float(7.5f, 1.5f, 2, 3, 1, 1));
            }
        };
    }

    /**
     * Put an icon on a button, with a grey copy for the disabled state
     * (Swing only greys out {@code ImageIcon}s by itself).
     */
    public static <B extends javax.swing.AbstractButton> B on(B button, Icon icon) {
        button.setIcon(icon);
        if (icon instanceof Painted) {
            Painted p = (Painted) icon;
            button.setDisabledIcon(new Painted(Theme.muted()) {
                @Override
                void paint(Graphics2D g) {
                    p.paint(g);
                }
            });
        }
        return button;
    }

    private abstract static class Painted implements Icon {
        private final Color color;

        Painted(Color color) {
            this.color = color;
        }

        abstract void paint(Graphics2D g);

        @Override
        public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.translate(x, y);
            g2.setColor(color);
            paint(g2);
            g2.dispose();
        }

        @Override
        public int getIconWidth() {
            return SIZE;
        }

        @Override
        public int getIconHeight() {
            return SIZE;
        }
    }
}
