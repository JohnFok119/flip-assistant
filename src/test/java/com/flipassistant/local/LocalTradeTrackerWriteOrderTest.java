package com.flipassistant.local;

import com.flipassistant.controller.DoesNothingExecutorService;
import com.flipassistant.controller.Persistance;
import com.google.gson.Gson;
import net.runelite.client.util.Filepath;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.IOException;

import static org.junit.Assert.assertEquals;

/** An older snapshot never overwrites a newer one that was already written. */
public class LocalTradeTrackerWriteOrderTest {

    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void anOlderSnapshotIsSkippedAfterANewerOneWasWritten() throws IOException {
        Gson gson = new Gson();
        Filepath dir = Filepath.Unchecked.getRooted(folder.getRoot().toPath());
        Persistance persistance = new Persistance(gson, dir);
        LocalTradeTracker tracker = new LocalTradeTracker(persistance, gson, new DoesNothingExecutorService());
        Filepath file = dir.joinSegment("snapshot-test.json");

        tracker.writeIfNewest(file, 1L, 2, "newer");
        tracker.writeIfNewest(file, 1L, 1, "older");

        assertEquals("newer", Persistance.readString(file).trim());

        tracker.writeIfNewest(file, 1L, 3, "newest");
        assertEquals("newest", Persistance.readString(file).trim());
    }
}
