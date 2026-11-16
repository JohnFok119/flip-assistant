package com.flipassistant.ui;

import com.flipassistant.local.EngineAdapter;
import com.flipassistant.model.*;
import com.flipassistant.rs.AccountSuggestionPreferencesRS;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;

import javax.inject.Inject;
import javax.inject.Singleton;
import javax.swing.*;
import java.awt.*;
import java.awt.event.*;

@Singleton
public class ControlPanel extends JPanel
{
    private static final int QUICK_MINUTES = 5;
    private static final int SWING_MINUTES = 2 * 60;
    private static final String QUICK_HINT = "Short flips. Check back every few minutes.";
    private static final String SWING_HINT = "Longer flips. Check back every few hours.";
    private static final int LONG_MINUTES = EngineAdapter.LONG_TIMEFRAME_MINUTES;
    private static final String LONG_HINT = "Hold up to a day; only items that usually fill within 24 h";

    private final SuggestionManager suggestionManager;
    private final SuggestionPreferencesManager preferencesManager;
    private final JPanel timeframePanel;
    private final JToggleButton btnQuick;
    private final JToggleButton btnSwing;
    private final JToggleButton btnLong;
    private final JLabel styleHint;
    private final JToggleButton btnRiskLow;
    private final JToggleButton btnRiskMedium;
    private final JToggleButton btnRiskHigh;
    private final JToggleButton btnRiskCustom;
    private final EngineAdapter engineAdapter;
    private final JPanel riskBar;
    private final JPanel customRiskPanel;
    private final HintTextField maxShareField;
    private final HintTextField stopLossField;
    private final HintTextField minVolumeField;

    private final JCheckBox useBankCoinsToggle;
    private boolean suppressBankToggleEvents;

    private static final Color RISK_LOW_SELECTED_COLOR = ColorScheme.GRAND_EXCHANGE_PRICE;
    private static final Color RISK_HIGH_SELECTED_COLOR = Color.red;
    private static final String RISK_LOW_LABEL = "Low";
    private static final String RISK_MEDIUM_LABEL = "Med";
    private static final String RISK_HIGH_LABEL = "High";
    private static final String RISK_CUSTOM_LABEL = "Custom";
    private static final Color RISK_CUSTOM_SELECTED_COLOR = new Color(0x9B, 0x6B, 0xD6);
    /** Text width of the risk gp bar: the panel's content width less its 15 px side borders. */
    private static final int RISK_BAR_TEXT_WIDTH = MainPanel.CONTENT_WIDTH - 30;
    /** Space between two levels on one row of the risk gp bar. */
    private static final int RISK_BAR_GAP = 4;
    /** The OSRS font, like the chart text and RuneLite itself. */
    private static final Font RISK_BAR_FONT = FontManager.getRunescapeFont();
    private static final Font RISK_BAR_BOLD_FONT = FontManager.getRunescapeBoldFont();



