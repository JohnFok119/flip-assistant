package com.flipassistant.log;

import com.flipassistant.model.FlipV2;
import com.flipassistant.model.OfferStatus;
import com.flipassistant.model.Transaction;
import org.junit.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.junit.Assert.assertEquals;

public class HorizonSplitTest {

    private static final long T0 = 1_700_000_000L;
    private static final int WHIP = 4151;
    private static final int BONES = 536;

    // ---------------------------------------------------------------- log line builders

    private static String suggestionLine(int sid, String horizonOrNull, int item) {
        String h = horizonOrNull == null ? "" : ",\"horizon\":\"" + horizonOrNull + "\"";
        return "{\"v\":1,\"ev\":\"suggestion\",\"ts\":" + (T0 - 30) + ",\"sid\":" + sid + ",\"type\":\"buy\",\"itemId\":" + item
                + ",\"price\":1000,\"qty\":10" + h + "}";
    }

    private static String fillLine(Integer sidOrNull, long ts, int slot, int item, String side, int qty, long gp) {
        String sid = sidOrNull == null ? "null" : String.valueOf(sidOrNull);
        return "{\"v\":1,\"ev\":\"fill\",\"ts\":" + ts + ",\"slot\":" + slot + ",\"itemId\":" + item + ",\"side\":\"" + side
                + "\",\"sid\":" + sid + ",\"deltaQty\":" + qty + ",\"deltaGp\":" + gp + ",\"totalFilled\":" + qty + "}";
    }

    private static String sessionStart(long ts) {
        return "{\"v\":1,\"ev\":\"session_start\",\"ts\":" + ts + ",\"acct\":1}";
    }

    // ---------------------------------------------------------------- flip and transaction builders

    private static Transaction buyTx(int item, int slot, int qty, long gp, long ts) {
        Transaction t = new Transaction();
        t.setId(UUID.randomUUID());
        t.setType(OfferStatus.BUY);
        t.setItemId(item);
        t.setBoxId(slot);
        t.setQuantity(qty);
        t.setAmountSpent(gp);
        t.setPrice(gp / qty);
        t.setTimestamp(Instant.ofEpochSecond(ts));
        return t;
    }

    /** A flip whose id is its first buy transaction's id, like LocalFlipBuilder makes them. */
    private static FlipV2 flipOf(Transaction firstBuy, long profit) {
        FlipV2 f = new FlipV2();
        f.setId(firstBuy.getId());
        f.setItemId(firstBuy.getItemId());
        f.setProfit(profit);
        f.setClosedQuantity(firstBuy.getQuantity());
        return f;
    }

    private static HorizonSplit.Entry entry(HorizonSplit.Result r, HorizonSplit.Bucket b) {
        return r.get(b);
    }

    // ---------------------------------------------------------------- the join

    @Test
    public void linkedFlipsGoToTheHorizonOfTheirSuggestion() {
        Transaction quickBuy = buyTx(WHIP, 0, 10, 10_000, T0);
        Transaction swingBuy = buyTx(BONES, 1, 100, 50_000, T0 + 60);
        List<String> log = Arrays.asList(
                sessionStart(T0 - 100),
                suggestionLine(1, "quick", WHIP),
                suggestionLine(2, "swing", BONES),
                fillLine(1, T0, 0, WHIP, "buy", 10, 10_000),
                fillLine(2, T0 + 60, 1, BONES, "buy", 100, 50_000));
        List<FlipV2> flips = Arrays.asList(flipOf(quickBuy, 1_500), flipOf(swingBuy, -200));

        HorizonSplit.Result r = HorizonSplit.split(log, flips, Arrays.asList(quickBuy, swingBuy));

        assertEquals(1_500, entry(r, HorizonSplit.Bucket.QUICK).profit);
        assertEquals(1, entry(r, HorizonSplit.Bucket.QUICK).flips);
        assertEquals(-200, entry(r, HorizonSplit.Bucket.SWING).profit);
        assertEquals(1, entry(r, HorizonSplit.Bucket.SWING).flips);
        assertEquals(0, entry(r, HorizonSplit.Bucket.LONG).flips);
        assertEquals(0, entry(r, HorizonSplit.Bucket.MANUAL).flips);
    }

    @Test
    public void aLongHorizonLineIsCounted() {
        Transaction buy = buyTx(WHIP, 3, 5, 5_000, T0);
        List<String> log = Arrays.asList(
                suggestionLine(7, "long", WHIP),
                fillLine(7, T0, 3, WHIP, "buy", 5, 5_000));
        HorizonSplit.Result r = HorizonSplit.split(log, Collections.singletonList(flipOf(buy, 900)), Collections.singletonList(buy));
        assertEquals(900, entry(r, HorizonSplit.Bucket.LONG).profit);
    }

