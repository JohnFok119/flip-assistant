package com.flipassistant.model;

import com.flipassistant.controller.Persistance;
import com.flipassistant.rs.AccountSuggestionPreferencesRS;
import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.google.inject.name.Named;
import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import net.runelite.client.util.Filepath;

import javax.inject.Inject;
import javax.inject.Singleton;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.*;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Singleton
@Slf4j
public class SuggestionPreferencesManager {

    private static final int DEFAULT_TIMEFRAME = 5;

    private final Filepath defaultProfilePath;
    public static final String PROFILE_SUFFIX = ".profile.json";

    // dependencies
    private final Persistance persistance;
    private final Gson gson;
    private final ScheduledExecutorService executorService;
    private final AccountSuggestionPreferencesRS osrsAccountPreferences;

    // state
    private ProfileSuggestionPreferences cachedPreferences = new ProfileSuggestionPreferences();
    // display name of the profile cachedPreferences was read from (null while it holds the defaults)
    private String cachedFrom;
    private Filepath selectedProfile;
    private List<Filepath> availableProfiles;
    private ScheduledFuture<?> reloadTask;

    @Getter
    @Setter
    private volatile boolean sellOnlyMode = false;

    @Inject
    public SuggestionPreferencesManager(Persistance persistance, Gson gson,
                                        @Named("flipAssistantExecutor") ScheduledExecutorService executorService,
                                        AccountSuggestionPreferencesRS osrsAccountPreferences) {
        this.persistance = persistance;
        this.gson = gson;
        this.executorService = executorService;
        this.osrsAccountPreferences = osrsAccountPreferences;
        this.defaultProfilePath = persistance.getDirectory().joinSegment("Default profile.profile.json");
        loadAvailableProfiles();
        selectedProfile = defaultProfilePath;
        loadCurrentProfile();
    }

    /** Starts the 5 s reload of the profile files. No-op if already running. */
    public synchronized void start() {
        if (reloadTask != null) {
            return;
        }
        reloadTask = executorService.scheduleAtFixedRate(() -> {
            // an uncaught exception would cancel the schedule for good, so one bad run must not escape
            try {
                this.loadAvailableProfiles();
                this.loadCurrentProfile();
            } catch (RuntimeException e) {
                log.warn("reloading the profiles failed", e);
            }
        }, 5L, 5L, TimeUnit.SECONDS);
    }

    /** Stops the reload started by start(). */
    public synchronized void stop() {
        if (reloadTask != null) {
            reloadTask.cancel(false);
            reloadTask = null;
        }
    }

    public synchronized List<String> getAvailableProfiles() {
        return availableProfiles.stream().map(this::toDisplayName).collect(Collectors.toList());
    }

    public synchronized boolean isF2pOnlyMode() {
        return osrsAccountPreferences.get().isF2pOnlyMode();
    }

    public synchronized boolean isBuyAndHold() {
        return osrsAccountPreferences.get().isBuyAndHold();
    }

    public synchronized void setBuyAndHold(boolean buyAndHold) {
        AccountSuggestionPreferences preferences = osrsAccountPreferences.get();
        preferences.setBuyAndHold(buyAndHold);
        osrsAccountPreferences.updateAndPersist(preferences);
    }

    public synchronized void setF2pOnlyMode(boolean f2pOnlyMode) {
        AccountSuggestionPreferences preferences = osrsAccountPreferences.get();
        preferences.setF2pOnlyMode(f2pOnlyMode);
        osrsAccountPreferences.updateAndPersist(preferences);
    }

    public synchronized void setTimeframe(int minutes) {
        AccountSuggestionPreferences preferences = osrsAccountPreferences.get();
        preferences.setTimeframe(minutes > 0 ? minutes : DEFAULT_TIMEFRAME);
        osrsAccountPreferences.updateAndPersist(preferences);
    }

    public synchronized int getTimeframe() {
        return osrsAccountPreferences.get().getTimeframe();
    }

    public synchronized void setRiskLevel(RiskLevel riskLevel) {
        AccountSuggestionPreferences preferences = osrsAccountPreferences.get();
        preferences.setRiskLevel(riskLevel == null ? RiskLevel.MEDIUM : riskLevel);
        osrsAccountPreferences.updateAndPersist(preferences);
    }

