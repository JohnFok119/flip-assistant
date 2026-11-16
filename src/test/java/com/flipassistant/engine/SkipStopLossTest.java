package com.flipassistant.engine;

import org.junit.Test;

import java.util.Collections;

import static com.flipassistant.engine.EngineTestData.NOW;
import static com.flipassistant.engine.EngineTestData.account;
import static com.flipassistant.engine.EngineTestData.held;
import static com.flipassistant.engine.EngineTestData.item;
import static com.flipassistant.engine.EngineTestData.market;
import static com.flipassistant.engine.EngineTestData.settings;
import static com.flipassistant.engine.EngineTestData.slots;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

/** Skip on a stop-loss SELL: the next suggestion must be a different one, not the same sell again. */
public class SkipStopLossTest
{
	private static final long BUCKET = NOW - 400;
	private static final long FILL = NOW - 1000;

	private static ItemMarket falling()
	{
		return ItemMarket.builder(1000)
			.latestLow(900L, NOW - 60)
			.latestHigh(1100L, NOW - 60)
			.avg1h(1100L, 1000L)
			.volume1h(1000, 1000)
			.buyLimit(1000L)
			.fiveMinLow(920L, BUCKET)
			.build();
	}

	@Test
	public void aSkippedStopLossSellIsNotSuggestedAgain()
	{
		Market m = market(falling(), item(2000).build());
		Account a = account(100_000, slots(), held(new Holding(1000, 5, 1000, FILL)));
		Suggestion first = SuggestionEngine.suggest(m, a, settings(RiskLevel.MEDIUM, Horizon.QUICK));
		assertEquals(SuggestionType.SELL, first.type);
		assertEquals(ReasonCode.HOLD_FOR_BREAK_EVEN, first.reason);

		Settings skipped = new Settings(RiskLevel.MEDIUM, Horizon.QUICK, 0, false, false,
			Collections.<Integer>emptySet(), null, null, null, Collections.<Integer>emptySet(),
			Collections.singleton(new SkipKey(SuggestionType.SELL, 1000, -1)));
		Suggestion next = SuggestionEngine.suggest(m, a, skipped);
		assertNotEquals(SuggestionType.SELL, next.type);
		assertEquals(SuggestionType.BUY, next.type);
		assertEquals(2000, next.itemId);
	}
}
