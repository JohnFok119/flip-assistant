package com.flipassistant.ui.livegraphs;

import com.flipassistant.alch.AlchFilter;
import com.flipassistant.alch.AlchFilter.Scope;
import com.flipassistant.alch.AlchFinder;
import com.flipassistant.alch.DemoAlchData;
import org.junit.Test;

import javax.swing.JLabel;
import java.awt.Component;
import java.awt.event.MouseEvent;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** While the player is F2P the High alch list shows F2P items only; search still finds members items, starred. */
public class AlchF2pLockTest {

    private static final int RUNE_PLATEBODY = 1127; // F2P
    private static final int AMULET_OF_FURY = 6585; // members

    private final List<AlchFilter.Options> told = new ArrayList<>();
    private final AlchSection section = new AlchSection(id -> null, id -> { }, () -> { }, id -> new TileModel(),
            id -> { }, null, told::add);
    private final List<AlchFinder.Row> pool = DemoAlchData.searchRows();

    private static void send(Component c, int id) {
        c.dispatchEvent(new MouseEvent(c, id, System.currentTimeMillis(), 0, 5, 5, 1, false, MouseEvent.BUTTON1));
    }

    private static void click(Component c) {
        c.setSize(60, 24);
        send(c, MouseEvent.MOUSE_PRESSED);
        send(c, MouseEvent.MOUSE_RELEASED);
    }

    @Test
    public void f2pAlwaysMeansTheF2pScopeAndOtherwiseTheSavedOne() {
        assertEquals(Scope.F2P, AlchFilter.scopeFor(Scope.ALL, true));
        assertEquals(Scope.F2P, AlchFilter.scopeFor(Scope.MEMBERS, true));
        assertEquals(Scope.F2P, AlchFilter.scopeFor(null, true));
        assertEquals(Scope.ALL, AlchFilter.scopeFor(Scope.ALL, false));
        assertEquals(Scope.MEMBERS, AlchFilter.scopeFor(Scope.MEMBERS, false));
        assertEquals(Scope.ALL, AlchFilter.scopeFor(null, false));
    }

    @Test
    public void theLockedListHasNoMembersItemButTheSearchFindsOneWithAStar() {
        section.setPool(pool);
        section.setScopeLocked(true);
        section.setFilter(AlchFilter.Options.defaults(false).withScope(AlchFilter.scopeFor(Scope.ALL, true)));
        assertTrue(section.rowOf(RUNE_PLATEBODY) >= 0);
        assertEquals(-1, section.rowOf(AMULET_OF_FURY));

        section.setQuery("fury");
        int row = section.rowOf(AMULET_OF_FURY);
        assertTrue("search still finds the members item", row >= 0);
        JLabel cell = (JLabel) section.nameCell(row);
        assertTrue(cell.getIcon() instanceof MembersStar);
        assertEquals(AlchSection.MEMBERS_F2P_TIP, cell.getToolTipText());
    }

    @Test
    public void anF2pItemHasNoStarAndAMembersItemOnAMembersWorldHasThePlainTip() {
        section.setPool(pool);
        section.setFilter(AlchFilter.Options.defaults(false));
        JLabel plain = (JLabel) section.nameCell(section.rowOf(RUNE_PLATEBODY));
        assertNull(plain.getIcon());
        assertNull(plain.getToolTipText());

        section.setQuery("fury");
        JLabel members = (JLabel) section.nameCell(section.rowOf(AMULET_OF_FURY));
        assertTrue(members.getIcon() instanceof MembersStar);
        assertEquals(AlchSection.MEMBERS_TIP, members.getToolTipText());
    }

    @Test
    public void aLockedBarIgnoresClicksAndExplainsWhy() {
        AtomicInteger picked = new AtomicInteger(-1);
        Segmented seg = new Segmented(new String[] {"All", "Members", "F2P"}, 2, 12, 24, picked::set);
        seg.setLocked(true, "why");
        JLabel all = (JLabel) seg.getComponent(0);
        click(all);
        assertEquals(-1, picked.get());
        assertEquals("why", all.getToolTipText());

        seg.setLocked(false, null);
        click(all);
        assertEquals(0, picked.get());
        assertNull(all.getToolTipText());
    }

    @Test
    public void theStarFitsItsBox() {
        Rectangle2D b = MembersStar.shape(0, 0, 16).getBounds2D();
        assertTrue(b.getMinX() >= 0 && b.getMinY() >= 0 && b.getMaxX() <= 16 && b.getMaxY() <= 16.01);
        assertFalse(new MembersStar(2).getIconWidth() < 6);
    }
}
