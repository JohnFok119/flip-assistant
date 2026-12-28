package com.flipassistant.model;

import com.flipassistant.controller.Persistance;
import com.google.gson.Gson;
import net.runelite.client.util.Filepath;
import net.runelite.http.api.RuneLiteAPI;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.IOException;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/** Transactions and accounts are kept in local files for good: nothing is sent, acknowledged or removed. */
public class TransactionPersistenceTest {

    private static final long HASH = 1234567890123L;
    private static final long OTHER_HASH = -987654321L;
    private static final long T0 = 1_700_000_000L;

    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    private final Gson gson = RuneLiteAPI.GSON;
    private Filepath dir;

    @Before
    public void setUp() {
        dir = Filepath.Unchecked.getRooted(folder.getRoot().toPath());
    }

    private Persistance newPersistance() throws IOException {
        return new Persistance(gson, dir);
    }

    private static Transaction tx(OfferStatus type, int itemId, int quantity, long pricePerItem, long time) {
        Transaction t = new Transaction();
        t.setId(UUID.randomUUID());
        t.setType(type);
        t.setItemId(itemId);
        t.setPrice(pricePerItem);
        t.setQuantity(quantity);
        t.setBoxId(3);
        t.setAmountSpent(pricePerItem * quantity);
        t.setTimestamp(Instant.ofEpochSecond(time));
        t.setFlipAssistantPriceUsed(true);
        t.setConsistent(true);
        return t;
    }

    private void assertSame(Transaction expected, Transaction actual) {
        assertEquals(expected.getId(), actual.getId());
        assertEquals(expected.getType(), actual.getType());
        assertEquals(expected.getItemId(), actual.getItemId());
        assertEquals(expected.getPrice(), actual.getPrice());
        assertEquals(expected.getQuantity(), actual.getQuantity());
        assertEquals(expected.getBoxId(), actual.getBoxId());
        assertEquals(expected.getAmountSpent(), actual.getAmountSpent());
        assertEquals(expected.getTimestamp(), actual.getTimestamp());
        assertEquals(expected.isFlipAssistantPriceUsed(), actual.isFlipAssistantPriceUsed());
        assertEquals(expected.isConsistent(), actual.isConsistent());
    }

    @Test
    public void appendedTransactionsComeBackAfterARestart() throws IOException {
        Transaction a = tx(OfferStatus.BUY, 4151, 10, 1_000, T0);
        Transaction b = tx(OfferStatus.SELL, 4151, 10, 1_200, T0 + 60);
        Persistance first = newPersistance();
        first.appendTransaction(a, HASH);
        first.appendTransaction(b, HASH);

        List<Transaction> loaded = newPersistance().loadTransactions(HASH);
        assertEquals(2, loaded.size());
        assertSame(a, loaded.get(0));
        assertSame(b, loaded.get(1));
        // another account has its own file
        assertTrue(newPersistance().loadTransactions(OTHER_HASH).isEmpty());
    }

    @Test
    public void storeTransactionsReplacesTheFile() throws IOException {
        Transaction a = tx(OfferStatus.BUY, 4151, 10, 1_000, T0);
        Transaction b = tx(OfferStatus.SELL, 4151, 10, 1_200, T0 + 60);
        Persistance p = newPersistance();
        p.appendTransaction(a, HASH);
        p.appendTransaction(b, HASH);
        p.storeTransactions(Collections.singletonList(b), HASH);

        List<Transaction> loaded = newPersistance().loadTransactions(HASH);
        assertEquals(1, loaded.size());
        assertSame(b, loaded.get(0));
    }

    @Test
    public void accountMapSurvivesARestartAndKeepsIds() throws IOException {
        LocalAccounts accounts = new LocalAccounts(newPersistance(), gson);
        int first = accounts.register(HASH, "Alice");
        int second = accounts.register(OTHER_HASH, "Bob");
        assertEquals(1, first);
        assertEquals(2, second);
        // a renamed account keeps its id
        assertEquals(first, accounts.register(HASH, "Alice2"));

        LocalAccounts reloaded = new LocalAccounts(newPersistance(), gson);
        assertEquals(Integer.valueOf(first), reloaded.getAccountId(HASH));
        assertEquals(Integer.valueOf(second), reloaded.getAccountId(OTHER_HASH));
        assertEquals("Alice2", reloaded.getDisplayName(first));
        assertEquals(Long.valueOf(OTHER_HASH), reloaded.getAccountHash(second));
        Map<String, Integer> byName = reloaded.displayNameToAccountId();
        assertEquals(Integer.valueOf(second), byName.get("Bob"));
    }

