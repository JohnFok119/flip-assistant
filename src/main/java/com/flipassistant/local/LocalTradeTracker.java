package com.flipassistant.local;

import com.flipassistant.controller.Persistance;
import com.flipassistant.engine.*;
import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import lombok.extern.slf4j.Slf4j;
import net.runelite.client.util.Filepath;

import javax.inject.Inject;
import javax.inject.Singleton;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.NoSuchFileException;
import java.util.*;
import java.util.concurrent.ScheduledExecutorService;

/**
 * Local record of what the player bought through the Grand Exchange while the plugin ran, per account:
 * (a) units bought in the current 4-hour buy-limit window and when that window started,
 * (b) units held from those buys and what was paid for them (sells subtract from the held units).
 * Items the player got any other way are never counted as holdings. Saved as one JSON file per account
 * through the same {@link Filepath} mechanism {@code OfferManager} uses.
 */
@Slf4j
@Singleton
public class LocalTradeTracker {

    static final String FILE_TEMPLATE = "acc_%d_local_trades.json";

    /** Trade state of one item. Public fields so Gson can read and write it. */
    public static final class ItemTrades {
        public long windowStartSec;
        public long unitsBoughtInWindow;
        public long heldQuantity;
        public long heldSpent;
        /** Units of the holding bought through offers that came from a Flip Assistant suggestion. Absent in old files (0). */
        public long suggestedQty;
        /** Average buy price per unit at the moment of the latest sell fill; kept after the holding is gone. */
        public long lastSoldAvgBuy;
        /** Epoch seconds of the most recent buy fill of the item. Absent in old files (0 = unknown). */
        public long lastBuyFillSec;
        /** Epoch seconds of the first buy fill of the current holding. Absent in old files (0 = unknown). */
        public long firstBuyFillSec;
        /** The sell price aimed for at the latest buy. Absent in old files (0 = unknown). */
        public long targetSell;
    }

    /** The JSON file content for one account. */
    public static final class AccountTrades {
        public Map<Integer, ItemTrades> items = new HashMap<>();
    }

    private final Persistance persistance;
    private final Gson gson;
    private final ScheduledExecutorService executorService;
    private final Map<Long, AccountTrades> cache = new HashMap<>();
    private final Map<Long, Filepath> files = new HashMap<>();
    // per account: the version of the newest snapshot taken (guarded by this) and of the newest one written to disk
    private final Map<Long, Long> snapshotVersions = new HashMap<>();
    private final Map<Long, Long> writtenVersions = new java.util.concurrent.ConcurrentHashMap<>();

    @Inject
    public LocalTradeTracker(Persistance persistance, Gson gson, ScheduledExecutorService executorService) {
        this.persistance = persistance;
        this.gson = gson;
        this.executorService = executorService;
    }

    /** In-memory only: nothing is read from or written to disk. */
    public LocalTradeTracker(Gson gson) {
        this(null, gson, null);
    }

    /** RuneLite reports -1 as the account hash while nobody is logged in: nothing is written for it. */
    public static boolean isUsableAccount(long accountHash) {
        // RuneLite uses -1 for "no account"; real hashes can be negative
        return accountHash != -1L && accountHash != 0L;
    }

    /** A buy fill: counts towards the buy-limit window and adds to the holdings. */
    public synchronized void recordBuy(long accountHash, int itemId, long quantity, long gpSpent, long nowSec) {
        recordBuy(accountHash, itemId, quantity, gpSpent, nowSec, false);
    }

    /** A buy fill; {@code suggested} is true when the offer came from a Flip Assistant suggestion. */
    public synchronized void recordBuy(long accountHash, int itemId, long quantity, long gpSpent, long nowSec,
                                       boolean suggested) {
        recordBuy(accountHash, itemId, quantity, gpSpent, nowSec, suggested, 0L);
    }

    /** A buy fill; {@code targetSell} is the sell price aimed for when the offer was placed (0 = unknown). */
    public synchronized void recordBuy(long accountHash, int itemId, long quantity, long gpSpent, long nowSec,
                                       boolean suggested, long targetSell) {
        if (quantity <= 0 || !isUsableAccount(accountHash)) {
            return;
        }
        ItemTrades t = load(accountHash).items.computeIfAbsent(itemId, k -> new ItemTrades());
        if (t.windowStartSec <= 0 || nowSec - t.windowStartSec >= EngineDefaults.BUY_LIMIT_WINDOW_SECONDS) {
            t.windowStartSec = nowSec;
            t.unitsBoughtInWindow = quantity;
        } else {
            t.unitsBoughtInWindow += quantity;
        }
        if (t.heldQuantity <= 0) {
            t.firstBuyFillSec = nowSec;
        }
        t.heldQuantity += quantity;
        t.lastBuyFillSec = nowSec;
        if (targetSell > 0) {
            t.targetSell = targetSell; // a later buy with no known target keeps the holding's own
        }
        if (suggested) {
            t.suggestedQty += quantity;
        }
        t.heldSpent += Math.max(0L, gpSpent);
        saveAsync(accountHash);
    }

