package com.flipassistant.engine;

import org.junit.Test;

import java.util.List;

import static com.flipassistant.engine.EngineTestData.account;
import static com.flipassistant.engine.EngineTestData.item;
import static com.flipassistant.engine.EngineTestData.market;
import static com.flipassistant.engine.EngineTestData.medium;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/** The read-only top-N view of the ranked candidates (the "Next up" list). */
public class SuggestionEngineTopCandidatesTest
{
	private static Market threeItems()
	{
		return market(
			item(1, 1000, 1100).build(),
			item(2, 1000, 1200).build(),
			item(3, 1000, 1300).build());
	}

	@Test
	public void topNIsThePrefixOfTheRanking()
	{
		Market m = threeItems();
		List<Candidate> ranked = SuggestionEngine.rankCandidates(m, account(10_000_000), medium());
		List<Candidate> top = SuggestionEngine.topCandidates(m, account(10_000_000), medium(), 2);
		assertEquals(2, top.size());
		assertEquals(ranked.get(0).itemId, top.get(0).itemId);
		assertEquals(ranked.get(1).itemId, top.get(1).itemId);
	}

	@Test
	public void topOneIsTheItemTheEngineWouldBuy()
	{
		Market m = threeItems();
		Suggestion s = SuggestionEngine.suggest(m, account(10_000_000), medium());
		assertEquals(SuggestionType.BUY, s.type);
		List<Candidate> top = SuggestionEngine.topCandidates(m, account(10_000_000), medium(), 1);
		assertEquals(s.itemId, top.get(0).itemId);
		assertEquals(s.price, top.get(0).buyPrice);
	}

	@Test
	public void asksForMoreThanThereAreReturnsAll()
	{
		List<Candidate> top = SuggestionEngine.topCandidates(threeItems(), account(10_000_000), medium(), 10);
		assertEquals(3, top.size());
	}

	@Test
	public void zeroOrNegativeCountIsEmpty()
	{
		assertTrue(SuggestionEngine.topCandidates(threeItems(), account(10_000_000), medium(), 0).isEmpty());
		assertTrue(SuggestionEngine.topCandidates(threeItems(), account(10_000_000), medium(), -3).isEmpty());
	}

	@Test
	public void noCandidatesIsEmpty()
	{
		assertTrue(SuggestionEngine.topCandidates(market(), account(10_000_000), medium(), 3).isEmpty());
	}

	@Test(expected = UnsupportedOperationException.class)
	public void theListIsReadOnly()
	{
		SuggestionEngine.topCandidates(threeItems(), account(10_000_000), medium(), 2).clear();
	}
}
