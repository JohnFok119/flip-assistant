package com.flipassistant.model;

import com.flipassistant.util.MutableReference;
import com.google.inject.Singleton;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.ItemID;

import java.util.*;


@Slf4j
@Singleton
@RequiredArgsConstructor(onConstructor_ = @javax.inject.Inject)
public class GrandExchangeUncollectedManager {

    // dependencies
    private final Client client;

    // stated
    private int lastUncollectedAddedTick = -1;
    private int lastClearedTick = -1;
    private final Map<Integer, Long> lastClearedUncollected = new HashMap<>();
    private final List<Integer> lastClearedSlots = new ArrayList<>();
    // accountId -> [slot -> [itemID -> quantity]]
    private final Map<Long, Map<Integer, Map<Integer, Long>>> uncollected = new HashMap<>();
    // accountId -> slots whose first offer event since startup / the last LOGIN_SCREEN has been seen
    private final Map<Long, Set<Integer>> seededSlots = new HashMap<>();

    public synchronized boolean HasUncollected(Long accountHash) {
        Map<Integer, Map<Integer, Long>> slotToUncollected = this.uncollected.computeIfAbsent(accountHash, (k) -> new HashMap<>());
        MutableReference<Boolean> hasUncollected = new MutableReference<>(false);
        slotToUncollected.forEach((slot, itemToQty) -> {
            itemToQty.forEach((i, q) -> {
                if(q > 0) {
                    log.debug("{} slot {} item {} uncollected {}", accountHash, slot, i, q);
                    hasUncollected.setValue(true);
                }
            });
        });
        return hasUncollected.getValue();
    }

    public synchronized Map<Integer, Long> loadAllUncollected(Long accountHash) {
        Map<Integer, Map<Integer, Long>> slotToUncollected = this.uncollected.computeIfAbsent(accountHash, (k) -> new HashMap<>());
        Map<Integer, Long> itemIdToQuantity = new HashMap<>();
        slotToUncollected.values().forEach(itemIdToQty -> itemIdToQty.forEach((k, v) -> itemIdToQuantity.merge(k, v, Long::sum)));
        return itemIdToQuantity;
    }

    public synchronized Map<Integer, Long> loadSlotUncollected(Long accountHash, Integer slot) {
        Map<Integer, Map<Integer, Long>> slotToUncollected = this.uncollected.computeIfAbsent(accountHash, (k) -> new HashMap<>());
        return slotToUncollected.computeIfAbsent(slot, (k) -> new HashMap<>());
    }

    /** A copy of what is waiting in each slot: slot (ascending) -> itemId -> quantity, positive quantities only. */
    public synchronized Map<Integer, Map<Integer, Long>> snapshotBySlot(Long accountHash) {
        Map<Integer, Map<Integer, Long>> out = new TreeMap<>();
        Map<Integer, Map<Integer, Long>> slotToUncollected = this.uncollected.get(accountHash);
        if (slotToUncollected == null) {
            return out;
        }
        slotToUncollected.forEach((slot, itemToQty) -> {
            Map<Integer, Long> positive = new TreeMap<>();
            itemToQty.forEach((item, qty) -> {
                if (qty > 0) {
                    positive.put(item, qty);
                }
            });
            if (!positive.isEmpty()) {
                out.put(slot, positive);
            }
        });
        return out;
    }

    public synchronized void addUncollected(Long accountHash, Integer slot, int itemId, long quantity, long gp, boolean newOffer) {
        lastUncollectedAddedTick = client.getTickCount();
        Map<Integer, Map<Integer, Long>> slotToUncollected = this.uncollected.computeIfAbsent(accountHash, (k) -> new HashMap<>());
        Map<Integer, Long> itemIdToQuantity = slotToUncollected.computeIfAbsent(slot, (k) -> new HashMap<>());
        if (newOffer) {
           // a new offer in the slot replaces what was there; later fills of the same offer accumulate
           itemIdToQuantity.clear();
        }
        if(quantity > 0) {
            log.debug("tick {} added {} of item {} to uncollected", client.getTickCount(), quantity, itemId);
            itemIdToQuantity.merge(itemId, quantity, Long::sum);
        }
        if (gp > 0) {
            log.debug("tick {} added {} gp to uncollected", client.getTickCount(), gp);
            itemIdToQuantity.merge(ItemID.COINS_995, gp, Long::sum);
        }
    }

    /**
     * True the first time it is called for this account's slot since startup or the last {@link #reset()}
     * (a client restart or a login drops the in-memory uncollected, so the first event per slot re-seeds it).
     */
    public synchronized boolean markSeeded(Long accountHash, int slot) {
        return seededSlots.computeIfAbsent(accountHash, (k) -> new HashSet<>()).add(slot);
    }