    @Inject
    public ControlPanel(
            SuggestionManager suggestionManager,
            SuggestionPreferencesManager preferencesManager,
            AccountSuggestionPreferencesRS accountSuggestionPreferencesRS,
            EngineAdapter engineAdapter)
    {
        this.suggestionManager = suggestionManager;
        this.preferencesManager = preferencesManager;
        this.engineAdapter = engineAdapter;

        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setBackground(ColorScheme.DARKER_GRAY_COLOR);
        setBorder(BorderFactory.createEmptyBorder(10, 15, 10, 15));

        // --- Trading style: Quick / Swing ---
        timeframePanel = new JPanel();
        timeframePanel.setLayout(new BoxLayout(timeframePanel, BoxLayout.Y_AXIS));
        timeframePanel.setOpaque(false);

        JLabel timeframeLabel = new JLabel("Trading style");
        timeframeLabel.setHorizontalAlignment(SwingConstants.LEFT);
        timeframeLabel.setMaximumSize(timeframeLabel.getPreferredSize());

        JPanel labelPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        labelPanel.setOpaque(false);
        labelPanel.add(timeframeLabel);

        JPanel buttonPanel = new JPanel();
        buttonPanel.setLayout(new GridLayout(1, 3, 0, 0));
        buttonPanel.setOpaque(false);

        ButtonGroup timeframeButtonGroup = new ButtonGroup();
        btnQuick = createStyleButton("Quick", QUICK_MINUTES);
        btnSwing = createStyleButton("Swing", SWING_MINUTES);
        timeframeButtonGroup.add(btnQuick);
        btnLong = createStyleButton("Long", LONG_MINUTES);
        timeframeButtonGroup.add(btnSwing);
        timeframeButtonGroup.add(btnLong);
        buttonPanel.add(btnQuick);
        buttonPanel.add(btnSwing);
        buttonPanel.add(btnLong);

        styleHint = new JLabel(QUICK_HINT);
        styleHint.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
        JPanel hintPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        hintPanel.setOpaque(false);
        hintPanel.add(styleHint);

        timeframePanel.add(labelPanel);
        UIUtilities.addVerticalGap(timeframePanel, 3);
        timeframePanel.add(buttonPanel);
        UIUtilities.addVerticalGap(timeframePanel, 3);
        timeframePanel.add(hintPanel);
        syncStyleButtons(preferencesManager.getTimeframe());

        UIUtilities.addVerticalGap(timeframePanel, 10);

        JLabel riskLabel = new JLabel("Risk level:");
        riskLabel.setHorizontalAlignment(SwingConstants.LEFT);
        riskLabel.setMaximumSize(riskLabel.getPreferredSize());

        JPanel riskLabelPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        riskLabelPanel.setOpaque(false);
        riskLabelPanel.add(riskLabel);

        JPanel riskButtonPanel = new JPanel();
        riskButtonPanel.setLayout(new GridLayout(1, 4, 0, 0));
        riskButtonPanel.setOpaque(false);

        ButtonGroup riskButtonGroup = new ButtonGroup();
        RiskLevel initialRiskLevel = preferencesManager.getRiskLevel();
        if (initialRiskLevel == null)
        {
            initialRiskLevel = RiskLevel.MEDIUM;
            preferencesManager.setRiskLevel(initialRiskLevel);
        }

        btnRiskLow = createRiskButton(RISK_LOW_LABEL, RiskLevel.LOW);
        btnRiskMedium = createRiskButton(RISK_MEDIUM_LABEL, RiskLevel.MEDIUM);
        btnRiskHigh = createRiskButton(RISK_HIGH_LABEL, RiskLevel.HIGH);
        btnRiskCustom = createRiskButton(RISK_CUSTOM_LABEL, RiskLevel.CUSTOM);

        riskButtonGroup.add(btnRiskLow);
        riskButtonGroup.add(btnRiskMedium);
        riskButtonGroup.add(btnRiskHigh);
        riskButtonGroup.add(btnRiskCustom);

        riskButtonPanel.add(btnRiskLow);
        riskButtonPanel.add(btnRiskMedium);
        riskButtonPanel.add(btnRiskHigh);
        riskButtonPanel.add(btnRiskCustom);

        timeframePanel.add(riskLabelPanel);
        UIUtilities.addVerticalGap(timeframePanel, 3);
        timeframePanel.add(riskButtonPanel);

        // The risk gp bar: what each risk level means in gp, from the last engine computation
        riskBar = new JPanel();
        riskBar.setLayout(new BoxLayout(riskBar, BoxLayout.Y_AXIS));
        riskBar.setOpaque(false);
        // full width, top aligned, so the rows keep the whole content width
        JPanel riskBarHolder = new JPanel(new BorderLayout());
        riskBarHolder.setOpaque(false);
        riskBarHolder.add(riskBar, BorderLayout.NORTH);
        UIUtilities.addVerticalGap(timeframePanel, 6);
        timeframePanel.add(riskBarHolder);

        // Whether coins in the bank count as capital for buys
        useBankCoinsToggle = new JCheckBox("Use bank coins");
        useBankCoinsToggle.setOpaque(false);
        useBankCoinsToggle.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
        useBankCoinsToggle.setFocusPainted(false);
        useBankCoinsToggle.setToolTipText("Count coins in your bank as money you can use for buys. "
                + "Open your bank once so the plugin can see them.");
        useBankCoinsToggle.setSelected(preferencesManager.isUseBankCoins());
        useBankCoinsToggle.addActionListener(e -> {
            if (suppressBankToggleEvents)
            {
                return;
            }
            preferencesManager.setUseBankCoins(useBankCoinsToggle.isSelected());
            suggestionManager.setSuggestionNeeded(true);
        });
        JPanel bankRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        bankRow.setOpaque(false);
        bankRow.add(useBankCoinsToggle);
        UIUtilities.addVerticalGap(timeframePanel, 6);
        timeframePanel.add(bankRow);

        // The Custom level's three values, shown only while Custom is selected. Empty = Medium's value (the hint).
        customRiskPanel = new JPanel();
        customRiskPanel.setLayout(new BoxLayout(customRiskPanel, BoxLayout.Y_AXIS));
        customRiskPanel.setOpaque(false);
        maxShareField = new HintTextField();
        maxShareField.setToolTipText("Most of your total capital to put in one item, in percent. Empty = Medium's value.");
        wireOverride(maxShareField, v -> preferencesManager.setMaxSharePercent(v));
        stopLossField = new HintTextField();
        stopLossField.setToolTipText("Sell to cut a loss when the price falls this far below your buy, in percent. Empty = Medium's value.");
        wireOverride(stopLossField, v -> preferencesManager.setStopLossPercent(v));
        minVolumeField = new HintTextField();
        minVolumeField.setToolTipText("Fewest trades per hour on the thinner side that an item needs. Empty = Medium's value.");
        wireOverride(minVolumeField, v -> preferencesManager.setMinHourlyVolume(v == null ? null : v.longValue()));
        UIUtilities.addVerticalGap(customRiskPanel, 6);
        customRiskPanel.add(customRow("Max per item (%)", maxShareField));
        UIUtilities.addVerticalGap(customRiskPanel, 3);
        customRiskPanel.add(customRow("Stop-loss (%)", stopLossField));
        UIUtilities.addVerticalGap(customRiskPanel, 3);
        customRiskPanel.add(customRow("Min volume/hr", minVolumeField));
        timeframePanel.add(customRiskPanel);

        updateRiskButtons(initialRiskLevel);
        add(timeframePanel);

        // Initial sync & visibility
        refresh();

        accountSuggestionPreferencesRS.registerListener(ignored -> refresh());
        // a new engine computation changes the capital: redraw the bar (on the Swing thread)
        engineAdapter.addCapitalListener(view -> updateRiskBar());
    }

