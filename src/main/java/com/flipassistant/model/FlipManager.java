package com.flipassistant.model;

import com.flipassistant.controller.ItemController;
import com.flipassistant.util.Constants;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;

import javax.inject.Inject;
import javax.inject.Singleton;
import javax.swing.*;
import java.time.Instant;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * This class is essentially a cache of user flips that facilitates efficient access to the flips and statistics for
 * any time range and rs account(s) combination. Since after several years a (very) active user could have hundreds of
 * thousands of flips, it would be too slow to filter and re-calculate flips/statistics from scratch every time.
 * A bucketed aggregation strategy is used where we keep pre-computed weekly buckets of statistics and flips. For any
 * time range we can efficiently combine the weekly buckets and only have to re-calculate statistics for the partial
 * weeks on the boundaries of the time range. Have tested the UI experience with >100k flips.
 */
@Slf4j
@Singleton
@RequiredArgsConstructor(onConstructor_ = @Inject)
public class FlipManager {

    private static final int WEEK_SECS = 7 * 24 * 60 * 60;

    public static final Comparator<FlipV2> FLIP_STATUS_TIME_COMPARATOR =
                Comparator.comparing(FlipV2::isClosed).reversed().thenComparing(f -> f.getClosedTime() > 0 ? f.getClosedTime() : f.getOpenedTime());

    // dependencies
    private final ItemController itemController;

    @Setter
    private Runnable flipsChangedCallback = () -> {};

    // state
    private Integer intervalAccount;
    private int intervalStartTime;
    private Stats intervalStats = new Stats();

    final Map<UUID, Integer> existingCloseTimes = new HashMap<>();
    final List<WeekAggregate> weeks = new ArrayList<>(365*5);
    // one builder per account: it holds the open positions and which transactions belong to which flip
    final Map<Integer, LocalFlipBuilder> buildersByAccountId = new HashMap<>();


    public synchronized Integer getIntervalAccount() {
        return intervalAccount;
    }

    /**
     * Applies one new transaction of the account to its flips (live, as the player trades).
     *
     * @return the profit realised by this transaction (0 for buys and for sells that belong to no flip)
     */
    public synchronized long applyTransaction(int accountId, Transaction transaction) {
        LocalFlipBuilder builder = buildersByAccountId.computeIfAbsent(accountId, LocalFlipBuilder::new);
        LocalFlipBuilder.Result result = builder.apply(transaction);
        if (result.flip != null) {
            mergeFlip_(result.flip);
            SwingUtilities.invokeLater(flipsChangedCallback);
        }
        return result.profit;
    }

    /** Throws away the account's flips and builds them again from all of its transactions. */
    public synchronized void rebuildAccount(int accountId, List<Transaction> transactions) {
        clearAccount_(accountId);
        List<Transaction> sorted = new ArrayList<>(transactions);
        sorted.sort(Comparator.comparingLong(t -> t.getTimestamp() == null ? 0L : t.getTimestamp().getEpochSecond()));
        LocalFlipBuilder builder = new LocalFlipBuilder(accountId);
        Map<UUID, FlipV2> latestById = new LinkedHashMap<>();
        for (Transaction t : sorted) {
            LocalFlipBuilder.Result result = builder.apply(t);
            if (result.flip != null) {
                latestById.put(result.flip.getId(), result.flip);
            }
        }
        buildersByAccountId.put(accountId, builder);
        List<FlipV2> flips = new ArrayList<>(latestById.values());
        flips.sort(FLIP_STATUS_TIME_COMPARATOR);
        flips.forEach(this::mergeFlip_);
        recalculateIntervalStats();
    }

    /** Id of the flip the transaction is part of, or null if it belongs to no flip. */
    public synchronized UUID flipIdOfTransaction(int accountId, UUID transactionId) {
        LocalFlipBuilder builder = buildersByAccountId.get(accountId);
        return builder == null ? null : builder.flipIdOfTransaction(transactionId);
    }

