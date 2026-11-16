package com.flipassistant.ui.livegraphs;

import com.flipassistant.ui.UiScale;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.GridLayout;
import java.awt.Image;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntFunction;

/**
 * The Cards view: up to three columns of tiles and, on the right, the side drawer (chart panel and quote panel) of
 * the selected tile. Swing thread only. The window gives the columns with {@link #setColumns} and the data of an
 * item through the model function; {@link #refresh} pulls it again.
 */
final class CardsView extends JPanel {

    private final Image coinIcon;
    private final IntFunction<TileModel> models;
    private final JPanel columns = new JPanel();
    private final SideDrawer drawer;
    private final JScrollPane leftScroll;
    private final Map<Integer, CardTile> tiles = new HashMap<>();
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

    CardsView(Image coinIcon, IntFunction<TileModel> models) {
        super();
        setLayout(layout);
        this.coinIcon = coinIcon;
        this.models = models;
        setBackground(LiveGraphsTheme.BG);
        applyBorder();
        columns.setOpaque(false);
        columns.setLayout(new GridLayout(1, 1, 8, 0));
        TrackWidthPanel holder = new TrackWidthPanel();
        holder.add(columns, BorderLayout.NORTH);
        leftScroll = TrackWidthPanel.scrollPane(holder, LiveGraphsTheme.BG); // scrolls on its own; the drawer stays put
        add(leftScroll, BorderLayout.CENTER);

        drawer = new SideDrawer(coinIcon, this::closeDrawer);
        add(drawer, BorderLayout.EAST);
    }

    private int px(int base) {
        return UiScale.px(base, scale);
    }

    private void applyBorder() {
        setBorder(BorderFactory.createEmptyBorder(px(6), px(10), px(10), px(10)));
    }

    /** Every font, size and distance multiplies by the window's UI scale (Ctrl+wheel zoom); rebuilds the tiles. */
    void setScale(double newScale) {
        scale = UiScale.clamp(newScale);
        layout.setHgap(px(8));
        applyBorder();
        drawer.setScale(scale);
        for (CardTile t : tiles.values()) {
            t.setScale(scale);
        }
        layoutColumns();
        refresh();
    }

    /** The chart settings of the look: line or candles, volume bars, the offer line. */
    void setLook(LiveChart.Style style, boolean volume, boolean offerLine) {
        this.style = style;
        this.volume = volume;
        this.offerLine = offerLine;
        refresh();
    }

    void setCompact(boolean value) {
        compact = value;
        for (CardTile t : tiles.values()) {
            t.setCompact(value);
        }
        revalidate();
    }

    /** The pane the tiles scroll in (the drawer stays on screen). */
    JScrollPane leftScroll() {
        return leftScroll;
    }

    void setPinControl(PinControl control) {
        this.pinControl = control;
    }

    int selectedItem() {
        return selected;
    }

    /** Lays the columns out again when the items changed; always refreshes the data. */
    void setColumns(List<String> newLabels, List<List<Integer>> newIds) {
        boolean same = newLabels.equals(labels) && newIds.equals(ids);
        labels = new ArrayList<>(newLabels);
        ids = new ArrayList<>();
        for (List<Integer> l : newIds) {
            ids.add(new ArrayList<>(l));
        }
        if (!same) {
            tiles.keySet().removeIf(id -> !flat().contains(id));
            if (selected > 0 && !flat().contains(selected)) {
                selected = -1;
            }
            layoutColumns();
        }
        refresh();
    }

    private List<Integer> flat() {
        List<Integer> all = new ArrayList<>();
        for (List<Integer> l : ids) {
            all.addAll(l);
        }
        return all;
    }

    private void layoutColumns() {
        columns.removeAll();
        columns.setLayout(new GridLayout(1, Math.max(1, labels.size()), px(8), 0));
        for (int i = 0; i < labels.size(); i++) {
            JPanel col = new JPanel();
            col.setOpaque(false);
            col.setLayout(new BoxLayout(col, BoxLayout.Y_AXIS));
            JPanel head = (JPanel) LiveGraphsTheme.panelHeader(labels.get(i), String.valueOf(ids.get(i).size()), null, scale);
            head.setAlignmentX(Component.LEFT_ALIGNMENT);
            col.add(head);
            if (ids.get(i).isEmpty()) {
                JLabel none = new JLabel("Nothing here");
                none.setForeground(LiveGraphsTheme.MUTED);
                none.setFont(LiveGraphsTheme.smallFont(scale));
                none.setAlignmentX(Component.LEFT_ALIGNMENT);
                col.add(none);
            }
            for (Integer id : ids.get(i)) {
                CardTile tile = tiles.computeIfAbsent(id, k -> {
                    CardTile t = new CardTile(k, coinIcon, this::select, pinControl);
                    t.setScale(scale);
                    t.setCompact(compact);
                    return t;
                });
                tile.setAlignmentX(Component.LEFT_ALIGNMENT);
                col.add(tile);
                col.add(Box.createVerticalStrut(px(8)));
            }
            // the column stacks from the top: its panel sits at NORTH of a wrapper that takes the spare height
            JPanel cell = new JPanel(new BorderLayout());
            cell.setOpaque(false);
            cell.add(col, BorderLayout.NORTH);
            columns.add(cell);
        }
        columns.revalidate();
        columns.repaint();
    }

    /** Pulls the data of every tile (and of the open drawer) again. */
    void refresh() {
        for (CardTile tile : tiles.values()) {
            TileModel m = models.apply(tile.itemId());
            tile.setSelected(tile.itemId() == selected); // before update, so the label reads Close when it is open
            if (m != null) {
                tile.update(m, style, volume, offerLine, () -> toggle(tile.itemId()));
                // a tile must not grow past its preferred height inside the column
                tile.setMaximumSize(new Dimension(Integer.MAX_VALUE, tile.getPreferredSize().height));
            }
            tile.setSelected(tile.itemId() == selected);
        }
        refreshDrawer();
    }

    /** The Expand / Close label of a tile: opens its drawer, or closes it when it is the open one. */
    private void toggle(int itemId) {
        if (selected == itemId) {
            closeDrawer();
        } else {
            select(itemId);
        }
    }

    private void select(int itemId) {
        selected = itemId;
        for (CardTile t : tiles.values()) {
            t.setSelected(t.itemId() == itemId);
        }
        refreshDrawer();
    }

    private void closeDrawer() {
        selected = -1;
        for (CardTile t : tiles.values()) {
            t.setSelected(false);
        }
        refreshDrawer();
    }

    private void refreshDrawer() {
        drawer.show(selected > 0 ? models.apply(selected) : null, style, volume, offerLine);
        revalidate();
        repaint();
    }
}
