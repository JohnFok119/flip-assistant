package com.flipassistant.model;

import com.flipassistant.controller.Persistance;
import com.google.gson.*;
import lombok.*;
import lombok.extern.slf4j.Slf4j;
import net.runelite.client.util.Filepath;

import javax.inject.Inject;
import javax.inject.Singleton;
import java.io.BufferedReader;
import java.io.IOException;
import java.nio.file.NoSuchFileException;
import java.nio.file.StandardCopyOption;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ScheduledExecutorService;
import java.util.function.IntConsumer;


@Slf4j
@Singleton
@RequiredArgsConstructor(onConstructor_ = @Inject)
public class OfferManager {

    private static final String OFFER_FILE_TEMPLATE = "acc_%d_%d.json";

    private final Persistance persistance;

    // dependencies
    private final Gson gson;
    private final ScheduledExecutorService executorService;

    // state
    @Getter
    @Setter
    private int lastViewedSlotItemId = -1;
    @Getter
    @Setter
    private long lastViewedSlotItemPrice = -1;
    @Getter
    @Setter
    private int lastViewedSlotPriceTime = 0;
    @Getter
    private int viewedSlotItemId = -1;
    // told (on the thread that sets it, the client thread) when the item open in the GE offer screen changes;
    // -1 means no item is open. The side panel graph follows it.
    @Setter
    private volatile IntConsumer viewedSlotItemListener;
    // told (on the client thread) of every GE slot offer event: slot 0 to 7, the offer, the item name (null if
    // unknown). The Flips tab's slot strip follows it.
    @Setter
    private volatile SlotOfferListener slotOfferListener;
    @Getter
    @Setter
    private long viewedSlotItemPrice = -1;
    @Getter
    @Setter
    boolean offerJustPlaced = false;

    @FunctionalInterface
    public interface SlotOfferListener {
        void onSlotOffer(int slot, Offer offer, String itemName);
    }

    // more listeners (the Live graphs window adds one while it is open), told after the one above
    private final List<SlotOfferListener> extraSlotOfferListeners = new CopyOnWriteArrayList<>();
    // the last offer of each slot, so a listener added later (the Live graphs window) can start from the current state
    private final Offer[] lastSlotOffers = new Offer[8];
    private final String[] lastSlotNames = new String[8];

    public void addSlotOfferListener(SlotOfferListener listener) {
        extraSlotOfferListeners.add(listener);
    }

    public void removeSlotOfferListener(SlotOfferListener listener) {
        extraSlotOfferListeners.remove(listener);
    }

    /** The last offer told for each slot (index 0 to 7; null when none was told yet). */
    public synchronized Offer[] snapshotSlotOffers() {
        return Arrays.copyOf(lastSlotOffers, lastSlotOffers.length);
    }

    /** The item names that came with {@link #snapshotSlotOffers()}. */
    public synchronized String[] snapshotSlotNames() {
        return Arrays.copyOf(lastSlotNames, lastSlotNames.length);
    }

    public void notifySlotOffer(int slot, Offer offer, String itemName) {
        synchronized (this) {
            if (slot >= 0 && slot < lastSlotOffers.length) {
                lastSlotOffers[slot] = offer;
                lastSlotNames[slot] = itemName;
            }
        }
        SlotOfferListener listener = slotOfferListener;
        if (listener != null) {
            listener.onSlotOffer(slot, offer, itemName);
        }
        for (SlotOfferListener extra : extraSlotOfferListeners) {
            extra.onSlotOffer(slot, offer, itemName);
        }
    }

    public void setViewedSlotItemId(int itemId) {
        boolean changed = viewedSlotItemId != itemId;
        viewedSlotItemId = itemId;
        IntConsumer listener = viewedSlotItemListener;
        if (changed && listener != null) {
            listener.accept(itemId);
        }
    }

    private final Map<Long, Map<Integer, SavedOffer>> cachedOffers = new HashMap<>();
    private final Map<Long, Map<Integer, Filepath>> files = new ConcurrentHashMap<>();
    private final Map<Long, Map<Integer, SavedOffer>> lastSaved = new ConcurrentHashMap<>();
    // a counter per account slot, raised on every saveOffer (guarded by this)
    private final Map<String, Long> versions = new HashMap<>();
    // the newest counter written to disk per account slot (updated under the file lock)
    private final Map<String, Long> writtenVersions = new ConcurrentHashMap<>();