    private static JPanel customRow(String label, HintTextField field)
    {
        JLabel text = new JLabel(label);
        text.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
        text.setFont(RISK_BAR_FONT);
        JPanel row = new JPanel(new BorderLayout());
        row.setOpaque(false);
        row.add(text, BorderLayout.WEST);
        row.add(field, BorderLayout.EAST);
        return row;
    }

    /** Saves the field's number (null when empty or not a number) when Enter is pressed or focus leaves it. */
    private void wireOverride(HintTextField field, java.util.function.Consumer<Double> save)
    {
        Runnable commit = () -> {
            Double v = parseNumber(field.getText());
            if (v == null)
            {
                field.setText("");
            }
            save.accept(v);
            suggestionManager.setSuggestionNeeded(true);
            updateRiskBar();
        };
        field.addActionListener(e -> commit.run());
        field.addFocusListener(new FocusAdapter()
        {
            @Override
            public void focusLost(FocusEvent e)
            {
                commit.run();
            }
        });
    }

    private static Double parseNumber(String text)
    {
        try
        {
            double d = Double.parseDouble(text.trim());
            return Double.isNaN(d) || Double.isInfinite(d) ? null : d;
        }
        catch (NumberFormatException e)
        {
            return null;
        }
    }

    private static String formatNumber(double v)
    {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.valueOf(v);
    }

    private static void syncOverride(HintTextField field, Double value, String hint)
    {
        field.setHint(hint);
        if (!field.hasFocus())
        {
            field.setText(value == null ? "" : formatNumber(value));
        }
    }

