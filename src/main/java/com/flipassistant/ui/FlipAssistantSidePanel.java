package com.flipassistant.ui;

import com.flipassistant.config.FlipAssistantConfig;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;

import javax.inject.Inject;
import javax.inject.Singleton;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.plaf.basic.BasicTabbedPaneUI;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Insets;
import java.awt.Rectangle;

/**
 * The side panel (mockup layout A): the "Flip Assistant" header with the session profit, then the tabs
 * Flips, Projections and Profit log in RuneLite's black theme.
 *
 * <p>There is no RuneLite tab component in use anywhere else in this plugin (its other tabs are a plain
 * {@link JTabbedPane}), so this is a {@link JTabbedPane} painted with {@link ColorScheme}.
 */
@Singleton
public class FlipAssistantSidePanel extends JPanel {

    static final String PROJECTIONS_PLACEHOLDER = "Long-term projections arrive with the model";
    /** The Projections badge counts new projections; there are none until the model exists. */
    static final int PROJECTIONS_BADGE = 0;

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

        JLabel name = new JLabel("Flip Assistant");
        name.setForeground(PanelStyle.ORANGE);
        name.setFont(FontManager.getRunescapeBoldFont());

        JLabel sessionKey = new JLabel("Session ");
        sessionKey.setForeground(PanelStyle.TEXT);
        sessionKey.setFont(FontManager.getRunescapeSmallFont());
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
        tabs.addTab(null, projectionsPlaceholder());
        tabs.addTab(null, statsPanel);

        TabHeader flips = new TabHeader("Flips", null);
        TabHeader projections = new TabHeader("Projections", PROJECTIONS_BADGE);
        TabHeader profitLog = new TabHeader("Profit log", null);
        tabs.setTabComponentAt(0, flips);
        tabs.setTabComponentAt(1, projections);
        tabs.setTabComponentAt(2, profitLog);
        TabHeader[] headers = {flips, projections, profitLog};
        Runnable colour = () -> {
            for (int i = 0; i < headers.length; i++) {
                headers[i].setSelected(i == tabs.getSelectedIndex());
            }
        };
        tabs.addChangeListener(e -> colour.run());
        colour.run();
        return tabs;
    }

    private static JPanel projectionsPlaceholder() {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setBackground(ColorScheme.DARK_GRAY_COLOR);
        JLabel text = new JLabel("<html><center>Long-term projections<br>arrive with the model</center></html>",
                JLabel.CENTER);
        text.setForeground(PanelStyle.MUTED);
        text.setFont(FontManager.getRunescapeSmallFont());
        text.setBorder(BorderFactory.createEmptyBorder(24, 8, 24, 8));
        panel.add(text, BorderLayout.NORTH);
        return panel;
    }

    /** A tab's title, with an optional count badge (the orange pill of the mockup). */
    private static final class TabHeader extends JPanel {
        private final JLabel label = new JLabel();

        TabHeader(String title, Integer badge) {
            super(new FlowLayout(FlowLayout.CENTER, 3, 0));
            setOpaque(false);
            label.setText(title);
            label.setFont(FontManager.getRunescapeSmallFont());
            add(label);
            if (badge != null) {
                JLabel pill = new JLabel(String.valueOf(badge), JLabel.CENTER);
                pill.setOpaque(true);
                pill.setBackground(PanelStyle.ORANGE);
                pill.setForeground(Color.BLACK);
                pill.setFont(FontManager.getRunescapeBoldFont());
                pill.setBorder(BorderFactory.createEmptyBorder(0, 4, 0, 4));
                add(pill);
            }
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