    private static String slotKey(Long accountHash, Integer slot) {
        return accountHash + ":" + slot;
    }

    public synchronized SavedOffer loadOffer(Long accountHash, Integer slot) {
        Map<Integer, SavedOffer> slotToOffer = cachedOffers.computeIfAbsent(accountHash, (k) -> new HashMap<>());
        return slotToOffer.computeIfAbsent(slot, (k) -> {
            Filepath file = getFile(accountHash, k);
            try (BufferedReader reader = file.openBufferedReader()) {
                return gson.fromJson(reader, SavedOffer.class);
            } catch (NoSuchFileException ignored) {
                return null;
            } catch (JsonSyntaxException | JsonIOException | IOException e) {
                log.warn("error loading saved offer json file {}", file, e);
                return null;
            }
        });
    }

    public synchronized void saveOffer(Long accountHash, Integer slot, SavedOffer offer) {
        Map<Integer, SavedOffer> slotToOffer = cachedOffers.computeIfAbsent(accountHash, (k) -> new HashMap<>());
        slotToOffer.put(slot, offer);
        versions.merge(slotKey(accountHash, slot), 1L, Long::sum);
        saveAsync(accountHash, slot);
    }

    private void saveAsync(Long accountHash, Integer slot) {
        executorService.submit(() -> save(accountHash, slot));
    }

    public synchronized void saveAll() {
        for(Long accountHash: cachedOffers.keySet()) {
            for(Integer slot: cachedOffers.get(accountHash).keySet()) {
                save(accountHash, slot);
            }
        }
    }

    private void save(Long accountHash, Integer slot) {
        // read the offer first: loadOffer takes the lock on this, and no thread may hold the file lock while waiting for it
        // (saveAll holds this and then takes the file lock)
        String key = slotKey(accountHash, slot);
        SavedOffer offer;
        long version;
        synchronized (this) {
            offer = loadOffer(accountHash, slot);
            version = versions.getOrDefault(key, 0L);
        }
        Filepath file = getFile(accountHash,slot);
        synchronized (file) {
            Long written = writtenVersions.get(key);
            if (written != null && written > version) {
                // a newer copy of this slot is already on disk: writing this older one would undo it
                return;
            }
            Map<Integer, SavedOffer> slotToLastSaved = lastSaved.computeIfAbsent(accountHash, (k)->new ConcurrentHashMap<>());
            SavedOffer lastSaved = slotToLastSaved.get(slot);
            if (Objects.equals(offer, lastSaved)) {
                writtenVersions.merge(key, version, Math::max);
            } else {
                // write a .tmp file then rename it over the real one, so a crash mid-write never leaves a corrupt or
                // empty offer file (which would read back as "no previous offer" and credit the whole fill again)
                Filepath tmpFile = file.getParent().joinSegment(file.getFileName() + ".tmp");
                try {
                    tmpFile.write(gson.toJson(offer) + System.lineSeparator());
                    tmpFile.moveTo(file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                    setLastSaved(slotToLastSaved, slot, offer);
                    writtenVersions.merge(key, version, Math::max);
                } catch (IOException e) {
                    log.warn("error saving offer json file {}", file, e);
                    setLastSaved(slotToLastSaved, slot, null);
                } finally {
                    try {
                        tmpFile.deleteIfExists();
                    } catch (IOException e) {
                        log.debug("could not remove temp file {}", tmpFile, e);
                    }
                }
            }
        }
    }


    // a ConcurrentHashMap takes no null values, so "nothing saved" is an absent key
    private static void setLastSaved(Map<Integer, SavedOffer> slotToLastSaved, Integer slot, SavedOffer offer) {
        if (offer == null) {
            slotToLastSaved.remove(slot);
        } else {
            slotToLastSaved.put(slot, offer);
        }
    }

    private Filepath getFile(Long accountHash, Integer slot) {
        Map<Integer, Filepath> slotToFile = files.computeIfAbsent(accountHash, (k) -> new ConcurrentHashMap<>());
        return slotToFile.computeIfAbsent(slot, (k) -> persistance.getDirectory().joinSegment(String.format(OFFER_FILE_TEMPLATE, accountHash, slot)));
    }
}