    @Test
    public void aFlipWithNoMatchingOfferInTheLogIsManual() {
        Transaction buy = buyTx(WHIP, 0, 10, 10_000, T0);
        List<String> log = Arrays.asList(
                suggestionLine(1, "quick", WHIP),
                // the offer was placed by hand: no sid on its fill
                fillLine(null, T0, 0, WHIP, "buy", 10, 10_000));
        HorizonSplit.Result r = HorizonSplit.split(log, Collections.singletonList(flipOf(buy, 700)), Collections.singletonList(buy));
        assertEquals(700, entry(r, HorizonSplit.Bucket.MANUAL).profit);
        assertEquals(1, entry(r, HorizonSplit.Bucket.MANUAL).flips);
        assertEquals(0, entry(r, HorizonSplit.Bucket.QUICK).flips);
    }

    @Test
    public void aFillThatDoesNotMatchTheTransactionIsManual() {
        Transaction buy = buyTx(WHIP, 0, 10, 10_000, T0);
        List<String> log = Arrays.asList(
                suggestionLine(1, "quick", WHIP),
                fillLine(1, T0, 0, WHIP, "buy", 11, 10_000), // other quantity
                fillLine(1, T0, 5, WHIP, "buy", 10, 10_000), // other slot
                fillLine(1, T0 + 600, 0, WHIP, "buy", 10, 10_000), // far in time
                fillLine(1, T0, 0, BONES, "buy", 10, 10_000), // other item
                fillLine(1, T0, 0, WHIP, "sell", 10, 10_000)); // other side
        HorizonSplit.Result r = HorizonSplit.split(log, Collections.singletonList(flipOf(buy, 100)), Collections.singletonList(buy));
        assertEquals(1, entry(r, HorizonSplit.Bucket.MANUAL).flips);
    }

    @Test
    public void aSuggestionLoggedWithoutAnEngineHorizonIsManual() {
        Transaction buy = buyTx(WHIP, 0, 10, 10_000, T0);
        List<String> log = Arrays.asList(
                suggestionLine(1, null, WHIP),
                fillLine(1, T0, 0, WHIP, "buy", 10, 10_000));
        HorizonSplit.Result r = HorizonSplit.split(log, Collections.singletonList(flipOf(buy, 100)), Collections.singletonList(buy));
        assertEquals(1, entry(r, HorizonSplit.Bucket.MANUAL).flips);
    }

    @Test
    public void aFlipWithNoTransactionOnRecordIsManual() {
        Transaction buy = buyTx(WHIP, 0, 10, 10_000, T0);
        HorizonSplit.Result r = HorizonSplit.split(Collections.emptyList(), Collections.singletonList(flipOf(buy, 40)), Collections.emptyList());
        assertEquals(40, entry(r, HorizonSplit.Bucket.MANUAL).profit);
    }

    @Test
    public void aReusedSuggestionIdMeansTheLatestSuggestionBeforeTheFill() {
        // the plugin restarted: suggestion ids count from 1 again
        Transaction first = buyTx(WHIP, 0, 10, 10_000, T0);
        Transaction second = buyTx(BONES, 1, 20, 20_000, T0 + 100_000);
        List<String> log = Arrays.asList(
                sessionStart(T0 - 100),
                suggestionLine(1, "quick", WHIP),
                fillLine(1, T0, 0, WHIP, "buy", 10, 10_000),
                sessionStart(T0 + 99_000),
                suggestionLine(1, "swing", BONES),
                fillLine(1, T0 + 100_000, 1, BONES, "buy", 20, 20_000));
        HorizonSplit.Result r = HorizonSplit.split(log,
                Arrays.asList(flipOf(first, 10), flipOf(second, 20)), Arrays.asList(first, second));
        assertEquals(10, entry(r, HorizonSplit.Bucket.QUICK).profit);
        assertEquals(20, entry(r, HorizonSplit.Bucket.SWING).profit);
    }

