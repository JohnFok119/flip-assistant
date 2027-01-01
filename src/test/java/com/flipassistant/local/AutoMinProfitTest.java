package com.flipassistant.local;

import com.flipassistant.engine.EngineOverloads;
import com.flipassistant.engine.Account;
import com.flipassistant.engine.BuyLimitUsage;
import com.flipassistant.engine.Holding;
import com.flipassistant.engine.ItemMarket;
import com.flipassistant.engine.Market;
import com.flipassistant.engine.Settings;
import com.flipassistant.engine.Slot;
import com.flipassistant.engine.Suggestion;
import com.flipassistant.engine.SuggestionEngine;
import com.flipassistant.engine.SuggestionType;
import com.flipassistant.model.RiskLevel;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.assertEquals;

/** Auto min profit is 0.2% of total capital, at most 50K; a chosen value is used unchanged. */
public class AutoMinProfitTest {

    private static final long NOW = 1_000_000L;
    private static final long CAPITAL = 11_000_000L;

    /** Net margin 77 per item (1001 buy, 1099 sell); the buy limit sets the total profit: 195 x 77 = 15,015. */
    private static Market marketWithLimit(long limit) {
        ItemMarket m = ItemMarket.builder(1000).latestLow(1000L, NOW - 60).latestHigh(1100L, NOW - 60)
                .avg1h(1100L, 1000L).volume1h(10_000, 10_000).buyLimit(limit).build();
        return new Market(NOW, Arrays.asList(m));
    }

    private static Account account() {
        return new Account(CAPITAL, Collections.<Slot>emptyList(), Collections.<Holding>emptyList(),
                Collections.<Integer, BuyLimitUsage>emptyMap(), 0, 8);
    }

    private static SuggestionType run(Long chosen, long limit) {
        Account a = account();
        Settings s = EngineAdapterOverloads.buildSettings(5, RiskLevel.MEDIUM,
                EngineAdapter.effectiveMinProfit(chosen, a.totalCapital), false, false,
                Collections.<Integer>emptyList());
        Suggestion out = EngineOverloads.suggest(marketWithLimit(limit), a, s);
        return out.type;
    }

    @Test
    public void autoIsTwoTenthsOfAPercentOfCapital() {
        assertEquals(22_000L, EngineAdapter.autoMinProfit(11_000_000L));
    }

    @Test
    public void autoIsNeverMoreThanFiftyThousand() {
        assertEquals(50_000L, EngineAdapter.autoMinProfit(25_000_000L));
        assertEquals(50_000L, EngineAdapter.autoMinProfit(1_000_000_000L));
        assertEquals(200_000L, EngineAdapter.effectiveMinProfit(200_000L, 1_000_000_000L)); // a chosen value has no cap
    }

    @Test
    public void autoRejectsABuyBelowAndAllowsOneAbove() {
        assertEquals(SuggestionType.WAIT, run(null, 195)); // 15,015 profit < 22,000
        assertEquals(SuggestionType.BUY, run(null, 390)); // 30,030 profit >= 22,000
    }

    @Test
    public void aChosenValueIsUsedUnchanged() {
        assertEquals(20_000L, EngineAdapter.effectiveMinProfit(20_000L, CAPITAL));
        assertEquals(SuggestionType.WAIT, run(20_000L, 195)); // 15,015 < 20,000
        assertEquals(SuggestionType.BUY, run(20_000L, 260)); // 20,020 >= 20,000, though under Auto's 22,000
    }
}
