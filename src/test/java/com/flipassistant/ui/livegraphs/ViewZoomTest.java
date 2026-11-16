package com.flipassistant.ui.livegraphs;

import com.flipassistant.ui.SidePanelGraph.Range;
import com.flipassistant.ui.UiScale;
import org.junit.Test;

import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.Component;
import java.awt.Container;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.IntFunction;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/** Ctrl+wheel zoom reaches the Cards, List and Watchlist views: row heights, chart heights and fonts follow it. */
public class ViewZoomTest {

    private static final IntFunction<TileModel> MODELS = id -> {
        TileModel m = new TileModel();
        m.itemId = id;
        m.name = "Whip";
        m.range = Range.HOURS_6;
        m.statusLine = "status";
        return m;
    };

    private static final List<String> LABELS = Collections.singletonList("Group");
    private static final List<List<Integer>> IDS = Collections.singletonList(Collections.singletonList(4151));

    private static void collect(Container c, Class<? extends Component> type, List<Component> out) {
        for (Component k : c.getComponents()) {
            if (type.isInstance(k)) {
                out.add(k);
            }
            if (k instanceof Container) {
                collect((Container) k, type, out);
            }
        }
    }

    private static <T extends Component> T first(Container c, Class<T> type) {
        List<Component> found = new ArrayList<>();
        collect(c, type, found);
        assertTrue("no " + type.getSimpleName(), !found.isEmpty());
        return type.cast(found.get(0));
    }

    /** The data row of the List view (the third line of the table: head row, group header, data row). */
    private static JPanel listDataRow(ListView v) {
        JPanel holder = (JPanel) v.leftScroll().getViewport().getView();
        JPanel table = (JPanel) holder.getComponent(0);
        return (JPanel) table.getComponent(2);
    }

    @Test
    public void listRowHeightFollowsTheScale() {
        ListView v = new ListView(null, MODELS);
        v.setColumns(LABELS, IDS);
        assertEquals(26, listDataRow(v).getPreferredSize().height);
        v.setScale(1.5);
        assertEquals(UiScale.px(26, 1.5), listDataRow(v).getPreferredSize().height);
        v.setCompact(true);
        assertEquals(UiScale.px(20, 1.5), listDataRow(v).getPreferredSize().height);
    }

    @Test
    public void listCellFontGrowsWithTheScale() {
        ListView v = new ListView(null, MODELS);
        v.setColumns(LABELS, IDS);
        JLabel before = (JLabel) listDataRow(v).getComponent(2);
        int small = before.getFont().getSize();
        v.setScale(1.5);
        JLabel after = (JLabel) listDataRow(v).getComponent(2);
        assertTrue(after.getFont().getSize() > small);
        assertEquals(UiScale.px(90, 1.5), after.getPreferredSize().width);
    }

    @Test
    public void cardsChartHeightFollowsTheScale() {
        CardsView v = new CardsView(null, MODELS);
        v.setColumns(LABELS, IDS);
        CardTile tile = first(v, CardTile.class);
        assertEquals(150, tile.chart().getPreferredSize().height);
        v.setScale(1.5);
        assertEquals(UiScale.px(150, 1.5), tile.chart().getPreferredSize().height);
        v.setCompact(true);
        assertEquals(UiScale.px(80, 1.5), tile.chart().getPreferredSize().height);
    }

    @Test
    public void cardsScaleSetBeforeTheTilesExistStillApplies() {
        CardsView v = new CardsView(null, MODELS);
        v.setScale(1.5);
        v.setColumns(LABELS, IDS);
        assertEquals(UiScale.px(150, 1.5), first(v, CardTile.class).chart().getPreferredSize().height);
    }

    @Test
    public void watchlistRowHeightFollowsTheScale() {
        WatchlistView v = new WatchlistView(null, MODELS);
        v.setColumns(LABELS, IDS);
        assertEquals(48, watchRow(v).getPreferredSize().height);
        v.setScale(1.5);
        JPanel row = watchRow(v);
        assertEquals(UiScale.px(48, 1.5), row.getPreferredSize().height);
        JLabel name = first(row, JLabel.class);
        assertNotNull(name.getFont());
        assertTrue(name.getFont().getSize() >= UiScale.size(16, 1.5));
    }

    private static JPanel watchRow(WatchlistView v) {
        JPanel list = null;
        List<Component> panels = new ArrayList<>();
        collect(v, JPanel.class, panels);
        for (Component c : panels) {
            if (c instanceof JPanel && ((JPanel) c).getLayout() instanceof javax.swing.BoxLayout
                    && ((JPanel) c).getComponentCount() == 2 && ((JPanel) c).getComponent(0) instanceof JComponent
                    && ((JPanel) c).getComponent(1).getPreferredSize().height > 0
                    && ((JPanel) c).getBorder() instanceof javax.swing.border.CompoundBorder
                    && ((JPanel) c).getPreferredSize().width == 10 && ((JPanel) c).getPreferredSize().height >= 40) {
                list = (JPanel) c;
                break;
            }
        }
        assertNotNull("no watchlist row", list);
        return list;
    }
}
