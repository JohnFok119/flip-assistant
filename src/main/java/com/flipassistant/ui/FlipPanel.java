package com.flipassistant.ui;

import com.flipassistant.config.FlipAssistantConfig;
import com.flipassistant.model.FlipV2;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

import static com.flipassistant.util.DateUtil.formatEpoch;

public class FlipPanel extends JPanel {
    private static final Color HOVER_BACKGROUND = ColorScheme.DARKER_GRAY_COLOR.brighter();
    private static final String BUY_COLOR = "#32A0FA";
    private static final String SELL_COLOR = "#F0CF7B";

    public FlipPanel(FlipV2 flip, FlipAssistantConfig config, Runnable onClick) {
        setLayout(new BorderLayout());
        setBackground(ColorScheme.DARKER_GRAY_COLOR);

        FlipRowText text = FlipRowText.of(flip);

        // line 1: quantity and item on the left, the profit on the right (green for a win, red for a loss)
        JLabel itemNameLabel = new JLabel(text.title);
        itemNameLabel.setForeground(Color.WHITE);

        JPanel leftPanel = new JPanel();
        leftPanel.setLayout(new FlowLayout(FlowLayout.LEFT, 0, 0));
        leftPanel.setBackground(ColorScheme.DARKER_GRAY_COLOR);
        leftPanel.add(itemNameLabel);

        JLabel profitLabel = new JLabel(text.profit);
        profitLabel.setForeground(UIUtilities.getProfitColor(flip.getProfit(), config));

        JPanel topRow = new JPanel(new BorderLayout());
        topRow.setBackground(ColorScheme.DARKER_GRAY_COLOR);
        topRow.add(leftPanel, BorderLayout.LINE_START);
        topRow.add(profitLabel, BorderLayout.LINE_END);

        // line 2: what it cost and what it sold for; line 3: the tax
        DetailLine detailLabel = new DetailLine(text.buy, text.sell);
        JLabel taxLabel = new JLabel(text.tax);
        taxLabel.setFont(FontManager.getRunescapeSmallFont());
        taxLabel.setForeground(Color.GRAY);
        taxLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        JPanel detailPanel = new JPanel();
        detailPanel.setLayout(new BoxLayout(detailPanel, BoxLayout.Y_AXIS));
        detailPanel.setBackground(ColorScheme.DARKER_GRAY_COLOR);
        detailPanel.setBorder(BorderFactory.createEmptyBorder(0, 2, 2, 0));
        detailPanel.add(detailLabel);
        detailPanel.add(taxLabel);

        add(topRow, BorderLayout.NORTH);
        add(detailPanel, BorderLayout.CENTER);
        setBorder(BorderFactory.createEmptyBorder(1, 0, 3, 0));
        setMaximumSize(new Dimension(Integer.MAX_VALUE, getPreferredSize().height));

        String closeLabel = flip.getClosedQuantity() == flip.getOpenedQuantity() ? "Close time" : "Partial close time";
        long closedCostBasis = flip.getOpenedQuantity() <= 0
                ? 0
                : (flip.getSpent() * flip.getClosedQuantity()) / flip.getOpenedQuantity();
        String roiText = closedCostBasis > 0
                ? String.format("%.2f%%", ((double) flip.getProfit() / (double) closedCostBasis) * 100.0d)
                : "Unknown";
        Color profitColor = UIUtilities.getProfitColor(flip.getProfit(), config);
        String profitColorHex = UIUtilities.colorHex(profitColor);

        String tooltipText = String.format("<html>Profit: <font color='%s'>%s</font><br>ROI: <font color='%s'>%s</font><br>Avg buy price: <font color='#32A0FA'>%s</font><br>Avg sell price: <font color='#F0CF7B'>%s</font><br>Tax paid: <font color='#FFFFFF'>%s</font><br>Opened time: %s<br>%s: %s</html>",
                profitColorHex,
                UIUtilities.formatProfit(flip.getProfit()),
                profitColorHex,
                roiText,
                UIUtilities.formatProfit(flip.getAvgBuyPrice()),
                UIUtilities.formatProfit(flip.getAvgSellPrice()),
                UIUtilities.formatProfit(flip.getTaxPaid()),
                formatEpoch(flip.getOpenedTime()),
                closeLabel,
                formatEpoch(flip.getClosedTime()));
        setToolTipText(tooltipText);
        leftPanel.setToolTipText(tooltipText);
        topRow.setToolTipText(tooltipText);
        detailPanel.setToolTipText(tooltipText);
        detailLabel.setToolTipText(tooltipText);
        taxLabel.setToolTipText(tooltipText);
        itemNameLabel.setToolTipText(tooltipText);
        profitLabel.setToolTipText(tooltipText);

        if (onClick != null) {
            Component[] clickableComponents = {this, topRow, leftPanel, itemNameLabel, profitLabel, detailPanel, detailLabel, taxLabel};
            MouseAdapter clickListener = new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent e) {
                    onClick.run();
                }

                @Override
                public void mouseEntered(MouseEvent e) {
                    setBackground(HOVER_BACKGROUND);
                    topRow.setBackground(HOVER_BACKGROUND);
                    detailPanel.setBackground(HOVER_BACKGROUND);
                    leftPanel.setBackground(HOVER_BACKGROUND);
                    for (Component component : clickableComponents) {
                        component.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                    }
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    setBackground(ColorScheme.DARKER_GRAY_COLOR);
                    topRow.setBackground(ColorScheme.DARKER_GRAY_COLOR);
                    detailPanel.setBackground(ColorScheme.DARKER_GRAY_COLOR);
                    leftPanel.setBackground(ColorScheme.DARKER_GRAY_COLOR);
                    for (Component component : clickableComponents) {
                        component.setCursor(Cursor.getDefaultCursor());
                    }
                }
            };

