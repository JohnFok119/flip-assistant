package com.flipassistant.ui;

import com.flipassistant.model.FlipManager;
import com.flipassistant.model.FlipV2;
import lombok.extern.slf4j.Slf4j;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.atomic.AtomicLong;

/**
 * The "FLIPS" list at the bottom of the Flips tab: the player's flips, newest first, in the Profit log's row
 * format ({@link FlipRowText}). Shows {@link #PAGE} rows, with a "Show more" link that loads that many more.
 *
 * <p>The flips come from {@link FlipManager#getPageFlips} (the same source as the Profit log's recent flips) and
 * are read on the executor, never on the Swing thread. The rows are rebuilt on the Swing thread, and only when
 * the text of the rows changed.
 */
@Slf4j
public class FlipsListPanel extends JPanel {

    static final int PAGE = 50;

    private final FlipManager flipManager;
    private final ScheduledExecutorService executorService;
    private final JPanel rows = new JPanel();
    private final JLabel showMore = new JLabel("Show more");
    private final AtomicLong generation = new AtomicLong();

    // Swing thread only
    private int shown = PAGE;
    private List<String> lastKey = new ArrayList<>();

    public FlipsListPanel(FlipManager flipManager, ScheduledExecutorService executorService) {
        this.flipManager = flipManager;
        this.executorService = executorService;
        setLayout(new BorderLayout());
        setBackground(ColorScheme.DARK_GRAY_COLOR);

        JLabel heading = new JLabel("FLIPS");
        heading.setForeground(PanelStyle.MUTED);
        heading.setFont(FontManager.getRunescapeFont());
        heading.setBorder(BorderFactory.createEmptyBorder(6, 8, 2, 8));
        add(heading, BorderLayout.NORTH);

        rows.setLayout(new BoxLayout(rows, BoxLayout.Y_AXIS));
        rows.setOpaque(false);
        add(rows, BorderLayout.CENTER);

        showMore.setForeground(PanelStyle.BLUE);
        showMore.setFont(FontManager.getRunescapeFont());
        showMore.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        showMore.setBorder(BorderFactory.createEmptyBorder(4, 8, 6, 8));
        showMore.setVisible(false);
        showMore.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                shown += PAGE;
                reload();
            }
        });
        add(showMore, BorderLayout.SOUTH);
        setFlips(List.of(), false);
    }

    /** Reads the flips off the Swing thread, then shows them. Swing thread, whenever flips may have changed. */
    public void reload() {
        final long gen = generation.incrementAndGet();
        final int want = shown;
        executorService.submit(() -> {
            try {
                // one more than shown, to know whether "Show more" is needed
                List<FlipV2> flips = new ArrayList<>(flipManager.getPageFlips(1, want + 1));
                SwingUtilities.invokeLater(() -> {
                    if (gen != generation.get()) {
                        return;
                    }
                    boolean more = flips.size() > shown;
                    setFlips(more ? flips.subList(0, shown) : flips, more);
                });
            } catch (RuntimeException e) {
                log.warn("could not read the flips for the Flips tab list", e);
            }
        });
    }

    /** Shows these flips (newest first) and the "Show more" link. Swing thread only. */
    void setFlips(List<FlipV2> flips, boolean more) {
        List<String> key = new ArrayList<>();
        List<FlipRowText> texts = new ArrayList<>();
        for (FlipV2 f : flips) {
            FlipRowText t = FlipRowText.forList(f);
            texts.add(t);
            key.add(t.title + "|" + t.buy + "|" + t.sell + "|" + t.tax + "|" + t.profit);
        }
        showMore.setVisible(more);
        if (key.equals(lastKey) && !texts.isEmpty()) {
            return;
        }
        lastKey = key;
        rows.removeAll();
        if (texts.isEmpty()) {
            JLabel none = new JLabel("No flips yet");
            none.setForeground(PanelStyle.MUTED);
            none.setFont(FontManager.getRunescapeFont());
            none.setBorder(BorderFactory.createEmptyBorder(4, 8, 6, 8));
            rows.add(none);
        }
        for (FlipRowText t : texts) {
            rows.add(row(t));
        }
        rows.revalidate();
        rows.repaint();
    }

    private JPanel row(FlipRowText t) {
        JPanel row = new JPanel();
        row.setLayout(new BoxLayout(row, BoxLayout.Y_AXIS));
        row.setBackground(ColorScheme.DARK_GRAY_COLOR);
        row.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, ColorScheme.DARKER_GRAY_COLOR),
                BorderFactory.createEmptyBorder(4, 8, 4, 8)));

        row.add(line(t.title, Color.WHITE, false));
        if (!t.holding) {
            JPanel profitAndTax = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 4, 0));
            profitAndTax.setOpaque(false);
            JLabel profit = new JLabel(t.profit);
            profit.setFont(FontManager.getRunescapeBoldFont());
            profit.setForeground(t.profitGp < 0 ? PanelStyle.RED : t.profitGp > 0 ? PanelStyle.GREEN : PanelStyle.TEXT);
            JLabel tax = new JLabel(t.tax);
            tax.setFont(FontManager.getRunescapeFont());
            tax.setForeground(PanelStyle.MUTED);
            profitAndTax.add(profit);
            profitAndTax.add(tax);
            profitAndTax.setAlignmentX(Component.LEFT_ALIGNMENT);
            row.add(profitAndTax);
        }
        row.add(line(t.buy, PanelStyle.MUTED, false));
        row.add(line("→ " + t.sell, PanelStyle.MUTED, false));
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
        return row;
    }

    private static JComponent line(String text, Color color, boolean bold) {
        JLabel label = new JLabel(text);
        label.setForeground(color);
        label.setFont(bold ? FontManager.getRunescapeBoldFont() : FontManager.getRunescapeFont());
        label.setAlignmentX(Component.LEFT_ALIGNMENT);
        return label;
    }
}
