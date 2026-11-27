package com.flipassistant.local;

import com.flipassistant.engine.EngineOverloads;
import com.flipassistant.engine.Account;
import com.flipassistant.engine.BuyLimitUsage;
import com.flipassistant.engine.Holding;
import com.flipassistant.engine.ItemMarket;
import com.flipassistant.engine.Market;
import com.flipassistant.engine.ReasonCode;
import com.flipassistant.engine.Settings;
import com.flipassistant.engine.SkipList;
import com.flipassistant.engine.Slot;
import com.flipassistant.engine.Suggestion;
import com.flipassistant.engine.SuggestionEngine;
import com.flipassistant.engine.SuggestionType;
import com.flipassistant.model.RiskLevel;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.assertEquals;

/** The adapter turns the saved preferences into engine Settings; each preference moves the engine output. */
public class EngineAdapterSettingsTest {

    private static final long NOW = 1_000_000L;
    private static final Set<Integer> NONE = Collections.<Integer>emptySet();

    private static ItemMarket.Builder item(int id, long low, long high) {
        return ItemMarket.builder(id).latestLow(low, NOW - 60).latestHigh(high, NOW - 60)
                .avg1h(high, low).volume1h(1000, 1000).buyLimit(1000L);
    }

    private static Market market(ItemMarket... items) {
        return new Market(NOW, Arrays.asList(items));
    }

    private static Account account(long cash, int reserved, int fillerOffers, List<Holding> held) {
        List<Slot> slots = new ArrayList<>();
        for (int i = 0; i < fillerOffers; i++) {
            slots.add(EngineOverloads.offer(9999, true, 10, 10, 0, NOW, 10, false));
        }
        return new Account(cash, slots, held, Collections.<Integer, BuyLimitUsage>emptyMap(), reserved, 8);
    }

    private static Suggestion run(Settings s, Market m, Account a) {
        return EngineOverloads.suggest(m, a, s);
    }

    private static Settings settings(int timeframe, RiskLevel risk, Long minProfit, boolean f2p, boolean sellOnly,
                                     Set<Integer> blocked, Double share, Double stop, Long vol, Set<Integer> skipped) {
        return EngineAdapterOverloads.buildSettings(timeframe, risk, minProfit, f2p, sellOnly, blocked, share, stop, vol, skipped);
    }

    private static Settings base() {
        return settings(5, RiskLevel.MEDIUM, null, false, false, NONE, null, null, null, NONE);
    }

    @Test
    public void timeframeChangesThePriceTheEngineSuggests() {
        Market m = market(item(1000, 1000, 1100).avg1h(1200L, 900L).build());
        Account a = account(100_000, 0, 0, Collections.<Holding>emptyList());
        Suggestion quick = run(settings(30, RiskLevel.MEDIUM, null, false, false, NONE, null, null, null, NONE), m, a);
        Suggestion swing = run(settings(31, RiskLevel.MEDIUM, null, false, false, NONE, null, null, null, NONE), m, a);
        assertEquals(1001, quick.price);
        assertEquals(901, swing.price);
    }

    @Test
    public void riskLevelChangesTheQuantity() {
        Market m = market(item(1000, 1000, 1100).build());
        Account a = account(100_000, 0, 0, Collections.<Holding>emptyList());
        long low = run(settings(5, RiskLevel.LOW, null, false, false, NONE, null, null, null, NONE), m, a).quantity;
        long high = run(settings(5, RiskLevel.HIGH, null, false, false, NONE, null, null, null, NONE), m, a).quantity;
        assertEquals(9, low);
        assertEquals(34, high);
    }

    @Test
    public void maxSharePercentIsConvertedToAFraction() {
        Market m = market(item(1000, 1000, 1100).build());
        Account a = account(100_000, 0, 0, Collections.<Holding>emptyList());
        Settings s = settings(5, RiskLevel.CUSTOM, null, false, false, NONE, 50.0, null, null, NONE);
        assertEquals(0.5, s.maxShare, 1e-12);
        assertEquals(19, run(base(), m, a).quantity);
        assertEquals(49, run(s, m, a).quantity);
    }

