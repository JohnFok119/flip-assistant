package com.flipassistant.ui;

import com.flipassistant.local.NextUpEntry;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;

import javax.swing.*;
import java.awt.*;
import java.text.NumberFormat;
import java.util.List;
import java.util.Locale;

/**
 * "Next up": the next ranked BUY candidates after the current suggestion. Each row shows the profit and time
 * first, then the buy line, the horizon and the confidence (mockup: "Prayer potion(4)  45K in 12m /
 * Buy 1,800 for 7,120 · QUICK · 71%"). Swing thread only.
 */
public class NextUpPanel extends JPanel {

    private final JPanel rows = new JPanel();

    public NextUpPanel() {
        setLayout(new BorderLayout());
        setBackground(ColorScheme.DARK_GRAY_COLOR);

        JLabel heading = UIUtilities.label("NEXT UP", PanelStyle.MUTED, FontManager.getRunescapeFont());
        heading.setBorder(BorderFactory.createEmptyBorder(6, 8, 2, 8));
        add(heading, BorderLayout.NORTH);

        rows.setLayout(new BoxLayout(rows, BoxLayout.Y_AXIS));
        rows.setOpaque(false);
        add(rows, BorderLayout.CENTER);
        setEntries(List.of());
    }

    public void setEntries(List<NextUpEntry> entries) {
        rows.removeAll();
        if (entries.isEmpty()) {
            JLabel none = UIUtilities.label("No other flips worth showing right now", PanelStyle.MUTED, FontManager.getRunescapeFont());
            none.setBorder(BorderFactory.createEmptyBorder(4, 8, 6, 8));
            rows.add(none);
        }
        for (NextUpEntry entry : entries) {
            rows.add(row(entry));
        }
        rows.revalidate();
        rows.repaint();
    }

    private static JPanel row(NextUpEntry e) {
        JPanel row = new JPanel(new BorderLayout());
        row.setBackground(ColorScheme.DARK_GRAY_COLOR);
        row.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, ColorScheme.DARKER_GRAY_COLOR),
                BorderFactory.createEmptyBorder(4, 8, 4, 8)));

        JLabel name = UIUtilities.label(UIUtilities.truncateString(e.name, 20), Color.WHITE, FontManager.getRunescapeFont());

        JLabel profit = UIUtilities.label(UIUtilities.quantityToRSDecimalStack(e.expectedProfit, false), e.expectedProfit < 0 ? PanelStyle.RED : PanelStyle.GREEN, FontManager.getRunescapeBoldFont());
        JLabel time = UIUtilities.label("in " + durationText(e.cycleHours), PanelStyle.MUTED, FontManager.getRunescapeFont());
        JPanel profitAndTime = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        profitAndTime.setOpaque(false);
        profitAndTime.add(profit);
        profitAndTime.add(time);

        // two plain lines (HTML wrapping does not report its height reliably): the buy, then the horizon and confidence
        JLabel buy = UIUtilities.label(buyText(e), PanelStyle.MUTED, FontManager.getRunescapeFont());
        JLabel tags = UIUtilities.label(tagText(e), PanelStyle.MUTED, FontManager.getRunescapeFont());

        JPanel lines = new JPanel();
        lines.setOpaque(false);
        lines.setLayout(new BoxLayout(lines, BoxLayout.Y_AXIS));
        lines.add(name);
        lines.add(profitAndTime);
        lines.add(buy);
        lines.add(tags);
        for (java.awt.Component c : lines.getComponents()) {
            ((javax.swing.JComponent) c).setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        }
        row.add(lines, BorderLayout.CENTER);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
        return row;
    }

    /** "Buy 1,800 for 7,120". */
    static String buyText(NextUpEntry e) {
        return "Buy " + NumberFormat.getIntegerInstance(Locale.ENGLISH).format(e.quantity)
                + " for " + UIUtilities.quantityToRSDecimalStack(e.buyPrice, false);
    }

    /** "QUICK · 71%". */
    static String tagText(NextUpEntry e) {
        return PanelStyle.horizonLabel(e.horizon) + " · " + PanelStyle.confidencePercent(e.confidence);
    }

    /** "12m", "1h 5m", "2d" for a cycle time in hours (at least 1m). */
    static String durationText(double cycleHours) {
        int minutes = (int) Math.max(1, Math.round(cycleHours * 60.0));
        return UIUtilities.formatDurationMinutes(minutes);
    }
}