    /** A sell fill: subtracts the units from the holdings (the average price of the rest stays the same). */
    public synchronized void recordSell(long accountHash, int itemId, long quantity) {
        reduceHolding(accountHash, itemId, quantity);
    }

    /**
     * Units used up without a sale (for example cast away with High Level Alchemy): lowers the holdings exactly like a
     * sale, so the item is no longer offered for sale. It records no proceeds and no flip, and the buy-limit window
     * is left alone.
     */
    public synchronized void recordConsumed(long accountHash, int itemId, long quantity) {
        reduceHolding(accountHash, itemId, quantity);
    }

    /** The Keep item button: forgets the held units except the ones already up for sale. */
    public synchronized void keepItem(long accountHash, int itemId, long unitsForSale) {
        if (!isUsableAccount(accountHash)) {
            return;
        }
        ItemTrades t = load(accountHash).items.get(itemId);
        if (t != null) {
            recordConsumed(accountHash, itemId, t.heldQuantity - unitsForSale);
        }
    }

    /**
     * Lowers every tracked holding to what the player actually owns (inventory + bank + GE slots), for fills the
     * plugin missed. Items missing from {@code ownedUnits} count as 0. Returns how many items were lowered.
     */
    public synchronized int reconcileHeld(long accountHash, Map<Integer, Long> ownedUnits) {
        if (!isUsableAccount(accountHash)) {
            return 0;
        }
        Map<Integer, Long> owned = ownedUnits == null ? new HashMap<>() : ownedUnits;
        Map<Integer, ItemTrades> items = load(accountHash).items;
        int lowered = 0;
        int checked = 0;
        for (Integer itemId : new ArrayList<>(items.keySet())) {
            ItemTrades t = items.get(itemId);
            if (t == null || t.heldQuantity <= 0) {
                continue;
            }
            checked++;
            long old = t.heldQuantity;
            long have = Math.max(0L, owned.getOrDefault(itemId, 0L));
            if (have < old) {
                reduceHolding(accountHash, itemId, old - have);
                lowered++;
                log.info("Reconciled held item {}: {} -> {}", itemId, old, have);
            }
        }
        if (lowered > 0) {
            log.info("Reconcile held: {} items checked, {} lowered", checked, lowered);
        } else {
            log.debug("Reconcile held: {} items checked, {} lowered", checked, lowered);
        }
        return lowered;
    }

    private void reduceHolding(long accountHash, int itemId, long quantity) {
        if (quantity <= 0 || !isUsableAccount(accountHash)) {
            return;
        }
        ItemTrades t = load(accountHash).items.get(itemId);
        if (t == null || t.heldQuantity <= 0) {
            return;
        }
        t.suggestedQty = Math.max(0L, t.suggestedQty - quantity);
        t.lastSoldAvgBuy = t.heldSpent / t.heldQuantity;
        if (quantity >= t.heldQuantity) {
            t.heldQuantity = 0;
            t.heldSpent = 0;
            t.suggestedQty = 0;
            t.firstBuyFillSec = 0;
            t.targetSell = 0;
        } else {
            long remaining = t.heldQuantity - quantity;
            t.heldSpent = (long) ((double) t.heldSpent * remaining / t.heldQuantity);
            t.heldQuantity = remaining;
            t.suggestedQty = Math.min(t.suggestedQty, remaining);
        }
        saveAsync(accountHash);
    }

    /** Buy-limit usage per item. The engine decides whether a window has expired. */
    public synchronized Map<Integer, BuyLimitUsage> buyLimitUsage(long accountHash) {
        Map<Integer, BuyLimitUsage> out = new HashMap<>();
        for (Map.Entry<Integer, ItemTrades> e : load(accountHash).items.entrySet()) {
            ItemTrades t = e.getValue();
            if (t.windowStartSec > 0 && t.unitsBoughtInWindow > 0) {
                out.put(e.getKey(), new BuyLimitUsage(t.unitsBoughtInWindow, t.windowStartSec));
            }
        }
        return out;
    }

