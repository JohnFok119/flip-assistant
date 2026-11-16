package com.flipassistant.ui;

import com.flipassistant.model.FlipV2;

import java.text.NumberFormat;
import java.util.Locale;

/**
 * The text of one recent-flip row in the Profit log, built from a {@link FlipV2}. Pure: no Swing, so the wording
 * and the numbers are testable.
 *
 * <p>The row is about the closed part of the flip: the quantity sold, what that quantity cost (the flip's spend
 * scaled to the closed quantity), what it was sold for before tax, the tax, and the profit.
 */
public final class FlipRowText {

    private static final String TIMES = " × ";
    private static final String ARROW = " → ";
    static final int NAME_LENGTH = 19;

    /** "1,594 × Plank". */
    public final String title;
    /** "buy 113 (180.1K)": average price per item, then the total spent. */
    public final String buy;
    /** "sell 118 (188.1K)": average price per item, then the total received before tax. */
    public final String sell;
    /** "tax 3,188". */
    public final String tax;
    /** "+4,782" for a win, "-3,200" for a loss. */
    public final String profit;
    public final long profitGp;
    /** True for a flip that has only bought so far: its sell part reads "holding". */
    public final boolean holding;

    private FlipRowText(String title, String buy, String sell, String tax, String profit, long profitGp, boolean holding) {
        this.title = title;
        this.buy = buy;
        this.sell = sell;
        this.tax = tax;
        this.profit = profit;
        this.profitGp = profitGp;
        this.holding = holding;
    }

    public static FlipRowText of(FlipV2 f) {
        long closed = f.getClosedQuantity();
        String name = f.getCachedItemName() == null ? "Item " + f.getItemId()
                : UIUtilities.truncateString(f.getCachedItemName(), NAME_LENGTH);
        String title = NumberFormat.getIntegerInstance(Locale.ENGLISH).format(closed) + TIMES + name;

        long spentOnClosed = f.getOpenedQuantity() <= 0 ? 0 : f.getSpent() * closed / f.getOpenedQuantity();
        long avgBuy = closed <= 0 ? 0 : spentOnClosed / closed;
        String buy = "buy " + short_(avgBuy) + " (" + short_(spentOnClosed) + ")";

        long receivedBeforeTax = f.getReceivedPostTax() + f.getTaxPaid();
        String sell = closed <= 0 ? "sell -"
                : "sell " + short_(receivedBeforeTax / closed) + " (" + short_(receivedBeforeTax) + ")";

        String tax = "tax " + short_(f.getTaxPaid());
        long p = f.getProfit();
        String profit = (p > 0 ? "+" : "") + short_(p);
        return new FlipRowText(title, buy, sell, tax, profit, p, false);
    }

    /**
     * The text of a row in the Flips tab list. A closed or part-closed flip reads as in {@link #of}; a flip that
     * has only bought so far shows the bought quantity, its buy average and total, and "holding" as the sell part.
     */
    public static FlipRowText forList(FlipV2 f) {
        if (f.getClosedQuantity() > 0) {
            return of(f);
        }
        long opened = f.getOpenedQuantity();
        String name = f.getCachedItemName() == null ? "Item " + f.getItemId()
                : UIUtilities.truncateString(f.getCachedItemName(), NAME_LENGTH);
        String title = NumberFormat.getIntegerInstance(Locale.ENGLISH).format(opened) + TIMES + name;
        long avgBuy = opened <= 0 ? 0 : f.getSpent() / opened;
        String buy = "buy " + short_(avgBuy) + " (" + short_(f.getSpent()) + ")";
        return new FlipRowText(title, buy, "holding", "tax 0", "", 0, true);
    }

    /** The second line: "buy 113 (180.1K) → sell 118 (188.1K)". */
    public String detailLine() {
        return buy + ARROW + sell;
    }

    private static String short_(long gp) {
        return UIUtilities.formatProfitWithoutGp(gp);
    }
}
