package com.flipassistant.ui;

import com.flipassistant.config.FlipAssistantConfig;
import com.flipassistant.log.HorizonSplit;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;

/**
 * The Profit log's split box (mockup): profit by Quick / Swing / Long / Manual, then the 227K/hr benchmark line
 * against the hourly profit. Swing thread only.
 */
public class ProfitSplitPanel extends JPanel {

    private static final int ROW_HEIGHT = 18;

    private final FlipAssistantConfig config;
    private final JLabel[] values = new JLabel[HorizonSplit.Bucket.values().length];
    private final JLabel benchmarkValue = new JLabel();

    private HorizonSplit.Result result = HorizonSplit.Result.empty();
    /** Session length in hours, or 0 when the interval is not the session (then there is no hourly profit). */
    private double sessionHours;
    private long hourlyProfit;

    public ProfitSplitPanel(FlipAssistantConfig config) {
        this.config = config;
        setLayout(new javax.swing.BoxLayout(this, javax.swing.BoxLayout.Y_AXIS));
        setBackground(ColorScheme.DARKER_GRAY_COLOR);
        setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, ColorScheme.DARK_GRAY_COLOR),
                BorderFactory.createEmptyBorder(2, 7, 5, 7)));

        for (HorizonSplit.Bucket b : HorizonSplit.Bucket.values()) {
            JLabel value = new JLabel();
            values[b.ordinal()] = value;
            add(row(labelOf(b), colorOf(b), value));
        }
        add(row("227K/hr benchmark", PanelStyle.MUTED, benchmarkValue));
        render();
    }

    /** New split of the flips on screen. */
    public void setResult(HorizonSplit.Result newResult) {
        result = newResult;
        render();
    }

    /** The session's length and hourly profit; sessionHours of 0 or less means the interval is not the session. */
    public void setHourly(double sessionHours, long hourlyProfit) {
        this.sessionHours = sessionHours;
        this.hourlyProfit = hourlyProfit;
        render();
    }

    private void render() {
        for (HorizonSplit.Bucket b : HorizonSplit.Bucket.values()) {
            JLabel value = values[b.ordinal()];
            HorizonSplit.Entry e = result.get(b);
            if (e.flips == 0) {
                value.setText("none yet");
                value.setForeground(PanelStyle.MUTED);
                continue;
            }
            String profit = (e.profit > 0 ? "+" : "") + UIUtilities.formatProfitWithoutGp(e.profit);
            String extra = sessionHours > 0
                    ? UIUtilities.formatProfitWithoutGp((long) (e.profit / sessionHours)) + "/hr"
                    : e.flips + (e.flips == 1 ? " flip" : " flips");
            value.setText(profit + " · " + extra);
            value.setForeground(UIUtilities.getProfitColor(e.profit, config));
        }
        if (sessionHours > 0) {
            benchmarkValue.setText(HorizonSplit.benchmarkText(hourlyProfit));
            benchmarkValue.setForeground(UIUtilities.getProfitColor(hourlyProfit - HorizonSplit.BENCHMARK_GP_PER_HOUR, config));
        } else {
            benchmarkValue.setText("Session only");
            benchmarkValue.setForeground(PanelStyle.MUTED);
        }
    }

    private static String labelOf(HorizonSplit.Bucket b) {
        switch (b) {
            case QUICK:
                return "Quick";
            case SWING:
                return "Swing";
            case LONG:
                return "Long";
            default:
                return "Manual";
        }
    }

    private static Color colorOf(HorizonSplit.Bucket b) {
        switch (b) {
            case QUICK:
                return PanelStyle.ORANGE;
            case SWING:
                return PanelStyle.BLUE;
            case LONG:
                return PanelStyle.PURPLE;
            default:
                return PanelStyle.TEXT;
        }
    }

    private static JPanel row(String key, Color keyColor, JLabel value) {
        JPanel row = new JPanel(new BorderLayout());
        row.setBackground(ColorScheme.DARKER_GRAY_COLOR);
        row.setBorder(BorderFactory.createEmptyBorder(3, 2, 3, 2));
        JLabel keyLabel = new JLabel(key);
        keyLabel.setFont(FontManager.getRunescapeSmallFont());
        keyLabel.setForeground(keyColor);
        value.setFont(FontManager.getRunescapeSmallFont());
        row.add(keyLabel, BorderLayout.WEST);
        row.add(value, BorderLayout.EAST);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, ROW_HEIGHT));
        return row;
    }
}
