package com.flipassistant.ui.livegraphs;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntFunction;
import java.util.function.IntPredicate;

/**
 * "Your alch items": the player's own items that have a high alch value (the same groups and data the List view
 * gets), laid out like the List page's rows (built from {@link ListRow}, same columns and colours) plus one extra
 * column, "Alch / cast". Hidden while nothing qualifies. Swing thread only.
 */
final class AlchMineView extends JPanel {

    private static final String[] HEAD = {"Item", "Status", "Last", "Change", "Buy at", "Sell at", "Margin", "Vol 1h",
            "Limit", "Alch / cast", "Trend"};
    private static final int[] WIDTH = {190, 190, 90, 80, 100, 100, 200, 80, 70, 100, 90};
    private static final int ALCH_COL = 9;
    private static final int TREND_COL = 10;
    private static final int ROW_HEIGHT = 26;

    private final IntFunction<TileModel> models;
    private final IntPredicate hasAlch;
    private final IntFunction<Long> profitOf;
    private List<String> labels = new ArrayList<>();
    private List<List<Integer>> ids = new ArrayList<>();
    private final List<Integer> shown = new ArrayList<>();

    /**
     * @param models   the data of an item, as the List view gets it (null for an item without a card)
     * @param hasAlch  true for an item that has a high alch value
     * @param profitOf the profit of one cast of an item right now; null when its price is unknown
     */
    AlchMineView(IntFunction<TileModel> models, IntPredicate hasAlch, IntFunction<Long> profitOf) {
        this.models = models;
        this.hasAlch = hasAlch;
        this.profitOf = profitOf;
        setOpaque(false);
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setVisible(false);
    }

    /** The List view's groups (labels and item ids per group). */
    void setGroups(List<String> newLabels, List<List<Integer>> newIds) {
        labels = new ArrayList<>(newLabels);
        ids = new ArrayList<>();
        for (List<Integer> l : newIds) {
            ids.add(new ArrayList<>(l));
        }
        refresh();
    }

    /** The item ids listed now, group by group, in row order. */
    List<Integer> shownItems() {
        return new ArrayList<>(shown);
    }

    /** Builds the rows again from the current data. */
    void refresh() {
        removeAll();
        shown.clear();
        boolean titled = false;
        for (int i = 0; i < labels.size(); i++) {
            List<TileModel> group = new ArrayList<>();
            for (Integer id : ids.get(i)) {
                if (hasAlch.test(id)) {
                    TileModel m = models.apply(id);
                    if (m != null) {
                        group.add(m);
                    }
                }
            }
            if (group.isEmpty()) {
                continue;
            }
            if (!titled) {
                add(headRow());
                titled = true;
            }
            JComponent header = LiveGraphsTheme.panelHeader(labels.get(i), String.valueOf(group.size()), null);
            header.setAlignmentX(Component.LEFT_ALIGNMENT);
            add(header);
            for (TileModel m : group) {
                add(dataRow(m, ListRow.of(m)));
                shown.add(m.itemId);
            }
        }
        if (titled) {
            add(Box.createVerticalStrut(10));
        }
        setVisible(titled);
        revalidate();
        repaint();
    }

    private JPanel headRow() {
        JPanel p = line(false);
        for (int i = 0; i < HEAD.length; i++) {
            p.add(cell(HEAD[i], i, LiveGraphsTheme.MUTED, i >= 2 && i != 3 && i != TREND_COL));
        }
        return p;
    }

    private PinControl pinControl;

    /** What the rows' right-click Pin / Unpin menu uses; the rows are built again. */
    void setPinControl(PinControl control) {
        this.pinControl = control;
        refresh();
    }

