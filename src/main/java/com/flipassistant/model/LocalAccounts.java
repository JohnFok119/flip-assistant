package com.flipassistant.model;

import com.flipassistant.controller.Persistance;
import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import lombok.extern.slf4j.Slf4j;
import net.runelite.client.util.Filepath;

import javax.inject.Inject;
import javax.inject.Singleton;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.NoSuchFileException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The player's own accounts, known locally. An account is identified by its RuneLite account hash; the display
 * name is kept next to it so tables can show a name. Flips and the dialog dropdowns work with a small whole-number
 * account id, so each hash is given one the first time it is seen (the next free number, starting at 1) and keeps
 * it. Saved as one JSON file in the plugin folder through the same {@link Filepath} mechanism {@code OfferManager}
 * uses.
 */
@Slf4j
@Singleton
public class LocalAccounts {

    static final String FILE_NAME = "accounts.json";

    /** One account. Public fields so Gson can read and write it. */
    public static final class Entry {
        public long accountHash;
        public int accountId;
        public String displayName;
    }

    /** The JSON file content. */
    static final class FileContent {
        List<Entry> accounts = new ArrayList<>();
    }

    private final Gson gson;
    private final Filepath file;
    private final Map<Long, Entry> byHash = new LinkedHashMap<>();
    private final Map<Integer, Entry> byId = new HashMap<>();

    @Inject
    public LocalAccounts(Persistance persistance, Gson gson) {
        this.gson = gson;
        this.file = persistance.getDirectory().joinSegment(FILE_NAME);
        load();
    }

    /**
     * Makes sure the account is known and that its display name is current.
     *
     * @return the account's whole-number id
     */
    public synchronized int register(long accountHash, String displayName) {
        Entry entry = byHash.get(accountHash);
        boolean changed = false;
        if (entry == null) {
            entry = new Entry();
            entry.accountHash = accountHash;
            entry.accountId = nextAccountId();
            entry.displayName = displayName;
            byHash.put(accountHash, entry);
            byId.put(entry.accountId, entry);
            changed = true;
        } else if (displayName != null && !displayName.equals(entry.displayName)) {
            entry.displayName = displayName;
            changed = true;
        }
        if (changed) {
            save();
        }
        return entry.accountId;
    }

    public synchronized Integer getAccountId(long accountHash) {
        Entry entry = byHash.get(accountHash);
        return entry == null ? null : entry.accountId;
    }

    public synchronized Long getAccountHash(int accountId) {
        Entry entry = byId.get(accountId);
        return entry == null ? null : entry.accountHash;
    }

    public synchronized String getDisplayName(int accountId) {
        Entry entry = byId.get(accountId);
        return entry == null ? null : entry.displayName;
    }

    public synchronized List<Long> accountHashes() {
        return new ArrayList<>(byHash.keySet());
    }

    /** Copy of the account id to display name map (accounts without a name are left out). */
    public synchronized Map<Integer, String> accountIdToDisplayName() {
        Map<Integer, String> out = new HashMap<>();
        for (Entry e : byHash.values()) {
            if (e.displayName != null) {
                out.put(e.accountId, e.displayName);
            }
        }
        return out;
    }

    /** Copy of the display name to account id map. */
    public synchronized Map<String, Integer> displayNameToAccountId() {
        Map<String, Integer> out = new HashMap<>();
        for (Entry e : byHash.values()) {
            if (e.displayName != null) {
                out.put(e.displayName, e.accountId);
            }
        }
        return out;
    }

    private int nextAccountId() {
        int max = 0;
        for (Integer id : byId.keySet()) {
            max = Math.max(max, id);
        }
        return max + 1;
    }

    private void load() {
        FileContent content = null;
        try (BufferedReader reader = file.openBufferedReader()) {
            content = gson.fromJson(reader, FileContent.class);
        } catch (NoSuchFileException ignored) {
            // first run
        } catch (JsonParseException | IOException e) {
            log.warn("error loading local accounts file {}", file, e);
        }
        if (content == null || content.accounts == null) {
            return;
        }
        for (Entry e : content.accounts) {
            if (e == null || byId.containsKey(e.accountId) || byHash.containsKey(e.accountHash)) {
                continue;
            }
            byHash.put(e.accountHash, e);
            byId.put(e.accountId, e);
        }
    }

    private void save() {
        FileContent content = new FileContent();
        content.accounts = new ArrayList<>(byHash.values());
        try (BufferedWriter writer = file.openBufferedWriter()) {
            writer.write(gson.toJson(content));
            writer.newLine();
        } catch (IOException e) {
            log.warn("error saving local accounts file {}", file, e);
        }
    }
}
