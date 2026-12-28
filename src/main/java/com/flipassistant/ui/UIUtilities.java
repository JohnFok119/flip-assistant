package com.flipassistant.ui;

import com.flipassistant.config.FlipAssistantConfig;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.util.ImageUtil;
import net.runelite.client.util.QuantityFormatter;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.text.*;
import java.util.Locale;
import java.util.function.Supplier;

public class UIUtilities {

    public static final float BUTTON_HOVER_LUMINANCE = 0.65f;
    public static final Color OUTDATED_COLOR = new Color(250, 74, 75);
    public static final Color TOMATO = new Color(255,99,71);

    private static final NumberFormat PRECISE_DECIMAL_FORMATTER = new DecimalFormat(
            "#,###.###",
            DecimalFormatSymbols.getInstance(Locale.ENGLISH)
    );
    private static final NumberFormat DECIMAL_FORMATTER = new DecimalFormat(
            "#,###.#",
            DecimalFormatSymbols.getInstance(Locale.ENGLISH)
    );

    public static synchronized String quantityToRSDecimalStack(long quantity, boolean precise)
    {
        String sign = quantity >= 0 ? "" : "-";
        quantity = Math.abs(quantity);
        if (Long.toString(quantity).length() <= 4)
        {
            return sign + QuantityFormatter.formatNumber(quantity);
        }

        long power = (long) Math.log10(quantity);

        // Output thousandths for values above a million
        NumberFormat format = precise && power >= 6
                ? PRECISE_DECIMAL_FORMATTER
                : DECIMAL_FORMATTER;

        return sign+format.format(quantity / Math.pow(10, (Long.divideUnsigned(power, 3)) * 3))
                + new String[] {"", "K", "M", "B", "T"}[(int) (power / 3)];
    }

    public static Color getProfitColor(double profit, FlipAssistantConfig config) {
        if (profit > 0) {
            return config.profitAmountColor();
        } else if (profit < 0) {
            return config.lossAmountColor();
        } else {
            return Color.WHITE;
        }
    }

    public static String formatProfit(long profit) {
        return quantityToRSDecimalStack(profit, true) + " gp";
    }

    public static String formatProfitWithoutGp(long profit) {
        return quantityToRSDecimalStack(profit, true);
    }

    public static String formatSuggestionDuration(double durationSeconds) {
        int totalMinutes = (int) Math.round(durationSeconds / 60.0);
        totalMinutes = Math.round(totalMinutes / 5.0f) * 5;
        totalMinutes = Math.max(totalMinutes, 5);

        String formatted = formatDurationMinutes(totalMinutes);
        if (!formatted.contains("h") && !formatted.contains("d")) {
            return formatted.replace("m", "min");
        }
        return formatted;
    }

    public static String formatDurationMinutes(int minutes) {
        int safeMinutes = Math.max(0, minutes);
        int days = safeMinutes / (24 * 60);
        int hours = (safeMinutes % (24 * 60)) / 60;
        int remainingMinutes = safeMinutes % 60;

        if (days > 0) {
            return hours == 0 ? days + "d" : days + "d " + hours + "h";
        }
        if (hours > 0) {
            return hours + "h " + remainingMinutes + "m";
        }
        return Math.max(1, remainingMinutes) + "m";
    }

    public static String truncateString(String string, int length) {
        if (string.length() > length) {
            return string.substring(0, length) + "...";
        }
        return string;
    }

    public static JLabel buildButton(BufferedImage icon, String tooltip, Runnable onClick) {
        JLabel label = new JLabel();
        label.setToolTipText(tooltip);
        label.setHorizontalAlignment(JLabel.CENTER);
        ImageIcon iconOff = new ImageIcon(icon);
        ImageIcon iconOn = new ImageIcon(ImageUtil.luminanceScale(icon, BUTTON_HOVER_LUMINANCE));
        label.addMouseListener(new MouseAdapter() {
            private boolean armed;

            // AWT only sends mouseClicked when press and release land on the same pixel, and the card repaints
            // every tick: arm on press and fire on release (a few pixels of drift allowed) instead
            @Override
            public void mousePressed(MouseEvent e) {
                armed = SwingUtilities.isLeftMouseButton(e);
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                boolean fire = armed && releasedOnButton(label, e);
                armed = false;
                if (fire) {
                    try {
                        onClick.run();
                    } catch (Exception error) {}
                }
            }

            @Override
            public void mouseEntered(MouseEvent e) {
                boolean on = label.isEnabled();
                label.setCursor(on ? new Cursor(Cursor.HAND_CURSOR) : Cursor.getDefaultCursor());
                label.setIcon(on ? iconOn : iconOff);
            }

            @Override
            public void mouseExited(MouseEvent e) {
                label.setIcon(iconOff);
            }
        });
        label.setIcon(iconOff);
        return label;
    }