    /** Redraws the risk gp bar from the last engine computation and the current settings. Safe from any thread. */
    private void updateRiskBar()
    {
        if (!UIUtilities.ensureEdt(this::updateRiskBar)) return;
        EngineAdapter.CapitalView view = engineAdapter.getCapitalView();
        boolean bankOn = preferencesManager.isUseBankCoins();
        java.util.List<RiskGpBar.Entry> entries = RiskGpBar.entries(preferencesManager.getRiskLevel(),
                preferencesManager.getMaxSharePercent(), preferencesManager.getStopLossPercent());

        riskBar.removeAll();
        riskBar.add(barLabel(RiskGpBar.capitalLine(view, bankOn), ColorScheme.LIGHT_GRAY_COLOR, false));

        // the levels, left to right, wrapping between levels when a row is full
        FontMetrics plain = riskBar.getFontMetrics(RISK_BAR_FONT);
        FontMetrics bold = riskBar.getFontMetrics(RISK_BAR_BOLD_FONT);
        String[] texts = new String[entries.size()];
        int[] widths = new int[entries.size()];
        for (int i = 0; i < texts.length; i++)
        {
            RiskGpBar.Entry e = entries.get(i);
            texts[i] = RiskGpBar.entryText(e, view, bankOn);
            widths[i] = (e.selected ? bold : plain).stringWidth(texts[i]);
        }
        for (java.util.List<Integer> rowIndexes : RiskGpBar.pack(widths, RISK_BAR_GAP, RISK_BAR_TEXT_WIDTH))
        {
            JPanel row = new JPanel();
            row.setLayout(new BoxLayout(row, BoxLayout.X_AXIS));
            row.setOpaque(false);
            row.setAlignmentX(Component.LEFT_ALIGNMENT);
            boolean first = true;
            for (int i : rowIndexes)
            {
                if (!first)
                {
                    row.add(Box.createHorizontalStrut(RISK_BAR_GAP));
                }
                first = false;
                boolean selected = entries.get(i).selected;
                row.add(barLabel(texts[i], selected ? ColorScheme.BRAND_ORANGE : ColorScheme.LIGHT_GRAY_COLOR, selected));
            }
            row.add(Box.createHorizontalGlue());
            riskBar.add(row);
        }

        if (RiskGpBar.bankHint(view, bankOn) != null)
        {
            for (String line : RiskGpBar.BANK_HINT_LINES)
            {
                riskBar.add(barLabel(line, ColorScheme.BRAND_ORANGE, false));
            }
        }
        riskBar.revalidate();
        riskBar.repaint();
        timeframePanel.revalidate();
        revalidate();
        repaint();
    }

    private static JLabel barLabel(String text, Color color, boolean bold)
    {
        JLabel label = new JLabel(text);
        label.setFont(bold ? RISK_BAR_BOLD_FONT : RISK_BAR_FONT);
        label.setForeground(color);
        label.setAlignmentX(Component.LEFT_ALIGNMENT);
        return label;
    }

    /** A text field that shows a grey hint (Medium's value) while it is empty. */
    private static final class HintTextField extends JTextField
    {
        private String hint = "";

        private HintTextField()
        {
            super(6);
            UIUtilities.setFixedSize(this, 64, 22);
        }

        private void setHint(String hint)
        {
            this.hint = hint;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g)
        {
            super.paintComponent(g);
            if (getText().isEmpty() && !hint.isEmpty())
            {
                g.setColor(ColorScheme.LIGHT_GRAY_COLOR);
                Insets in = getInsets();
                g.drawString(hint, in.left + 2, (getHeight() + g.getFontMetrics().getAscent() - g.getFontMetrics().getDescent()) / 2);
            }
        }
    }


    private void updateRiskButtons(RiskLevel level)
    {
        RiskLevel effective = level != null ? level : RiskLevel.MEDIUM;
        btnRiskLow.setSelected(effective == RiskLevel.LOW);
        btnRiskMedium.setSelected(effective == RiskLevel.MEDIUM);
        btnRiskHigh.setSelected(effective == RiskLevel.HIGH);
        btnRiskCustom.setSelected(effective == RiskLevel.CUSTOM);
        customRiskPanel.setVisible(effective == RiskLevel.CUSTOM);
        customRiskPanel.revalidate();
        timeframePanel.revalidate();
        updateRiskBar();
    }

    private void applyRiskButtonStyle(JToggleButton button, String label, RiskLevel level, boolean selected)
    {
        Color background;
        Color textColor;

        if (selected)
        {
            switch (level)
            {
                case LOW:
                    background = RISK_LOW_SELECTED_COLOR;
                    textColor = Color.BLACK;
                    break;
                case HIGH:
                    background = RISK_HIGH_SELECTED_COLOR;
                    textColor = Color.WHITE;
                    break;
                case CUSTOM:
                    background = RISK_CUSTOM_SELECTED_COLOR;
                    textColor = Color.WHITE;
                    break;
                case MEDIUM:
                default:
                    background = ColorScheme.BRAND_ORANGE;
                    textColor = Color.BLACK;
                    break;
            }
        }
        else
        {
            background = ColorScheme.DARKER_GRAY_COLOR;
            textColor = ColorScheme.TEXT_COLOR;
        }

        button.setBackground(background);
        button.setText(String.format("<html><font color='%s'>%s</font></html>", UIUtilities.colorHex(textColor), label));
    }

