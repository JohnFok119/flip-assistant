package com.flipassistant.alch;

import com.google.gson.Gson;
import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class AlchStatsTest {

    private static final long ACC = 77L;
    private static final long T0 = 2_000_000L;

    /** In-memory log files: one list of lines per account. */
    private static final class MemoryStore implements AlchStats.Store {
        final Map<Long, List<String>> files = new HashMap<>();

        @Override
        public List<String> readLines(long accountHash) {
            return new ArrayList<>(files.getOrDefault(accountHash, new ArrayList<String>()));
        }

        @Override
        public void appendLine(long accountHash, String line) {
            files.computeIfAbsent(accountHash, k -> new ArrayList<>()).add(line);
        }
    }

    private final Gson gson = new Gson();
    private MemoryStore store;
    private AlchStats stats;

    @Before
    public void setUp() {
        store = new MemoryStore();
        stats = new AlchStats(store, gson, Runnable::run);
    }

    private static AlchCast cast(long ts, int itemId, long profit) {
        return new AlchCast(ts, itemId, 1_000, 700, 100, profit);
    }

    @Test
    public void profitPerHourUsesOnlyTheTimeBetweenCastsThatAreCloseTogether() {
        // 4 casts 3 s apart: three gaps of 3 s = 9 s active; the cast after a 10-minute break adds no active time
        List<AlchCast> casts = Arrays.asList(
                cast(T0, 1, 200), cast(T0 + 3, 1, 200), cast(T0 + 6, 1, 200), cast(T0 + 9, 1, 200),
                cast(T0 + 9 + 600, 1, 200));
        AlchStats.Summary s = AlchStats.summarize(casts);
        assertEquals(5, s.casts);
        assertEquals(9, s.activeSeconds);
        // the three casts inside the gaps earned 600 gp in 9 s: 240,000 gp per hour
        assertEquals(240_000, s.profitPerHour);
        assertEquals(1_000, s.profit);
    }

    @Test
    public void aGapOfExactlyTwoMinutesCountsAndALongerOneDoesNot() {
        AlchStats.Summary exact = AlchStats.summarize(Arrays.asList(cast(T0, 1, 100), cast(T0 + 120, 1, 100)));
        assertEquals(120, exact.activeSeconds);
        assertEquals(3_000, exact.profitPerHour); // 100 gp in 2 minutes

        AlchStats.Summary over = AlchStats.summarize(Arrays.asList(cast(T0, 1, 100), cast(T0 + 121, 1, 100)));
        assertEquals(0, over.activeSeconds);
        assertEquals(0, over.profitPerHour);
    }

    @Test
    public void oneCastHasNoRateAndTheOrderOfTheListDoesNotMatter() {
        assertEquals(0, AlchStats.summarize(Arrays.asList(cast(T0, 1, 100))).profitPerHour);
        AlchStats.Summary shuffled = AlchStats.summarize(Arrays.asList(cast(T0 + 4, 1, 50), cast(T0, 1, 50)));
        assertEquals(4, shuffled.activeSeconds);
    }

    @Test
    public void unknownCostCastsAddToGrossAndAreCounted() {
        AlchCast unknown = AlchCast.price(T0, 2, 900, null, null, 100);
        AlchStats.Summary s = AlchStats.summarize(Arrays.asList(cast(T0 + 3, 1, 200), unknown));
        assertEquals(1_900, s.gross);
        assertEquals(200, s.profit);
        assertEquals(1, s.unknownCostCasts);
    }

    @Test
    public void perItemBreakdownIsSortedByProfit() {
        AlchStats.Summary s = AlchStats.summarize(Arrays.asList(
                cast(T0, 1, 100), cast(T0 + 3, 2, 300), cast(T0 + 6, 1, 100), cast(T0 + 9, 3, -20)));
        assertEquals(3, s.items.size());
        assertEquals(2, s.items.get(0).itemId);
        assertEquals(1, s.items.get(1).itemId);
        assertEquals(2, s.items.get(1).casts);
        assertEquals(200, s.items.get(1).profit);
        assertEquals(3, s.items.get(2).itemId);
    }

    @Test
    public void logRoundTripsThroughTheLineFormat() {
        AlchCast a = new AlchCast(T0, 1215, 1_500, 700, 95, 705);
        AlchCast b = AlchCast.price(T0 + 3, 1333, 960, null, null, 95); // unknown cost
        stats.loadAsync(ACC);
        stats.record(ACC, a);
        stats.record(ACC, b);

        // the lines on disk are JSON with the documented fields
        assertEquals(2, store.files.get(ACC).size());
        assertTrue(store.files.get(ACC).get(0).contains("\"itemId\":1215"));
        assertTrue(store.files.get(ACC).get(0).contains("\"profit\":705"));

        // a new run of the plugin reads the same casts back
        AlchStats fresh = new AlchStats(store, gson, Runnable::run);
        fresh.load(ACC);
        AlchStats.Snapshot snap = fresh.snapshot(ACC);
        assertTrue(snap.allTimeLoaded);
        assertEquals(2, snap.allTime.casts);
        assertEquals(705, snap.allTime.profit);
        assertEquals(1, snap.allTime.unknownCostCasts);
        assertEquals(0, snap.session.casts); // the session starts empty in a new run
    }

    @Test
    public void damagedLinesAreSkipped() {
        assertNull(AlchStats.decode(gson, "{not json"));
        assertNull(AlchStats.decode(gson, ""));
        assertNull(AlchStats.decode(gson, "{\"ts\":5}")); // no item id
        AlchCast ok = AlchStats.decode(gson, AlchStats.encode(gson, cast(T0, 4, 10)));
        assertEquals(4, ok.itemId);
    }

    @Test
    public void resetClearsTheSessionButNotAllTime() {
        stats.loadAsync(ACC);
        stats.record(ACC, cast(T0, 1, 100));
        stats.record(ACC, cast(T0 + 3, 1, 100));
        assertEquals(2, stats.snapshot(ACC).session.casts);

        long before = stats.version();
        stats.resetSession();
        assertTrue(stats.version() > before);
        AlchStats.Snapshot snap = stats.snapshot(ACC);
        assertEquals(0, snap.session.casts);
        assertEquals(2, snap.allTime.casts);
        assertEquals(200, snap.allTime.profit);

        stats.record(ACC, cast(T0 + 6, 1, 100));
        assertEquals(1, stats.snapshot(ACC).session.casts);
        assertEquals(3, stats.snapshot(ACC).allTime.casts);
    }

    @Test
    public void castsRecordedBeforeTheFileIsReadAreKeptAndWrittenOnce() {
        store.appendLine(ACC, AlchStats.encode(gson, cast(T0 - 100, 9, 50)));
        // an executor that holds back the work, so the cast arrives before the file was read
        List<Runnable> queued = new ArrayList<>();
        AlchStats slow = new AlchStats(store, gson, queued::add);
        slow.record(ACC, cast(T0, 1, 100));
        assertFalse(slow.snapshot(ACC).allTimeLoaded);
        assertEquals(1, slow.snapshot(ACC).allTime.casts);
        assertEquals(1, store.files.get(ACC).size());

        for (Runnable r : new ArrayList<>(queued)) {
            r.run();
        }
        AlchStats.Snapshot snap = slow.snapshot(ACC);
        assertTrue(snap.allTimeLoaded);
        assertEquals(2, snap.allTime.casts);
        assertEquals(1, snap.session.casts);
        for (Runnable r : new ArrayList<>(queued)) {
            r.run(); // the write of the early cast
        }
        assertEquals(2, store.files.get(ACC).size());
    }
}
