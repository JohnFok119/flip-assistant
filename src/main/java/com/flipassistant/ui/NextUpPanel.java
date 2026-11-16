package com.flipassistant.ui;

import com.flipassistant.local.NextUpEntry;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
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

        JLabel heading = new JLabel("NEXT UP");
        heading.setForeground(PanelStyle.MUTED);
        heading.setFont(FontManager.getRunescapeFont());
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
            JLabel none = new JLabel("No other flips worth showing right now");
            none.setForeground(PanelStyle.MUTED);
            none.setFont(FontManager.getRunescapeFont());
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

        JLabel name = new JLabel(UIUtilities.truncateString(e.name, 20));
        name.setForeground(Color.WHITE);
        name.setFont(FontManager.getRunescapeFont());

        JLabel profit = new JLabel(UIUtilities.quantityToRSDecimalStack(e.expectedProfit, false));
        profit.setForeground(e.expectedProfit < 0 ? PanelStyle.RED : PanelStyle.GREEN);
        profit.setFont(FontManager.getRunescapeBoldFont());
        JLabel time = new JLabel("in " + durationText(e.cycleHours));
        time.setForeground(PanelStyle.MUTED);
        time.setFont(FontManager.getRunescapeFont());
        JPanel profitAndTime = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        profitAndTime.setOpaque(false);
        profitAndTime.add(profit);
        profitAndTime.add(time);

        // two plain lines (HTML wrapping does not report its height reliably): the buy, then the horizon and confidence
        JLabel buy = new JLabel(buyText(e));
        buy.setForeground(PanelStyle.MUTED);
        buy.setFont(FontManager.getRunescapeFont());
        JLabel tags = new JLabel(tagText(e));
        tags.setForeground(PanelStyle.MUTED);
        tags.setFont(FontManager.getRunescapeFont());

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

    /** "Buy 1,800 for 7,120 · QUICK · 71%". */
    static String detailText(NextUpEntry e) {
        return buyText(e) + " · " + tagText(e);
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
