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
import javax.swing.ScrollPaneConstants;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Image;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.IntFunction;

/**
 * The Watchlist view (Webull layout): grouped watchlist on the left, the chart panel in the middle, the quote panel
 * on the right and the Grand Exchange offers panel along the bottom. Swing thread only.
 */
final class WatchlistView extends JPanel {

    private static final int LIST_WIDTH = 270;
    private static final int QUOTE_WIDTH = 330;
    private static final int ROW_HEIGHT = 48;
    private static final Color SELECTED_ROW = new Color(0x3a3020);

    private final IntFunction<TileModel> models;
    private final JPanel list = new JPanel();
    private final ChartPanel chartPanel;
    private final QuotePanel quotePanel;
    private final OffersPanel offers = new OffersPanel();
    private final BorderLayout layout = new BorderLayout(0, 8);
    private final BorderLayout mainLayout = new BorderLayout(8, 0);
    private final JScrollPane listScroll;
    private final JPanel quoteHolder;
    private final JPanel main;
    private double scale = UiScale.DEFAULT;
    private List<String> labels = new ArrayList<>();
    private List<List<Integer>> ids = new ArrayList<>();
    private final Set<String> folded = new HashSet<>();
    private LiveChart.Style style = LiveChart.Style.LINE;
    private boolean volume = true;
    private boolean offerLine = true;
    private int selected = -1;
    private PinControl pinControl;
    private int preferred = -1;
    /** True once the player chose an item, so the preferred one no longer takes over. */
    private boolean picked;

