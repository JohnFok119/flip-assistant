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
import java.util.Arrays;
import java.util.UUID;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** storeTransactions renames a temp file over the real one, and a failed load is not cached as empty. */
public class TransactionSafeWriteTest {

    private static final long HASH = 555L;

    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    private final Gson gson = RuneLiteAPI.GSON;
    private Filepath dir;

    @Before
    public void setUp() {
        dir = Filepath.Unchecked.getRooted(folder.getRoot().toPath());
    }

    private static Transaction tx(int itemId) {
        Transaction t = new Transaction();
        t.setId(UUID.randomUUID());
        t.setType(OfferStatus.BUY);
        t.setItemId(itemId);
        t.setPrice(100);
        t.setQuantity(1);
        t.setBoxId(1);
        t.setAmountSpent(100);
        t.setTimestamp(Instant.ofEpochSecond(1_700_000_000L));
        return t;
    }

    @Test
    public void storeReplacesTheFileAndLeavesNoTempFile() throws IOException {
        Persistance persistance = new Persistance(gson, dir);
        persistance.storeTransactions(Arrays.asList(tx(1), tx(2), tx(3)), HASH);
        persistance.storeTransactions(Arrays.asList(tx(4)), HASH);

        assertEquals(1, persistance.loadTransactions(HASH).size());
        assertEquals(4, persistance.loadTransactions(HASH).get(0).getItemId());
        assertFalse(dir.joinSegment(String.format(Persistance.TRANSACTIONS_FILE_TEMPLATE, HASH) + ".tmp").exists());
    }

    @Test
    public void aFailedLoadIsRetriedInsteadOfCachedAsEmpty() throws IOException {
        Persistance persistance = new Persistance(gson, dir);
        Filepath file = dir.joinSegment(String.format(Persistance.TRANSACTIONS_FILE_TEMPLATE, HASH));
        // a directory where the file should be: it exists but cannot be read as a file
        file.createDirectories();
        assertNull(persistance.loadTransactionsOrNull(HASH));

        TransactionManager manager = new TransactionManager(persistance, new FlipManager(null), new LocalAccounts(persistance, gson));
        assertTrue(manager.getTransactions(HASH).isEmpty());

        file.delete();
        Persistance writer = new Persistance(gson, dir);
        writer.storeTransactions(Arrays.asList(tx(7), tx(8)), HASH);

        assertEquals(2, manager.getTransactions(HASH).size());
    }
}
