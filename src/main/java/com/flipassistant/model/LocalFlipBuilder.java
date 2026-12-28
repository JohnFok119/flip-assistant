package com.flipassistant.model;

import com.flipassistant.engine.GeTax;

import java.util.*;

/**
 * Builds the flips of one account out of its own transactions, one transaction at a time, in time order.
 *
 * <p>Rule, per item: buys add to an open position at weighted-average cost; a sell closes units from it;
 * realised profit of a sell = sell proceeds - average cost x units - GE tax; a flip is closed when its open
 * quantity reaches 0, and the next buy of the item opens a new flip. A sell of an item with no open position,
 * or the part of a sell beyond the open quantity, belongs to no flip and is ignored here (it stays a
 * transaction). A keep takes the unsold units and their cost out of the open position without a sale, except the
 * units that were already up for sale (its quantity). With none of those the flip ends, and one of which nothing was
 * sold is left with an opened quantity of 0, which means it is gone.
 *
 * <p>Money rules: a transaction's {@code amountSpent} is the total gp paid (buy) or received before tax (sell).
 * The tax of a sell is {@link GeTax#tax} of the average price per item times the units. The cost taken out of
 * the position for a sell is the position's cost times units / open quantity, rounded down (exact when the
 * position closes).
 *
 * <p>Not thread safe: {@code FlipManager} calls it under its own lock.
 */
public final class LocalFlipBuilder {

    /** What one transaction did. */
    public static final class Result {
        /** The flip as it is after the transaction (a new copy every time), or null if the transaction belongs to no flip. */
        public final FlipV2 flip;
        /** Profit realised by this transaction (0 for buys and ignored sells). */
        public final long profit;

        Result(FlipV2 flip, long profit) {
            this.flip = flip;
            this.profit = profit;
        }
    }

    private static final class Position {
        FlipV2 flip;
        long openQuantity;
        long openCost;
    }

    private final int accountId;
    private final Map<Integer, Position> openByItemId = new HashMap<>();
    private final Map<UUID, UUID> flipIdByTransactionId = new HashMap<>();
    private final Map<UUID, List<UUID>> transactionIdsByFlipId = new HashMap<>();

    public LocalFlipBuilder(int accountId) {
        this.accountId = accountId;
    }

    public Result apply(Transaction t) {
        if (t != null && t.getType() == OfferStatus.KEEP) {
            return keep(t);
        }
        if (t == null || t.getType() == null || t.getQuantity() <= 0) {
            return new Result(null, 0);
        }
        switch (t.getType()) {
            case BUY:
                return buy(t);
            case SELL:
                return sell(t);
            default:
                return new Result(null, 0);
        }
    }

    /** Id of the flip the transaction is part of, or null. */
    public UUID flipIdOfTransaction(UUID transactionId) {
        return flipIdByTransactionId.get(transactionId);
    }

    /** Ids of the transactions that make up the flip (empty if unknown). */
    public List<UUID> transactionIdsOfFlip(UUID flipId) {
        List<UUID> ids = transactionIdsByFlipId.get(flipId);
        return ids == null ? new ArrayList<>() : new ArrayList<>(ids);
    }

    private Result buy(Transaction t) {
        int time = timeOf(t);
        Position p = openByItemId.get(t.getItemId());
        if (p == null) {
            p = new Position();
            FlipV2 flip = new FlipV2();
            flip.setId(t.getId() != null ? t.getId() : UUID.randomUUID());
            flip.setAccountId(accountId);
            flip.setItemId(t.getItemId());
            flip.setOpenedTime(time);
            flip.setStatus(FlipStatus.BUYING);
            // portfolioId stays 0 (PortfolioId.COFLIP_PORTFOLIO = counted in stats); seqNo, userId, deleted stay neutral
            p.flip = flip;
            openByItemId.put(t.getItemId(), p);
        }
        FlipV2 flip = p.flip;
        flip.setOpenedQuantity(flip.getOpenedQuantity() + t.getQuantity());
        flip.setSpent(flip.getSpent() + t.getAmountSpent());
        flip.setUpdatedTime(Math.max(time, flip.getUpdatedTime())); // never back: FlipManager drops older copies
        flip.setStatus(flip.getClosedQuantity() > 0 ? FlipStatus.SELLING : FlipStatus.BUYING);
        p.openQuantity += t.getQuantity();
        p.openCost += t.getAmountSpent();
        link(flip.getId(), t);
        return new Result(copy(flip), 0);
    }