    /** Pixels a release may drift outside the button and still count as a click. */
    static final int CLICK_SLOP_PX = 8;

    static boolean releasedOnButton(Component c, MouseEvent e) {
        return e.getX() >= -CLICK_SLOP_PX && e.getY() >= -CLICK_SLOP_PX
                && e.getX() < c.getWidth() + CLICK_SLOP_PX && e.getY() < c.getHeight() + CLICK_SLOP_PX;
    }

    public static JLabel gearButton(String tooltip, Runnable onClick) {
        BufferedImage icon = ImageUtil.resizeImage(ImageUtil.loadImageResource(UIUtilities.class, "/preferences-icon.png"), 20, 20);
        return buildButton(ImageUtil.recolorImage(icon, ColorScheme.LIGHT_GRAY_COLOR), tooltip, onClick);
    }

    public static void addHoverIcons(AbstractButton button, Supplier<Icon> normal, Supplier<Icon> hover) {
        button.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseEntered(MouseEvent e) {
                button.setIcon(hover.get());
            }

            @Override
            public void mouseExited(MouseEvent e) {
                button.setIcon(normal.get());
            }
        });
    }

    /**
     * Returns true when the caller may proceed on the current (EDT) thread. Otherwise the task has
     * been scheduled via invokeLater and the caller must return immediately.
     */
    public static boolean ensureEdt(Runnable task) {
        if (SwingUtilities.isEventDispatchThread()) {
            return true;
        }
        SwingUtilities.invokeLater(task);
        return false;
    }

    public static String colorHex(Color color) {
        return String.format("#%06X", (0xFFFFFF & color.getRGB()));
    }

    public static JPanel darkPanel(LayoutManager layout, Color background) {
        JPanel panel = new JPanel(layout);
        panel.setBackground(background);
        return panel;
    }

    public static JPanel transparentPanel(LayoutManager layout) {
        JPanel panel = new JPanel(layout);
        panel.setOpaque(false);
        return panel;
    }

    public static JLabel label(String text, Color color, Font font) {
        JLabel label = new JLabel(text);
        label.setForeground(color);
        label.setFont(font);
        return label;
    }

    public static JPanel verticalPanel(Color background) {
        JPanel panel = new JPanel();
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        panel.setBackground(background);
        return panel;
    }

    public static void setFixedSize(JComponent component, int width, int height) {
        Dimension size = new Dimension(width, height);
        component.setPreferredSize(size);
        component.setMaximumSize(size);
    }

    public static void addVerticalGap(JPanel panel, int height) {
        panel.add(Box.createRigidArea(new Dimension(0, height)));
    }

    public static void addHorizontalGap(JPanel panel, int width) {
        panel.add(Box.createRigidArea(new Dimension(width, 0)));
    }

    public static JPanel formRow(String label, Component control) {
        JPanel panel = transparentPanel(new BorderLayout());
        panel.add(new JLabel(label), BorderLayout.LINE_START);
        panel.add(control, BorderLayout.LINE_END);
        return panel;
    }

    /** A form row whose label, control and row all show the same tooltip. */
    public static JPanel formRow(String label, Component control, String tooltip) {
        JPanel panel = transparentPanel(new BorderLayout());
        JLabel labelComponent = new JLabel(label);
        labelComponent.setToolTipText(tooltip);
        panel.add(labelComponent, BorderLayout.LINE_START);
        panel.add(control, BorderLayout.LINE_END);
        if (control instanceof JComponent) {
            ((JComponent) control).setToolTipText(tooltip);
        }
        return panel;
    }
}
