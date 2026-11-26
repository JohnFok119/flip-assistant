package com.flipassistant.model;

import net.runelite.api.Client;
import org.junit.Test;

import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class CollectSummaryTest {

    private static final long ACC = 5L;
    private static final int YEW = 1515;

    private static String name(int id) {
        return id == YEW ? "Yew logs" : "Item " + id;
    }

    private static Map<Integer, Long> items(Object... pairs) {
        Map<Integer, Long> m = new TreeMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            m.put((Integer) pairs[i], ((Number) pairs[i + 1]).longValue());
        }
        return m;
    }

    /** A Client whose every method returns the default (0 / false / null): enough for the uncollected manager. */
    private static Client stubClient() {
        return (Client) Proxy.newProxyInstance(Client.class.getClassLoader(), new Class<?>[]{Client.class},
                (proxy, method, args) -> {
                    Class<?> r = method.getReturnType();
                    if (r == int.class) return 0;
                    if (r == long.class) return 0L;
                    if (r == boolean.class) return false;
                    return null;
                });
    }

    private static Offer offer(OfferStatus status, boolean active, int slot) {
        return new Offer(status, YEW, 100, 10, 0, 5, slot, active, false);
    }

    private static List<Offer> offers(Offer... some) {
        StatusOfferList list = new StatusOfferList();
        for (Offer o : some) {
            list.set(o.getBoxId(), o);
        }
        return list;
    }

    @Test
    public void finishedSellIsKeptAndRunningPartialSellsAreDropped() {
        Map<Integer, Map<Integer, Long>> bySlot = new TreeMap<>();
        bySlot.put(0, items(995, 5_000));
        bySlot.put(1, items(995, 800));
        bySlot.put(2, items(995, 300));
        List<Offer> offers = offers(offer(OfferStatus.SELL, false, 0), offer(OfferStatus.SELL, true, 1),
                offer(OfferStatus.SELL, true, 2));
        assertEquals(Collections.singleton(0), CollectSummary.finishedSlots(bySlot, offers).keySet());
    }

    @Test
    public void cancelledSlotWithItemsIsKept() {
        Map<Integer, Map<Integer, Long>> bySlot = new TreeMap<>();
        bySlot.put(3, items(YEW, 4));
        List<Offer> offers = offers(offer(OfferStatus.BUY, false, 3));
        assertEquals(Collections.singleton(3), CollectSummary.finishedSlots(bySlot, offers).keySet());
    }

    @Test
    public void runningBuyWithPartialItemsIsDropped() {
        Map<Integer, Map<Integer, Long>> bySlot = new TreeMap<>();
        bySlot.put(1, items(YEW, 4));
        List<Offer> offers = offers(offer(OfferStatus.BUY, true, 1));
        assertTrue(CollectSummary.finishedSlots(bySlot, offers).isEmpty());
    }

    @Test
    public void nothingFinishedGivesAnEmptyMap() {
        Map<Integer, Map<Integer, Long>> bySlot = new TreeMap<>();
        bySlot.put(0, items(995, 10));
        bySlot.put(5, items(995, 0));
        List<Offer> offers = offers(offer(OfferStatus.SELL, true, 0), offer(OfferStatus.SELL, false, 5));
        assertTrue(CollectSummary.finishedSlots(bySlot, offers).isEmpty());
    }

    @Test
    public void listsEachSlotWithItsItemAndGp() {
        Map<Integer, Map<Integer, Long>> bySlot = new TreeMap<>();
        bySlot.put(0, items(995, 95_832));
        bySlot.put(2, items(YEW, 3_520));

        List<String> lines = CollectSummary.lines(bySlot, CollectSummaryTest::name);
        assertEquals(Arrays.asList("Slot 1: 95,832 gp", "Slot 3: 3,520 × Yew logs"), lines);
    }

    @Test
    public void aSlotWithItemsAndGpIsOneLine() {
        Map<Integer, Map<Integer, Long>> bySlot = new TreeMap<>();
        bySlot.put(4, items(YEW, 10, 995, 2_000));
        List<String> lines = CollectSummary.lines(bySlot, CollectSummaryTest::name);
        assertEquals(Collections.singletonList("Slot 5: 10 × Yew logs, 2,000 gp"), lines);
    }

    @Test
    public void showsAtMostEightLinesAndSkipsEmptySlots() {
        Map<Integer, Map<Integer, Long>> bySlot = new TreeMap<>();
        for (int slot = 0; slot < 12; slot++) {
            bySlot.put(slot, items(YEW, 1));
        }
        bySlot.put(20, items(YEW, 0));
        assertEquals(CollectSummary.MAX_LINES, CollectSummary.lines(bySlot, CollectSummaryTest::name).size());
        assertEquals(8, CollectSummary.MAX_LINES);

        Map<Integer, Map<Integer, Long>> onlyEmpty = new TreeMap<>();
        onlyEmpty.put(1, items(YEW, 0));
        assertTrue(CollectSummary.lines(onlyEmpty, CollectSummaryTest::name).isEmpty());
    }

    @Test
    public void repeatedSellFillsAccumulateAndANewOfferStillClears() {
        GrandExchangeUncollectedManager manager = new GrandExchangeUncollectedManager(stubClient());
        manager.addUncollected(ACC, 1, YEW, 0, 10 * 100, true);
        manager.addUncollected(ACC, 1, YEW, 0, 5 * 100, false);
        assertEquals(Long.valueOf(1_500), manager.snapshotBySlot(ACC).get(1).get(995));

        manager.addUncollected(ACC, 1, YEW, 3, 0, true);
        Map<Integer, Long> slot = manager.snapshotBySlot(ACC).get(1);
        assertEquals(Long.valueOf(3), slot.get(YEW));
        assertEquals(null, slot.get(995));
    }

    @Test
    public void managerSnapshotIsPerSlotWithPositiveQuantitiesOnly() {
        GrandExchangeUncollectedManager manager = new GrandExchangeUncollectedManager(stubClient());
        manager.addUncollected(ACC, 2, YEW, 3_520, 0, true);
        manager.addUncollected(ACC, 0, YEW, 0, 95_832, true);
        manager.addUncollected(ACC, 5, YEW, 0, 0, true); // nothing to collect in this slot

        Map<Integer, Map<Integer, Long>> snap = manager.snapshotBySlot(ACC);
        assertEquals(Arrays.asList(0, 2), Arrays.asList(snap.keySet().toArray()));
        assertEquals(Long.valueOf(3_520), snap.get(2).get(YEW));
        assertEquals(Long.valueOf(95_832), snap.get(0).get(995));
        assertTrue(manager.snapshotBySlot(99L).isEmpty());

        // a copy: collecting later does not change a snapshot already taken
        manager.clearSlotUncollected(ACC, 2);
        assertEquals(2, snap.size());
        assertEquals(1, manager.snapshotBySlot(ACC).size());
    }
}
