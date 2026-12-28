package com.flipassistant.local;

import com.flipassistant.engine.*;
import com.flipassistant.model.StatusOfferList;
import com.flipassistant.prices.PriceStore;
import org.junit.Test;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

/** The day-old price reaches the pump guard, and old hourly averages no longer carry a buy. */
public class PumpAndStaleAverageTest {

    private static final int ITEM = 2;
    private static final long NOW = 1_800_000_000L;
    private static final long HOUR = 3600;
    private static final long DAY = 24 * HOUR;

    private static PriceStore store(int hourVolume, long hourStart) {
        PriceStore s = new PriceStore();
        s.putMapping(Map.of(ITEM, new PriceStore.ItemMapping(ITEM, "Thing", false, 1000, 1, 1, 1, null)));
        s.putLatest(Map.of(ITEM, new PriceStore.Latest(31_500, NOW - 60, 30_000, NOW - 60)));
        s.putOneHour(Map.of(ITEM, new PriceStore.Bucket(hourStart, 31_500, hourVolume, 30_000, hourVolume)));
        s.putFiveMinute(Map.of(ITEM, new PriceStore.Bucket(NOW - 300, 31_500, 6, 30_000, 6)));
        return s;
    }

    private static void dayAgo(PriceStore s, int high, long start) {
        s.putDayAgo(Map.of(ITEM, new PriceStore.Bucket(start, high, 40, high - 100, 40)));
    }

    private static ReasonCode rejection(PriceStore s, Horizon h) {
        Settings settings = SettingsOf.of(RiskLevel.MEDIUM, h, 1, false, false, Collections.<Integer>emptySet());
        return EngineOverloads.evaluate(EngineAdapter.toItemMarket(s, ITEM), NOW, 10_000_000L, null, settings).rejection;
    }

    private static Account account(Market market, List<Holding> held) {
        return EngineAdapterOverloads.buildAccount(market, 10_000_000L, null, new StatusOfferList(), null,
                Collections.<Integer>emptySet(), held, Collections.<Integer, BuyLimitUsage>emptyMap(), 0, true, NOW);
    }

    @Test
    public void aThinItemPushedUpSinceYesterdayIsNotBought() {
        PriceStore s = store(40, NOW - 2 * HOUR);
        assertNull(rejection(s, Horizon.SWING)); // nothing known about yesterday
        dayAgo(s, 10_000, NOW - DAY);
        assertEquals(ReasonCode.PUMP_GUARD, rejection(s, Horizon.QUICK));
        assertEquals(ReasonCode.PUMP_GUARD, rejection(s, Horizon.SWING));
    }

    @Test
    public void aThinItemAtYesterdaysPriceIsStillBought() {
        PriceStore s = store(40, NOW - 2 * HOUR);
        dayAgo(s, 31_000, NOW - DAY);
        assertNull(rejection(s, Horizon.SWING));
    }

    @Test
    public void aPriceThatIsNotAboutADayOldIsIgnored() {
        PriceStore s = store(40, NOW - 2 * HOUR);
        dayAgo(s, 10_000, NOW - 3 * DAY);
        assertNull(rejection(s, Horizon.SWING));
    }

    @Test
    public void aNewDayAgoFeedReplacesTheOldOne() {
        PriceStore s = store(40, NOW - 2 * HOUR);
        dayAgo(s, 10_000, NOW - DAY);
        s.putDayAgo(Collections.<Integer, PriceStore.Bucket>emptyMap());
        assertNull(s.getDayAgo(ITEM));
    }

    @Test
    public void oldHourlyAveragesDoNotCarryABuy() {
        // the Wiki's newest hourly bucket normally started two to three hours ago, so that must pass
        assertNull(rejection(store(5000, NOW - 3 * HOUR), Horizon.SWING));
        assertEquals(ReasonCode.STALE_PRICE, rejection(store(5000, NOW - 12 * HOUR), Horizon.SWING));
        assertEquals(ReasonCode.STALE_PRICE, rejection(store(5000, NOW - 12 * HOUR), Horizon.QUICK));
    }

    /** Old averages stop new buys only: what the player holds must still get its sell suggestion. */
    @Test
    public void oldHourlyAveragesStillSellWhatIsHeld() {
        PriceStore s = store(5000, NOW - 12 * HOUR);
        Market market = EngineAdapter.buildMarket(s, NOW);
        Settings settings = SettingsOf.of(RiskLevel.MEDIUM, Horizon.SWING, 1, false, false, Collections.<Integer>emptySet());
        Account holding = account(market, Collections.singletonList(new Holding(ITEM, 5, 30_000)));
        Suggestion sell = EngineOverloads.suggest(market, holding, settings);
        assertEquals(SuggestionType.SELL, sell.type);
        assertEquals(31_499, sell.price);
        Account empty = account(market, Collections.<Holding>emptyList());
        assertEquals(SuggestionType.WAIT, EngineOverloads.suggest(market, empty, settings).type);
    }
}
