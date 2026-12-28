package com.daypulse.io;

import com.daypulse.exception.VaultException;

import java.nio.file.Path;
import java.util.logging.Level;
import java.util.logging.Logger;
import com.daypulse.model.EqPreset;
import com.daypulse.model.Station;

/**
 * Persists SoundPulse's active/last tuned station, master volume, mute flag,
 * and 10-band equalizer configuration inside {@code ~/.daypulse/player-state.json}.
 */
public class PlayerStateStore {

    private static final Logger LOG = Logger.getLogger(PlayerStateStore.class.getName());

    public record PersistedPlayerState(
            Station lastStation,
            double volume,
            boolean muted,
            boolean eqEnabled,
            EqPreset eqPreset,
            double[] eqBands) {

        public static PersistedPlayerState defaults() {
            return new PersistedPlayerState(
                    null,
                    0.75,
                    false,
                    true,
                    EqPreset.FLAT,
                    EqPreset.FLAT.copyGains());
        }
    }

    private final Vault vault;
    private final JsonStore jsonStore;
    private final Path stateFile;

    public PlayerStateStore(Vault vault, JsonStore jsonStore) {
        this.vault = vault;
        this.jsonStore = jsonStore;
        this.stateFile = vault.getRoot().resolve("player-state.json");
    }

    public PersistedPlayerState load() {
        PersistedPlayerState loaded = vault.readOrDefault(
                stateFile, PersistedPlayerState.class, PersistedPlayerState.defaults());
        if (loaded != null) {
            return loaded;
        }
        return PersistedPlayerState.defaults();
    }

    public void save(PersistedPlayerState state) {
        try {
            jsonStore.write(stateFile, state);
        } catch (VaultException ex) {
            LOG.log(Level.WARNING, "Unable to persist player-state.json", ex);
        }
    }
}
