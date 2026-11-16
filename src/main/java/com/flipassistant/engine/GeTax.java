package com.flipassistant.engine;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/** Grand Exchange tax: 2% of the sell price per item, rounded down, capped, none under 50 gp. */
public final class GeTax
{
	private GeTax()
	{
	}

	public static final long MAX_TAX = 5_000_000L;
	public static final long MIN_TAXED_PRICE = 50L;

	/**
	 * Items exempt from the GE tax.
	 * Exempt list: https://oldschool.runescape.wiki/w/Grand_Exchange_tax (section "Exempt from tax"), fetched 2026-10-27.
	 * Names to ids: https://prices.runescape.wiki/api/v1/osrs/mapping, fetched 2026-10-27.
	 * Wiki names with doses/variants map to every tradeable dose (energy potion 1-4);
	 * arrows and darts map to the plain (unpoisoned) item only; teleports map to the tablets.
	 * NOT YET CONFIRMED: the energy potion doses, the plain-only arrows and darts, and the tablet
	 * mappings are this chunk's interpretation of the wiki names.
	 */
	public static final Set<Integer> EXEMPT_ITEM_IDS;

	static
	{
		Set<Integer> s = new HashSet<>();
		// Old school bond
		s.add(13190);
		// Energy potion (1)-(4)
		s.add(3014);
		s.add(3012);
		s.add(3010);
		s.add(3008);
		// Low level combat consumables: bronze/iron/steel arrow and dart, mind rune
		s.add(882);
		s.add(806);
		s.add(884);
		s.add(807);
		s.add(558);
		s.add(886);
		s.add(808);
		// Low level food: bass, bread, cake, cooked chicken, cooked meat, herring, lobster,
		// mackerel, meat pie, pike, salmon, shrimps, tuna
		s.add(365);
		s.add(2309);
		s.add(1891);
		s.add(2140);
		s.add(2142);
		s.add(347);
		s.add(379);
		s.add(355);
		s.add(2327);
		s.add(351);
		s.add(329);
		s.add(315);
		s.add(361);
		// Teleport items: Ardougne, Camelot, Civitas illa fortis, Falador, Kourend castle,
		// Lumbridge, Varrock, Teleport to house (tablets); Games necklace(8); Ring of dueling(8)
		s.add(8011);
		s.add(8010);
		s.add(28824);
		s.add(8009);
		s.add(3853);
		s.add(28790);
		s.add(8008);
		s.add(2552);
		s.add(8013);
		s.add(8007);
		// Tools: chisel, gardening trowel, glassblowing pipe, hammer, needle, pestle and mortar,
		// rake, saw, secateurs, seed dibber, shears, spade, watering can
		s.add(1755);
		s.add(5325);
		s.add(1785);
		s.add(2347);
		s.add(1733);
		s.add(233);
		s.add(5341);
		s.add(8794);
		s.add(5329);
		s.add(5343);
		s.add(1735);
		s.add(952);
		s.add(5331);
		EXEMPT_ITEM_IDS = Collections.unmodifiableSet(s);
	}

	/** Tax paid per item sold at the given price. */
	public static long tax(long sellPricePerItem, int itemId)
	{
		if (EXEMPT_ITEM_IDS.contains(itemId) || sellPricePerItem < MIN_TAXED_PRICE)
		{
			return 0;
		}
		// floor(price * 0.02) in integer math
		return Math.min(MAX_TAX, sellPricePerItem / 50);
	}

	/**
	 * The smallest sell price per item that nets at least avgBuy plus the minimum profit per item
	 * ({@link EngineDefaults#MIN_SELL_PROFIT_GP}) after the tax. Net price (price - tax) never falls as the
	 * price rises, so this is a binary search for the first price that gets there.
	 */
	public static long breakevenSellPrice(long avgBuy, int itemId)
	{
		long target = avgBuy + EngineDefaults.MIN_SELL_PROFIT_GP;
		long lo = target; // net(target) <= target, so the answer is at or above it
		long hi = target + MAX_TAX + 1; // net(hi) >= hi - MAX_TAX > target
		while (lo < hi)
		{
			long mid = lo + (hi - lo) / 2;
			if (mid - tax(mid, itemId) >= target)
			{
				hi = mid;
			}
			else
			{
				lo = mid + 1;
			}
		}
		return lo;
	}
}
