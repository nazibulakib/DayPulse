package com.daypulse.io;

import com.daypulse.exception.VaultException;
import com.google.gson.reflect.TypeToken;

import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import com.daypulse.model.Station;

/**
 * Manages persisted favorite stations, the 6 quick-tune preset slots (populated from favorites),
 * and the most recent 20 tuned stations inside {@code ~/.daypulse/}.
 */
public class StationVaultStore {

    private static final Logger LOG = Logger.getLogger(StationVaultStore.class.getName());
    public static final int MAX_PRESETS = 6;
    public static final int MAX_HISTORY = 20;

    private final Vault vault;
    private final Path favoritesFile;
    private final Path presetsFile;
    private final Path historyFile;

    private List<Station> cachedFavorites;
    private Set<String> cachedFavoriteKeys;
    private List<Station> cachedPresets;
    private List<Station> cachedHistory;

    public StationVaultStore(Vault vault) {
        this.vault = vault;
        this.favoritesFile = vault.getRoot().resolve("radio-favorites.json");
        this.presetsFile = vault.getRoot().resolve("radio-presets.json");
        this.historyFile = vault.getRoot().resolve("radio-history.json");
    }

    public synchronized List<Station> getFavorites() {
        if (cachedFavorites == null) {
            cachedFavorites = readList(favoritesFile);
            cachedFavoriteKeys = null;
        }
        return cachedFavorites;
    }

    public synchronized boolean isFavorite(Station station) {
        if (station == null) {
            return false;
        }
        if (cachedFavoriteKeys == null) {
            List<Station> favs = getFavorites();
            Set<String> keys = new HashSet<>(Math.max(16, favs.size() * 2));
            for (Station s : favs) {
                keys.add(identityKey(s));
            }
            cachedFavoriteKeys = keys;
        }
        return cachedFavoriteKeys.contains(identityKey(station));
    }

    public synchronized boolean toggleFavorite(Station station) throws VaultException {
        if (station == null) {
            return false;
        }
        List<Station> favs = new ArrayList<>(getFavorites());
        String key = identityKey(station);
        int existingIdx = indexOfKey(favs, key);
        boolean added;
        if (existingIdx >= 0) {
            favs.remove(existingIdx);
            added = false;
        } else {
            favs.add(0, station);
            added = true;
        }
        writeList(favoritesFile, favs);
        cachedFavorites = List.copyOf(favs);
        cachedFavoriteKeys = null;
        syncPresetsFromFavorites(favs);
        return added;
    }

    public synchronized int importFavorites(List<Station> imported) throws VaultException {
        if (imported == null || imported.isEmpty()) {
            return 0;
        }
        List<Station> favs = new ArrayList<>(getFavorites());
        int added = 0;
        for (Station s : imported) {
            if (s == null || s.effectiveStreamUrl().isBlank()) {
                continue;
            }
            if (indexOfKey(favs, identityKey(s)) < 0) {
                favs.add(s);
                added++;
            }
        }
        writeList(favoritesFile, favs);
        cachedFavorites = List.copyOf(favs);
        cachedFavoriteKeys = null;
        syncPresetsFromFavorites(favs);
        return added;
    }

    /**
     * Returns up to 6 quick-tune preset slots. Missing slots fall back dynamically from favorites order.
     */
    public synchronized List<Station> getPresets() {
        if (cachedPresets == null) {
            cachedPresets = readList(presetsFile);
        }
        List<Station> stored = cachedPresets;
        List<Station> favs = getFavorites();
        List<Station> merged = new ArrayList<>(MAX_PRESETS);

        for (Station s : stored) {
            if (s != null && merged.size() < MAX_PRESETS && indexOfKey(merged, identityKey(s)) < 0) {
                merged.add(s);
            }
        }
        for (Station f : favs) {
            if (merged.size() >= MAX_PRESETS) {
                break;
            }
            if (f != null && indexOfKey(merged, identityKey(f)) < 0) {
                merged.add(f);
            }
        }
        return List.copyOf(merged);
    }

    public synchronized Station getPresetSlot(int oneBasedSlot) {
        if (oneBasedSlot < 1 || oneBasedSlot > MAX_PRESETS) {
            return null;
        }
        List<Station> presets = getPresets();
        int idx = oneBasedSlot - 1;
        if (idx < presets.size()) {
            return presets.get(idx);
        }
        return null;
    }

    public synchronized List<Station> getHistory() {
        if (cachedHistory == null) {
            cachedHistory = readList(historyFile);
        }
        return cachedHistory;
    }

    /**
     * Prepends a newly tuned station to listening history (deduplicated, capped at 20 entries).
     */
    public synchronized void recordHistory(Station station) {
        if (station == null || station.effectiveStreamUrl().isBlank()) {
            return;
        }
        List<Station> history = new ArrayList<>(getHistory());
        String key = identityKey(station);
        for (int i = history.size() - 1; i >= 0; i--) {
            if (identityKey(history.get(i)).equals(key)) {
                history.remove(i);
            }
        }
        history.add(0, station);
        if (history.size() > MAX_HISTORY) {
            history = new ArrayList<>(history.subList(0, MAX_HISTORY));
        }
        cachedHistory = List.copyOf(history);
        try {
            writeList(historyFile, cachedHistory);
        } catch (VaultException ex) {
            LOG.log(Level.FINE, "Could not update radio history", ex);
        }
    }

    public synchronized void clearHistory() throws VaultException {
        cachedHistory = List.of();
        writeList(historyFile, List.of());
    }

    private void syncPresetsFromFavorites(List<Station> favs) throws VaultException {
        List<Station> capped;
        if (favs.size() > MAX_PRESETS) {
            capped = List.copyOf(favs.subList(0, MAX_PRESETS));
        } else {
            capped = List.copyOf(favs);
        }
        cachedPresets = capped;
        writeList(presetsFile, capped);
    }

    private List<Station> readList(Path file) {
        if (!Files.exists(file)) {
            return List.of();
        }
        Type listType = TypeToken.getParameterized(List.class, Station.class).getType();
        try {
            List<Station> list = vault.getJsonStore().read(file, listType);
            if (list == null) {
                return List.of();
            }
            List<Station> valid = new ArrayList<>();
            for (int i = 0; i < list.size(); i++) {
                Station s = list.get(i);
                if (s != null && !s.effectiveStreamUrl().isBlank()) {
                    valid.add(s);
                }
            }
            return List.copyOf(valid);
        } catch (VaultException ex) {
            LOG.warning("Quarantining corrupt station list " + file.getFileName() + ": " + ex.getMessage());
            AtomicFiles.quarantine(file, vault.getQuarantineDir(), vault.getClock());
            return List.of();
        }
    }

    private void writeList(Path file, List<Station> stations) throws VaultException {
        List<Station> toWrite = stations;
        if (toWrite == null) {
            toWrite = List.of();
        }
        vault.getJsonStore().write(file, toWrite);
    }

    private static String identityKey(Station s) {
        if (!s.uuid().isBlank()) {
            return "uuid:" + s.uuid();
        }
        return "url:" + s.canonicalStreamKey();
    }

    private static int indexOfKey(List<Station> list, String key) {
        for (int i = 0; i < list.size(); i++) {
            if (identityKey(list.get(i)).equals(key)) {
                return i;
            }
        }
        return -1;
    }
}