    /** Ids of the transactions that make up the flip. */
    public synchronized List<UUID> transactionIdsOfFlip(int accountId, UUID flipId) {
        LocalFlipBuilder builder = buildersByAccountId.get(accountId);
        return builder == null ? new ArrayList<>() : builder.transactionIdsOfFlip(flipId);
    }

    public synchronized void mergeFlips(List<FlipV2> flips) {
        if (flips.isEmpty()) {
            return;
        }
        flips.sort(FLIP_STATUS_TIME_COMPARATOR);
        flips.forEach(this::mergeFlip_);
        SwingUtilities.invokeLater(flipsChangedCallback);
    }

    public synchronized Stats getIntervalStats() {
        return intervalStats.copy();
    }

    public synchronized Stats calculateStats(int startTime, Integer accountId) {
        if(accountId == null) {
            return calculateStatsAllAccounts(startTime);
        } else {
            return calculateStatsForAccount(startTime, accountId);
        }
    }

    public synchronized void setIntervalAccount(Integer account) {
        if (Objects.equals(account, intervalAccount)) {
            return;
        }
        intervalAccount = account;
        recalculateIntervalStats();
    }

    public synchronized void setIntervalStartTime(int startTime) {
        log.debug("time interval start set to: {}", Instant.ofEpochSecond(startTime));
        if (startTime == intervalStartTime) {
            return;
        }
        intervalStartTime = startTime;
        recalculateIntervalStats();
    }

    private void recalculateIntervalStats() {
        if(intervalAccount == null) {
            intervalStats = calculateStatsAllAccounts(intervalStartTime);
        } else {
            intervalStats = calculateStatsForAccount(intervalStartTime, intervalAccount);
        }
        log.debug("interval flips updated to {}, interval profit updated to {}", intervalStats.flipsMade, intervalStats.profit);
        SwingUtilities.invokeLater(flipsChangedCallback);
    }

    private Stats calculateStatsAllAccounts(int startTime) {
        Stats stats = new Stats();
        WeekAggregate w = getOrInitWeek(startTime);
        for (FlipV2 f : w.flipsAfter(startTime, false)) {
            stats.addFlip(f);
        }
        for(int i=w.pos+1; i < weeks.size(); i++) {
            stats.add(weeks.get(i).allStats);
        }
        return stats;
    }

    private Stats calculateStatsForAccount(int startTime, int accountId) {
        Stats stats = new Stats();
        WeekAggregate w = getOrInitWeek(startTime);
        for (FlipV2 f : w.flipsAfterForAccount(startTime, accountId)) {
            stats.addFlip(f);
        }
        for(int i=w.pos+1; i < weeks.size(); i++) {
            stats.add(weeks.get(i).accountIdToStats.get(accountId));
        }
        return stats;
    }

    public List<FlipV2> getPageFlips(int page, int pageSize) {
        return getPageFlips(page, pageSize,  intervalStartTime, intervalAccount);
    }

    public synchronized void aggregateFlips(int intervalStartTime, Integer accountId, boolean includeBuyingFlips, Consumer<FlipV2> c) {
        if (Objects.equals(accountId,-1)) {
            return;
        }

        // todo: buying flips also exist in the special Week with closed_time = 0, if arg intervalStartTime <= 0 then we
        //  can end up with duplicates pushed to the consumer because the BUYING flips gets added here and in the later section
        //  this is confusing and can lead to bugs - need to clean this up
        if(includeBuyingFlips) {
            WeekAggregate w = getOrInitWeek(0);
            List<FlipV2> f = accountId == null ? w.flipsAfter(-1, false) : w.flipsAfterForAccount(-1, accountId);
            f.stream()
                    .filter(i -> i.getOpenedTime() > intervalStartTime)
                    .filter(this::isTrackedFlip)
                    .forEach(c);
        }
        WeekAggregate intervalWeek = getOrInitWeek(intervalStartTime);
        for(int i=weeks.size()-1; i >= intervalWeek.pos; i--) {
            if (weeks.get(i).weekEnd <= intervalStartTime) {
                break;
            }
            WeekAggregate w = weeks.get(i);
            List<FlipV2> weekFlips = accountId == null ? w.flipsAfter(intervalStartTime, true) : w.flipsAfterForAccount(intervalStartTime, accountId);
            int n = weekFlips.size();
            // note: weekFlips are ascending order but we consume in descending order
            for(int ii=n-1; ii >= 0; ii--) {
                FlipV2 f = weekFlips.get(ii);
                if (isTrackedFlip(f)) {
                    c.accept(f);
                }
            }
        }
    }