    WatchlistView(Image coinIcon, IntFunction<TileModel> models) {
        super();
        setLayout(layout);
        this.models = models;
        setBackground(LiveGraphsTheme.BG);
        applyBorder();

        list.setOpaque(false);
        list.setLayout(new BoxLayout(list, BoxLayout.Y_AXIS));
        JPanel listHolder = new JPanel(new BorderLayout());
        listHolder.setOpaque(false);
        listHolder.add(list, BorderLayout.NORTH);
        listScroll = new JScrollPane(listHolder, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        listScroll.getViewport().setBackground(LiveGraphsTheme.PANEL);
        TrackWidthPanel.handOverWheel(listScroll); // the window scrolls it and zooms on Ctrl+wheel
        listScroll.setFocusable(true);
        keys(listScroll);

        chartPanel = new ChartPanel(coinIcon, null);
        chartPanel.setBigTitle(true);
        quotePanel = new QuotePanel(coinIcon);
        quotePanel.setProminent(true);
        quoteHolder = new JPanel(new BorderLayout());
        quoteHolder.setOpaque(false);
        quoteHolder.add(quotePanel, BorderLayout.NORTH);

        main = new JPanel(mainLayout);
        main.setOpaque(false);
        main.add(listScroll, BorderLayout.WEST);
        main.add(chartPanel, BorderLayout.CENTER);
        main.add(quoteHolder, BorderLayout.EAST);
        add(main, BorderLayout.CENTER);
        add(offers, BorderLayout.SOUTH);
        applySizes();
    }

    private int px(int base) {
        return UiScale.px(base, scale);
    }

    private void applyBorder() {
        setBorder(BorderFactory.createEmptyBorder(px(6), px(10), px(10), px(10)));
    }

    /** The fixed widths and heights of the panes and the list scroll pane's border, from the current scale. */
    private void applySizes() {
        layout.setVgap(px(8));
        mainLayout.setHgap(px(8));
        listScroll.setBorder(BorderFactory.createCompoundBorder(LiveGraphsTheme.bevel(),
                BorderFactory.createEmptyBorder(px(4), px(4), px(4), px(4))));
        listScroll.getVerticalScrollBar().setUnitIncrement(px(24));
        listScroll.setPreferredSize(new Dimension(px(LIST_WIDTH), 10));
        quoteHolder.setPreferredSize(new Dimension(px(QUOTE_WIDTH), 10));
        main.setPreferredSize(new Dimension(10, px(560)));
    }

    /** Every font, row height, width and distance multiplies by the window's UI scale (Ctrl+wheel zoom). */
    void setScale(double newScale) {
        scale = UiScale.clamp(newScale);
        applyBorder();
        applySizes();
        chartPanel.setScale(scale);
        quotePanel.setScale(scale);
        offers.setScale(scale);
        refresh();
    }

    void setLook(LiveChart.Style style, boolean volume, boolean offerLine) {
        this.style = style;
        this.volume = volume;
        this.offerLine = offerLine;
        refresh();
    }

    void setPinControl(PinControl control) {
        this.pinControl = control;
    }

    int selectedItem() {
        return selected;
    }

    /** The item to select when nothing is selected yet (the suggestion, when "open the suggestion first" is on). */
    void setPreferred(int itemId) {
        preferred = itemId;
    }

    /** Selects an item (the menu's "Flip Assistant graph") and shows its chart; the player's pick wins from now on. */
    void showItem(int itemId) {
        picked = true;
        if (itemId > 0 && flat().contains(itemId)) {
            selected = itemId;
            refresh();
        }
    }

    void setOffers(List<OfferRows.Active> active, List<OfferRows.Done> done, List<OfferRows.Cancelled> cancelled) {
        offers.setData(active, done, cancelled);
    }

    void setCancelled(List<OfferRows.Cancelled> cancelled) {
        offers.setCancelled(cancelled);
    }

    void setColumns(List<String> newLabels, List<List<Integer>> newIds) {
        List<Integer> old = flat();
        labels = new ArrayList<>(newLabels);
        ids = new ArrayList<>();
        for (List<Integer> l : newIds) {
            ids.add(new ArrayList<>(l));
        }
        List<Integer> all = flat();
        if (!picked && preferred > 0 && all.contains(preferred)) {
            selected = preferred;
        } else if (selected <= 0 || !all.contains(selected)) {
            selected = all.isEmpty() ? -1 : all.get(nextIndex(old, selected, all.size()));
        }
        refresh();
    }

    /** Where to land when {@code gone} left the list: the item that took its place (the next one), held at the end. */
    static int nextIndex(List<Integer> old, int gone, int newSize) {
        int at = old.indexOf(gone);
        return at < 0 ? 0 : Math.max(0, Math.min(newSize - 1, at));
    }

    /** The visible items in list order (folded groups are skipped). */
    private List<Integer> visibleFlat() {
        List<Integer> all = new ArrayList<>();
        for (int i = 0; i < labels.size(); i++) {
            if (!folded.contains(labels.get(i))) {
                all.addAll(ids.get(i));
            }
        }
        return all;
    }

    private List<Integer> flat() {
        List<Integer> all = new ArrayList<>();
        for (List<Integer> l : ids) {
            all.addAll(l);
        }
        return all;
    }

    /** The item {@code delta} places from {@code current} in {@code order}, held at the ends; the first item for none. */
    static int step(List<Integer> order, int current, int delta) {
        if (order.isEmpty()) {
            return -1;
        }
        int at = order.indexOf(current);
        if (at < 0) {
            return order.get(0);
        }
        return order.get(Math.max(0, Math.min(order.size() - 1, at + delta)));
    }

    /** Builds the list again from the current data and refreshes the chart and quote panels. */
    void refresh() {
        list.removeAll();
        for (int i = 0; i < labels.size(); i++) {
            final String label = labels.get(i);
            boolean isFolded = folded.contains(label);
            JComponent header = LiveGraphsTheme.panelHeader((isFolded ? "+ " : "- ") + label,
                    String.valueOf(ids.get(i).size()), null, scale);
            header.setAlignmentX(Component.LEFT_ALIGNMENT);
            header.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            header.addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent e) {
                    if (!folded.remove(label)) {
                        folded.add(label);
                    }
                    refresh();
                }
            });
            list.add(header);
            if (isFolded) {
                continue;
            }
            for (Integer id : ids.get(i)) {
                TileModel m = models.apply(id);
                if (m != null) {
                    list.add(row(ListRow.of(m)));
                }
            }
        }
        TileModel sel = selected > 0 ? models.apply(selected) : null;
        if (sel != null) {
            chartPanel.setPinTarget(sel.itemId, sel.pinned, pinControl);
            SideDrawer.fill(chartPanel, quotePanel, sel, style, volume, offerLine);
        }
        chartPanel.setVisible(sel != null);
        quotePanel.setVisible(sel != null);
        list.revalidate();
        list.repaint();
        revalidate();
        repaint();
    }

    private JPanel row(ListRow r) {
        JPanel p = new JPanel();
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, LiveGraphsTheme.GRID),
                BorderFactory.createEmptyBorder(px(3), px(6), px(3), px(6))));
        p.setPreferredSize(new Dimension(10, px(ROW_HEIGHT)));
        p.setMaximumSize(new Dimension(Integer.MAX_VALUE, px(ROW_HEIGHT)));
        p.setOpaque(r.itemId == selected);
        p.setBackground(SELECTED_ROW);

        JPanel top = new JPanel(new BorderLayout(px(6), 0));
        top.setOpaque(false);
        JPanel name = new JPanel();
        name.setOpaque(false);
        name.setLayout(new BoxLayout(name, BoxLayout.X_AXIS));
        if (r.icon != null) {
            name.add(new LiveGraphsTheme.ItemIcon(r.icon, px(CardTile.ICON_SIZE)));
            name.add(Box.createHorizontalStrut(px(6)));
        }
        JLabel n = new JLabel(r.name);
        n.setFont(LiveGraphsTheme.boldFont(scale));
        n.setForeground(LiveGraphsTheme.FG);
        name.add(n);
        top.add(name, BorderLayout.CENTER);
        JLabel price = new JLabel(r.last == null ? "-" : LiveFmt.gp(r.last), JLabel.RIGHT);
        price.setFont(LiveGraphsTheme.font(scale));
        price.setForeground(LiveGraphsTheme.moveColor(r.change));
        top.add(price, BorderLayout.EAST);

        JPanel bottom = new JPanel(new BorderLayout(px(6), 0));
        bottom.setOpaque(false);
        JLabel status = new JLabel(r.statusLine);
        status.setFont(LiveGraphsTheme.smallFont(scale));
        status.setForeground(LiveGraphsTheme.MUTED);
        JPanel statusBox = new JPanel();
        statusBox.setOpaque(false);
        statusBox.setLayout(new BoxLayout(statusBox, BoxLayout.X_AXIS));
        statusBox.add(status);
        JComponent alch = LiveGraphsTheme.alchChip(r.alchEach, r.margin, scale);
        if (alch != null) {
            statusBox.add(Box.createHorizontalStrut(px(6)));
            statusBox.add(alch);
        }
        bottom.add(statusBox, BorderLayout.CENTER);
        JLabel change = new JLabel(r.change == null ? "" : (r.change >= 0 ? "▲ " : "▼ ") + LiveFmt.pct(r.change),
                JLabel.RIGHT);
        change.setFont(LiveGraphsTheme.smallFont(scale));
        change.setForeground(LiveGraphsTheme.moveColor(r.change));
        bottom.add(change, BorderLayout.EAST);

        p.add(top);
        p.add(bottom);

        final int id = r.itemId;
        MouseAdapter click = new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                select(id);
            }
        };
        listen(p, click);
        PinControl.attach(p, id, pinControl);
        p.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return p;
    }

    private static void listen(JComponent root, MouseAdapter click) {
        root.addMouseListener(click);
        for (Component c : root.getComponents()) {
            if (c instanceof JComponent) {
                listen((JComponent) c, click);
            }
        }
    }

    private void keys(JComponent target) {
        target.getInputMap(WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(KeyEvent.VK_DOWN, 0), "next");
        target.getInputMap(WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(KeyEvent.VK_UP, 0), "prev");
        target.getActionMap().put("next", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                move(1);
            }
        });
        target.getActionMap().put("prev", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                move(-1);
            }
        });
    }

    private void move(int delta) {
        if (!isShowing()) {
            return;
        }
        select(step(visibleFlat(), selected, delta));
    }

    private void select(int itemId) {
        if (itemId <= 0 || itemId == selected) {
            return;
        }
        selected = itemId;
        picked = true;
        refresh();
    }
}