    @Test
    public void everyTransactionIsKeptAndFlipsAreRebuiltAfterARestart() throws IOException {
        Persistance persistance = newPersistance();
        FlipManager flips = new FlipManager(null);
        LocalAccounts accounts = new LocalAccounts(persistance, gson);
        TransactionManager manager = new TransactionManager(persistance, flips, accounts);

        manager.addTransaction(tx(OfferStatus.BUY, 4151, 10, 1_000, T0), HASH, "Alice");
        manager.addTransaction(tx(OfferStatus.BUY, 4151, 10, 2_000, T0 + 100), HASH, "Alice");
        long profit = manager.addTransaction(tx(OfferStatus.SELL, 4151, 20, 3_000, T0 + 200), HASH, "Alice");
        // 60,000 - tax 60 x 20 - cost 30,000
        assertEquals(28_800, profit);
        int accountId = accounts.getAccountId(HASH);
        assertEquals(28_800, flips.calculateStats(0, accountId).profit);
        // a full sell removes nothing from the local record
        assertEquals(3, manager.getTransactions(HASH).size());

        // restart: new objects over the same folder
        Persistance persistance2 = newPersistance();
        FlipManager flips2 = new FlipManager(null);
        LocalAccounts accounts2 = new LocalAccounts(persistance2, gson);
        TransactionManager manager2 = new TransactionManager(persistance2, flips2, accounts2);
        manager2.loadAll();

        assertEquals(3, manager2.getTransactions(HASH).size());
        Stats stats = flips2.calculateStats(0, accountId);
        assertEquals(1, stats.flipsMade);
        assertEquals(28_800, stats.profit);
    }

    @Test
    public void deletingAFlipRemovesItsTransactionsAndRebuilds() throws IOException {
        Persistance persistance = newPersistance();
        FlipManager flips = new FlipManager(null);
        LocalAccounts accounts = new LocalAccounts(persistance, gson);
        TransactionManager manager = new TransactionManager(persistance, flips, accounts);

        manager.addTransaction(tx(OfferStatus.BUY, 4151, 1, 1_000, T0), HASH, "Alice");
        manager.addTransaction(tx(OfferStatus.SELL, 4151, 1, 1_500, T0 + 10), HASH, "Alice");
        manager.addTransaction(tx(OfferStatus.BUY, 560, 5, 100, T0 + 20), HASH, "Alice");
        int accountId = accounts.getAccountId(HASH);
        UUID firstFlip = flips.getPageFlips(1, 10, 0, accountId).stream()
                .filter(f -> f.getItemId() == 4151).findFirst().get().getId();

        manager.deleteFlip(accountId, firstFlip);

        List<Transaction> left = newPersistance().loadTransactions(HASH);
        assertEquals(1, left.size());
        assertEquals(560, left.get(0).getItemId());
        List<FlipV2> remaining = flips.getPageFlips(1, 10, 0, accountId);
        assertEquals(1, remaining.size());
        assertEquals(560, remaining.get(0).getItemId());
        assertEquals(0, flips.calculateStats(0, accountId).profit);
    }

    /** Applies the trades live, then checks the same numbers again after a restart. */
    private void assertLog(TransactionManager manager, FlipManager live, int flips, long profit) throws IOException {
        FlipManager restarted = new FlipManager(null);
        new TransactionManager(newPersistance(), restarted, new LocalAccounts(newPersistance(), gson)).loadAll();
        for (FlipManager f : new FlipManager[] {live, restarted}) {
            assertEquals(flips, f.getPageFlips(1, 10, 0, 1).size());
            assertEquals(profit, f.calculateStats(0, 1).profit);
            assertEquals(profit, f.getIntervalStats().profit);
        }
    }

    @Test
    public void aKeptPurchaseLeavesTheLogAndNeverMixesWithALaterFlip() throws IOException {
        Persistance persistance = newPersistance();
        FlipManager flips = new FlipManager(null);
        TransactionManager manager = new TransactionManager(persistance, flips, new LocalAccounts(persistance, gson));
        manager.addTransaction(tx(OfferStatus.BUY, 385, 10, 5_000, T0), HASH, "Alice");
        manager.addTransaction(tx(OfferStatus.BUY, 560, 5, 100, T0), HASH, "Alice"); // another item stays open

        manager.keepItem(HASH, 385, 0);
        assertLog(manager, flips, 1, 0);

        long later = Instant.now().getEpochSecond() + 60;
        manager.addTransaction(tx(OfferStatus.BUY, 385, 100, 800, later), HASH, "Alice");
        long profit = manager.addTransaction(tx(OfferStatus.SELL, 385, 100, 1_000, later + 60), HASH, "Alice");
        assertEquals(18_000, profit); // 100,000 - tax 20 x 100 - cost 80,000: the 5,000 gp ones play no part
        assertLog(manager, flips, 2, 18_000);
    }

