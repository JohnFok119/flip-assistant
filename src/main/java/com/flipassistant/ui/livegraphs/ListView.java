package com.flipassistant.ui.livegraphs;

import com.flipassistant.ui.UiScale;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.KeyStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Image;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntFunction;

/**
 * The List view: a dense table of every item, grouped under the Customize columns, plus the side drawer of the
 * selected row. Click or Enter on a row opens the drawer. Swing thread only.
 */
final class ListView extends JPanel {

    private static final String[] HEAD = {"Item", "Status", "Last", "Change", "Buy at", "Sell at", "Margin", "Vol 1h",
            "Limit", "Trend"};
    private static final int[] WIDTH = {190, 190, 90, 80, 100, 100, 200, 80, 70, 90};
    private static final int ROW_HEIGHT = 26;
    private static final int ROW_HEIGHT_COMPACT = 20;
    private static final Color SELECTED_ROW = new Color(0x3a3020);

    private final IntFunction<TileModel> models;
    private final JPanel table = new JPanel();
    private final SideDrawer drawer;
    private final JScrollPane leftScroll;
    private List<String> labels = new ArrayList<>();
    private List<List<Integer>> ids = new ArrayList<>();
    private LiveChart.Style style = LiveChart.Style.LINE;
    private boolean volume = true;
    private boolean offerLine = true;
    private boolean compact;
    private int selected = -1;
    private double scale = UiScale.DEFAULT;
    private final BorderLayout layout = new BorderLayout(8, 0);
    private PinControl pinControl;

    ListView(Image coinIcon, IntFunction<TileModel> models) {
        super();
        setLayout(layout);
        this.models = models;
        setBackground(LiveGraphsTheme.BG);
        applyBorder();
        table.setOpaque(false);
        table.setLayout(new BoxLayout(table, BoxLayout.Y_AXIS));
        TrackWidthPanel holder = new TrackWidthPanel();
        holder.add(table, BorderLayout.NORTH);
        leftScroll = TrackWidthPanel.scrollPane(holder, LiveGraphsTheme.BG); // scrolls on its own; the drawer stays put
        add(leftScroll, BorderLayout.CENTER);
        drawer = new SideDrawer(coinIcon, this::closeDrawer);
        add(drawer, BorderLayout.EAST);
    }

    private int px(int base) {
        return UiScale.px(base, scale);
    }

    private int width(int col) {
        return px(WIDTH[col]);
    }

    private void applyBorder() {
        setBorder(BorderFactory.createEmptyBorder(px(6), px(10), px(10), px(10)));
    }

    /** Every font, row height, column width and distance multiplies by the window's UI scale (Ctrl+wheel zoom). */
    void setScale(double newScale) {
        scale = UiScale.clamp(newScale);
        layout.setHgap(px(8));
        applyBorder();
        drawer.setScale(scale);
        refresh();
    }

    void setLook(LiveChart.Style style, boolean volume, boolean offerLine) {
        this.style = style;
        this.volume = volume;
        this.offerLine = offerLine;
        refresh();
    }

    void setCompact(boolean value) {
        compact = value;
        refresh();
    }

    /** The pane the table scrolls in (the drawer stays on screen). */
    JScrollPane leftScroll() {
        return leftScroll;
    }

    void setPinControl(PinControl control) {
        this.pinControl = control;
    }

    int selectedItem() {
        return selected;
    }

    void setColumns(List<String> newLabels, List<List<Integer>> newIds) {
        labels = new ArrayList<>(newLabels);
        ids = new ArrayList<>();
        boolean found = false;
        for (List<Integer> l : newIds) {
            ids.add(new ArrayList<>(l));
            found |= l.contains(selected);
        }
        if (!found) {
            selected = -1;
        }
        refresh();
    }

    /** Builds the table again from the current data and refreshes the open drawer. */
    void refresh() {
        table.removeAll();
        table.add(headRow());
        for (int i = 0; i < labels.size(); i++) {
            JComponent header = LiveGraphsTheme.panelHeader(labels.get(i), String.valueOf(ids.get(i).size()), null, scale);
            header.setAlignmentX(Component.LEFT_ALIGNMENT);
            table.add(header);
            for (Integer id : ids.get(i)) {
                TileModel m = models.apply(id);
                if (m != null) {
                    table.add(dataRow(m, ListRow.of(m)));
                }
            }
        }
        drawer.show(selected > 0 ? models.apply(selected) : null, style, volume, offerLine);
        table.revalidate();
        table.repaint();
        revalidate();
        repaint();
    }

    private JPanel headRow() {
        JPanel p = line(false);
        for (int i = 0; i < HEAD.length; i++) {
            p.add(cell(HEAD[i], i, LiveGraphsTheme.MUTED, i >= 2 && i != 3 && i != 9));
        }
        return p;
    }