    public synchronized List<FlipV2> getPageFlips(int page, int pageSize, int intervalStartTime, Integer accountId) {
        if (Objects.equals(accountId,-1)) {
            return new ArrayList<>();
        }

        int toSkip = (page -1) * pageSize;
        WeekAggregate intervalWeek = getOrInitWeek(intervalStartTime);
        List<FlipV2> pageFlips = new ArrayList<>(pageSize == Integer.MAX_VALUE ? 0 : pageSize);
        for(int i=weeks.size()-1; i >= intervalWeek.pos; i--) {
            if (weeks.get(i).weekEnd <= intervalStartTime || pageFlips.size() == pageSize) {
                break;
            }
            WeekAggregate w = weeks.get(i);
            List<FlipV2> weekFlips = accountId == null ? w.flipsAfter(intervalStartTime, true) : w.flipsAfterForAccount(intervalStartTime, accountId);
            int n = weekFlips.size();
            for(int ii=n-1; ii >= 0 && pageFlips.size() < pageSize; ii--) {
                FlipV2 flip = weekFlips.get(ii);
                if (!isTrackedFlip(flip)) {
                    continue;
                }
                if (toSkip > 0) {
                    toSkip -= 1;
                    continue;
                }
                pageFlips.add(flip);
            }
        }
        if (itemController != null) {
            pageFlips.forEach(flip -> flip.setCachedItemName(itemController.getItemName(flip.getItemId())));
        }
        return pageFlips;
    }

    public synchronized void reset() {
        intervalAccount = null;
        intervalStartTime = 0;
        intervalStats = new Stats();
        existingCloseTimes.clear();
        weeks.clear();
        buildersByAccountId.clear();
    }

    private void mergeFlip_(FlipV2 flip) {
        Integer existingCloseTime = existingCloseTimes.get(flip.getId());

        if(existingCloseTime != null) {
            WeekAggregate wa = getOrInitWeek(existingCloseTime);
            FlipV2 removed = wa.removeFlipIfUpdatedBefore(existingCloseTime, flip);
            if (removed == null) {
                // the flip we are merging is an out of date instance of the same flip
                return;
            }
            if(isInInterval(removed)) {
                intervalStats.subtractFlip(removed);
            }
        }
        WeekAggregate wa = getOrInitWeek(flip.getClosedTime());
        wa.addFlip(flip);
        if(isInInterval(flip)) {
            intervalStats.addFlip(flip);
        }

        existingCloseTimes.put(flip.getId(), flip.getClosedTime());
    }

    private boolean isInInterval(FlipV2 flip) {
        return flip.getClosedTime() >= intervalStartTime && (intervalAccount == null || flip.getAccountId() == intervalAccount);
    }

    private WeekAggregate getOrInitWeek(int closeTime) {
        int ws = closeTime - (closeTime % WEEK_SECS);
        int i = bisect(weeks.size(), (a) ->  Integer.compare(weeks.get(a).weekStart, ws));
        if (i >= 0){
            WeekAggregate w = weeks.get(i);
            w.pos = i;
            return w;
        }
        WeekAggregate wf = new WeekAggregate();
        wf.weekStart = ws;
        wf.weekEnd = ws + WEEK_SECS;
        wf.pos = -i-1;
        weeks.add(wf.pos, wf);
        return wf;
    }

    private void clearAccount_(int accountId) {
        for (WeekAggregate week : weeks) {
            List<FlipV2> accountFlips = week.accountIdToFlips.get(accountId);
            if (accountFlips != null) {
                accountFlips.forEach(f -> existingCloseTimes.remove(f.getId()));
            }
            week.deleteAccountFlips(accountId);
        }
        buildersByAccountId.remove(accountId);
    }

    class WeekAggregate {