    public synchronized RiskLevel getRiskLevel() {
        return osrsAccountPreferences.get().getRiskLevel();
    }

    /** Whether coins in the bank count as capital for buys. On unless the player turned it off. */
    public synchronized boolean isUseBankCoins() {
        return osrsAccountPreferences.get().isUseBankCoins();
    }

    public synchronized void setUseBankCoins(boolean useBankCoins) {
        AccountSuggestionPreferences preferences = osrsAccountPreferences.get();
        preferences.setUseBankCoins(useBankCoins);
        osrsAccountPreferences.updateAndPersist(preferences);
    }

    public synchronized void setReservedSlots(Integer reservedSlots) {
        Integer clamped = reservedSlots == null ? null : Math.max(0, Math.min(8, reservedSlots));
        AccountSuggestionPreferences preferences = osrsAccountPreferences.get();
        preferences.setReservedSlots(clamped);
        osrsAccountPreferences.updateAndPersist(preferences);
    }

    public synchronized Integer getReservedSlots() {
        return osrsAccountPreferences.get().getReservedSlots();
    }

    public synchronized int getEffectiveReservedSlots() {
        Integer reservedSlots = getReservedSlots();
        if (reservedSlots != null) {
            return reservedSlots;
        }
        return 0;
    }

    public synchronized void setMinPredictedProfit(Long minPredictedProfit) {
        AccountSuggestionPreferences preferences = osrsAccountPreferences.get();
        preferences.setMinPredictedProfit(minPredictedProfit);
        osrsAccountPreferences.updateAndPersist(preferences);
    }

    public synchronized Long getMinPredictedProfit() {
        return osrsAccountPreferences.get().getMinPredictedProfit();
    }

    /** Percent, 0 or more (0 = off); null or negative clears to off. Missing in an old save = the 1.5 default. */
    public synchronized void setMinMarginPercent(Double percent) {
        AccountSuggestionPreferences preferences = osrsAccountPreferences.get();
        preferences.setMinMarginPercent(percent == null || percent.isNaN() || percent < 0 ? 0.0 : percent);
        osrsAccountPreferences.updateAndPersist(preferences);
    }

    public synchronized double getMinMarginPercent() {
        Double v = osrsAccountPreferences.get().getMinMarginPercent();
        return v == null ? 1.5 : v;
    }

    /** Sets one engine guard's mode; null means the guard's default. */
    public synchronized void setGuardMode(com.flipassistant.engine.GuardModes.Guard guard,
                                          com.flipassistant.engine.GuardMode mode) {
        AccountSuggestionPreferences preferences = osrsAccountPreferences.get();
        java.util.Map<String, String> m = preferences.getGuardModes() == null
                ? new java.util.HashMap<>() : new java.util.HashMap<>(preferences.getGuardModes());
        if (mode == null) {
            m.remove(guard.name()); // back to the guard's default, which may change in a later version
        } else {
            m.put(guard.name(), mode.name());
        }
        preferences.setGuardModes(m);
        osrsAccountPreferences.updateAndPersist(preferences);
    }

    /** All guard modes; a missing or unknown stored value is the guard's default. */
    public synchronized com.flipassistant.engine.GuardModes getGuardModes() {
        return guardModesFrom(osrsAccountPreferences.get().getGuardModes());
    }

    static com.flipassistant.engine.GuardModes guardModesFrom(java.util.Map<String, String> stored) {
        java.util.Map<com.flipassistant.engine.GuardModes.Guard, com.flipassistant.engine.GuardMode> out =
                new java.util.EnumMap<>(com.flipassistant.engine.GuardModes.Guard.class);
        for (com.flipassistant.engine.GuardModes.Guard g : com.flipassistant.engine.GuardModes.Guard.values()) {
            com.flipassistant.engine.GuardMode mode = g.defaultMode;
            String v = stored == null ? null : stored.get(g.name());
            if (v != null) {
                try {
                    mode = com.flipassistant.engine.GuardMode.valueOf(v.trim().toUpperCase(java.util.Locale.ROOT));
                } catch (IllegalArgumentException e) {
                    mode = g.defaultMode;
                }
            }
            out.put(g, mode);
        }
        return new com.flipassistant.engine.GuardModes(out);
    }