            for (Component component : clickableComponents) {
                component.addMouseListener(clickListener);
            }
        }
    }

    /**
     * "buy ... -> sell ...", drawn in its two colours. It asks for no width of its own and cuts the text with "..."
     * when the row is narrower, so a long line never widens the row and hides the profit.
     */
    private static final class DetailLine extends JComponent {
        private static final String ARROW = " → ";
        private static final String ELLIPSIS = "...";
        private final String buy;
        private final String sell;

        DetailLine(String buy, String sell) {
            this.buy = buy;
            this.sell = sell;
            setFont(FontManager.getRunescapeSmallFont());
            setForeground(new JLabel().getForeground());
            setAlignmentX(Component.LEFT_ALIGNMENT);
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(1, getFontMetrics(getFont()).getHeight());
        }

        @Override
        public Dimension getMinimumSize() {
            return getPreferredSize();
        }

        @Override
        public Dimension getMaximumSize() {
            return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setFont(getFont());
            FontMetrics fm = g2.getFontMetrics();
            String full = buy + ARROW + sell;
            int keep = full.length();
            if (fm.stringWidth(full) > getWidth()) {
                keep = 0;
                while (keep < full.length() && fm.stringWidth(full.substring(0, keep + 1) + ELLIPSIS) <= getWidth()) {
                    keep++;
                }
            }
            int baseline = fm.getAscent();
            int x = 0;
            int start = 0;
            String[] parts = {buy, ARROW, sell};
            Color[] colors = {Color.decode(BUY_COLOR), getForeground(), Color.decode(SELL_COLOR)};
            for (int i = 0; i < parts.length && start < keep; i++) {
                int end = Math.min(start + parts[i].length(), keep);
                String piece = full.substring(start, end);
                if (end == keep && keep < full.length()) {
                    piece += ELLIPSIS;
                }
                g2.setColor(colors[i]);
                g2.drawString(piece, x, baseline);
                x += fm.stringWidth(piece);
                start += parts[i].length();
            }
            g2.dispose();
        }
    }
}
