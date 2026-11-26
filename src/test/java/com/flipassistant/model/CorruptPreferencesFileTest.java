package com.flipassistant.model;

import com.flipassistant.controller.DoesNothingExecutorService;
import com.flipassistant.controller.Persistance;
import com.flipassistant.rs.AccountSuggestionPreferencesRS;
import com.flipassistant.rs.OsrsLoginRS;
import com.google.gson.Gson;
import net.runelite.client.util.Filepath;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/** A corrupt or empty profile / account prefs file falls back to the defaults instead of throwing or leaving null. */
public class CorruptPreferencesFileTest {

    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    private final Gson gson = new Gson();
    private Filepath dir;
    private ScheduledExecutorService executor;

    @Before
    public void setUp() {
        dir = Filepath.Unchecked.getRooted(folder.getRoot().toPath());
        executor = Executors.newSingleThreadScheduledExecutor();
    }

    @After
    public void tearDown() {
        executor.shutdownNow();
    }

    private SuggestionPreferencesManager managerWithDefaultProfile(String content) throws Exception {
        dir.joinSegment("Default profile.profile.json").write(content);
        Persistance persistance = new Persistance(gson, dir);
        AccountSuggestionPreferencesRS accountPrefs =
                new AccountSuggestionPreferencesRS(persistance, gson, new DoesNothingExecutorService(), new OsrsLoginRS());
        return new SuggestionPreferencesManager(persistance, gson, new DoesNothingExecutorService(), accountPrefs);
    }

    @Test
    public void corruptProfileFileFallsBackToDefaults() throws Exception {
        SuggestionPreferencesManager manager = managerWithDefaultProfile("{ this is not json");
        assertTrue(manager.blockedItems().isEmpty());
    }

    @Test
    public void emptyProfileFileFallsBackToDefaults() throws Exception {
        SuggestionPreferencesManager manager = managerWithDefaultProfile("");
        assertTrue(manager.blockedItems().isEmpty());
    }

    @Test
    public void corruptAndEmptyAccountPrefsFallBackToDefaults() throws Exception {
        Persistance persistance = new Persistance(gson, dir);
        OsrsLoginRS login = new OsrsLoginRS();
        OsrsLoginState state = new OsrsLoginState();
        state.accountHash = 99L;
        login.set(state);
        int defaultTimeframe = new AccountSuggestionPreferences().getTimeframe();
        for (String content : new String[]{"{ not json", ""}) {
            dir.joinSegment("acc_99_prefs.json").write(content);
            AccountSuggestionPreferencesRS rs = new AccountSuggestionPreferencesRS(persistance, gson, executor, login);
            executor.submit(() -> { }).get(10, TimeUnit.SECONDS); // the load was queued first, so it has run
            assertEquals(defaultTimeframe, rs.get().getTimeframe());
        }
    }
}