    @Test
    public void stopLossPercentIsConvertedToAFraction() {
        Market m = market(item(1000, 1000, 1100).fiveMinLow(1000L, NOW - 400).build());
        Account a = account(0, 0, 0, Arrays.asList(new Holding(1000, 5, 1050)));
        Settings tight = settings(5, RiskLevel.CUSTOM, null, false, false, NONE, null, 4.0, null, NONE);
        assertEquals(0.04, tight.stopLoss, 1e-12);
        assertEquals(ReasonCode.SELL_HELD, run(base(), m, a).reason);
        assertEquals(ReasonCode.HOLD_FOR_BREAK_EVEN, run(tight, m, a).reason);
    }

    @Test
    public void minHourlyVolumeOverrideChangesBuyToWait() {
        Market m = market(item(1000, 1000, 1100).volume1h(30, 30).build());
        Account a = account(100_000, 0, 0, Collections.<Holding>emptyList());
        Settings strict = settings(5, RiskLevel.CUSTOM, null, false, false, NONE, null, null, 40L, NONE);
        assertEquals(SuggestionType.BUY, run(base(), m, a).type);
        assertEquals(SuggestionType.WAIT, run(strict, m, a).type);
    }

    @Test
    public void nullOverridesMatchTheRiskDefaults() {
        Settings s = base();
        assertEquals(com.flipassistant.engine.RiskLevel.MEDIUM.maxShare, s.maxShare, 0.0);
        assertEquals(com.flipassistant.engine.RiskLevel.MEDIUM.stopLoss, s.stopLoss, 0.0);
        assertEquals(com.flipassistant.engine.RiskLevel.MEDIUM.minHourlyVolume, s.minHourlyVolume);
    }

    @Test
    public void reservedSlotsMinProfitSellOnlyChangeBuyToWait() {
        Market m = market(item(1000, 1000, 1100).build());
        assertEquals(SuggestionType.BUY, run(base(), m, account(100_000, 0, 7, Collections.<Holding>emptyList())).type);
        assertEquals(SuggestionType.WAIT, run(base(), m, account(100_000, 1, 7, Collections.<Holding>emptyList())).type);

        Account a = account(100_000, 0, 0, Collections.<Holding>emptyList());
        Settings minProfit = settings(5, RiskLevel.MEDIUM, 1464L, false, false, NONE, null, null, null, NONE);
        Settings sellOnly = settings(5, RiskLevel.MEDIUM, null, false, true, NONE, null, null, null, NONE);
        assertEquals(SuggestionType.BUY, run(settings(5, RiskLevel.MEDIUM, 1463L, false, false, NONE, null, null, null, NONE), m, a).type);
        assertEquals(SuggestionType.WAIT, run(minProfit, m, a).type);
        assertEquals(SuggestionType.WAIT, run(sellOnly, m, a).type);
    }

    @Test
    public void f2pOnlyAndBlockedItemsChangeTheChosenItem() {
        Market m = market(item(1000, 1000, 1100).members(false).build(), item(2000, 2000, 2400).build());
        Account a = account(100_000, 0, 0, Collections.<Holding>emptyList());
        Settings f2p = settings(5, RiskLevel.MEDIUM, null, true, false, NONE, null, null, null, NONE);
        Settings blocked = settings(5, RiskLevel.MEDIUM, null, false, false, new HashSet<>(Arrays.asList(2000)),
                null, null, null, NONE);
        assertEquals(2000, run(base(), m, a).itemId);
        assertEquals(1000, run(f2p, m, a).itemId);
        assertEquals(1000, run(blocked, m, a).itemId);
    }

    @Test
    public void skippedItemsFromTheSkipListChangeTheChosenItem() {
        Market m = market(item(1000, 1000, 1100).build(), item(2000, 2000, 2400).build());
        Account a = account(100_000, 0, 0, Collections.<Holding>emptyList());
        SkipList skips = new SkipList();
        skips.skip(2000, NOW);
        Settings during = settings(5, RiskLevel.MEDIUM, null, false, false, NONE, null, null, null, skips.active(NOW + 60));
        Settings after = settings(5, RiskLevel.MEDIUM, null, false, false, NONE, null, null, null, skips.active(NOW + 900));
        assertEquals(1000, run(during, m, a).itemId);
        assertEquals(2000, run(after, m, a).itemId);
    }
}
