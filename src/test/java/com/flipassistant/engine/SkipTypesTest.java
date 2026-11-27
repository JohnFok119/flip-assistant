package com.flipassistant.engine;

import org.junit.Test;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static com.flipassistant.engine.EngineTestData.BUCKET_START;
import static com.flipassistant.engine.EngineTestData.NOW;
import static com.flipassistant.engine.EngineTestData.account;
import static com.flipassistant.engine.EngineTestData.buyOffer;
import static com.flipassistant.engine.EngineTestData.fillerSlots;
import static com.flipassistant.engine.EngineTestData.held;
import static com.flipassistant.engine.EngineTestData.item;
import static com.flipassistant.engine.EngineTestData.market;
import static com.flipassistant.engine.EngineTestData.slots;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** Skip works on every suggestion type: the engine leaves the skipped one out and moves to the next decision. */
public class SkipTypesTest
{
	private static Settings skipping(SkipKey... keys)
	{
		Set<SkipKey> set = new HashSet<>();
		Collections.addAll(set, keys);
		Set<Integer> buys = new HashSet<>();
		for (SkipKey k : keys)
		{
			if (k.type == SuggestionType.BUY)
			{
				buys.add(k.itemId);
			}
		}
		return SettingsOf.of(RiskLevel.MEDIUM, Horizon.QUICK, 0, false, false, Collections.<Integer>emptySet(),
			null, null, null, buys, set);
	}

	private static Settings none()
	{
		return skipping();
	}

	@Test
	public void aSkippedSellMovesToTheNextAction()
	{
		Market m = market(item(1000).build(), item(2000).build());
		List<Holding> h = held(new Holding(1000, 5, 900));
		assertEquals(SuggestionType.SELL, EngineOverloads.suggest(m, account(100_000, slots(), h), none()).type);
		Suggestion next = EngineOverloads.suggest(m, account(100_000, slots(), h),
			skipping(new SkipKey(SuggestionType.SELL, 1000, -1)));
		assertEquals(SuggestionType.BUY, next.type);
	}

	@Test
	public void aSkippedModifyMovesOn()
	{
		Slot stalled = buyOffer(1000, 990, 10, 3, 2.5, 1).withIndex(3);
		Market m = market(item(1000).build());
		assertEquals(SuggestionType.MODIFY, EngineOverloads.suggest(m, account(0, slots(stalled), held()), none()).type);
		assertEquals(SuggestionType.WAIT, EngineOverloads.suggest(m, account(0, slots(stalled), held()),
			skipping(new SkipKey(SuggestionType.MODIFY, 1000, 3))).type);
		// another slot's skip does not hide this one
		assertEquals(SuggestionType.MODIFY, EngineOverloads.suggest(m, account(0, slots(stalled), held()),
			skipping(new SkipKey(SuggestionType.MODIFY, 1000, 4))).type);
	}

	@Test
	public void aSkippedAbortMovesOn()
	{
		Slot bad = EngineOverloads.offer(1000, true, 1001, 10, 4, NOW - 700, 1, true, false).withIndex(2);
		Market m = market(item(1000, 1000, 1002).fiveMin(1000L, 1002L, BUCKET_START).build());
		assertEquals(SuggestionType.ABORT, EngineOverloads.suggest(m, account(0, slots(bad), held()), none()).type);
		assertEquals(SuggestionType.WAIT, EngineOverloads.suggest(m, account(0, slots(bad), held()),
			skipping(new SkipKey(SuggestionType.ABORT, 1000, 2))).type);
	}

	@Test
	public void aSkippedCollectMovesOn()
	{
		Slot done = EngineOverloads.offer(1000, true, 1001, 10, 10, NOW - 100, 1, true).withIndex(1);
		Market m = market(item(1000).build());
		assertEquals(SuggestionType.COLLECT, EngineOverloads.suggest(m, account(0, slots(done), held()), none()).type);
		assertEquals(SuggestionType.WAIT, EngineOverloads.suggest(m, account(0, slots(done), held()),
			skipping(new SkipKey(SuggestionType.COLLECT, 0, 1))).type);
	}

