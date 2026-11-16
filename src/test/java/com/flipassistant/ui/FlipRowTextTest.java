package com.flipassistant.ui;

import com.flipassistant.model.FlipV2;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class FlipRowTextTest {

    private static FlipV2 flip(String name, int opened, int closed, long spent, long receivedPostTax, long tax, long profit) {
        FlipV2 f = new FlipV2();
        f.setItemId(960);
        f.setCachedItemName(name);
        f.setOpenedQuantity(opened);
        f.setClosedQuantity(closed);
        f.setSpent(spent);
        f.setReceivedPostTax(receivedPostTax);
        f.setTaxPaid(tax);
        f.setProfit(profit);
        return f;
    }

    @Test
    public void aWinShowsBuySellTaxAndPlusProfit() {
        // 1,594 planks bought at 113 (180,122), sold at 118 (188,092 before tax, 3,188 tax)
        FlipRowText t = FlipRowText.of(flip("Plank", 1594, 1594, 180_122, 184_904, 3_188, 4_782));
        assertEquals("1,594 × Plank", t.title);
        assertEquals("buy 113 (180.1K)", t.buy);
        assertEquals("sell 118 (188.1K)", t.sell);
        assertEquals("tax 3,188", t.tax);
        assertEquals("+4,782", t.profit);
        assertEquals("buy 113 (180.1K) → sell 118 (188.1K)", t.detailLine());
    }

    @Test
    public void aBigWinUsesShortNumbers() {
        FlipRowText t = FlipRowText.of(flip("Yew logs", 10_000, 10_000, 3_200_000, 3_300_000, 70_000, 100_000));
        assertEquals("+100K", t.profit);
        assertEquals("buy 320 (3.2M)", t.buy);
        assertEquals("sell 337 (3.37M)", t.sell);
        assertEquals("tax 70K", t.tax);
    }

    @Test
    public void aLossShowsAMinusAndNoPlus() {
        // 100 bought at 130, sold at 100: 10,000 before tax, 200 tax, 9,800 after
        FlipRowText t = FlipRowText.of(flip("Plank", 100, 100, 13_000, 9_800, 200, -3_200));
        assertEquals("buy 130 (13K)", t.buy);
        assertEquals("sell 100 (10K)", t.sell);
        assertEquals("tax 200", t.tax);
        assertEquals("-3,200", t.profit);
        assertEquals(-3_200, t.profitGp);
    }

    @Test
    public void aPartlyClosedFlipShowsTheCostOfTheClosedQuantity() {
        // 100 bought for 10,000, 50 sold at 150: the 50 sold cost 5,000
        FlipRowText t = FlipRowText.of(flip("Plank", 100, 50, 10_000, 7_350, 150, 2_350));
        assertEquals("50 × Plank", t.title);
        assertEquals("buy 100 (5,000)", t.buy);
        assertEquals("sell 150 (7,500)", t.sell);
    }

    @Test
    public void aFlipWithNothingSoldYetShowsNoSellPrice() {
        FlipRowText t = FlipRowText.of(flip("Plank", 100, 0, 10_000, 0, 0, 0));
        assertEquals("sell -", t.sell);
        assertEquals("0", t.profit);
    }

    @Test
    public void aLongNameIsTruncatedAndAMissingOneFallsBackToTheItemId() {
        assertEquals("1 × " + UIUtilities.truncateString("Armadyl chainskirt of long name", 19),
                FlipRowText.of(flip("Armadyl chainskirt of long name", 1, 1, 10, 10, 0, 0)).title);
        assertEquals("1 × Item 960", FlipRowText.of(flip(null, 1, 1, 10, 10, 0, 0)).title);
    }

    @Test
    public void aListRowForAnOpenFlipSaysHolding() {
        FlipRowText t = FlipRowText.forList(flip("Plank", 100, 0, 10_000, 0, 0, 0));
        assertEquals("100 × Plank", t.title);
        assertEquals("buy 100 (10K)", t.buy);
        assertEquals("holding", t.sell);
        assertEquals(true, t.holding);
    }

    @Test
    public void aListRowForAClosedFlipIsTheProfitLogRow() {
        FlipRowText t = FlipRowText.forList(flip("Plank", 1594, 1594, 180_122, 184_904, 3_188, 4_782));
        assertEquals("sell 118 (188.1K)", t.sell);
        assertEquals("+4,782", t.profit);
        assertEquals(false, t.holding);
    }
}
