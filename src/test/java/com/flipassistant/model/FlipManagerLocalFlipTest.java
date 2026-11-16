package com.flipassistant.model;

import org.junit.Before;
import org.junit.Test;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** Flips built purely from the player's own transactions: weighted-average cost, GE tax, closed when empty. */
public class FlipManagerLocalFlipTest {

    private static final int ACCOUNT = 1;
    private static final int ITEM = 4151;      // taxed item
    private static final int BOND = 13190;     // exempt from GE tax
    private static final long T0 = 1_700_000_000L;

    private FlipManager flipManager;

    @Before
    public void setUp() {
        flipManager = new FlipManager(null);
    }

    private static Transaction tx(OfferStatus type, int itemId, int quantity, long pricePerItem, long time) {
        Transaction t = new Transaction();
        t.setId(UUID.randomUUID());
        t.setType(type);
        t.setItemId(itemId);
        t.setPrice(pricePerItem);
        t.setQuantity(quantity);
        t.setAmountSpent(pricePerItem * quantity);
        t.setTimestamp(Instant.ofEpochSecond(time));
        return t;
    }

    private List<FlipV2> flips() {
        return flipManager.getPageFlips(1, 100, 0, ACCOUNT);
    }

    @Test
    public void buyTwoLotsPartialSellThenFullSellGivesWeightedCostTaxAndClosedFlip() {
        Transaction buy1 = tx(OfferStatus.BUY, ITEM, 10, 1_000, T0);
        Transaction buy2 = tx(OfferStatus.BUY, ITEM, 10, 2_000, T0 + 100);
        Transaction sell1 = tx(OfferStatus.SELL, ITEM, 5, 3_000, T0 + 200);
        Transaction sell2 = tx(OfferStatus.SELL, ITEM, 15, 3_000, T0 + 300);

        // two buys: one open flip, 20 units for 30,000 gp (average 1,500), nothing realised yet
        assertEquals(0, flipManager.applyTransaction(ACCOUNT, buy1));
        assertEquals(0, flipManager.applyTransaction(ACCOUNT, buy2));
        FlipV2 open = flips().get(0);
        assertEquals(FlipStatus.BUYING, open.getStatus());
        assertEquals(20, open.getOpenedQuantity());
        assertEquals(30_000, open.getSpent());
        assertEquals(1_500, open.getAvgBuyPrice());
        assertEquals(T0, open.getOpenedTime());
        assertEquals(0, open.getClosedTime());

        // partial sell: 5 units out at 1,500 average cost = 7,500; tax 60 each = 300; profit 15,000 - 300 - 7,500
        assertEquals(7_200, flipManager.applyTransaction(ACCOUNT, sell1));
        FlipV2 partial = flips().get(0);
        assertEquals(FlipStatus.SELLING, partial.getStatus());
        assertEquals(5, partial.getClosedQuantity());
        assertEquals(300, partial.getTaxPaid());
        assertEquals(14_700, partial.getReceivedPostTax());
        assertEquals(7_200, partial.getProfit());
        assertEquals(T0 + 200, partial.getClosedTime());
        assertEquals(1, flips().size());

        // full sell: the other 15 units, cost 22,500, tax 900, profit 45,000 - 900 - 22,500
        assertEquals(21_600, flipManager.applyTransaction(ACCOUNT, sell2));
        List<FlipV2> after = flips();
        assertEquals(1, after.size());
        FlipV2 closed = after.get(0);
        assertEquals(open.getId(), closed.getId());
        assertEquals(FlipStatus.FINISHED, closed.getStatus());
        assertTrue(closed.isClosed());
        assertEquals(20, closed.getOpenedQuantity());
        assertEquals(20, closed.getClosedQuantity());
        assertEquals(30_000, closed.getSpent());
        assertEquals(1_200, closed.getTaxPaid());
        assertEquals(58_800, closed.getReceivedPostTax());
        assertEquals(28_800, closed.getProfit());
        assertEquals(T0 + 300, closed.getClosedTime());
        assertEquals(ACCOUNT, closed.getAccountId());
        assertEquals(ITEM, closed.getItemId());

        // stats come from the same flips
        Stats stats = flipManager.calculateStats(0, ACCOUNT);
        assertEquals(1, stats.flipsMade);
        assertEquals(28_800, stats.profit);
        assertEquals(30_000, stats.gross);
        assertEquals(1_200, stats.taxPaid);
        assertEquals(stats, flipManager.calculateStats(0, null));
    }

    @Test
    public void buyAfterTheFlipClosedOpensANewFlip() {
        flipManager.applyTransaction(ACCOUNT, tx(OfferStatus.BUY, ITEM, 4, 1_000, T0));
        flipManager.applyTransaction(ACCOUNT, tx(OfferStatus.SELL, ITEM, 4, 1_200, T0 + 10));
        flipManager.applyTransaction(ACCOUNT, tx(OfferStatus.BUY, ITEM, 2, 1_100, T0 + 20));

        List<FlipV2> flips = flips();
        assertEquals(2, flips.size());
        assertNotEquals(flips.get(0).getId(), flips.get(1).getId());
        long finished = flips.stream().filter(FlipV2::isClosed).count();
        assertEquals(1, finished);
        // 4 x 1,200 = 4,800 gross, tax 24 each = 96, cost 4,000
        assertEquals(704, flips.stream().filter(FlipV2::isClosed).findFirst().get().getProfit());
    }

