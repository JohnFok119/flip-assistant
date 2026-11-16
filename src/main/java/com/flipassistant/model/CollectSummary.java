package com.flipassistant.model;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.IntFunction;

/** Builds the suggestion card's collect lines, one per Grand Exchange slot that has something to collect. */
public final class CollectSummary {

    /** Coins sit in the uncollected map as item 995. */
    static final int COINS = 995;
    public static final int MAX_LINES = 8;

    private CollectSummary() {
    }

    /**
     * Keeps only the slots whose offer is finished (bought, sold or cancelled, i.e. not empty and not active) and
     * that still have items or gp waiting. Running offers with partial fills are dropped.
     *
     * @param bySlot slot index -> itemId -> quantity
     * @param offers the account's offers, indexed by slot
     */
    public static Map<Integer, Map<Integer, Long>> finishedSlots(Map<Integer, Map<Integer, Long>> bySlot,
                                                                 List<Offer> offers) {
        Map<Integer, Map<Integer, Long>> out = new LinkedHashMap<>();
        for (Map.Entry<Integer, Map<Integer, Long>> slot : bySlot.entrySet()) {
            int index = slot.getKey();
            if (offers == null || index < 0 || index >= offers.size()) {
                continue;
            }
            Offer offer = offers.get(index);
            if (offer == null || offer.getStatus() == OfferStatus.EMPTY || offer.isActive()) {
                continue;
            }
            if (slot.getValue().values().stream().anyMatch(q -> q != null && q > 0)) {
                out.put(index, slot.getValue());
            }
        }
        return out;
    }

    /**
     * @param bySlot slot index (0-7, in the order to show) -> itemId -> quantity; zero quantities are skipped
     * @param nameOf item name for an item id
     * @return lines like {@code Slot 3: 3,520 × Yew logs} or {@code Slot 1: 95,832 gp}, at most {@link #MAX_LINES}
     */
    public static List<String> lines(Map<Integer, Map<Integer, Long>> bySlot, IntFunction<String> nameOf) {
        NumberFormat fmt = NumberFormat.getIntegerInstance(Locale.US);
        List<String> out = new ArrayList<>();
        for (Map.Entry<Integer, Map<Integer, Long>> slot : bySlot.entrySet()) {
            StringBuilder items = new StringBuilder();
            long coins = 0;
            for (Map.Entry<Integer, Long> e : slot.getValue().entrySet()) {
                long qty = e.getValue();
                if (qty <= 0) {
                    continue;
                }
                if (e.getKey() == COINS) {
                    coins += qty;
                    continue;
                }
                if (items.length() > 0) {
                    items.append(", ");
                }
                items.append(fmt.format(qty)).append(" × ").append(nameOf.apply(e.getKey()));
            }
            if (coins > 0) {
                if (items.length() > 0) {
                    items.append(", ");
                }
                items.append(fmt.format(coins)).append(" gp");
            }
            if (items.length() == 0) {
                continue;
            }
            // players see GE slots as 1-8; the indexes are 0-7
            out.add("Slot " + (slot.getKey() + 1) + ": " + items);
            if (out.size() == MAX_LINES) {
                break;
            }
        }
        return out;
    }
}