    /** Holdings bought through the GE: quantity and average buy price (spent / quantity). */
    public synchronized List<Holding> holdings(long accountHash) {
        List<Holding> out = new ArrayList<>();
        for (Map.Entry<Integer, ItemTrades> e : load(accountHash).items.entrySet()) {
            ItemTrades t = e.getValue();
            if (t.heldQuantity > 0) {
                out.add(new Holding(e.getKey(), t.heldQuantity, t.heldSpent / t.heldQuantity, t.lastBuyFillSec,
                        t.firstBuyFillSec, t.targetSell));
            }
        }
        out.sort((a, b) -> Integer.compare(a.itemId, b.itemId));
        return out;
    }

    /** Only the units bought from a suggestion: quantity is suggestedQty, price is the average over the whole holding. */
    public synchronized List<Holding> suggestedHoldings(long accountHash) {
        List<Holding> out = new ArrayList<>();
        for (Map.Entry<Integer, ItemTrades> e : load(accountHash).items.entrySet()) {
            ItemTrades t = e.getValue();
            if (t.heldQuantity > 0 && t.suggestedQty > 0) {
                out.add(new Holding(e.getKey(), Math.min(t.suggestedQty, t.heldQuantity), t.heldSpent / t.heldQuantity,
                        t.lastBuyFillSec, t.firstBuyFillSec));
            }
        }
        out.sort((a, b) -> Integer.compare(a.itemId, b.itemId));
        return out;
    }

    /**
     * Average buy price per unit by item: the current holding's, else the one the latest sell was made against.
     * Items never bought through the GE are missing.
     */
    public synchronized Map<Integer, Long> averageBuyPrices(long accountHash) {
        Map<Integer, Long> out = new HashMap<>();
        for (Map.Entry<Integer, ItemTrades> e : load(accountHash).items.entrySet()) {
            Long price = averageBuyPrice(e.getValue());
            if (price != null) {
                out.put(e.getKey(), price);
            }
        }
        return out;
    }

    /** The same price as {@link #averageBuyPrices} for one item, without copying the map; null when unknown. */
    public synchronized Long averageBuyPrice(long accountHash, int itemId) {
        ItemTrades t = load(accountHash).items.get(itemId);
        return t == null ? null : averageBuyPrice(t);
    }

    private static Long averageBuyPrice(ItemTrades t) {
        if (t.heldQuantity > 0) {
            return t.heldSpent / t.heldQuantity;
        }
        return t.lastSoldAvgBuy > 0 ? t.lastSoldAvgBuy : null;
    }

    public synchronized String toJson(long accountHash) {
        return gson.toJson(load(accountHash));
    }

    public synchronized void saveAll() {
        for (Long accountHash : new ArrayList<>(cache.keySet())) {
            save(accountHash);
        }
    }

    private AccountTrades load(long accountHash) {
        AccountTrades cached = cache.get(accountHash);
        if (cached != null) {
            return cached;
        }
        AccountTrades loaded = null;
        if (persistance != null) {
            Filepath file = getFile(accountHash);
            try (BufferedReader reader = file.openBufferedReader()) {
                loaded = gson.fromJson(reader, AccountTrades.class);
            } catch (NoSuchFileException ignored) {
                // first run for this account
            } catch (JsonParseException | IOException e) {
                log.warn("error loading local trades file {}: {}", Persistance.redact(file), Persistance.redact(e));
            }
        }
        if (loaded == null || loaded.items == null) {
            loaded = new AccountTrades();
        }
        cache.put(accountHash, loaded);
        return loaded;
    }

    private void saveAsync(long accountHash) {
        if (persistance == null || executorService == null) {
            return;
        }
        executorService.submit(() -> save(accountHash));
    }

    private void save(long accountHash) {
        if (persistance == null) {
            return;
        }
        Filepath file;
        String json;
        long version;
        synchronized (this) {
            file = getFile(accountHash);
            json = gson.toJson(load(accountHash));
            version = snapshotVersions.merge(accountHash, 1L, Long::sum);
        }
        writeIfNewest(file, accountHash, version, json);
    }

    /** Writes the snapshot unless a newer one of the same account was already written, so an old snapshot never lands last. */
    void writeIfNewest(Filepath file, long accountHash, long version, String json) {
        synchronized (file) {
            Long written = writtenVersions.get(accountHash);
            if (written != null && written >= version) {
                return;
            }
            try (BufferedWriter writer = file.openBufferedWriter()) {
                writer.write(json);
                writer.newLine();
                writtenVersions.put(accountHash, version);
            } catch (IOException e) {
                log.warn("error saving local trades file {}: {}", Persistance.redact(file), Persistance.redact(e));
            }
        }
    }

    private Filepath getFile(long accountHash) {
        return files.computeIfAbsent(accountHash,
                k -> persistance.getDirectory().joinSegment(String.format(FILE_TEMPLATE, accountHash)));
    }
}
