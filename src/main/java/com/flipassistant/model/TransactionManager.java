package com.flipassistant.model;

import com.flipassistant.controller.Persistance;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import javax.inject.Inject;
import javax.inject.Singleton;
import java.time.Instant;
import java.util.*;

/**
 * Keeps every transaction of every account in its own local file, permanently. Nothing is sent anywhere and
 * nothing is removed unless the player deletes it. The account's flips are built from these transactions by
 * {@link FlipManager}.
 */
@Slf4j
@Singleton
@RequiredArgsConstructor(onConstructor_ = @Inject)
public class TransactionManager {

    private final Persistance persistance;
    private final FlipManager flipManager;
    private final LocalAccounts localAccounts;

    // state: transactions per account hash, loaded once from disk
    private final Map<Long, List<Transaction>> transactionsByAccountHash = new HashMap<>();

    /**
     * Loads the stored transactions of every known account and builds their flips.
     * Safe to call from a background thread.
     */
    public void loadAll() {
        for (long accountHash : localAccounts.accountHashes()) {
            synchronized (this) {
                ensureLoaded(accountHash);
            }
        }
    }

    /**
     * Stores a new transaction and applies it to the account's flips.
     *
     * @return the profit this transaction realised (0 for buys and for sells that belong to no flip)
     */
    public synchronized long addTransaction(Transaction transaction, long accountHash, String displayName) {
        int accountId = localAccounts.register(accountHash, displayName);
        List<Transaction> transactions = ensureLoaded(accountHash);
        transactions.add(transaction);
        persistance.appendTransaction(transaction, accountHash);
        return flipManager.applyTransaction(accountId, transaction);
    }

    /**
     * The player keeps what is unsold of the item, except the units already up for sale: stored for good, so the cost
     * of what was kept never lands in a later flip.
     */
    public synchronized void keepItem(long accountHash, int itemId, int unitsForSale) {
        Integer accountId = localAccounts.getAccountId(accountHash);
        if (accountId == null) {
            return;
        }
        Transaction keep = new Transaction();
        keep.setId(UUID.randomUUID());
        keep.setType(OfferStatus.KEEP);
        keep.setItemId(itemId);
        keep.setQuantity(unitsForSale);
        keep.setTimestamp(Instant.now());
        ensureLoaded(accountHash).add(keep);
        persistance.appendTransaction(keep, accountHash);
        flipManager.applyTransaction(accountId, keep);
    }

    /** A copy of the account's transactions, in the order they were stored. */
    public synchronized List<Transaction> getTransactions(long accountHash) {
        return new ArrayList<>(ensureLoaded(accountHash));
    }

    /** Deletes the transactions with these ids from the account's file and rebuilds the account's flips. */
    public synchronized void deleteTransactions(long accountHash, Collection<UUID> transactionIds) {
        if (transactionIds.isEmpty()) {
            return;
        }
        Set<UUID> toDelete = new HashSet<>(transactionIds);
        List<Transaction> transactions = ensureLoaded(accountHash);
        if (!transactions.removeIf(t -> toDelete.contains(t.getId()))) {
            return;
        }
        persistance.storeTransactions(transactions, accountHash);
        Integer accountId = localAccounts.getAccountId(accountHash);
        if (accountId != null) {
            flipManager.rebuildAccount(accountId, transactions);
        }
    }

    /** Deletes a flip by deleting its transactions, then rebuilds the account's flips. */
    public synchronized void deleteFlip(int accountId, UUID flipId) {
        Long accountHash = localAccounts.getAccountHash(accountId);
        if (accountHash == null) {
            return;
        }
        deleteTransactions(accountHash, flipManager.transactionIdsOfFlip(accountId, flipId));
    }

    private List<Transaction> ensureLoaded(long accountHash) {
        List<Transaction> transactions = transactionsByAccountHash.get(accountHash);
        if (transactions == null) {
            transactions = persistance.loadTransactionsOrNull(accountHash);
            if (transactions == null) {
                // the file could not be read: do not cache an empty list (a later delete would overwrite the file
                // with nothing); leave it unloaded so the next call retries
                return new ArrayList<>();
            }
            transactionsByAccountHash.put(accountHash, transactions);
            Integer accountId = localAccounts.getAccountId(accountHash);
            if (accountId != null) {
                flipManager.rebuildAccount(accountId, transactions);
            }
        }
        return transactions;
    }
}
