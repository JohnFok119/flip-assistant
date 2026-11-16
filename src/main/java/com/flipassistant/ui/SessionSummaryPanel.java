package com.flipassistant.ui;

import com.flipassistant.config.FlipAssistantConfig;
import com.flipassistant.log.HorizonSplit;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;

/** The compact session summary at the bottom of the Flips tab. Swing thread only. */
public class SessionSummaryPanel extends JPanel {


    private final FlipAssistantConfig config;
    private final JLabel profit = new JLabel();
    private final JLabel hourly = new JLabel();
    private final JLabel flips = new JLabel();
    private final JLabel benchmark = new JLabel();

    public SessionSummaryPanel(FlipAssistantConfig config) {
        this.config = config;
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setBackground(ColorScheme.DARKER_GRAY_COLOR);
        setBorder(BorderFactory.createEmptyBorder(4, 7, 5, 7));

        add(row("Session profit", profit));
        add(row("Per hour", hourly));
        add(row("Flips made", flips));
        add(row(HorizonSplit.BENCHMARK_GP_PER_HOUR / 1000 + "K/hr benchmark", benchmark));
        setSummary(SessionSummary.EMPTY);
    }

    public void setSummary(SessionSummary s) {
        long hourlyProfit = s.hourlyProfit();
        profit.setText(s.profitText());
        profit.setForeground(UIUtilities.getProfitColor(s.profit, config));
        hourly.setText(s.hourlyText());
        hourly.setForeground(s.hours <= 0 ? PanelStyle.MUTED : UIUtilities.getProfitColor(hourlyProfit, config));
        flips.setText(s.flipsText());
        flips.setForeground(PanelStyle.TEXT);
        benchmark.setText(s.benchmarkText());
        benchmark.setForeground(s.hours <= 0
                ? PanelStyle.MUTED
                : UIUtilities.getProfitColor(hourlyProfit - HorizonSplit.BENCHMARK_GP_PER_HOUR, config));
    }

    private static JPanel row(String label, JLabel value) {
        JPanel row = new JPanel(new BorderLayout());
        row.setBackground(ColorScheme.DARKER_GRAY_COLOR);
        JLabel key = new JLabel(label);
        key.setFont(FontManager.getRunescapeFont());
        key.setForeground(PanelStyle.TEXT);
        value.setFont(FontManager.getRunescapeFont());
        value.setForeground(Color.WHITE);
        row.add(key, BorderLayout.WEST);
        row.add(value, BorderLayout.EAST);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
        return row;
    }
}