    private JPanel dataRow(TileModel m, ListRow r) {
        JPanel p = line(true);
        p.add(itemCell(r));
        p.add(cell(r.statusLine, 1, LiveGraphsTheme.MUTED, false));
        p.add(cell(r.last == null ? "-" : LiveFmt.gp(r.last), 2, LiveGraphsTheme.moveColor(r.change), true));
        p.add(pillCell(r));
        p.add(cell(ListRow.priceWithMove(r.buyAt, r.buyMove), 4, LiveGraphsTheme.moveColor((double) r.buyMove), true));
        p.add(cell(ListRow.priceWithMove(r.sellAt, r.sellMove), 5, LiveGraphsTheme.moveColor((double) r.sellMove), true));
        p.add(marginCell(r));
        p.add(cell(r.volume1h > 0 ? LiveFmt.gpShort(r.volume1h) : "-", 7, LiveGraphsTheme.FG, true));
        p.add(cell(r.limit == null ? "-" : LiveFmt.gp(r.limit), 8, LiveGraphsTheme.FG, true));
        Long alch = profitOf.apply(r.itemId);
        p.add(cell(alch == null ? "-" : TileText.signed(alch), ALCH_COL,
                alch == null ? LiveGraphsTheme.MUTED : alch > 0 ? LiveGraphsTheme.UP : alch < 0 ? LiveGraphsTheme.DOWN
                        : LiveGraphsTheme.FG, true));
        LiveChart spark = ChartFactory.create(LiveChart.Mode.SPARK);
        spark.setStyle(LiveChart.Style.LINE);
        spark.setRange(m.range);
        spark.setPoints(r.points);
        spark.setPreferredSize(new Dimension(WIDTH[TREND_COL], ROW_HEIGHT - 4));
        spark.setMaximumSize(spark.getPreferredSize());
        p.add(spark);
        p.add(Box.createHorizontalGlue());
        PinControl.attach(p, m.itemId, pinControl);
        return p;
    }

    private JPanel itemCell(ListRow r) {
        JPanel item = new JPanel();
        item.setOpaque(false);
        item.setLayout(new BoxLayout(item, BoxLayout.X_AXIS));
        item.setPreferredSize(new Dimension(WIDTH[0], ROW_HEIGHT));
        item.setMaximumSize(item.getPreferredSize());
        if (r.icon != null) {
            item.add(new LiveGraphsTheme.ItemIcon(r.icon, Math.min(CardTile.ICON_SIZE, ROW_HEIGHT - 2)));
            item.add(Box.createHorizontalStrut(6));
        }
        JLabel name = new JLabel(r.name);
        name.setFont(LiveGraphsTheme.boldFont());
        name.setForeground(LiveGraphsTheme.FG);
        item.add(name);
        return item;
    }

    private JPanel marginCell(ListRow r) {
        JPanel cell = new JPanel();
        cell.setOpaque(false);
        cell.setLayout(new BoxLayout(cell, BoxLayout.X_AXIS));
        cell.setPreferredSize(new Dimension(WIDTH[6], ROW_HEIGHT));
        cell.setMaximumSize(cell.getPreferredSize());
        cell.add(Box.createHorizontalGlue());
        JComponent chip = LiveGraphsTheme.alchChip(r.alchEach, r.margin);
        if (chip != null) {
            cell.add(chip);
        }
        JLabel margin = cell(r.margin == null ? "-" : TileText.signed(r.margin), 6,
                r.margin == null ? LiveGraphsTheme.MUTED : LiveGraphsTheme.moveColor((double) r.margin), true);
        margin.setPreferredSize(new Dimension(90, ROW_HEIGHT));
        margin.setMaximumSize(margin.getPreferredSize());
        cell.add(margin);
        return cell;
    }

    private JPanel pillCell(ListRow r) {
        // GridBag, not Box: a BoxLayout cell gave the pill only half its height (the same fix as the List view)
        JPanel cell = new JPanel(new GridBagLayout());
        cell.setOpaque(false);
        cell.setPreferredSize(new Dimension(WIDTH[3], ROW_HEIGHT));
        cell.setMaximumSize(cell.getPreferredSize());
        if (r.change != null) {
            GridBagConstraints at = new GridBagConstraints();
            at.anchor = GridBagConstraints.WEST;
            at.weightx = 1;
            cell.add(new LiveGraphsTheme.ChangePill(r.change), at);
        }
        return cell;
    }

    private JPanel line(boolean data) {
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setLayout(new BoxLayout(p, BoxLayout.X_AXIS));
        p.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, data ? LiveGraphsTheme.GRID : LiveGraphsTheme.BEVEL_LIGHT));
        int sum = 0;
        for (int w : WIDTH) {
            sum += w;
        }
        p.setPreferredSize(new Dimension(sum, ROW_HEIGHT));
        p.setMaximumSize(new Dimension(Integer.MAX_VALUE, ROW_HEIGHT));
        return p;
    }

    private JLabel cell(String text, int col, Color color, boolean right) {
        JLabel l = new JLabel(text, right ? JLabel.RIGHT : JLabel.LEFT);
        l.setFont(col == 1 ? LiveGraphsTheme.smallFont() : LiveGraphsTheme.font());
        l.setForeground(color);
        l.setPreferredSize(new Dimension(WIDTH[col], ROW_HEIGHT));
        l.setMaximumSize(l.getPreferredSize());
        l.setBorder(BorderFactory.createEmptyBorder(0, 4, 0, 4));
        return l;
    }
}