    /** Percent in (0, 100]; anything else clears the override (null = Medium's value; Custom risk only). */
    public synchronized void setMaxSharePercent(Double percent) {
        AccountSuggestionPreferences preferences = osrsAccountPreferences.get();
        preferences.setMaxSharePercent(validPercent(percent));
        osrsAccountPreferences.updateAndPersist(preferences);
    }

    public synchronized Double getMaxSharePercent() {
        return osrsAccountPreferences.get().getMaxSharePercent();
    }

    /** Percent in (0, 100]; anything else clears the override (null = Medium's value; Custom risk only). */
    public synchronized void setStopLossPercent(Double percent) {
        AccountSuggestionPreferences preferences = osrsAccountPreferences.get();
        preferences.setStopLossPercent(validPercent(percent));
        osrsAccountPreferences.updateAndPersist(preferences);
    }

    public synchronized Double getStopLossPercent() {
        return osrsAccountPreferences.get().getStopLossPercent();
    }

    /** Units per hour, 0 or more; negative clears the override (null = Medium's value; Custom risk only). */
    public synchronized void setMinHourlyVolume(Long units) {
        AccountSuggestionPreferences preferences = osrsAccountPreferences.get();
        preferences.setMinHourlyVolume(units == null || units < 0 ? null : units);
        osrsAccountPreferences.updateAndPersist(preferences);
    }

    public synchronized Long getMinHourlyVolume() {
        return osrsAccountPreferences.get().getMinHourlyVolume();
    }

    private static Double validPercent(Double percent) {
        if (percent == null || percent.isNaN() || percent <= 0 || percent > 100) {
            return null;
        }
        return percent;
    }

    public synchronized void setBlockedItems(Set<Integer> blockedItems) {
        List<Integer> toUnblock = cachedPreferences.blockedItemIds.stream().filter(i -> !blockedItems.contains(i)).collect(Collectors.toList());
        List<Integer> toBlock = blockedItems.stream().filter(i -> !cachedPreferences.blockedItemIds.contains(i)).collect(Collectors.toList());
        Consumer<ProfileSuggestionPreferences> update = (s) -> {
            s.blockedItemIds.removeIf(toUnblock::contains);
            toBlock.forEach(i -> {
                if(!s.blockedItemIds.contains(i)) {
                    s.blockedItemIds.add(i);
                }
            });
        };
        log.debug("blocking {}, unblocking {}", toBlock, toUnblock);
        update.accept(cachedPreferences);
        executorService.submit(() -> updateProfile(selectedProfile, update));
    }

    public synchronized void blockItem(int itemId) {
        Consumer<ProfileSuggestionPreferences> update = (s) -> {
            if(!s.blockedItemIds.contains(itemId)) {
                s.blockedItemIds.add(itemId);
            }
        };
        update.accept(cachedPreferences);
        executorService.submit(() -> updateProfile(selectedProfile, update));
        log.debug("blocked item {}", itemId);
    }

    public synchronized List<Integer> blockedItems() {
        return cachedPreferences.getBlockedItemIds();
    }

    public synchronized boolean isDefaultProfileSelected() {
        return defaultProfilePath.equals(selectedProfile);
    }

    public synchronized String getCurrentProfile() {
        return toDisplayName(selectedProfile);
    }

    public synchronized void setCurrentProfile(String name) {
        selectedProfile = fromDisplayName(name);
        loadCurrentProfile();
    }

    public synchronized void addProfile(String name) throws IOException {
        Filepath p;
        try {
            p = fromDisplayName(name);
        } catch (IllegalArgumentException e) {
            throw new IOException("Invalid profile name: " + name, e);
        }
        createProfileFile(p);
        availableProfiles.add(p);
        selectedProfile = p;
        loadCurrentProfile();
    }

