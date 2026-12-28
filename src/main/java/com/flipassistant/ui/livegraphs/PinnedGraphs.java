package com.flipassistant.ui.livegraphs;

import com.flipassistant.controller.Persistance;
import com.google.gson.Gson;
import com.google.gson.JsonSyntaxException;
import lombok.extern.slf4j.Slf4j;
import net.runelite.client.util.Filepath;

import java.io.IOException;
import java.io.Writer;
import java.util.*;

/**
 * The items the player pinned to the Live graphs window, newest pin first, remembered per account.
 *
 * <p>The list lives in memory and is thread safe. {@link #switchAccount} and {@link #save} read and write the
 * {@link Store}, which for the live plugin is a file, so call those two off the Swing and client threads.
 */
@Slf4j
public final class PinnedGraphs {

    /** Where the pins of an account are kept. Tests use an in-memory one. */
    public interface Store {
        /** The account's pinned item ids, newest first; empty when nothing was saved. */
        List<Integer> load(long accountHash);

        void save(long accountHash, List<Integer> itemIds);

        /** The account's look settings as text (see {@link LiveGraphSettings}); null when nothing was saved. */
        default String loadSettings(long accountHash) {
            return null;
        }

        default void saveSettings(long accountHash, String text) {
        }
    }

    public static final String FILE_TEMPLATE = "acc_%d_pinned_graphs.json";
    public static final String SETTINGS_FILE_TEMPLATE = "acc_%d_live_graph_settings.json";
    private final Store store;
    private final Gson gson;
    private final List<Integer> items = new ArrayList<>();
    private LiveGraphSettings settings = new LiveGraphSettings();
    private Long accountHash;

    public PinnedGraphs(Store store, Gson gson) {
        this.store = store;
        this.gson = gson;
    }

    /** Makes this account's pins the current list (loads them from the store). A null account clears the list. */
    public synchronized void switchAccount(Long account) {
        accountHash = account;
        items.clear();
        settings = new LiveGraphSettings();
        if (account != null && com.flipassistant.local.LocalTradeTracker.isUsableAccount(account)) {
            for (Integer id : store.load(account)) {
                if (id != null && id > 0 && !items.contains(id)) {
                    items.add(id);
                }
            }
            settings = LiveGraphSettings.decode(gson, store.loadSettings(account));
        }
    }

    /** The account's look settings; the window changes this object (Swing thread) and then calls {@link #save}. */
    public synchronized LiveGraphSettings settings() {
        return settings;
    }

    public synchronized Long getAccountHash() {
        return accountHash;
    }

    /** Pins an item at the front. An item that is already pinned moves to the front. */
    public synchronized void add(int itemId) {
        if (itemId <= 0) {
            return;
        }
        items.remove(Integer.valueOf(itemId));
        items.add(0, itemId);
    }

    public synchronized void remove(int itemId) {
        items.remove(Integer.valueOf(itemId));
    }

    public synchronized boolean contains(int itemId) {
        return items.contains(itemId);
    }

    /** A copy of the pinned item ids, newest first. */
    public synchronized List<Integer> items() {
        return new ArrayList<>(items);
    }

    /** Writes the current list for the current account. Does nothing without an account. */
    public synchronized void save() {
        if (accountHash != null && com.flipassistant.local.LocalTradeTracker.isUsableAccount(accountHash)) {
            store.save(accountHash, new ArrayList<>(items));
            store.saveSettings(accountHash, settings.encode(gson));
        }
    }

    // ---------------------------------------------------------------- the live store: one JSON file per account

    /** What the file holds: {"itemIds":[...]}. */
    private static final class FileContent {
        List<Integer> itemIds = new ArrayList<>();
    }

    static String encode(Gson gson, List<Integer> itemIds) {
        FileContent content = new FileContent();
        content.itemIds = new ArrayList<>(itemIds);
        return gson.toJson(content);
    }

    /** The ids in a file's text; empty for text that is empty or damaged. */
    static List<Integer> decode(Gson gson, String text) {
        if (text == null || text.trim().isEmpty()) {
            return Collections.emptyList();
        }
        try {
            FileContent content = gson.fromJson(text, FileContent.class);
            return content == null || content.itemIds == null ? Collections.<Integer>emptyList() : content.itemIds;
        } catch (JsonSyntaxException e) {
            log.warn("the pinned graphs file is damaged, starting with no pins", e);
            return Collections.emptyList();
        }
    }

    /** The store for the plugin: {@code acc_<hash>_pinned_graphs.json} in the plugin folder, through RuneLite's Filepath. */
    public static Store fileStore(Persistance persistance, Gson gson) {
        return new Store() {
            private Filepath file(long accountHash) {
                return persistance.getDirectory().joinSegment(String.format(FILE_TEMPLATE, accountHash));
            }

            @Override
            public List<Integer> load(long accountHash) {
                Filepath file = file(accountHash);
                try {
                    if (!file.exists()) {
                        return Collections.emptyList();
                    }
                    return decode(gson, Persistance.readString(file));
                } catch (IOException | RuntimeException e) {
                    log.warn("could not read the pinned graphs file {}: {}", Persistance.redact(file), Persistance.redact(e));
                    return Collections.emptyList();
                }
            }

            private Filepath settingsFile(long accountHash) {
                return persistance.getDirectory().joinSegment(String.format(SETTINGS_FILE_TEMPLATE, accountHash));
            }

            @Override
            public String loadSettings(long accountHash) {
                Filepath file = settingsFile(accountHash);
                try {
                    return file.exists() ? Persistance.readString(file) : null;
                } catch (IOException | RuntimeException e) {
                    log.warn("could not read the live graph settings file {}: {}", Persistance.redact(file), Persistance.redact(e));
                    return null;
                }
            }

            @Override
            public void saveSettings(long accountHash, String text) {
                Filepath file = settingsFile(accountHash);
                try (Writer writer = file.openBufferedWriter()) {
                    writer.write(text);
                } catch (IOException | RuntimeException e) {
                    log.warn("could not save the live graph settings file {}: {}", Persistance.redact(file), Persistance.redact(e));
                }
            }

            @Override
            public void save(long accountHash, List<Integer> itemIds) {
                Filepath file = file(accountHash);
                try (Writer writer = file.openBufferedWriter()) {
                    writer.write(encode(gson, itemIds));
                } catch (IOException | RuntimeException e) {
                    log.warn("could not save the pinned graphs file {}: {}", Persistance.redact(file), Persistance.redact(e));
                }
            }
        };
    }
}