    @Test
    public void taxExemptItemPaysNoTax() {
        flipManager.applyTransaction(ACCOUNT, tx(OfferStatus.BUY, BOND, 1, 10_000_000, T0));
        long profit = flipManager.applyTransaction(ACCOUNT, tx(OfferStatus.SELL, BOND, 1, 10_500_000, T0 + 5));
        assertEquals(500_000, profit);
        assertEquals(0, flips().get(0).getTaxPaid());
    }

    @Test
    public void sellWithNoOpenPositionBelongsToNoFlip() {
        Transaction orphanSell = tx(OfferStatus.SELL, ITEM, 3, 1_000, T0);
        assertEquals(0, flipManager.applyTransaction(ACCOUNT, orphanSell));
        assertTrue(flips().isEmpty());
        assertNull(flipManager.flipIdOfTransaction(ACCOUNT, orphanSell.getId()));
    }

    @Test
    public void sellBeyondTheOpenQuantityOnlyClosesTheOpenUnits() {
        flipManager.applyTransaction(ACCOUNT, tx(OfferStatus.BUY, ITEM, 2, 1_000, T0));
        // 5 sold but only 2 are open: 2 units close, 2 x 2,000 - tax 2 x 40 - cost 2,000
        long profit = flipManager.applyTransaction(ACCOUNT, tx(OfferStatus.SELL, ITEM, 5, 2_000, T0 + 5));
        assertEquals(1_920, profit);
        FlipV2 flip = flips().get(0);
        assertEquals(2, flip.getClosedQuantity());
        assertEquals(FlipStatus.FINISHED, flip.getStatus());
    }

    @Test
    public void accountsAndItemsAreSeparate() {
        flipManager.applyTransaction(1, tx(OfferStatus.BUY, ITEM, 1, 1_000, T0));
        flipManager.applyTransaction(2, tx(OfferStatus.BUY, ITEM, 1, 1_000, T0));
        flipManager.applyTransaction(1, tx(OfferStatus.BUY, BOND, 1, 5_000, T0));
        // account 2 has no item BOND position, so its sell is ignored
        assertEquals(0, flipManager.applyTransaction(2, tx(OfferStatus.SELL, BOND, 1, 6_000, T0 + 5)));
        assertEquals(2, flipManager.getPageFlips(1, 100, 0, 1).size());
        assertEquals(1, flipManager.getPageFlips(1, 100, 0, 2).size());
    }

    @Test
    public void rebuildFromAllTransactionsGivesTheSameFlipsAsLiveUpdates() {
        Transaction buy1 = tx(OfferStatus.BUY, ITEM, 10, 1_000, T0);
        Transaction buy2 = tx(OfferStatus.BUY, ITEM, 10, 2_000, T0 + 100);
        Transaction sell1 = tx(OfferStatus.SELL, ITEM, 5, 3_000, T0 + 200);
        Transaction sell2 = tx(OfferStatus.SELL, ITEM, 15, 3_000, T0 + 300);
        for (Transaction t : new Transaction[]{buy1, buy2, sell1, sell2}) {
            flipManager.applyTransaction(ACCOUNT, t);
        }
        Stats live = flipManager.calculateStats(0, ACCOUNT);
        FlipV2 liveFlip = flips().get(0);

        FlipManager rebuilt = new FlipManager(null);
        // given out of order on purpose: rebuild sorts by time
        rebuilt.rebuildAccount(ACCOUNT, java.util.Arrays.asList(sell2, buy2, sell1, buy1));
        assertEquals(live, rebuilt.calculateStats(0, ACCOUNT));
        FlipV2 rebuiltFlip = rebuilt.getPageFlips(1, 100, 0, ACCOUNT).get(0);
        assertEquals(liveFlip, rebuiltFlip);

        // rebuilding the same account again does not double anything
        rebuilt.rebuildAccount(ACCOUNT, java.util.Arrays.asList(buy1, buy2, sell1, sell2));
        assertEquals(live, rebuilt.calculateStats(0, ACCOUNT));
        assertEquals(1, rebuilt.getPageFlips(1, 100, 0, ACCOUNT).size());
    }

    @Test
    public void transactionsKnowTheirFlip() {
        Transaction buy = tx(OfferStatus.BUY, ITEM, 2, 1_000, T0);
        Transaction sell = tx(OfferStatus.SELL, ITEM, 2, 1_100, T0 + 5);
        flipManager.applyTransaction(ACCOUNT, buy);
        flipManager.applyTransaction(ACCOUNT, sell);
        UUID flipId = flips().get(0).getId();
        assertEquals(flipId, flipManager.flipIdOfTransaction(ACCOUNT, buy.getId()));
        assertEquals(flipId, flipManager.flipIdOfTransaction(ACCOUNT, sell.getId()));
        assertEquals(2, flipManager.transactionIdsOfFlip(ACCOUNT, flipId).size());
    }
}