	@Test
	public void aSkippedCollectThatIsTheOnlyWayToPlaceTheNextBuyIsShownAnyway()
	{
		List<Slot> full = fillerSlots(7);
		full.add(EngineOverloads.offer(1000, true, 1001, 10, 10, NOW - 100, 1, true).withIndex(7));
		Market m = market(item(1000).build(), item(2000).build());
		Suggestion plain = EngineOverloads.suggest(m, account(100_000, full, held()), none());
		assertEquals(ReasonCode.COLLECT_FREE_SLOT, plain.reason);
		Suggestion skipped = EngineOverloads.suggest(m, account(100_000, full, held()),
			skipping(new SkipKey(SuggestionType.COLLECT, 0, 7)));
		assertEquals(SuggestionType.COLLECT, skipped.type);
	}

	@Test
	public void aSkippedHoldForBreakEvenSellIsHiddenForTheCooldown()
	{
		Market m = market(item(1000, 900, 1100).fiveMinLow(900L, BUCKET_START).build());
		Account a = account(0, slots(), held(new Holding(1000, 5, 1000)));
		assertEquals(ReasonCode.HOLD_FOR_BREAK_EVEN, EngineOverloads.suggest(m, a, skipping()).reason);
		Suggestion s = EngineOverloads.suggest(m, a, skipping(new SkipKey(SuggestionType.SELL, 1000, -1)));
		assertEquals(SuggestionType.WAIT, s.type);
	}

	@Test
	public void skippedCutLossSellsAreHiddenToo()
	{
		Account a = account(0, slots(), held(new Holding(1000, 5, 1000)));
		Market deep = market(item(1000, 800, 1100).fiveMinLow(800L, BUCKET_START).build());
		assertEquals(ReasonCode.CUT_LOSS_DEEP_DROP, EngineOverloads.suggest(deep, a, skipping()).reason);
		assertEquals(SuggestionType.WAIT,
			EngineOverloads.suggest(deep, a, skipping(new SkipKey(SuggestionType.SELL, 1000, -1))).type);
		Account old = account(0, slots(), held(new Holding(1000, 5, 1000, NOW - 1000, NOW - EngineDefaults.HOLD_RECOVERY_SECONDS - 60)));
		Market shallow = market(item(1000, 900, 1100).fiveMinLow(900L, BUCKET_START).build());
		assertEquals(ReasonCode.CUT_LOSS_WINDOW_OVER, EngineOverloads.suggest(shallow, old, skipping()).reason);
		assertEquals(SuggestionType.WAIT,
			EngineOverloads.suggest(shallow, old, skipping(new SkipKey(SuggestionType.SELL, 1000, -1))).type);
	}

	@Test
	public void everySkipExpiresAfterNineHundredSeconds()
	{
		SkipKey sell = new SkipKey(SuggestionType.SELL, 1000, -1);
		SkipKey modify = new SkipKey(SuggestionType.MODIFY, 1000, 3);
		SkipKey abort = new SkipKey(SuggestionType.ABORT, 1000, 2);
		SkipKey collect = new SkipKey(SuggestionType.COLLECT, 0, 1);
		SkipList list = new SkipList();
		for (SkipKey k : new SkipKey[]{sell, modify, abort, collect})
		{
			list.skip(k, NOW);
		}
		Set<SkipKey> before = list.activeKeys(NOW + 899);
		assertTrue(before.contains(sell) && before.contains(modify) && before.contains(abort) && before.contains(collect));
		assertTrue(list.activeKeys(NOW + 900).isEmpty());
		assertFalse(list.active(NOW + 900).contains(1000));
		assertEquals(900, EngineDefaults.SKIP_COOLDOWN_SECONDS);
	}
}
