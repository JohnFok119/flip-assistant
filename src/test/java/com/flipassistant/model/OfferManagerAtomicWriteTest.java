package com.flipassistant.model;

import com.flipassistant.controller.DoesNothingExecutorService;
import com.flipassistant.controller.Persistance;
import com.google.gson.Gson;
import net.runelite.api.GrandExchangeOfferState;
import net.runelite.client.util.Filepath;
import net.runelite.http.api.RuneLiteAPI;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.IOException;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** Offer files are written to a .tmp file and renamed over the real one. */
public class OfferManagerAtomicWriteTest {

    private static final long ACC = 4242L;

    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    private final Gson gson = RuneLiteAPI.GSON;
    private Filepath dir;

    @Before
    public void setUp() {
        dir = Filepath.Unchecked.getRooted(folder.getRoot().toPath());
    }

    private OfferManager newManager() throws IOException {
        return new OfferManager(new Persistance(gson, dir), gson, new DoesNothingExecutorService());
    }

    private static SavedOffer bought(int sold) {
        SavedOffer o = new SavedOffer();
        o.setItemId(4151);
        o.setState(GrandExchangeOfferState.BUYING);
        o.setTotalQuantity(100);
        o.setQuantitySold(sold);
        o.setPrice(900);
        o.setSpent(900L * sold);
        return o;
    }

    @Test
    public void aSavedOfferReadsBackAndLeavesNoTempFile() throws IOException {
        OfferManager first = newManager();
        first.saveOffer(ACC, 3, bought(40));
        first.saveAll();

        assertTrue(dir.joinSegment("acc_4242_3.json").exists());
        assertFalse(dir.joinSegment("acc_4242_3.json.tmp").exists());

        SavedOffer loaded = newManager().loadOffer(ACC, 3);
        assertNotNull(loaded);
        assertEquals(40, loaded.getQuantitySold());
        assertEquals(GrandExchangeOfferState.BUYING, loaded.getState());
    }

    @Test
    public void aSecondSaveReplacesTheFirstAndALeftoverTempFileIsHarmless() throws IOException {
        // a crash mid-write leaves a .tmp behind: the real file stays whole and the next save overwrites the temp
        OfferManager manager = newManager();
        manager.saveOffer(ACC, 0, bought(10));
        manager.saveAll();
        dir.joinSegment("acc_4242_0.json.tmp").write("{\"itemId\": 4151, \"quantit");

        assertEquals(10, newManager().loadOffer(ACC, 0).getQuantitySold());

        manager.saveOffer(ACC, 0, bought(70));
        manager.saveAll();

        assertEquals(70, newManager().loadOffer(ACC, 0).getQuantitySold());
        assertFalse(dir.joinSegment("acc_4242_0.json.tmp").exists());
    }

    @Test
    public void aMissingOfferFileReadsAsNoPreviousOffer() throws IOException {
        assertNull(newManager().loadOffer(ACC, 6));
    }
}
