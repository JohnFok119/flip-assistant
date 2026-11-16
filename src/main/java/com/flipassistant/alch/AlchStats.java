package com.flipassistant.alch;

import com.flipassistant.controller.Persistance;
import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import lombok.extern.slf4j.Slf4j;

import javax.inject.Inject;
import com.google.inject.name.Named;
import javax.inject.Singleton;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Everything the player earned from High Level Alchemy, kept apart from the flip profit: nothing in here is read by
 * {@code FlipManager}, the session summary or the Profit log.
 *
 * <p>Every cast is one JSON line of {@code acc_<hash>_alch_log.jsonl} (all time). The session is the casts since
 * login or since {@link #resetSession()}; it lives in memory only. {@link #record} is cheap and safe on the client
 * thread: the file write and the first read of an account's file go through the executor.
 */
@Slf4j
@Singleton
public class AlchStats {

    public static final String FILE_TEMPLATE = "acc_%d_alch_log.jsonl";

    /** A gap between two casts longer than this does not count as alching time. */
    public static final long ACTIVE_GAP_SECONDS = 120L;

    /** Where the log lines of an account live. Tests use an in-memory one. */
    public interface Store {
        /** All non-empty lines of the account's log; empty when nothing was written. */
        List<String> readLines(long accountHash);

        void appendLine(long accountHash, String line);
    }

    /** One item's share of a {@link Summary}. */
    public static final class ItemLine {
        public final int itemId;
        public final long casts;
        public final long gross;
        public final long profit;

        ItemLine(int itemId, long casts, long gross, long profit) {
            this.itemId = itemId;
            this.casts = casts;
            this.gross = gross;
            this.profit = profit;
        }
    }

    /** Totals of a list of casts. */
    public static final class Summary {
        public final long casts;
        /** Sum of the alch values (what the casts paid out before any cost). */
        public final long gross;
        /** Sum of the real profit; casts with an unknown cost add 0. */
        public final long profit;
        /** Casts whose item cost or rune price was unknown (counted in gross only). */
        public final long unknownCostCasts;
        /** Alching time worked out from the cast times. */
        public final long activeSeconds;
        /** Real profit per hour of alching; 0 when there is not enough to tell. */
        public final long profitPerHour;
        /** Per item, best real profit first. */
        public final List<ItemLine> items;

        Summary(long casts, long gross, long profit, long unknownCostCasts, long activeSeconds, long profitPerHour,
                List<ItemLine> items) {
            this.casts = casts;
            this.gross = gross;
            this.profit = profit;
            this.unknownCostCasts = unknownCostCasts;
            this.activeSeconds = activeSeconds;
            this.profitPerHour = profitPerHour;
            this.items = items;
        }

        public static final Summary EMPTY = new Summary(0, 0, 0, 0, 0, 0, Collections.<ItemLine>emptyList());
    }

    /** The session and the all-time totals of one account. */
    public static final class Snapshot {
        public final Summary session;
        public final Summary allTime;
        /** False while the account's file is still being read (all-time then holds only the casts of this run). */
        public final boolean allTimeLoaded;

        Snapshot(Summary session, Summary allTime, boolean allTimeLoaded) {
            this.session = session;
            this.allTime = allTime;
            this.allTimeLoaded = allTimeLoaded;
        }
    }

    private static final class AccountData {
        final List<AlchCast> casts = new ArrayList<>();
        /** Casts recorded before the file was read: they are not in the file yet. */
        final List<AlchCast> early = new ArrayList<>();
        boolean loaded;
        boolean loading;
    }

    private final Store store;
    private final Gson gson;
    private final Executor io;
    private final Map<Long, AccountData> accounts = new HashMap<>();
    private final Map<Long, List<AlchCast>> session = new HashMap<>();
    private final AtomicLong version = new AtomicLong();

    @Inject
    public AlchStats(Persistance persistance, Gson gson, @Named("flipAssistantExecutor") ScheduledExecutorService executor) {
        this(fileStore(persistance), gson, executor);
    }

    public AlchStats(Store store, Gson gson, Executor io) {
        this.store = store;
        this.gson = gson;
        this.io = io;
    }

    /** The log of an account in the plugin folder, through {@link Persistance} (it joins the file name onto the plugin directory). */
    public static Store fileStore(Persistance persistance) {
        return new Store() {
            @Override
            public List<String> readLines(long accountHash) {
                return persistance.readLines(String.format(FILE_TEMPLATE, accountHash));
            }

            @Override
            public void appendLine(long accountHash, String line) {
                persistance.appendLine(String.format(FILE_TEMPLATE, accountHash), line);
            }
        };
    }

    /** Changes whenever the numbers may have changed, so a screen can skip a refresh. */
    public long version() {
        return version.get();
    }

    // ---------------------------------------------------------------- writing

    /** Counts one cast: in memory now, in the file through the executor. Cheap; safe on the client thread. */
    public void record(long accountHash, AlchCast cast) {
        boolean startLoad = false;
        synchronized (this) {
            session.computeIfAbsent(accountHash, k -> new ArrayList<>()).add(cast);
            AccountData d = accounts.computeIfAbsent(accountHash, k -> new AccountData());
            if (d.loaded) {
                d.casts.add(cast);
                persist(accountHash, cast);
            } else {
                d.early.add(cast);
                if (!d.loading) {
                    d.loading = true;
                    startLoad = true;
                }
            }
        }
        version.incrementAndGet();
        if (startLoad) {
            io.execute(() -> load(accountHash));
        }
    }

    /** Starts the session again from zero (login, or the Reset button). The all-time numbers stay. */
    public void resetSession() {
        synchronized (this) {
            session.clear();
        }
        version.incrementAndGet();
    }

    /** Reads the account's file in the background (once). Safe on any thread. */
    public void loadAsync(long accountHash) {
        synchronized (this) {
            AccountData d = accounts.computeIfAbsent(accountHash, k -> new AccountData());
            if (d.loaded || d.loading) {
                return;
            }
            d.loading = true;
        }
        io.execute(() -> load(accountHash));
    }

    /** Reads the account's file now and merges the casts that were recorded meanwhile. Call off the client and Swing threads. */
    public void load(long accountHash) {
        List<AlchCast> parsed = new ArrayList<>();
        try {
            for (String line : store.readLines(accountHash)) {
                AlchCast cast = decode(gson, line);
                if (cast != null) {
                    parsed.add(cast);
                }
            }
        } catch (RuntimeException e) {
            log.warn("could not read the alch log of account {}", accountHash, e);
        }
        synchronized (this) {
            AccountData d = accounts.computeIfAbsent(accountHash, k -> new AccountData());
            if (d.loaded) {
                return;
            }
            d.casts.clear();
            d.casts.addAll(parsed);
            for (AlchCast early : d.early) {
                d.casts.add(early);
                persist(accountHash, early);
            }
            d.early.clear();
            d.loaded = true;
            d.loading = false;
        }
        version.incrementAndGet();
    }

    private void persist(long accountHash, AlchCast cast) {
        final String line = encode(gson, cast);
        io.execute(() -> {
            try {
                store.appendLine(accountHash, line);
            } catch (RuntimeException e) {
                log.warn("could not write the alch log of account {}", accountHash, e);
            }
        });
    }

    // ---------------------------------------------------------------- reading

    /** Session and all-time totals of an account. Does the sums on the calling thread: call off the Swing thread. */
    public Snapshot snapshot(long accountHash) {
        List<AlchCast> sessionCasts;
        List<AlchCast> all;
        boolean loaded;
        synchronized (this) {
            List<AlchCast> s = session.get(accountHash);
            sessionCasts = s == null ? new ArrayList<AlchCast>() : new ArrayList<>(s);
            AccountData d = accounts.get(accountHash);
            all = new ArrayList<>();
            loaded = d != null && d.loaded;
            if (d != null) {
                all.addAll(d.casts);
                all.addAll(d.early);
            }
        }
        return new Snapshot(summarize(sessionCasts), summarize(all), loaded);
    }

    // ---------------------------------------------------------------- the maths (pure)

    /** Totals, active time, profit per hour and the per-item breakdown of a list of casts (any order). */
    public static Summary summarize(List<AlchCast> casts) {
        if (casts.isEmpty()) {
            return Summary.EMPTY;
        }
        List<AlchCast> sorted = new ArrayList<>(casts);
        sorted.sort(Comparator.comparingLong(c -> c.ts));

        long gross = 0;
        long profit = 0;
        long unknown = 0;
        Map<Integer, long[]> byItem = new HashMap<>(); // casts, gross, profit
        for (AlchCast c : sorted) {
            gross += c.highalch;
            profit += c.profit;
            if (!c.isCostKnown()) {
                unknown++;
            }
            long[] line = byItem.computeIfAbsent(c.itemId, k -> new long[3]);
            line[0]++;
            line[1] += c.highalch;
            line[2] += c.profit;
        }

        // Alching time: the gaps between neighbouring casts that are at most ACTIVE_GAP_SECONDS. Each such gap
        // belongs to the later cast, so the profit of those casts divided by that time is the rate while alching.
        long active = 0;
        long activeProfit = 0;
        for (int i = 1; i < sorted.size(); i++) {
            long gap = sorted.get(i).ts - sorted.get(i - 1).ts;
            if (gap >= 0 && gap <= ACTIVE_GAP_SECONDS) {
                active += gap;
                activeProfit += sorted.get(i).profit;
            }
        }
        long perHour = active > 0 ? Math.round(activeProfit * 3600.0 / active) : 0L;

        List<ItemLine> items = new ArrayList<>();
        for (Map.Entry<Integer, long[]> e : byItem.entrySet()) {
            items.add(new ItemLine(e.getKey(), e.getValue()[0], e.getValue()[1], e.getValue()[2]));
        }
        items.sort((a, b) -> {
            int byProfit = Long.compare(b.profit, a.profit);
            if (byProfit != 0) {
                return byProfit;
            }
            int byCasts = Long.compare(b.casts, a.casts);
            return byCasts != 0 ? byCasts : Integer.compare(a.itemId, b.itemId);
        });
        return new Summary(sorted.size(), gross, profit, unknown, active, perHour, Collections.unmodifiableList(items));
    }

    // ---------------------------------------------------------------- the file lines

    static String encode(Gson gson, AlchCast cast) {
        return gson.toJson(cast);
    }

    /** The cast on a line; null for a line that is empty or damaged. */
    static AlchCast decode(Gson gson, String line) {
        if (line == null || line.trim().isEmpty()) {
            return null;
        }
        try {
            AlchCast cast = gson.fromJson(line, AlchCast.class);
            return cast == null || cast.itemId <= 0 ? null : cast;
        } catch (JsonParseException e) {
            log.warn("skipping a damaged line of the alch log: {}", line);
            return null;
        }
    }
}