    private synchronized void updateProfile(Filepath profile, Consumer<ProfileSuggestionPreferences> changes) {
        Filepath lockFile = profile.getParent().joinSegment(profile.getFileName() + ".lock");
        Filepath tmpFile = profile.getParent().joinSegment(profile.getFileName() + ".tmp");
        try {
            ProfileSuggestionPreferences preferences;
            preferences = null;
            if (profile.exists()) {
                try {
                    preferences = gson.fromJson(Persistance.readString(profile), ProfileSuggestionPreferences.class);
                } catch (JsonParseException e) {
                    log.warn("profile {} is not valid json, starting from a fresh one", profile, e);
                }
            }
            if (preferences == null && profile.exists() && toDisplayName(profile).equals(cachedFrom)) {
                // empty or unparseable file: build on the last good copy read from it rather than the defaults
                preferences = gson.fromJson(gson.toJson(cachedPreferences), ProfileSuggestionPreferences.class);
            }
            if (preferences == null) {
                // missing file, or nothing good was ever read from it
                preferences = new ProfileSuggestionPreferences();
            }
            changes.accept(preferences);
            String toWrite = gson.toJson(preferences);
            // acquire <file>.lock
            try (FileChannel lockChannel = lockFile.openFileChannel(StandardOpenOption.CREATE, StandardOpenOption.WRITE); FileLock l = lockChannel.lock()) {
                // write as .tmp file then re-name
                tmpFile.write(toWrite);
                tmpFile.moveTo(profile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } finally {
                lockFile.deleteIfExists();
                tmpFile.deleteIfExists();
            }
        } catch (IOException e) {
            log.warn("error saving preferences json file {}", profile, e);
        }
    }

    private synchronized void loadCurrentProfile() {
        try {
            ProfileSuggestionPreferences loaded = null;
            if (selectedProfile.exists()) {
                try {
                    loaded = gson.fromJson(Persistance.readString(selectedProfile), ProfileSuggestionPreferences.class);
                } catch (JsonParseException e) {
                    log.warn("profile {} is not valid json, using the defaults", selectedProfile, e);
                }
            }
            String name = toDisplayName(selectedProfile);
            if (loaded != null) {
                cachedPreferences = loaded;
                cachedFrom = name;
            } else if (selectedProfile.exists() && name.equals(cachedFrom)) {
                // empty or unparseable right now (maybe caught mid-write by another program): keep the last good copy
                log.debug("keeping the last good copy of profile {}", name);
            } else {
                // missing file, or nothing good was ever read from it: the defaults
                cachedPreferences = new ProfileSuggestionPreferences();
                cachedFrom = null;
            }
        } catch (IOException e) {
            log.error("reading profile {}", selectedProfile, e);
        }
    }

    private synchronized void loadAvailableProfiles() {
        try (Stream<Filepath> paths = persistance.getDirectory().walk(1)) {
            availableProfiles = paths
                    .filter(p -> p.isFile() && p.getFileName().endsWith(PROFILE_SUFFIX))
                    .collect(Collectors.toList());
        } catch (IOException e) {
            availableProfiles = new ArrayList<>();
            log.error("loading available profiles", e);
        }
        if (!availableProfiles.contains(defaultProfilePath)) {
            availableProfiles.add(0, defaultProfilePath);
        }
    }

    private String toDisplayName(Filepath p ) {
        return p == null ? null : p.getFileName().replaceAll("\\.profile\\.json$", "");
    }

    private Filepath fromDisplayName(String name) {
        return persistance.getDirectory().joinSegment(name + PROFILE_SUFFIX);
    }

    public synchronized void deleteSelectedProfile() throws IOException {
        Filepath lockFile = selectedProfile.getParent().joinSegment(selectedProfile.getFileName() + ".lock");
        try (FileChannel lockChannel = lockFile.openFileChannel(StandardOpenOption.CREATE, StandardOpenOption.WRITE); FileLock l = lockChannel.lock()) {
            selectedProfile.delete();
        } finally {
            lockFile.deleteIfExists();
        }
        selectedProfile = defaultProfilePath;
        loadCurrentProfile();
        loadAvailableProfiles();
    }

    private void createProfileFile(Filepath profile) throws IOException {
        Filepath lockFile = profile.getParent().joinSegment(profile.getFileName() + ".lock");
        Filepath tmpFile = profile.getParent().joinSegment(profile.getFileName() + ".tmp");
        String toWrite = "{}";
        // acquire <file>.lock
        try (FileChannel lockChannel = lockFile.openFileChannel(StandardOpenOption.CREATE, StandardOpenOption.WRITE); FileLock l = lockChannel.lock()) {
            // write as .tmp file then re-name
            tmpFile.write(toWrite);
            tmpFile.moveTo(profile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            lockFile.deleteIfExists();
        }
    }

}