    @Test
    public void keepingTheRestOfAPartSoldFlipKeepsTheProfitAlreadyMade() throws IOException {
        Persistance persistance = newPersistance();
        FlipManager flips = new FlipManager(null);
        TransactionManager manager = new TransactionManager(persistance, flips, new LocalAccounts(persistance, gson));
        manager.addTransaction(tx(OfferStatus.BUY, 385, 100, 800, T0), HASH, "Alice");
        manager.addTransaction(tx(OfferStatus.SELL, 385, 60, 1_000, T0 + 60), HASH, "Alice");

        manager.keepItem(HASH, 385, 0);
        assertLog(manager, flips, 1, 10_800);
        FlipV2 flip = flips.getPageFlips(1, 10, 0, 1).get(0);
        assertTrue(flip.isClosed());
        assertEquals(60, flip.getOpenedQuantity());
        assertEquals(800, flip.getAvgBuyPrice());
        // units still sold afterwards belong to no flip
        assertEquals(0, manager.addTransaction(tx(OfferStatus.SELL, 385, 40, 1_000, T0 + 90), HASH, "Alice"));
    }

    @Test
    public void unitsAlreadyForSaleStayInTheFlipAndBookTheirProfit() throws IOException {
        Persistance persistance = newPersistance();
        FlipManager flips = new FlipManager(null);
        TransactionManager manager = new TransactionManager(persistance, flips, new LocalAccounts(persistance, gson));
        manager.addTransaction(tx(OfferStatus.BUY, 385, 100, 800, T0), HASH, "Alice");

        manager.keepItem(HASH, 385, 60); // 60 are up for sale, 40 are kept
        assertLog(manager, flips, 1, 0);
        FlipV2 open = flips.getPageFlips(1, 10, 0, 1).get(0);
        assertEquals(60, open.getOpenedQuantity());
        assertEquals(48_000, open.getSpent());

        long later = Instant.now().getEpochSecond() + 60;
        assertEquals(10_800, manager.addTransaction(tx(OfferStatus.SELL, 385, 60, 1_000, later), HASH, "Alice"));
        assertLog(manager, flips, 1, 10_800);
        assertTrue(flips.getPageFlips(1, 10, 0, 1).get(0).isClosed());
    }

    @Test
    public void keepingInTheSameSecondAsTheBuyOrWithNothingOpenIsSafe() throws IOException {
        Persistance persistance = newPersistance();
        FlipManager flips = new FlipManager(null);
        TransactionManager manager = new TransactionManager(persistance, flips, new LocalAccounts(persistance, gson));
        manager.keepItem(HASH, 385, 0); // unknown account
        manager.addTransaction(tx(OfferStatus.BUY, 385, 1, 800, Instant.now().getEpochSecond()), HASH, "Alice");
        manager.keepItem(HASH, 385, 0);
        manager.keepItem(HASH, 385, 0);
        assertLog(manager, flips, 0, 0);

        // buy, keep and sell all within one second: the sale still counts
        long now = Instant.now().getEpochSecond() + 5;
        manager.addTransaction(tx(OfferStatus.BUY, 560, 100, 800, now), HASH, "Alice");
        manager.keepItem(HASH, 560, 60);
        manager.addTransaction(tx(OfferStatus.SELL, 560, 60, 1_000, now), HASH, "Alice");
        assertEquals(10_800, flips.calculateStats(0, 1).profit);
        assertTrue(flips.getPageFlips(1, 10, 0, 1).get(0).isClosed());
    }

    @Test
    public void savedFilesKeepTheOriginalFlagNames() {
        String json = "{\"copilotPriceUsed\":true,\"wasCopilotSuggestion\":true}";

        Transaction t = gson.fromJson(json, Transaction.class);
        assertTrue(t.isFlipAssistantPriceUsed());
        assertTrue(t.isWasFlipAssistantSuggestion());
        assertKeys(gson.toJson(t));

        SavedOffer o = gson.fromJson(json, SavedOffer.class);
        assertTrue(o.isFlipAssistantPriceUsed());
        assertTrue(o.isWasFlipAssistantSuggestion());
        assertKeys(gson.toJson(o));
    }

    private static void assertKeys(String out) {
        assertTrue(out, out.contains("\"copilotPriceUsed\""));
        assertTrue(out, out.contains("\"wasCopilotSuggestion\""));
        assertTrue(out, !out.contains("flipAssistantPriceUsed"));
    }
}