    // ---------- UI wiring ----------
    private void applyRiskLevel(RiskLevel level)
    {
        RiskLevel effective = level != null ? level : RiskLevel.MEDIUM;
        preferencesManager.setRiskLevel(effective);
        suggestionManager.setSuggestionNeeded(true);
        updateRiskButtons(effective);
    }

    private void applyTimeframe(int minutes)
    {
        preferencesManager.setTimeframe(minutes);
        suggestionManager.setSuggestionNeeded(true);
        syncStyleButtons(minutes);
    }

    /** True when a saved timeframe means the Quick style (30 minutes or less), false for Swing and Long. */
    static boolean isQuick(int timeframeMinutes)
    {
        return timeframeMinutes <= EngineAdapter.QUICK_MAX_TIMEFRAME_MINUTES;
    }

    /** True only for the one value the Long button stores. */
    static boolean isLong(int timeframeMinutes)
    {
        return timeframeMinutes == EngineAdapter.LONG_TIMEFRAME_MINUTES;
    }

    private void syncStyleButtons(int minutes)
    {
        boolean isLong = isLong(minutes);
        boolean quick = !isLong && isQuick(minutes);
        btnQuick.setSelected(quick);
        btnSwing.setSelected(!quick && !isLong);
        btnLong.setSelected(isLong);
        styleHint.setText(quick ? QUICK_HINT : isLong ? LONG_HINT : SWING_HINT);
    }

    private JToggleButton createStyleButton(String label, int minutes)
    {
        JToggleButton button = createToggleButton();
        button.addActionListener(e -> applyTimeframe(minutes));
        button.addChangeListener(e -> applyTimeframeButtonStyle(button, label));
        applyTimeframeButtonStyle(button, label);
        return button;
    }

    private JToggleButton createTimeframeButton(String label, Runnable action)
    {
        JToggleButton button = createToggleButton();
        button.addActionListener(e -> action.run());
        button.addChangeListener(e -> applyTimeframeButtonStyle(button, label));
        applyTimeframeButtonStyle(button, label);
        return button;
    }

    private JToggleButton createToggleButton()
    {
        JToggleButton button = new JToggleButton();
        button.setMargin(new Insets(2, 4, 2, 4));
        button.setFocusPainted(false);
        button.setOpaque(true);
        button.setBackground(ColorScheme.DARKER_GRAY_COLOR);
        button.setForeground(ColorScheme.TEXT_COLOR);
        return button;
    }

    private void applyTimeframeButtonStyle(JToggleButton button, String label)
    {
        boolean selected = button.isSelected();
        button.setBackground(selected ? ColorScheme.BRAND_ORANGE : ColorScheme.DARKER_GRAY_COLOR);
        button.setText(String.format("<html><font color='%s'>%s</font></html>", selected ? "black" : "rgb(198, 198, 198)", label));
    }

    private JToggleButton createRiskButton(String label, RiskLevel level)
    {
        JToggleButton button = createToggleButton();
        button.setMargin(new Insets(2, 1, 2, 1)); // four buttons share the row: "Custom" needs the room
        button.addActionListener(e -> applyRiskLevel(level));
        button.addChangeListener(e2 -> applyRiskButtonStyle(button, label, level, button.isSelected()));
        applyRiskButtonStyle(button, label, level, false);
        return button;
    }

    public void refresh()
    {
        if (!UIUtilities.ensureEdt(this::refresh)) return;

        int tf = preferencesManager.getTimeframe();

        // Sync the Quick/Swing switch and its hint
        syncStyleButtons(tf);

        // Sync risk level buttons
        updateRiskButtons(preferencesManager.getRiskLevel());

        try
        {
            suppressBankToggleEvents = true;
            useBankCoinsToggle.setSelected(preferencesManager.isUseBankCoins());
        }
        finally
        {
            suppressBankToggleEvents = false;
        }

        // Custom risk values: empty shows Medium's value as the hint
        com.flipassistant.engine.RiskLevel medium = com.flipassistant.engine.RiskLevel.MEDIUM;
        syncOverride(maxShareField, preferencesManager.getMaxSharePercent(),
                formatNumber(Math.round(medium.maxShare * 1000) / 10.0));
        syncOverride(stopLossField, preferencesManager.getStopLossPercent(),
                formatNumber(Math.round(medium.stopLoss * 1000) / 10.0));
        Long minVolume = preferencesManager.getMinHourlyVolume();
        syncOverride(minVolumeField, minVolume == null ? null : minVolume.doubleValue(),
                String.valueOf(medium.minHourlyVolume));
    }
}