        int pos; // note: only correct when returned by getOrInitWeek
        int weekStart;
        int weekEnd;

        Stats allStats = new Stats();
        Map<Integer, Stats> accountIdToStats = new HashMap<>(20);
        Map<Integer, List<FlipV2>> accountIdToFlips = new HashMap<>(20);

        void addFlip(FlipV2 flip) {
            int accountId = flip.getAccountId();
            allStats.addFlip(flip);
            accountIdToStats.computeIfAbsent(accountId, (k) -> new Stats()).addFlip(flip);
            List<FlipV2> flips = accountIdToFlips.computeIfAbsent(accountId, (k) -> new ArrayList<>());
            int i = bisect(flips.size(), closedTimeCmp(flips, flip.getId(), flip.getClosedTime()));
            flips.add(-i -1, flip);
        }

        FlipV2 removeFlipIfUpdatedBefore(int existingCloseTime, FlipV2 updatedFlip) {
            List<FlipV2> flips = accountIdToFlips.computeIfAbsent(updatedFlip.getAccountId(), (k) -> new ArrayList<>());
            int i = bisect(flips.size(), closedTimeCmp(flips, updatedFlip.getId(), existingCloseTime));
            FlipV2 flip = flips.get(i);
            // if the existing instance of the flip is updated more recently return null
            if (flip.isNewer(updatedFlip)) {
                return null;
            }
            allStats.subtractFlip(flip);
            flips.remove(i);
            accountIdToStats.get(updatedFlip.getAccountId()).subtractFlip(flip);
            return flip;
        }

        public List<FlipV2> flipsAfterForAccount(int time, int accountId) {
            if (weekEnd <= time) {
                return Collections.emptyList();
            }
            List<FlipV2> flips = accountIdToFlips.computeIfAbsent(accountId, (k) -> new ArrayList<>());
            if (time <= weekStart) {
                return flips;
            }
            int cut = -bisect(flips.size(), closedTimeCmp(flips, Constants.MAX_UUID, time)) - 1;
            return flips.subList(cut, flips.size());
        }

        public List<FlipV2> flipsAfter(int time, boolean requireSorted) {
            if (weekEnd <= time) {
                return Collections.emptyList();
            }
            List<FlipV2> combinedFlips = new ArrayList<>(allStats.flipsMade);
            accountIdToFlips.keySet().forEach(i -> combinedFlips.addAll(flipsAfterForAccount(time, i)));
            if (requireSorted) {
                combinedFlips.sort(Comparator.comparing(FlipV2::getClosedTime).thenComparing(FlipV2::getId));
            }
            return combinedFlips;
        }
        public void deleteAccountFlips(int accountId) {
            accountIdToFlips.computeIfAbsent(accountId, (k) -> new ArrayList<>()).forEach((FlipV2 f) -> {
                    allStats.subtractFlip(f);
                }
            );
            accountIdToFlips.remove(accountId);
            accountIdToStats.remove(accountId);
        }

        @Override
        public String toString() {
            return String.format("WeekAggregate[start=%s, flips=%d]", Instant.ofEpochSecond(weekStart), allStats.flipsMade);
        }

    }

    private Function<Integer, Integer> closedTimeCmp(List<FlipV2> flips, UUID id, int time) {
        return (a) -> {
            // sorts time ascending with id as tie-breaker
            int c = Integer.compare(flips.get(a).getClosedTime(), time);
            return c != 0 ? c : id.compareTo(flips.get(a).getId());
        };
    }

    private int bisect(int size, Function<Integer, Integer> cmpFunc) {
        int high = size -1;
        int low = 0;
        while (low <= high) {
            int mid = (low + high) >>> 1;
            int cmp = cmpFunc.apply(mid);
            if (cmp < 0)
                low = mid + 1;
            else if (cmp > 0)
                high = mid - 1;
            else
                return mid; // key found
        }
        return -(low + 1);  // key not found (low = insertion point)
    }

    private boolean isTrackedFlip(FlipV2 flip) {
        if (flip == null) {
            return false;
        }
        return PortfolioId.isInPortfolio(flip.getPortfolioId());
    }
}
