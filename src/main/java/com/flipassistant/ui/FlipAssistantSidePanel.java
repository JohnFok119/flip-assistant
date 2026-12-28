package com.flipassistant.ui;

import com.flipassistant.config.FlipAssistantConfig;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;

import javax.inject.Inject;
import javax.inject.Singleton;
import javax.swing.*;
import javax.swing.plaf.basic.BasicTabbedPaneUI;
import java.awt.*;

/**
 * The side panel (mockup layout A): the "Flip Assistant" header with the session profit, then the tabs
 * Flips and Profit log in RuneLite's black theme.
 *
 * <p>There is no RuneLite tab component in use anywhere else in this plugin (its other tabs are a plain
 * {@link JTabbedPane}), so this is a {@link JTabbedPane} painted with {@link ColorScheme}.
 */
@Singleton
public class FlipAssistantSidePanel extends JPanel {

    public final SuggestionPanel suggestionPanel;
    public final StatsPanelV2 statsPanel;
    public final ControlPanel controlPanel;
    public final FlipsTab flipsTab;

    private final FlipAssistantConfig config;
    private final JLabel sessionProfit = new JLabel("+0");

    @Inject
    public FlipAssistantSidePanel(SuggestionPanel suggestionPanel,
                        StatsPanelV2 statsPanel,
                        ControlPanel controlPanel,
                        FlipsTab flipsTab,
                        FlipAssistantConfig config) {
        this.statsPanel = statsPanel;
        this.suggestionPanel = suggestionPanel;
        this.controlPanel = controlPanel;
        this.flipsTab = flipsTab;
        this.config = config;

        setLayout(new BorderLayout());
        setBackground(ColorScheme.DARK_GRAY_COLOR);

        add(header(), BorderLayout.NORTH);
        add(tabs(), BorderLayout.CENTER);

        statsPanel.setSessionProfitListener(this::showSessionProfit);
    }

    public void refresh() {
        if (!UIUtilities.ensureEdt(this::refresh)) return;
        suggestionPanel.refresh();
        controlPanel.refresh();
    }

    // ---------------------------------------------------------------- header

    private JPanel header() {
        JPanel header = new JPanel(new BorderLayout());
        header.setBackground(ColorScheme.DARKER_GRAY_COLOR);
        header.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));

        JLabel name = UIUtilities.label("Flip Assistant", PanelStyle.ORANGE, FontManager.getRunescapeBoldFont());

        JLabel sessionKey = UIUtilities.label("Session ", PanelStyle.TEXT, FontManager.getRunescapeSmallFont());
        sessionProfit.setFont(FontManager.getRunescapeSmallFont());
        sessionProfit.setForeground(Color.WHITE);
        JPanel session = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        session.setOpaque(false);
        session.add(sessionKey);
        session.add(sessionProfit);

        header.add(name, BorderLayout.WEST);
        header.add(session, BorderLayout.EAST);
        return header;
    }

    private void showSessionProfit(long profit) {
        sessionProfit.setText((profit > 0 ? "+" : "") + UIUtilities.formatProfitWithoutGp(profit));
        sessionProfit.setForeground(UIUtilities.getProfitColor(profit, config));
    }

    // ---------------------------------------------------------------- tabs

    private JTabbedPane tabs() {
        JTabbedPane tabs = new JTabbedPane(JTabbedPane.TOP);
        tabs.setUI(new TabsUI());
        tabs.setBackground(ColorScheme.DARKER_GRAY_COLOR);
        tabs.setBorder(BorderFactory.createEmptyBorder());
        tabs.setFocusable(false);

        JScrollPane flipsScroll = new JScrollPane(flipsTab,
                JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        flipsScroll.setBorder(BorderFactory.createEmptyBorder());
        flipsScroll.getViewport().setBackground(ColorScheme.DARK_GRAY_COLOR);
        flipsScroll.getVerticalScrollBar().setPreferredSize(new Dimension(4, 0));
        flipsScroll.getVerticalScrollBar().setUnitIncrement(16);

        tabs.addTab(null, flipsScroll);
        tabs.addTab(null, statsPanel);

        TabHeader flips = new TabHeader("Flips");
        TabHeader profitLog = new TabHeader("Profit log");
        tabs.setTabComponentAt(0, flips);
        tabs.setTabComponentAt(1, profitLog);
        TabHeader[] headers = {flips, profitLog};
        Runnable colour = () -> {
            for (int i = 0; i < headers.length; i++) {
                headers[i].setSelected(i == tabs.getSelectedIndex());
            }
        };
        tabs.addChangeListener(e -> colour.run());
        colour.run();
        return tabs;
    }

    /** A tab's title. */
    private static final class TabHeader extends JPanel {
        private final JLabel label = new JLabel();

        TabHeader(String title) {
            super(new FlowLayout(FlowLayout.CENTER, 3, 0));
            setOpaque(false);
            label.setText(title);
            label.setFont(FontManager.getRunescapeSmallFont());
            add(label);
        }

        void setSelected(boolean selected) {
            label.setForeground(selected ? Color.WHITE : PanelStyle.MUTED);
        }
    }

    /** Equal-width tabs on RuneLite's dark background, the selected one underlined in orange. */
    private static final class TabsUI extends BasicTabbedPaneUI {

        @Override
        protected void installDefaults() {
            super.installDefaults();
            tabInsets = new Insets(3, 0, 3, 0);
            selectedTabPadInsets = new Insets(0, 0, 0, 0);
            tabAreaInsets = new Insets(0, 0, 0, 0);
            contentBorderInsets = new Insets(0, 0, 0, 0);
        }

        @Override
        protected int calculateTabWidth(int tabPlacement, int tabIndex, FontMetrics metrics) {
            int count = Math.max(1, tabPane.getTabCount());
            int width = tabPane.getWidth();
            return width > 0 ? width / count : super.calculateTabWidth(tabPlacement, tabIndex, metrics);
        }

        @Override
        protected void paintTabBackground(Graphics g, int tabPlacement, int tabIndex, int x, int y, int w, int h,
                                          boolean isSelected) {
            g.setColor(ColorScheme.DARKER_GRAY_COLOR);
            g.fillRect(x, y, w, h);
        }

        @Override
        protected void paintTabBorder(Graphics g, int tabPlacement, int tabIndex, int x, int y, int w, int h,
                                      boolean isSelected) {
            if (isSelected) {
                g.setColor(PanelStyle.ORANGE);
                g.fillRect(x, y + h - 2, w, 2);
            }
        }

        @Override
        protected void paintContentBorder(Graphics g, int tabPlacement, int selectedIndex) {
            // no border around the content
        }

        @Override
        protected void paintFocusIndicator(Graphics g, int tabPlacement, Rectangle[] rects, int tabIndex,
                                           Rectangle iconRect, Rectangle textRect, boolean isSelected) {
            // no focus rectangle
        }
    }
}
