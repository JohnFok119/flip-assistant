package com.flipassistant.ui.livegraphs;

import com.flipassistant.model.FlipV2;
import com.flipassistant.model.Offer;
import com.flipassistant.model.OfferStatus;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.IntFunction;

/** Pure: the rows of the Grand Exchange offers panel (Active, Completed, Cancelled). */
public final class OfferRows {

    /** Most rows kept in the Completed and Cancelled tabs. */
    static final int MAX_ROWS = 50;

    private OfferRows() {
    }

    /** A running offer. */
    public static final class Active {
        public final int itemId;
        public final String name;
        public final boolean buy;
        public final long price;
        public final long filled;
        public final long quantity;
        /** price x quantity. */
        public final long value;

        Active(int itemId, String name, boolean buy, long price, long filled, long quantity) {
            this.itemId = itemId;
            this.name = name;
            this.buy = buy;
            this.price = price;
            this.filled = filled;
            this.quantity = quantity;
            this.value = price * quantity;
        }
    }

    /** A flip that finished (or part of it). */
    public static final class Done {
        public final int itemId;
        public final String name;
        public final long time;
        public final long quantity;
        public final long avgBuy;
        public final long avgSell;
        public final long profit;

        Done(int itemId, String name, long time, long quantity, long avgBuy, long avgSell, long profit) {
            this.itemId = itemId;
            this.name = name;
            this.time = time;
            this.quantity = quantity;
            this.avgBuy = avgBuy;
            this.avgSell = avgSell;
            this.profit = profit;
        }
    }

    /** A cancelled offer read off the suggestion log. */
    public static final class Cancelled {
        public final int itemId;
        public final String name;
        public final long time;
        public final boolean buy;
        /** Quantity that had filled before the cancel; -1 when the line does not say. */
        public final long filled;

        Cancelled(int itemId, String name, long time, boolean buy, long filled) {
            this.itemId = itemId;
            this.name = name;
            this.time = time;
            this.buy = buy;
            this.filled = filled;
        }
    }

    /** Running offers of the slots in slot order; empty slots and slots without an item are skipped. */
    public static List<Active> active(Offer[] slots, String[] names) {
        List<Active> out = new ArrayList<>();
        if (slots == null) {
            return out;
        }
        for (int i = 0; i < slots.length; i++) {
            Offer o = slots[i];
            if (o == null || o.getItemId() <= 0
                    || (o.getStatus() != OfferStatus.BUY && o.getStatus() != OfferStatus.SELL)) {
                continue;
            }
            String name = names != null && i < names.length && names[i] != null ? names[i] : "Item " + o.getItemId();
            out.add(new Active(o.getItemId(), name, o.getStatus() == OfferStatus.BUY, o.getPrice(),
                    o.getAmountTraded(), o.getAmountTotal()));
        }
        return out;
    }

    /** Flips that sold something, newest first. */
    public static List<Done> completed(List<FlipV2> flips, IntFunction<String> names) {
        List<Done> out = new ArrayList<>();
        if (flips == null) {
            return out;
        }
        for (FlipV2 f : flips) {
            if (f == null || f.getClosedQuantity() <= 0) {
                continue;
            }
            String name = names.apply(f.getItemId());
            out.add(new Done(f.getItemId(), name == null ? "Item " + f.getItemId() : name, f.lastTransactionTime(),
                    f.getClosedQuantity(), f.getAvgBuyPrice(), f.getAvgSellPrice(), f.getProfit()));
        }
        out.sort(Comparator.comparingLong((Done d) -> d.time).reversed());
        return out.size() > MAX_ROWS ? new ArrayList<>(out.subList(0, MAX_ROWS)) : out;
    }

    /** The "cancelled" events of the suggestion log, newest first. Damaged lines are skipped. */
    public static List<Cancelled> cancelled(List<String> logLines, IntFunction<String> names) {
        List<Cancelled> out = new ArrayList<>();
        if (logLines == null) {
            return out;
        }
        for (String line : logLines) {
            if (line == null || !line.contains("\"cancelled\"")) {
                continue;
            }
            try {
                JsonElement parsed = new JsonParser().parse(line);
                if (!parsed.isJsonObject()) {
                    continue;
                }
                JsonObject o = parsed.getAsJsonObject();
                if (!"cancelled".equals(text(o, "ev"))) {
                    continue;
                }
                String side = text(o, "side");
                long ts = number(o, "ts", 0);
                int itemId = (int) number(o, "itemId", 0);
                if (ts <= 0 || itemId <= 0 || (!"buy".equals(side) && !"sell".equals(side))) {
                    continue;
                }
                String name = names.apply(itemId);
                out.add(new Cancelled(itemId, name == null ? "Item " + itemId : name, ts, "buy".equals(side),
                        number(o, "filled", -1)));
            } catch (RuntimeException ignored) {
                // a damaged line is skipped
            }
        }
        out.sort(Comparator.comparingLong((Cancelled c) -> c.time).reversed());
        return out.size() > MAX_ROWS ? new ArrayList<>(out.subList(0, MAX_ROWS)) : out;
    }

    private static String text(JsonObject o, String key) {
        JsonElement e = o.get(key);
        return e == null || e.isJsonNull() || !e.isJsonPrimitive() ? null : e.getAsString();
    }

    private static long number(JsonObject o, String key, long fallback) {
        JsonElement e = o.get(key);
        if (e == null || e.isJsonNull() || !e.isJsonPrimitive()) {
            return fallback;
        }
        try {
            return e.getAsLong();
        } catch (RuntimeException ex) {
            return fallback;
        }
    }
}