    @Test
    public void profitsAddUpPerBucket() {
        Transaction a = buyTx(WHIP, 0, 10, 10_000, T0);
        Transaction b = buyTx(WHIP, 0, 10, 10_000, T0 + 1_000);
        Transaction c = buyTx(BONES, 2, 3, 3_000, T0 + 2_000);
        List<String> log = Arrays.asList(
                suggestionLine(1, "quick", WHIP),
                fillLine(1, T0, 0, WHIP, "buy", 10, 10_000),
                fillLine(1, T0 + 1_000, 0, WHIP, "buy", 10, 10_000));
        HorizonSplit.Result r = HorizonSplit.split(log,
                Arrays.asList(flipOf(a, 300), flipOf(b, -100), flipOf(c, 55)), Arrays.asList(a, b, c));
        assertEquals(200, entry(r, HorizonSplit.Bucket.QUICK).profit);
        assertEquals(2, entry(r, HorizonSplit.Bucket.QUICK).flips);
        assertEquals(55, entry(r, HorizonSplit.Bucket.MANUAL).profit);
    }

    @Test
    public void unreadableLogLinesAreSkipped() {
        Transaction buy = buyTx(WHIP, 0, 10, 10_000, T0);
        List<String> log = Arrays.asList(
                "not json at all",
                "",
                "[1,2,3]",
                suggestionLine(1, "quick", WHIP),
                fillLine(1, T0, 0, WHIP, "buy", 10, 10_000));
        HorizonSplit.Result r = HorizonSplit.split(log, Collections.singletonList(flipOf(buy, 5)), Collections.singletonList(buy));
        assertEquals(5, entry(r, HorizonSplit.Bucket.QUICK).profit);
    }

    @Test
    public void emptyLogAndNoFlipsGivesZeroInEveryBucket() {
        HorizonSplit.Result r = HorizonSplit.split(Collections.emptyList(), new ArrayList<>(), new ArrayList<>());
        for (HorizonSplit.Bucket b : HorizonSplit.Bucket.values()) {
            assertEquals(0, entry(r, b).profit);
            assertEquals(0, entry(r, b).flips);
        }
    }

    @Test
    public void emptyLogPutsEveryFlipInManual() {
        Transaction a = buyTx(WHIP, 0, 10, 10_000, T0);
        Transaction b = buyTx(BONES, 1, 10, 10_000, T0 + 5);
        HorizonSplit.Result r = HorizonSplit.split(Collections.emptyList(),
                Arrays.asList(flipOf(a, 10), flipOf(b, -4)), Arrays.asList(a, b));
        assertEquals(6, entry(r, HorizonSplit.Bucket.MANUAL).profit);
        assertEquals(2, entry(r, HorizonSplit.Bucket.MANUAL).flips);
        assertEquals(0, entry(r, HorizonSplit.Bucket.QUICK).flips);
    }

    @Test
    public void mergingAddsBucketByBucket() {
        Transaction a = buyTx(WHIP, 0, 10, 10_000, T0);
        Transaction b = buyTx(BONES, 1, 10, 10_000, T0 + 5);
        List<String> log = Arrays.asList(
                suggestionLine(1, "swing", WHIP),
                fillLine(1, T0, 0, WHIP, "buy", 10, 10_000));
        HorizonSplit.Result one = HorizonSplit.split(log, Collections.singletonList(flipOf(a, 10)), Collections.singletonList(a));
        HorizonSplit.Result two = HorizonSplit.split(Collections.emptyList(), Collections.singletonList(flipOf(b, -4)), Collections.singletonList(b));

        HorizonSplit.Result total = HorizonSplit.Result.empty();
        total.merge(one);
        total.merge(two);

        assertEquals(10, entry(total, HorizonSplit.Bucket.SWING).profit);
        assertEquals(-4, entry(total, HorizonSplit.Bucket.MANUAL).profit);
        assertEquals(2, entry(total, HorizonSplit.Bucket.SWING).flips + entry(total, HorizonSplit.Bucket.MANUAL).flips);
    }

    // ---------------------------------------------------------------- the benchmark

    @Test
    public void benchmarkIsPercentAboveOrBelow227KPerHour() {
        assertEquals("+100%", HorizonSplit.benchmarkText(454_000));
        assertEquals("+0%", HorizonSplit.benchmarkText(227_000));
        assertEquals("−50%", HorizonSplit.benchmarkText(113_500));
        assertEquals("−100%", HorizonSplit.benchmarkText(0));
        assertEquals("−150%", HorizonSplit.benchmarkText(-113_500));
    }

    @Test
    public void benchmarkPercentIsRelativeToTheBenchmark() {
        assertEquals(0.0, HorizonSplit.benchmarkPercent(HorizonSplit.BENCHMARK_GP_PER_HOUR), 1e-9);
        assertEquals(227_000L, HorizonSplit.BENCHMARK_GP_PER_HOUR);
    }
}
