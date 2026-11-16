package com.flipassistant.local;

import com.flipassistant.engine.Holding;

import java.text.NumberFormat;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.HashSet;

/** Pure logic for the "being flipped" inventory badge and tooltip, fed by the local holdings. */
public final class FlipBadges {

    private FlipBadges() {
    }

    /** The unnoted item ids that get a badge: every item with a holding above 0. */
    public static Set<Integer> badgedItemIds(List<Holding> holdings) {
        Set<Integer> ids = new HashSet<>();
        if (holdings == null) {
            return ids;
        }
        for (Holding h : holdings) {
            if (h != null && h.quantity > 0) {
                ids.add(h.itemId);
            }
        }
        return ids;
    }

    /** Badge ids when the setting is on; none when it is off. Pass the tracker's suggested holdings. */
    public static Set<Integer> badgedItemIds(List<Holding> suggestedHoldings, boolean enabled) {
        return enabled ? badgedItemIds(suggestedHoldings) : new HashSet<>();
    }

    /** Tooltip holdings when the setting is on; none when it is off. */
    public static Map<Integer, Holding> byItemId(List<Holding> suggestedHoldings, boolean enabled) {
        return enabled ? byItemId(suggestedHoldings) : new HashMap<>();
    }

    /** Holdings above 0 by unnoted item id. */
    public static Map<Integer, Holding> byItemId(List<Holding> holdings) {
        Map<Integer, Holding> out = new HashMap<>();
        if (holdings == null) {
            return out;
        }
        for (Holding h : holdings) {
            if (h != null && h.quantity > 0) {
                out.put(h.itemId, h);
            }
        }
        return out;
    }

    /** The tooltip line, for example {@code Flip: 3,520 bought at 189 gp avg}. */
    public static String tooltipLine(Holding h) {
        NumberFormat fmt = NumberFormat.getIntegerInstance(Locale.US);
        return "Flip: " + fmt.format(h.quantity) + " bought at " + fmt.format(h.buyPrice) + " gp avg";
    }
}
