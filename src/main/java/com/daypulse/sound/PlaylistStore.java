package com.daypulse.sound;

import com.daypulse.data.AtomicFiles;
import com.daypulse.data.Vault;
import com.daypulse.util.VaultException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Logger;
import java.util.stream.Stream;

/**
 * Local storage manager for named playlists ({@code ~/.daypulse/playlists/*.json})
 * and favorite tracks ({@code ~/.daypulse/favorites.json}).
 */
public class PlaylistStore {

    public record FavoritesPayload(List<PlayerStateStore.TrackEntry> entries) {
        public static FavoritesPayload empty() {
            return new FavoritesPayload(List.of());
        }
    }

    private static final Logger LOG = Logger.getLogger(PlaylistStore.class.getName());

    private final Vault vault;
    private final Path playlistsDir;
    private final Path favoritesFile;
    private final Clock clock;

    public PlaylistStore(Vault vault) {
        this.vault = vault;
        this.playlistsDir = vault.getPlaylistsDir();
        this.favoritesFile = vault.getRoot().resolve("favorites.json");
        this.clock = vault.getClock();
    }

    public List<Playlist> listPlaylists() {
        if (!Files.isDirectory(playlistsDir)) {
            return List.of();
        }
        List<Playlist> result = new ArrayList<>();
        try (Stream<Path> walk = Files.list(playlistsDir)) {
            for (Path file : walk.filter(p -> Files.isRegularFile(p) && p.getFileName().toString().endsWith(".json")).toList()) {
                try {
                    Playlist loaded = vault.getJsonStore().read(file, Playlist.class);
                    if (loaded.id() != null && !loaded.id().isBlank()) {
                        result.add(loaded);
                    }
                } catch (VaultException ex) {
                    LOG.warning("Quarantining unreadable playlist " + file.getFileName() + ": " + ex.getMessage());
                    AtomicFiles.quarantine(file, vault.getQuarantineDir(), clock);
                }
            }
        } catch (IOException ex) {
            LOG.warning("Failed listing playlists: " + ex.getMessage());
        }
        result.sort(Comparator.comparingLong(Playlist::updatedEpochMillis).reversed());
        return List.copyOf(result);
    }

    public Optional<Playlist> findPlaylist(String id) {
        if (id == null || id.isBlank()) {
            return Optional.empty();
        }
        Path file = playlistFile(id);
        if (!Files.exists(file)) {
            return Optional.empty();
        }
        return Optional.ofNullable(vault.readOrDefault(file, Playlist.class, null));
    }

    public Playlist createPlaylist(String name) throws VaultException {
        return createPlaylistWithTracks(name, List.of());
    }

    public Playlist createPlaylistWithTracks(String name, List<Track> tracks) throws VaultException {
        String cleanName = (name == null || name.isBlank()) ? "Untitled Mix" : name.trim();
        String id = UUID.randomUUID().toString().substring(0, 8);
        List<PlayerStateStore.TrackEntry> entries = new ArrayList<>();
        if (tracks != null) {
            for (Track t : tracks) {
                if (t != null) {
                    entries.add(PlayerStateStore.TrackEntry.fromTrack(t));
                }
            }
        }
        Playlist playlist = new Playlist(id, cleanName, clock.instant().toEpochMilli(), List.copyOf(entries));
        savePlaylist(playlist);
        return playlist;
    }

    public Playlist renamePlaylist(String id, String newName) throws VaultException {
        Playlist existing = findPlaylist(id)
                .orElseThrow(() -> new VaultException("Playlist not found: " + id));
        String cleanName = (newName == null || newName.isBlank()) ? existing.name() : newName.trim();
        Playlist updated = existing.withName(cleanName, clock.instant().toEpochMilli());
        savePlaylist(updated);
        return updated;
    }

    public void deletePlaylist(String id) throws VaultException {
        if (id == null || id.isBlank()) {
            return;
        }
        try {
            Files.deleteIfExists(playlistFile(id));
        } catch (IOException ex) {
            throw new VaultException("Could not delete playlist: " + ex.getMessage(), ex);
        }
    }

    public Playlist addTrack(String playlistId, Track track) throws VaultException {
        Playlist existing = findPlaylist(playlistId)
                .orElseThrow(() -> new VaultException("Playlist not found: " + playlistId));
        if (track == null) {
            return existing;
        }
        List<PlayerStateStore.TrackEntry> next = new ArrayList<>(
                existing.entries() == null ? List.of() : existing.entries());
        next.add(PlayerStateStore.TrackEntry.fromTrack(track));
        Playlist updated = existing.withEntries(next, clock.instant().toEpochMilli());
        savePlaylist(updated);
        return updated;
    }

    public Playlist removeTrackAt(String playlistId, int index) throws VaultException {
        Playlist existing = findPlaylist(playlistId)
                .orElseThrow(() -> new VaultException("Playlist not found: " + playlistId));
        List<PlayerStateStore.TrackEntry> current = existing.entries() == null ? List.of() : existing.entries();
        if (index < 0 || index >= current.size()) {
            return existing;
        }
        List<PlayerStateStore.TrackEntry> next = new ArrayList<>(current);
        next.remove(index);
        Playlist updated = existing.withEntries(next, clock.instant().toEpochMilli());
        savePlaylist(updated);
        return updated;
    }

    public List<Track> getFavorites() {
        FavoritesPayload payload = vault.readOrDefault(favoritesFile, FavoritesPayload.class, FavoritesPayload.empty());
        return PlayerStateStore.restoreTracks(payload == null ? List.of() : payload.entries());
    }

    public boolean isFavorite(Track track) {
        if (track == null) {
            return false;
        }
        return getFavorites().stream().anyMatch(fav -> sameTrack(fav, track));
    }

    public boolean toggleFavorite(Track track) throws VaultException {
        if (track == null) {
            return false;
        }
        FavoritesPayload payload = vault.readOrDefault(favoritesFile, FavoritesPayload.class, FavoritesPayload.empty());
        List<PlayerStateStore.TrackEntry> entries = new ArrayList<>(
                payload != null && payload.entries() != null ? payload.entries() : List.of());
        int matchIdx = -1;
        for (int i = 0; i < entries.size(); i++) {
            Track candidate = entries.get(i).toTrack();
            if (sameTrack(candidate, track)) {
                matchIdx = i;
                break;
            }
        }
        boolean nowFavorite;
        if (matchIdx >= 0) {
            entries.remove(matchIdx);
            nowFavorite = false;
        } else {
            entries.add(0, PlayerStateStore.TrackEntry.fromTrack(track));
            nowFavorite = true;
        }
        vault.getJsonStore().write(favoritesFile, new FavoritesPayload(List.copyOf(entries)));
        return nowFavorite;
    }

    private void savePlaylist(Playlist playlist) throws VaultException {
        try {
            Files.createDirectories(playlistsDir);
        } catch (IOException ex) {
            throw new VaultException("Could not create playlists directory: " + ex.getMessage(), ex);
        }
        vault.getJsonStore().write(playlistFile(playlist.id()), playlist);
    }

    private Path playlistFile(String id) {
        String safeId = id.replaceAll("[^a-zA-Z0-9_-]", "_");
        return playlistsDir.resolve(safeId + ".json");
    }

    private static boolean sameTrack(Track a, Track b) {
        return a.getId().equals(b.getId()) && a.getSourceType().equals(b.getSourceType());
    }
}
