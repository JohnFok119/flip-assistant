package com.flipassistant.controller;

import com.flipassistant.model.Transaction;
import com.google.gson.Gson;
import com.google.gson.JsonSyntaxException;
import lombok.extern.slf4j.Slf4j;
import net.runelite.client.util.Filepath;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.NoSuchFileException;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;

@Slf4j
public class Persistance {
    private final Gson gson;
    private final Filepath directory;
    public static final String TRANSACTIONS_FILE_TEMPLATE = "acc_%d_transactions.jsonl";

    public Persistance(Gson gson, Filepath directory) throws IOException {
        this.gson = gson;
        this.directory = directory;
        directory.createDirectories();
    }

    public Filepath getDirectory() {
        return directory;
    }

    public static String readString(Filepath file) throws IOException {
        try (Reader reader = file.openReader()) {
            StringBuilder text = new StringBuilder();
            char[] buffer = new char[8192];
            int read;
            while ((read = reader.read(buffer)) != -1) {
                text.append(buffer, 0, read);
            }
            return text.toString();
        }
    }

    /** All transactions stored for the account, in the order they were written. Duplicate ids are dropped. */
    public List<Transaction> loadTransactions(long accountHash) {
        List<Transaction> transactions = loadTransactionsOrNull(accountHash);
        return transactions == null ? new ArrayList<>() : transactions;
    }

    /** Like {@link #loadTransactions}, but null when the file exists and could not be read (so the caller can retry later). */
    public List<Transaction> loadTransactionsOrNull(long accountHash) {
        List<Transaction> transactions = new ArrayList<>();
        Filepath file = transactionsFile(accountHash);
        if (!file.exists()) {
            log.info("no existing transactions file for this account");
            return transactions;
        }
        Set<UUID> added = new HashSet<>();
        try (BufferedReader reader = file.openBufferedReader()) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isEmpty()) {
                    continue;
                }
                try {
                    Transaction transaction = gson.fromJson(line, Transaction.class);
                    // there was previously a bug where the same transaction was being added many times to the list
                    // just clean things here to be safe
                    if (transaction != null && !added.contains(transaction.getId())) {
                        transactions.add(transaction);
                        added.add(transaction.getId());
                    }
                } catch (JsonSyntaxException e) {
                    log.warn("error deserializing a transaction line, file {}: {}", redact(file), redact(e));
                }
            }
        } catch (NoSuchFileException e) {
            log.info("no existing transactions file for this account");
            return new ArrayList<>();
        } catch (IOException e) {
            log.warn("error loading transactions file {}: {}", redact(file), redact(e));
            return null;
        } catch (JsonSyntaxException e) {
            log.warn("corrupted transactions file {}: {}", redact(file), redact(e));
            return new ArrayList<>();
        }
        log.info("loaded {} stored transactions", transactions.size());
        return transactions;
    }

    /** Adds one transaction line to the end of the account's file. */
    public void appendTransaction(Transaction transaction, long accountHash) {
        Filepath file = transactionsFile(accountHash);
        try (BufferedWriter w = file.openBufferedWriter(StandardOpenOption.CREATE, StandardOpenOption.APPEND)) {
            w.write(gson.toJson(transaction));
            w.newLine();
        } catch (IOException e) {
            log.warn("error appending transaction to file {}: {}", redact(file), redact(e));
        }
    }

    /** Replaces the account's whole file (used when transactions are deleted). */
    public void storeTransactions(List<Transaction> transactions, long accountHash) {
        Filepath file = transactionsFile(accountHash);
        // write a .tmp file then rename it over the real one, so a crash mid-write never leaves a truncated file
        Filepath tmpFile = file.getParent().joinSegment(file.getFileName() + ".tmp");
        try {
            try (BufferedWriter w = tmpFile.openBufferedWriter()) {
                for (Transaction transaction : transactions) {
                    w.write(gson.toJson(transaction));
                    w.newLine();
                }
            }
            tmpFile.moveTo(file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            log.warn("error storing transactions to file {}: {}", redact(file), redact(e));
        } finally {
            try {
                tmpFile.deleteIfExists();
            } catch (IOException e) {
                log.debug("could not remove temp file {}: {}", redact(tmpFile), redact(e));
            }
        }
    }

    /** Adds one text line to the end of a file in the plugin folder (created on first use). */
    public void appendLine(String fileName, String line) {
        Filepath file = directory.joinSegment(fileName);
        try (BufferedWriter w = file.openBufferedWriter(StandardOpenOption.CREATE, StandardOpenOption.APPEND)) {
            w.write(line);
            w.newLine();
        } catch (IOException e) {
            log.warn("error appending line to file {}: {}", redact(file), redact(e));
        }
    }

    /** All non-empty lines of a file in the plugin folder; empty when the file does not exist yet. */
    public List<String> readLines(String fileName) {
        List<String> lines = new ArrayList<>();
        Filepath file = directory.joinSegment(fileName);
        try (BufferedReader reader = file.openBufferedReader()) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (!line.isEmpty()) {
                    lines.add(line);
                }
            }
        } catch (NoSuchFileException e) {
            // nothing written yet
        } catch (IOException e) {
            log.warn("error reading file {}: {}", redact(file), redact(e));
        }
        return lines;
    }

    /**
     * Writes a new file under a sub folder of the plugin folder (the sub folder is created if needed).
     *
     * @return the written file's path as text, or null when writing failed
     */
    public String writeLinesInSubfolder(String subfolder, String fileName, List<String> lines) {
        Filepath folder = directory.joinSegment(subfolder);
        Filepath file = folder.joinSegment(fileName);
        try {
            folder.createDirectories();
            try (BufferedWriter w = file.openBufferedWriter()) {
                for (String line : lines) {
                    w.write(line);
                    w.newLine();
                }
            }
            return file.toString();
        } catch (IOException e) {
            log.warn("error writing file {}: {}", redact(file), redact(e));
            return null;
        }
    }

    /** Text for RuneLite's log, which players share: the account number and the display name code become #. */
    public static String redact(Object o) {
        return String.valueOf(o).replaceAll("[0-9a-f]{40}|-?\\d{12,}", "#");
    }

    private Filepath transactionsFile(long accountHash) {
        return directory.joinSegment(String.format(TRANSACTIONS_FILE_TEMPLATE, accountHash));
    }

    public static String hashDisplayName(String displayName) {
        if(displayName == null) {
            return "null";
        }
        // we hash the display name just to ensure that it's a valid file name
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-1");
            byte[] hashBytes = digest.digest(displayName.getBytes(StandardCharsets.UTF_8));
            StringBuilder hexString = new StringBuilder();
            for (byte b : hashBytes) {
                String hex = Integer.toHexString(0xff & b);
                if (hex.length() == 1) {
                    hexString.append('0');
                }
                hexString.append(hex);
            }
            return hexString.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException("SHA-256 algorithm not available", e);
        }
    }
}