    private Result sell(Transaction t) {
        Position p = openByItemId.get(t.getItemId());
        if (p == null || p.openQuantity <= 0) {
            return new Result(null, 0);
        }
        int time = timeOf(t);
        long units = Math.min(t.getQuantity(), p.openQuantity);
        long gross = units == t.getQuantity() ? t.getAmountSpent() : mulDiv(t.getAmountSpent(), units, t.getQuantity());
        long pricePerItem = t.getAmountSpent() / t.getQuantity();
        long tax = GeTax.tax(pricePerItem, t.getItemId()) * units;
        long costOut = units == p.openQuantity ? p.openCost : mulDiv(p.openCost, units, p.openQuantity);
        long profit = gross - tax - costOut;

        p.openQuantity -= units;
        p.openCost -= costOut;
        FlipV2 flip = p.flip;
        flip.setClosedQuantity(flip.getClosedQuantity() + (int) units);
        flip.setReceivedPostTax(flip.getReceivedPostTax() + gross - tax);
        flip.setTaxPaid(flip.getTaxPaid() + tax);
        flip.setProfit(flip.getProfit() + profit);
        flip.setClosedTime(time);
        flip.setUpdatedTime(Math.max(time, flip.getUpdatedTime())); // never back: FlipManager drops older copies
        if (p.openQuantity == 0) {
            flip.setStatus(FlipStatus.FINISHED);
            openByItemId.remove(t.getItemId());
        } else {
            flip.setStatus(FlipStatus.SELLING);
        }
        link(flip.getId(), t);
        return new Result(copy(flip), profit);
    }

    private Result keep(Transaction t) {
        Position p = openByItemId.get(t.getItemId());
        long forSale = Math.max(0, t.getQuantity());
        if (p == null || p.openQuantity <= forSale) {
            return new Result(null, 0);
        }
        long kept = p.openQuantity - forSale;
        long cost = forSale == 0 ? p.openCost : mulDiv(p.openCost, kept, p.openQuantity);
        p.openQuantity = forSale;
        p.openCost -= cost;
        FlipV2 flip = p.flip;
        flip.setOpenedQuantity(flip.getOpenedQuantity() - (int) kept);
        flip.setSpent(flip.getSpent() - cost);
        if (forSale == 0) {
            flip.setStatus(FlipStatus.FINISHED);
            openByItemId.remove(t.getItemId());
        }
        // always newer than the last fill, also within the same second, so FlipManager replaces its copy
        flip.setUpdatedTime(Math.max(timeOf(t), flip.getUpdatedTime() + 1));
        link(flip.getId(), t);
        return new Result(copy(flip), 0);
    }

    private void link(UUID flipId, Transaction t) {
        if (t.getId() == null) {
            return;
        }
        flipIdByTransactionId.put(t.getId(), flipId);
        transactionIdsByFlipId.computeIfAbsent(flipId, k -> new ArrayList<>()).add(t.getId());
    }

    private static int timeOf(Transaction t) {
        return t.getTimestamp() == null ? 0 : (int) t.getTimestamp().getEpochSecond();
    }

    /** a * b / c without overflowing when a is large (b and c are item counts). */
    private static long mulDiv(long a, long b, long c) {
        return (a / c) * b + ((a % c) * b) / c;
    }

    private static FlipV2 copy(FlipV2 f) {
        FlipV2 c = new FlipV2();
        c.setId(f.getId());
        c.setAccountId(f.getAccountId());
        c.setItemId(f.getItemId());
        c.setOpenedTime(f.getOpenedTime());
        c.setOpenedQuantity(f.getOpenedQuantity());
        c.setSpent(f.getSpent());
        c.setClosedTime(f.getClosedTime());
        c.setClosedQuantity(f.getClosedQuantity());
        c.setReceivedPostTax(f.getReceivedPostTax());
        c.setProfit(f.getProfit());
        c.setTaxPaid(f.getTaxPaid());
        c.setStatus(f.getStatus());
        c.setUpdatedTime(f.getUpdatedTime());
        c.setDeleted(f.isDeleted());
        c.setPortfolioId(f.getPortfolioId());
        c.setSeqNo(f.getSeqNo());
        c.setUserId(f.getUserId());
        return c;
    }
}
