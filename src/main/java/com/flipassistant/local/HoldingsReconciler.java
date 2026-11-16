package com.flipassistant.local;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Works out how many units of each item the player owns: inventory + bank + Grand Exchange slots. */
public final class HoldingsReconciler {

    private HoldingsReconciler() {
    }

    /** One Grand Exchange slot: a buy counts its filled units, a sell counts the units not yet sold. */
    public static final class GeSlot {
        public final int itemId;
        public final boolean buy;
        public final long total;
        public final long filled;

        public GeSlot(int itemId, boolean buy, long total, long filled) {
            this.itemId = itemId;
            this.buy = buy;
            this.total = total;
            this.filled = filled;
        }
    }

    public static Map<Integer, Long> ownedUnits(Map<Integer, Long> inventory, Map<Integer, Long> bank, List<GeSlot> slots) {
        Map<Integer, Long> out = new HashMap<>();
        add(out, inventory);
        add(out, bank);
        if (slots != null) {
            for (GeSlot s : slots) {
                if (s == null || s.itemId <= 0) {
                    continue;
                }
                long units = s.buy ? s.filled : Math.max(0L, s.total - s.filled);
                out.merge(s.itemId, units, Long::sum);
            }
        }
        return out;
    }

    private static void add(Map<Integer, Long> out, Map<Integer, Long> src) {
        if (src == null) {
            return;
        }
        for (Map.Entry<Integer, Long> e : src.entrySet()) {
            out.merge(e.getKey(), e.getValue(), Long::sum);
        }
    }
}