    private JPanel dataRow(TileModel m, ListRow r) {
        JPanel p = line(true);
        if (r.itemId == selected) {
            p.setBackground(SELECTED_ROW);
            p.setOpaque(true);
        }
        p.add(itemCell(r));
        p.add(cell(r.statusLine, 1, LiveGraphsTheme.MUTED, false));
        p.add(cell(r.last == null ? "-" : LiveFmt.gp(r.last), 2, LiveGraphsTheme.moveColor(r.change), true));
        p.add(pillCell(r));
        p.add(cell(ListRow.priceWithMove(r.buyAt, r.buyMove), 4, LiveGraphsTheme.moveColor((double) r.buyMove), true));
        p.add(cell(ListRow.priceWithMove(r.sellAt, r.sellMove), 5, LiveGraphsTheme.moveColor((double) r.sellMove), true));
        p.add(marginCell(r));
        p.add(cell(r.volume1h > 0 ? LiveFmt.gpShort(r.volume1h) : "-", 7, LiveGraphsTheme.FG, true));
        p.add(cell(r.limit == null ? "-" : LiveFmt.gp(r.limit), 8, LiveGraphsTheme.FG, true));
        LiveChart spark = ChartFactory.create(LiveChart.Mode.SPARK);
        spark.setStyle(LiveChart.Style.LINE);
        spark.setRange(m.range);
        spark.setPoints(r.points);
        spark.setPreferredSize(new Dimension(width(9), rowHeight() - px(4)));
        spark.setMaximumSize(spark.getPreferredSize());
        p.add(spark);
        p.add(Box.createHorizontalGlue());

        int id = r.itemId;
        MouseAdapter click = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) { // not mouseClicked: AWT drops it when the rows were rebuilt meanwhile
                if (e.getButton() == MouseEvent.BUTTON1) {
                    select(id);
                }
            }
        };
        listen(p, click);
        PinControl.attach(p, id, pinControl);
        p.setFocusable(true);
        p.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        p.getInputMap(WHEN_FOCUSED).put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "open");
        p.getActionMap().put("open", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                select(id);
            }
        });
        return p;
    }

    private JPanel itemCell(ListRow r) {
        JPanel item = new JPanel();
        item.setOpaque(false);
        item.setLayout(new BoxLayout(item, BoxLayout.X_AXIS));
        item.setPreferredSize(new Dimension(width(0), rowHeight()));
        item.setMaximumSize(item.getPreferredSize());
        if (r.icon != null) {
            item.add(new LiveGraphsTheme.ItemIcon(r.icon, Math.min(px(CardTile.ICON_SIZE), rowHeight() - px(2))));
            item.add(Box.createHorizontalStrut(px(6)));
        }
        JLabel name = new JLabel(r.name);
        name.setFont(LiveGraphsTheme.boldFont(scale));
        name.setForeground(LiveGraphsTheme.FG);
        item.add(name);
        return item;
    }

    /** The margin at the right of its cell and, when high alch beats the flip, the gold chip before it. */
    private JPanel marginCell(ListRow r) {
        JPanel cell = new JPanel();
        cell.setOpaque(false);
        cell.setLayout(new BoxLayout(cell, BoxLayout.X_AXIS));
        cell.setPreferredSize(new Dimension(width(6), rowHeight()));
        cell.setMaximumSize(cell.getPreferredSize());
        cell.add(Box.createHorizontalGlue());
        JComponent alch = LiveGraphsTheme.alchChip(r.alchEach, r.margin, scale);
        if (alch != null) {
            cell.add(alch);
        }
        JLabel margin = cell(r.margin == null ? "-" : TileText.signed(r.margin), 6,
                r.margin == null ? LiveGraphsTheme.MUTED : LiveGraphsTheme.moveColor((double) r.margin), true);
        margin.setPreferredSize(new Dimension(px(90), rowHeight()));
        margin.setMaximumSize(margin.getPreferredSize());
        cell.add(margin);
        return cell;
    }

    private JPanel pillCell(ListRow r) {
        // GridBag, not Box: a BoxLayout cell gave the pill only half its height (clipping the text), because the
        // cell's computed vertical alignment came out as 0. GridBag keeps the pill at full height, centered.
        JPanel cell = new JPanel(new GridBagLayout());
        cell.setOpaque(false);
        cell.setPreferredSize(new Dimension(width(3), rowHeight()));
        cell.setMaximumSize(cell.getPreferredSize());
        if (r.change != null) {
            GridBagConstraints at = new GridBagConstraints();
            at.anchor = GridBagConstraints.WEST;
            at.weightx = 1;
            cell.add(new LiveGraphsTheme.ChangePill(r.change, scale), at);
        }
        return cell;
    }

    private static void listen(JComponent root, MouseAdapter click) {
        root.addMouseListener(click);
        for (Component c : root.getComponents()) {
            if (c instanceof JComponent) {
                listen((JComponent) c, click);
            }
        }
    }

    private JPanel line(boolean data) {
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setLayout(new BoxLayout(p, BoxLayout.X_AXIS));
        p.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, data ? LiveGraphsTheme.GRID : LiveGraphsTheme.BEVEL_LIGHT));
        p.setPreferredSize(new Dimension(sum(), rowHeight()));
        p.setMaximumSize(new Dimension(Integer.MAX_VALUE, rowHeight()));
        return p;
    }

    private int rowHeight() {
        return px(compact ? ROW_HEIGHT_COMPACT : ROW_HEIGHT);
    }

    private int sum() {
        int s = 0;
        for (int i = 0; i < WIDTH.length; i++) {
            s += width(i);
        }
        return s;
    }

    private JLabel cell(String text, int col, Color color, boolean right) {
        JLabel l = new JLabel(text, right ? JLabel.RIGHT : JLabel.LEFT);
        l.setFont(col == 1 ? LiveGraphsTheme.smallFont(scale) : LiveGraphsTheme.font(scale));
        l.setForeground(color);
        l.setPreferredSize(new Dimension(width(col), rowHeight()));
        l.setMaximumSize(l.getPreferredSize());
        l.setBorder(BorderFactory.createEmptyBorder(0, px(4), 0, px(4)));
        return l;
    }

    private void select(int itemId) {
        selected = itemId;
        refresh();
    }

    private void closeDrawer() {
        selected = -1;
        refresh();
    }
}