    /**
     * Sets this slot's uncollected from the finished offer itself, replacing what was there. An offer that is not
     * finished (EMPTY, BUYING, SELLING) or has no item leaves the slot as it is.
     * <p>
     * {@code spent} is RuneLite's {@code GrandExchangeOffer.getSpent()}: the total coins traded so far (paid for a buy,
     * received for a sell). It is used as is, with no tax rule of our own.
     * <ul>
     *   <li>BOUGHT: the filled items.</li>
     *   <li>CANCELLED_BUY: the filled items and the refund of the unfilled part, (total - filled) x price.</li>
     *   <li>SOLD: the coins received (spent).</li>
     *   <li>CANCELLED_SELL: the unsold items (total - sold) and the coins received for the sold ones (spent).</li>
     * </ul>
     *
     * @return true when the slot was set from the offer
     */
    public synchronized boolean seedFromOffer(Long accountHash, int slot, SavedOffer offer) {
        if (offer == null || offer.getState() == null || offer.getItemId() <= 0) {
            return false;
        }
        long items;
        long gp;
        switch (offer.getState()) {
            case BOUGHT:
                items = offer.getQuantitySold();
                gp = 0;
                break;
            case CANCELLED_BUY:
                items = offer.getQuantitySold();
                gp = (long) (offer.getTotalQuantity() - offer.getQuantitySold()) * offer.getPrice();
                break;
            case SOLD:
                items = 0;
                gp = offer.getSpent();
                break;
            case CANCELLED_SELL:
                items = offer.getTotalQuantity() - offer.getQuantitySold();
                gp = offer.getSpent();
                break;
            default:
                return false;
        }
        Map<Integer, Map<Integer, Long>> slotToUncollected = this.uncollected.computeIfAbsent(accountHash, (k) -> new HashMap<>());
        slotToUncollected.remove(slot);
        if (items <= 0 && gp <= 0) {
            return true; // finished with nothing waiting: the slot is correctly clear
        }
        lastUncollectedAddedTick = client.getTickCount();
        Map<Integer, Long> itemIdToQuantity = new HashMap<>();
        if (items > 0) {
            itemIdToQuantity.put(offer.getItemId(), items);
        }
        if (gp > 0) {
            itemIdToQuantity.merge(ItemID.COINS_995, gp, Long::sum);
        }
        slotToUncollected.put(slot, itemIdToQuantity);
        log.debug("tick {} seeded slot {} uncollected from its {} offer: {}", client.getTickCount(), slot, offer.getState(), itemIdToQuantity);
        return true;
    }

    public synchronized void ensureSlotClear(Long accountHash, int slot) {
        Map<Integer, Map<Integer, Long>> slotToUncollected = this.uncollected.computeIfAbsent(accountHash, (k) -> new HashMap<>());
        slotToUncollected.remove(slot);
    }

    public synchronized void clearSlotUncollected(Long accountHash, int slot) {
        Map<Integer, Long> slotUncollected = loadSlotUncollected(accountHash, slot);
        int tick = client.getTickCount();
        if(tick != lastClearedTick) {
            lastClearedUncollected.clear();
            lastClearedSlots.clear();
            lastClearedTick = tick;
        }
        lastClearedSlots.add(slot);
        slotUncollected.forEach((key, value) -> lastClearedUncollected.merge(key, value, Long::sum));
        Map<Integer, Map<Integer, Long>> slotToUncollected = this.uncollected.computeIfAbsent(accountHash, (k) -> new HashMap<>());
        slotToUncollected.remove(slot);
    }

    public synchronized void clearAllUncollected(Long accountHash) {
        log.debug("tick {} clearAllUncollected", client.getTickCount());
        Map<Integer, Long> allUncollected = loadAllUncollected(accountHash);
        int tick = client.getTickCount();
        if(tick != lastClearedTick) {
            lastClearedUncollected.clear();
            lastClearedSlots.clear();
            lastClearedTick = tick;
        }
        lastClearedSlots.addAll(Arrays.asList(0, 1, 2, 3, 4, 5, 6, 7));
        allUncollected.forEach((key, value) -> {
            if(value > 0) {
                log.debug("tick {} cleared item {}, qty {}", client.getTickCount(), key, value);
                lastClearedUncollected.merge(key, value, Long::sum);
            }
        });
        uncollected.remove(accountHash);
    }

    public synchronized int getLastClearedTick() {
        return lastClearedTick;
    }

    public synchronized Map<Integer, Long> getLastClearedUncollected() {
        return lastClearedUncollected;
    }

    public synchronized List<Integer> getLastClearedSlots() {
        return lastClearedSlots;
    }

    public synchronized int getLastUncollectedAddedTick() {
        return lastUncollectedAddedTick;
    }

    public synchronized void reset() {
        lastClearedUncollected.clear();
        lastClearedTick = -1;
        lastUncollectedAddedTick = -1;
        uncollected.clear();
        seededSlots.clear();
    }
}
