package com.flipassistant.ui.livegraphs;

import com.flipassistant.alch.AlchFilter;
import com.flipassistant.alch.AlchFinder;
import com.flipassistant.alch.AlchStats;
import com.flipassistant.ui.UiScale;
import net.runelite.client.util.AsyncBufferedImage;

import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.ImageIcon;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.event.RowSorterEvent;
import javax.swing.RowSorter;
import javax.swing.SortOrder;
import javax.swing.SwingConstants;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.JTableHeader;
import javax.swing.table.TableCellRenderer;
import javax.swing.table.TableColumn;
import javax.swing.table.TableRowSorter;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Rectangle;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.GridLayout;
import java.awt.Image;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import java.util.function.IntConsumer;

/**
 * The "High alch" section of the Live graphs window: what the player earned from High Level Alchemy (kept apart from
 * flip profit) and the best items to buy and alch right now. Collapsible. Swing thread only.
 *
 * <p>Text is the OSRS font at 16 px or more (times the window zoom), like the charts. A click on a row of the table asks the window to
 * pin that item's chart.
 */
final class AlchSection extends JPanel {

    private static final String[] COLUMNS = {"", "Item", "Alch value", "Buy price", "Profit / cast", "Buy limit",
            "Max / 4 h", "Volume / h"};
    private static final Class<?>[] TYPES = {Icon.class, String.class, Integer.class, Long.class, Long.class,
            Integer.class, Long.class, Integer.class};
    private static final int ROW_HEIGHT = 30;
    private static final int HEADER_FONT = 22;
    private static final Color GOOD = LiveGraphsTheme.UP;
    private static final Color BAD = LiveGraphsTheme.DOWN;

    private static final int ROW_FONT = 16;

    private double scale = UiScale.DEFAULT;
    /** Sets every font and distance again from the current scale (one entry per styled piece). */
    private final List<Runnable> restyle = new ArrayList<>();

    private java.awt.Font font(boolean bold, int basePx) {
        return UiScale.font(bold, basePx, scale);
    }

    /** Gives a label a font of a base size that follows the UI scale. */
    private void style(JLabel label, boolean bold, int basePx) {
        label.setFont(font(bold, basePx));
        restyle.add(() -> label.setFont(font(bold, basePx)));
    }

    private void padded(JComponent c, int top, int left, int bottom, int right, Color line) {
        Runnable r = () -> {
            javax.swing.border.Border pad = BorderFactory.createEmptyBorder(UiScale.px(top, scale),
                    UiScale.px(left, scale), UiScale.px(bottom, scale), UiScale.px(right, scale));
            c.setBorder(line == null ? pad : BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(line, 1), pad));
        };
        r.run();
        restyle.add(r);
    }

    /** Every font and distance of the section multiplies by the window's UI scale. */
    void setScale(double newScale) {
        scale = UiScale.clamp(newScale);
        for (Runnable r : restyle) {
            r.run();
        }
        layoutExpansion();
        revalidate();
        repaint();
    }

    private final IntFunction<Image> icons;
    private final IntConsumer onPin;
    private final Map<Integer, Icon> iconCache = new HashMap<>();

    private final JLabel summary = new JLabel("");
    private final JPanel body = new JPanel(new BorderLayout(0, 8));
    private final JLabel[] statValues = new JLabel[5];
    private final JLabel unknownNote = new JLabel("");
    private static final String EMPTY_TEXT = "No items pass the filters. Prices may still be loading.";
    private static final String NO_MATCH_TEXT = "No items match";
    private static final String SEARCH_HINT = "Search items…";
    private final JLabel emptyNote = new JLabel(EMPTY_TEXT);
    /** The list the filters leave (no cap) and every priced alch item, which the search looks in. */
    private List<AlchFinder.Row> topRows = Collections.emptyList();
    private List<AlchFinder.Row> poolRows = Collections.emptyList();
    private AlchFilter.Options options = AlchFilter.Options.defaults(false);
    private final Consumer<AlchFilter.Options> onFilter;
    private boolean syncing;
    /** The player's own items that have an alch value, listed like the List page above the full table. */
    private final AlchMineView mine;
    private final Map<Integer, AlchFinder.Row> poolById = new HashMap<>();
    private Segmented scopeButtons;
    /** True while the player is F2P: the list shows F2P items only and the scope buttons do nothing. */
    private boolean scopeLocked;
    static final String SCOPE_LOCKED_TIP = "Free-to-play: only F2P items are listed. Search still finds members items, marked with a star.";
    static final String MEMBERS_TIP = "Members item";
    static final String MEMBERS_F2P_TIP = "Members item: it cannot be bought or alched on a free-to-play world";
    private final JTextField minProfitField = new JTextField(7);
    private final JTextField minVolumeField = new JTextField(5);
    private final JCheckBox staleBox = new JCheckBox("Show stale prices");
    private final JTextField searchField = new JTextField(24) {
        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            if (getText().isEmpty()) {
                g.setColor(LiveGraphsTheme.MUTED);
                g.setFont(getFont());
                java.awt.Insets in = getInsets();
                g.drawString(SEARCH_HINT, in.left, in.top + g.getFontMetrics().getAscent());
            }
        }
    };
    private final RowsModel model = new RowsModel();
    private final JTable table = new JTable(model) {
        @Override
        public void doLayout() {
            super.doLayout();
            placeCard(); // the open card follows the table's width
        }
    };
    private final JPanel tablePanel = new JPanel(new BorderLayout());

    /** The card of the one open row (null while none is open), fed like a Cards view tile. */
    private final IntFunction<TileModel> models;
    private final IntConsumer onExpanded;
    private final Image coinIcon;
    private int expandedView = -1;
    private CardTile card;
    private int expandedId = -1;
    private LiveChart.Style chartStyle = LiveChart.Style.LINE;
    private boolean chartVolume = true;
    private boolean chartOfferLine = true;
    private static final int CARD_CHART_HEIGHT = 200;
    private static final int CARD_MAX_WIDTH = 760;
    private static final int CARD_GAP = 8;

    /**
     * @param onPin      what the card's Expand label does with the item
     * @param models     the data of an item for a card (null while the window has none yet)
     * @param onFilter  told the new filters whenever the player changes one (the window saves them)
     * @param coinIcon  the coin drawn next to the card's price
     * @param onExpanded told the item id of the open row, or -1 when none is open, so the window can load its series
     */
    AlchSection(IntFunction<Image> icons, IntConsumer onPin, Runnable onReset, IntFunction<TileModel> models,
                IntConsumer onExpanded, Image coinIcon, Consumer<AlchFilter.Options> onFilter) {
        this.icons = icons;
        this.onFilter = onFilter;
        this.coinIcon = coinIcon;
        this.onPin = onPin;
        this.models = models;
        this.onExpanded = onExpanded;
        setLayout(new BorderLayout(0, 6));
        setBackground(LiveGraphsTheme.BG);
        padded(this, 8, 10, 8, 10, null);

        JPanel top = new JPanel(new BorderLayout(0, 6));
        top.setOpaque(false);
        top.add(buildHeader(onReset), BorderLayout.NORTH);
        mine = new AlchMineView(models, poolById::containsKey, id -> {
            AlchFinder.Row r = poolById.get(id);
            return r == null ? null : r.profitPerCast;
        });
        top.add(mine, BorderLayout.CENTER);
        add(top, BorderLayout.NORTH);

        body.setOpaque(false);
        JPanel north = new JPanel(new BorderLayout(0, 4));
        north.setOpaque(false);
        north.add(buildStatsStrip(), BorderLayout.CENTER);
        style(unknownNote, false, ROW_FONT);
        unknownNote.setForeground(LiveGraphsTheme.TITLE);
        north.add(unknownNote, BorderLayout.SOUTH);
        body.add(north, BorderLayout.NORTH);

        buildTable();
        style(emptyNote, false, ROW_FONT);
        emptyNote.setForeground(LiveGraphsTheme.MUTED);
        padded(emptyNote, 10, 4, 10, 4, null);
        tablePanel.setOpaque(false);
        tablePanel.add(table.getTableHeader(), BorderLayout.NORTH);
        tablePanel.add(table, BorderLayout.CENTER);
        // the search and the filters sit right above the full table and apply to it only
        JPanel fullTable = new JPanel(new BorderLayout(0, 6));
        fullTable.setOpaque(false);
        fullTable.add(buildSearch(), BorderLayout.NORTH);
        fullTable.add(tablePanel, BorderLayout.CENTER);
        body.add(fullTable, BorderLayout.CENTER);
        add(body, BorderLayout.CENTER);
        showRows(Collections.<AlchFinder.Row>emptyList());
        showStats(null);
        summary.setVisible(false); // the page is always expanded, so the one-line summary stays hidden
    }

    // ---------------------------------------------------------------- the pieces

    private JPanel buildHeader(Runnable onReset) {
        JPanel header = new JPanel(new BorderLayout(10, 0));
        header.setOpaque(false);

        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        left.setOpaque(false);
        JLabel title = new JLabel("High alch");
        style(title, true, HEADER_FONT);
        title.setForeground(LiveGraphsTheme.TITLE);
        style(summary, false, ROW_FONT);
        summary.setForeground(LiveGraphsTheme.FG);
        left.add(title);
        left.add(summary);
        header.add(left, BorderLayout.CENTER);

        JLabel reset = new JLabel("Reset session");
        style(reset, false, 18);
        reset.setForeground(LiveGraphsTheme.FG);
        reset.setOpaque(true);
        reset.setBackground(LiveGraphsTheme.PANEL);
        padded(reset, 6, 14, 6, 14, LiveGraphsTheme.BEVEL_LIGHT);
        reset.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        reset.setToolTipText("Start the session numbers again from zero. All-time numbers stay.");
        reset.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                onReset.run();
            }
        });
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        right.setOpaque(false);
        right.add(reset);
        header.add(right, BorderLayout.EAST);
        return header;
    }

    /** The search box, styled like the window's pin box. Typing filters the table live from memory. */
    private JPanel buildSearch() {
        searchField.setBackground(LiveGraphsTheme.PANEL);
        searchField.setForeground(LiveGraphsTheme.FG);
        searchField.setCaretColor(LiveGraphsTheme.FG);
        Runnable fieldStyle = () -> {
            searchField.setFont(font(false, 18));
            searchField.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(LiveGraphsTheme.BEVEL_LIGHT, 1),
                    BorderFactory.createEmptyBorder(UiScale.px(7, scale), UiScale.px(8, scale),
                            UiScale.px(7, scale), UiScale.px(8, scale))));
        };
        fieldStyle.run();
        restyle.add(fieldStyle);
        searchField.setToolTipText("Type part of an item name to see its High alch profit or loss, even if it is not in the top list");
        searchField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                refilter();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                refilter();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                refilter();
            }
        });
        JPanel row = new JPanel(new BorderLayout());
        row.setOpaque(false);
        row.add(searchField, BorderLayout.WEST);
        JPanel both = new JPanel(new BorderLayout(0, 6));
        both.setOpaque(false);
        both.add(row, BorderLayout.NORTH);
        both.add(buildFilters(), BorderLayout.CENTER);
        return both;
    }

    /** The filter row: All / Members / F2P, min profit, min volume, show stale prices. */
    private JPanel buildFilters() {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 14, 0));
        p.setOpaque(false);
        scopeButtons = new Segmented(new String[] {"All", "Members", "F2P"}, 0, 16, 28, i -> {
            options = options.withScope(AlchFilter.Scope.values()[i]);
            filtersChanged();
        });
        restyle.add(() -> scopeButtons.setScale(scale));
        p.add(scopeButtons);

        p.add(labelled("Min profit", minProfitField, "Lowest profit per cast to list. Use a negative number to show break-even and loss items too."));
        p.add(labelled("Min volume/h", minVolumeField, "Fewest units traded in the last hour"));
        minProfitField.setText(String.valueOf(options.minProfit));
        minVolumeField.setText(String.valueOf(options.minVolume));
        number(minProfitField, text -> {
            options = options.withMinProfit(Long.parseLong(text));
            filtersChanged();
        });
        number(minVolumeField, text -> {
            options = options.withMinVolume((int) Math.min(Integer.MAX_VALUE, Long.parseLong(text)));
            filtersChanged();
        });

        staleBox.setOpaque(false);
        staleBox.setForeground(LiveGraphsTheme.FG);
        staleBox.setFocusable(false);
        staleBox.setToolTipText("List items whose price is over an hour old too, greyed with the price's age");
        staleBox.setFont(font(false, 16));
        restyle.add(() -> staleBox.setFont(font(false, 16)));
        staleBox.addActionListener(e -> {
            if (!syncing) {
                options = options.withShowStale(staleBox.isSelected());
                filtersChanged();
            }
        });
        p.add(staleBox);
        return p;
    }

    private JPanel labelled(String text, JTextField field, String tip) {
        JPanel box = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        box.setOpaque(false);
        JLabel label = new JLabel(text);
        style(label, false, 16);
        label.setForeground(LiveGraphsTheme.MUTED);
        field.setBackground(LiveGraphsTheme.PANEL);
        field.setForeground(LiveGraphsTheme.FG);
        field.setCaretColor(LiveGraphsTheme.FG);
        field.setToolTipText(tip);
        Runnable fieldStyle = () -> {
            field.setFont(font(false, 16));
            field.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(LiveGraphsTheme.BEVEL_LIGHT, 1),
                    BorderFactory.createEmptyBorder(UiScale.px(4, scale), UiScale.px(6, scale),
                            UiScale.px(4, scale), UiScale.px(6, scale))));
        };
        fieldStyle.run();
        restyle.add(fieldStyle);
        box.add(label);
        box.add(field);
        return box;
    }

    /** Calls {@code accept} with the field's text whenever it holds a whole number; half-typed text (empty, "-") is waited out. */
    private void number(JTextField field, Consumer<String> accept) {
        field.getDocument().addDocumentListener(new DocumentListener() {
            private void changed() {
                if (syncing) {
                    return;
                }
                String text = field.getText().trim();
                try {
                    Long.parseLong(text);
                } catch (NumberFormatException e) {
                    return;
                }
                accept.accept(text);
            }

            @Override
            public void insertUpdate(DocumentEvent e) {
                changed();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                changed();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                changed();
            }
        });
    }

    private void filtersChanged() {
        onFilter.accept(options);
        topRows = AlchFilter.apply(poolRows, options);
        refilter();
    }

    /** Shows saved filters in the controls and applies them; does not call {@code onFilter}. */
    void setFilter(AlchFilter.Options o) {
        options = o;
        syncing = true;
        try {
            scopeButtons.setSelected(o.scope.ordinal());
            minProfitField.setText(String.valueOf(o.minProfit));
            minVolumeField.setText(String.valueOf(o.minVolume));
            staleBox.setSelected(o.showStale);
        } finally {
            syncing = false;
        }
        topRows = AlchFilter.apply(poolRows, options);
        refilter();
    }

    AlchFilter.Options filter() {
        return options;
    }

    /** Locks the scope buttons on F2P while the player is F2P (see {@link AlchFilter#scopeFor}); call before setFilter. */
    void setScopeLocked(boolean locked) {
        scopeLocked = locked;
        scopeButtons.setLocked(locked, SCOPE_LOCKED_TIP);
        table.repaint();
    }

    boolean isScopeLocked() {
        return scopeLocked;
    }

    /** How old a price is, short: "12m", "5h", "3d"; "unknown age" for -1. */
    static String ageText(long sec) {
        if (sec < 0) {
            return "unknown age";
        }
        if (sec < 3600) {
            return Math.max(1, sec / 60) + "m";
        }
        return sec < 48 * 3600 ? sec / 3600 + "h" : sec / 86400 + "d";
    }

    /** Types the text into the search box (used by the demo screenshots). */
    void setQuery(String text) {
        searchField.setText(text);
    }

    private void refilter() {
        showRows(AlchSearch.view(searchField.getText(), topRows, poolRows));
    }

    private JPanel buildStatsStrip() {
        String[] labels = {"Session casts", "Real profit", "Gross", "Profit / hour", "All-time profit"};
        String[] tips = {
                "High Level Alchemy casts since you logged in or pressed Reset",
                "Alch value minus what the item cost minus one nature rune, per cast, added up",
                "Alch values added up, before any cost",
                "Real profit per hour of alching. Gaps over 2 minutes do not count as alching time.",
                "Real profit of every cast ever recorded for this account"};
        JPanel strip = new JPanel(new GridLayout(1, labels.length, 8, 0));
        strip.setOpaque(false);
        for (int i = 0; i < labels.length; i++) {
            JPanel tile = new JPanel(new BorderLayout(0, 2));
            tile.setBackground(LiveGraphsTheme.PANEL);
            padded(tile, 6, 10, 6, 10, LiveGraphsTheme.BEVEL_LIGHT);
            JLabel name = new JLabel(labels[i]);
            style(name, false, ROW_FONT);
            name.setForeground(LiveGraphsTheme.MUTED);
            JLabel value = new JLabel("-");
            style(value, true, 20);
            value.setForeground(LiveGraphsTheme.FG);
            statValues[i] = value;
            tile.add(name, BorderLayout.NORTH);
            tile.add(value, BorderLayout.CENTER);
            tile.setToolTipText(tips[i]);
            strip.add(tile);
        }
        return strip;
    }

    private void buildTable() {
        Runnable tableStyle = () -> {
            table.setFont(font(false, ROW_FONT));
            table.setRowHeight(UiScale.px(ROW_HEIGHT, scale));
            table.getTableHeader().setPreferredSize(new Dimension(10, UiScale.px(30, scale)));
            table.getColumnModel().getColumn(0).setPreferredWidth(UiScale.px(40, scale));
            table.getColumnModel().getColumn(0).setMaxWidth(UiScale.px(44, scale));
            table.getColumnModel().getColumn(1).setPreferredWidth(UiScale.px(220, scale));
            for (int c = 2; c < COLUMNS.length; c++) {
                table.getColumnModel().getColumn(c).setPreferredWidth(UiScale.px(105, scale));
            }
        };
        table.setBackground(LiveGraphsTheme.BG);
        table.setForeground(LiveGraphsTheme.FG);
        table.setShowGrid(false);
        table.setIntercellSpacing(new Dimension(0, 0));
        table.setFillsViewportHeight(false);
        table.setRowSelectionAllowed(false);
        table.setFocusable(false);
        table.setToolTipText("Click a row to open its graph, click it again to close it");
        table.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        TableRowSorter<RowsModel> sorter = new TableRowSorter<>(model);
        sorter.setSortable(0, false);
        sorter.setSortKeys(Collections.singletonList(new RowSorter.SortKey(4, SortOrder.DESCENDING)));
        table.setRowSorter(sorter);
        sorter.addRowSorterListener(e -> {
            if (e.getType() == RowSorterEvent.Type.SORT_ORDER_CHANGED || e.getType() == RowSorterEvent.Type.SORTED) {
                javax.swing.SwingUtilities.invokeLater(this::layoutExpansion);
            }
        });
        table.addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override
            public void componentResized(java.awt.event.ComponentEvent e) {
                placeCard();
            }
        });

        CellRenderer cells = new CellRenderer();
        for (int c = 0; c < COLUMNS.length; c++) {
            TableColumn col = table.getColumnModel().getColumn(c);
            col.setCellRenderer(cells);
            col.setHeaderRenderer(new HeaderRenderer(sorter));
        }
        JTableHeader header = table.getTableHeader();
        header.setReorderingAllowed(false);
        header.setBackground(LiveGraphsTheme.BG);
        tableStyle.run();
        restyle.add(tableStyle);

        table.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                popup(e);
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                popup(e);
            }

            private void popup(MouseEvent e) {
                if (!e.isPopupTrigger()) {
                    return;
                }
                int id = popupItem(e);
                if (id > 0) {
                    PinControl.showMenu(table, e.getX(), e.getY(), id, pinControl);
                }
                e.consume();
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.isPopupTrigger() || e.getButton() != MouseEvent.BUTTON1) {
                    return; // a right-click only opens the menu
                }
                int viewRow = table.rowAtPoint(e.getPoint());
                if (viewRow < 0) {
                    return;
                }
                Rectangle r = table.getCellRect(viewRow, 0, true);
                if (e.getY() >= r.y + UiScale.px(ROW_HEIGHT, scale)) {
                    return; // the open card's padding, not the row's own line
                }
                clickRow(viewRow);
            }
        });
    }

    private PinControl pinControl;

    /** What the right-click Pin / Unpin menus use (the Mine rows, the finder rows and the open card). */
    void setPinControl(PinControl control) {
        this.pinControl = control;
        mine.setPinControl(control);
    }

    JTable finderTable() {
        return table;
    }

    /** The item of a model row, or -1. */
    int itemAtModelRow(int modelRow) {
        return modelRow >= 0 && modelRow < model.rows.size() ? model.rows.get(modelRow).itemId : -1;
    }

    /** Selects the finder row under a right-click and returns its item id (-1 when none). */
    int popupItem(MouseEvent e) {
        int viewRow = table.rowAtPoint(e.getPoint());
        if (viewRow < 0) {
            return -1;
        }
        table.setRowSelectionInterval(viewRow, viewRow);
        return itemAtModelRow(table.convertRowIndexToModel(viewRow));
    }

    // ---------------------------------------------------------------- data in

    /** The finder's rows. Keeps the sort the player chose. */
    void setPool(List<AlchFinder.Row> pool) {
        poolRows = pool == null ? Collections.<AlchFinder.Row>emptyList() : pool;
        poolById.clear();
        for (AlchFinder.Row r : poolRows) {
            poolById.put(r.itemId, r);
        }
        mine.refresh();
        topRows = AlchFilter.apply(poolRows, options);
        refilter();
    }

    private void showRows(List<AlchFinder.Row> rows) {
        model.rows = new ArrayList<>(rows);
        model.fireTableDataChanged();
        if (expandedId > 0 && viewRowOf(expandedId) < 0) {
            setExpanded(-1); // the open item is not listed any more
        }
        tablePanel.removeAll();
        if (rows.isEmpty()) {
            emptyNote.setText(searchField.getText().trim().isEmpty() ? EMPTY_TEXT : NO_MATCH_TEXT);
            tablePanel.add(emptyNote, BorderLayout.CENTER);
        } else {
            tablePanel.add(table.getTableHeader(), BorderLayout.NORTH);
            tablePanel.add(table, BorderLayout.CENTER);
        }
        layoutExpansion();
        tablePanel.revalidate();
        tablePanel.repaint();
        revalidate();
    }

    // ---------------------------------------------------------------- the open row

    /** A click on a row of the table (view index): opens its card, closes it when it was the open one. */
    void clickRow(int viewRow) {
        if (viewRow < 0 || viewRow >= table.getRowCount()) {
            return;
        }
        int id = model.rows.get(table.convertRowIndexToModel(viewRow)).itemId;
        setExpanded(id == expandedId ? -1 : id);
        layoutExpansion();
        tablePanel.revalidate();
        tablePanel.repaint();
        revalidate();
    }

    /** Opens an item's card (when it is listed and not open yet). */
    void open(int itemId) {
        int row = viewRowOf(itemId);
        if (row >= 0 && itemId != expandedId) {
            clickRow(row);
        }
    }

    /** The name cell of a listed row (view index) as it is painted; for tests. */
    Component nameCell(int viewRow) {
        return table.prepareRenderer(table.getCellRenderer(viewRow, 1), viewRow, 1);
    }

    /** The view index of a listed item, or -1. */
    int rowOf(int itemId) {
        return viewRowOf(itemId);
    }

    /** The item whose card is open, or -1. */
    int expandedItem() {
        return expandedId;
    }

    private void setExpanded(int id) {
        if (id == expandedId) {
            return;
        }
        expandedId = id;
        onExpanded.accept(id);
    }

    private int viewRowOf(int itemId) {
        for (int i = 0; i < model.rows.size(); i++) {
            if (model.rows.get(i).itemId == itemId) {
                return table.convertRowIndexToView(i);
            }
        }
        return -1;
    }

    /** The chart look (line or candles, volume bars, offer line) of the open card. */
    void setLook(LiveChart.Style style, boolean volume, boolean offerLine) {
        chartStyle = style;
        chartVolume = volume;
        chartOfferLine = offerLine;
        refreshCard();
    }

    /** The List view's groups (labels and ids); the section lists those items that have an alch value and a price. */
    void setMine(List<String> labels, List<List<Integer>> ids) {
        mine.setGroups(labels, ids);
    }

    /** The items listed in "Your alch items", group by group. */
    List<Integer> mineItems() {
        return mine.shownItems();
    }

    /** Pulls the open card's data again (a new series, range or look). */
    void refreshCard() {
        mine.refresh();
        if (card == null || expandedId <= 0) {
            return;
        }
        TileModel m = models.apply(expandedId);
        if (m != null) {
            card.update(m, chartStyle, chartVolume, chartOfferLine, () -> onPin.accept(expandedId));
            sizeCard();
        }
    }

    private void sizeCard() {
        card.chart().setPreferredSize(new Dimension(220, UiScale.px(CARD_CHART_HEIGHT, scale)));
        card.setPreferredSize(null);
        Dimension d = card.getPreferredSize();
        card.setPreferredSize(d);
        int wanted = UiScale.px(ROW_HEIGHT, scale) + d.height + UiScale.px(CARD_GAP * 2, scale);
        int row = viewRowOf(expandedId);
        if (row >= 0 && table.getRowHeight(row) != wanted) {
            table.setRowHeight(row, wanted);
            tablePanel.revalidate();
        }
        placeCard();
    }

    /** Makes the open row tall and puts its card in the extra space; removes the card when none is open. */
    private void layoutExpansion() {
        table.setRowHeight(UiScale.px(ROW_HEIGHT, scale)); // also forgets every row of its own height
        int row = expandedId > 0 ? viewRowOf(expandedId) : -1;
        expandedView = row;
        if (row < 0) {
            if (card != null) {
                table.remove(card);
                card = null;
                table.repaint();
            }
            return;
        }
        if (card == null || card.itemId() != expandedId) {
            if (card != null) {
                table.remove(card);
            }
            card = new CardTile(expandedId, coinIcon, id -> { }, pinControl);
            table.setLayout(null);
            table.add(card);
        }
        TileModel m = models.apply(expandedId);
        if (m != null) {
            card.update(m, chartStyle, chartVolume, chartOfferLine, () -> onPin.accept(expandedId));
        }
        sizeCard();
    }

    private void placeCard() {
        if (card == null) {
            return;
        }
        int row = viewRowOf(expandedId);
        if (row < 0) {
            return;
        }
        Rectangle r = table.getCellRect(row, 0, true);
        int top = r.y + UiScale.px(ROW_HEIGHT, scale) + UiScale.px(CARD_GAP, scale);
        int width = Math.min(Math.max(100, table.getWidth() - UiScale.px(16, scale)), UiScale.px(CARD_MAX_WIDTH, scale));
        card.setBounds(r.x + UiScale.px(8, scale), top, width, card.getPreferredSize().height);
        card.doLayout();
        card.repaint();
    }

    /** The session and all-time numbers; null when nobody is logged in. */
    void setStats(AlchStats.Snapshot snapshot) {
        showStats(snapshot);
    }

    private void showStats(AlchStats.Snapshot s) {
        if (s == null) {
            for (JLabel v : statValues) {
                v.setText("-");
                v.setForeground(LiveGraphsTheme.FG);
            }
            unknownNote.setText("");
            summary.setText("Log in to track your alching");
            return;
        }
        AlchStats.Summary se = s.session;
        statValues[0].setText(gp(se.casts));
        set(statValues[1], se.profit, true);
        statValues[2].setText(gp(se.gross));
        if (se.profitPerHour == 0 && se.activeSeconds == 0) {
            statValues[3].setText("-");
            statValues[3].setForeground(LiveGraphsTheme.FG);
        } else {
            set(statValues[3], se.profitPerHour, true);
        }
        if (s.allTimeLoaded) {
            set(statValues[4], s.allTime.profit, true);
        } else {
            statValues[4].setText("loading...");
            statValues[4].setForeground(LiveGraphsTheme.MUTED);
        }
        long unknown = se.unknownCostCasts;
        unknownNote.setText(unknown > 0
                ? unknown + (unknown == 1 ? " cast" : " casts") + " this session had no known item cost: counted in gross only, not in real profit."
                : "");
        summary.setText(se.casts + (se.casts == 1 ? " cast" : " casts") + " this session, real profit " + gp(se.profit) + " gp");
    }

    private static void set(JLabel label, long value, boolean colour) {
        label.setText(gp(value));
        label.setForeground(!colour || value == 0 ? LiveGraphsTheme.FG : value > 0 ? GOOD : BAD);
    }

    static String gp(long value) {
        return String.format("%,d", value);
    }

    // ---------------------------------------------------------------- the table

    private final class RowsModel extends AbstractTableModel {
        List<AlchFinder.Row> rows = new ArrayList<>();

        @Override
        public int getRowCount() {
            return rows.size();
        }

        @Override
        public int getColumnCount() {
            return COLUMNS.length;
        }

        @Override
        public String getColumnName(int column) {
            return COLUMNS[column];
        }

        @Override
        public Class<?> getColumnClass(int column) {
            return TYPES[column];
        }

        @Override
        public Object getValueAt(int rowIndex, int column) {
            AlchFinder.Row r = rows.get(rowIndex);
            switch (column) {
                case 0:
                    return icon(r.itemId);
                case 1:
                    return r.name;
                case 2:
                    return r.highalch;
                case 3:
                    return r.buyPrice;
                case 4:
                    return r.profitPerCast;
                case 5:
                    return r.limit;
                case 6:
                    return r.maxPer4h;
                default:
                    return r.hourlyVolume;
            }
        }
    }

    private Icon icon(int itemId) {
        Icon cached = iconCache.get(itemId);
        if (cached != null) {
            return cached;
        }
        Image image = icons.apply(itemId);
        if (image == null) {
            return null;
        }
        ImageIcon icon = new ImageIcon(image);
        if (image instanceof AsyncBufferedImage) {
            ((AsyncBufferedImage) image).onLoaded(table::repaint);
        }
        iconCache.put(itemId, icon);
        return icon;
    }

    private final class CellRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable t, Object value, boolean selected, boolean focus,
                                                       int row, int column) {
            super.getTableCellRendererComponent(t, null, false, false, row, column);
            setFont(font(column == 4, ROW_FONT));
            setBackground(LiveGraphsTheme.BG); // flat rows with a thin line between, like the List view
            setForeground(column == 4 ? profitColour(value) : LiveGraphsTheme.FG);
            AlchFinder.Row listed = row >= 0 && row < t.getRowCount()
                    ? model.rows.get(t.convertRowIndexToModel(row)) : null;
            boolean stale = listed != null && !AlchFinder.isFresh(listed);
            if (stale) {
                setForeground(LiveGraphsTheme.MUTED);
            }
            setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, LiveGraphsTheme.GRID),
                    BorderFactory.createEmptyBorder(0, UiScale.px(8, scale), 0, UiScale.px(8, scale))));
            setIcon(null);
            setText("");
            setToolTipText(null);
            setHorizontalTextPosition(SwingConstants.TRAILING);
            setIconTextGap(UiScale.px(4, scale));
            setVerticalAlignment(SwingConstants.CENTER);
            if (row == expandedView && row >= 0) {
                // the open row is tall: its text stays on the first line, above the card
                setVerticalAlignment(SwingConstants.TOP);
                setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createMatteBorder(0, 0, 1, 0, LiveGraphsTheme.GRID),
                        BorderFactory.createEmptyBorder(UiScale.px((ROW_HEIGHT - ROW_FONT) / 2 - 2, scale),
                                UiScale.px(8, scale), 0, UiScale.px(8, scale))));
            }
            if (column == 0) {
                setHorizontalAlignment(SwingConstants.CENTER);
                setIcon(value instanceof Icon ? (Icon) value : null);
            } else if (column == 1) {
                setHorizontalAlignment(SwingConstants.LEFT);
                setForeground(stale ? LiveGraphsTheme.MUTED : LiveGraphsTheme.FG);
                setText(stale ? value + "  (price " + ageText(listed.priceAgeSec) + " old)" : String.valueOf(value));
                if (listed != null && listed.members) {
                    // the members star after the name, like the game's item lists
                    setIcon(new MembersStar(UiScale.px(ROW_FONT - 2, scale)));
                    setHorizontalTextPosition(SwingConstants.LEADING);
                    setIconTextGap(UiScale.px(6, scale));
                    setToolTipText(scopeLocked ? MEMBERS_F2P_TIP : MEMBERS_TIP);
                }
            } else {
                setHorizontalAlignment(SwingConstants.RIGHT);
                setText(value == null ? "?" : gp(((Number) value).longValue()));
                if (value == null) {
                    setForeground(LiveGraphsTheme.MUTED);
                }
            }
            return this;
        }
    }

    private static Color profitColour(Object value) {
        long v = value instanceof Number ? ((Number) value).longValue() : 0;
        return v < 0 ? BAD : v == 0 ? LiveGraphsTheme.FG : GOOD;
    }

    private final class HeaderRenderer implements TableCellRenderer {
        private final TableRowSorter<?> sorter;
        private final JLabel label = new JLabel();

        HeaderRenderer(TableRowSorter<?> sorter) {
            this.sorter = sorter;
            label.setOpaque(true);
            label.setBackground(LiveGraphsTheme.BG);
            label.setForeground(LiveGraphsTheme.MUTED);
        }

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean selected, boolean focus,
                                                       int row, int column) {
            String text = value == null ? "" : value.toString();
            List<? extends RowSorter.SortKey> keys = sorter.getSortKeys();
            if (!keys.isEmpty() && keys.get(0).getColumn() == column) {
                text += keys.get(0).getSortOrder() == SortOrder.ASCENDING ? " ▲" : " ▼";
            }
            label.setText(text);
            label.setFont(font(true, ROW_FONT));
            label.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createMatteBorder(0, 0, 1, 0, LiveGraphsTheme.BEVEL_LIGHT),
                    BorderFactory.createEmptyBorder(0, UiScale.px(8, scale), 0, UiScale.px(8, scale))));
            label.setHorizontalAlignment(column == 1 || column == 0 ? SwingConstants.LEFT : SwingConstants.RIGHT);
            return label;
        }
    }
}
