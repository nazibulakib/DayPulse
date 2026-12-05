package com.daypulse.data;

import com.daypulse.util.VaultException;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Optional;
import java.util.function.Function;
import java.util.logging.Logger;

/**
 * Local-only store for optional user API credentials ({@code ~/.daypulse/secrets.json}),
 * supporting environment-variable fallback and owner-only file permissions.
 */
public class SecretsStore {

    private static final Logger LOG = Logger.getLogger(SecretsStore.class.getName());

    public static final String ENV_JAMENDO_CLIENT_ID = "DAYPULSE_JAMENDO_CLIENT_ID";
    public static final String ENV_YOUTUBE_API_KEY = "DAYPULSE_YOUTUBE_API_KEY";

    /**
     * Immutable JSON structure stored in {@code secrets.json}.
     */
    public record SecretsData(String jamendoClientId, String youtubeApiKey) {
        public static SecretsData empty() {
            return new SecretsData("", "");
        }
    }

    private final Path secretsFile;
    private final Path quarantineDir;
    private final JsonStore jsonStore;
    private final Clock clock;
    private final Function<String, String> envLookup;

    public SecretsStore(Path vaultRoot, JsonStore jsonStore, Clock clock) {
        this(vaultRoot, jsonStore, clock, System::getenv);
    }

    public SecretsStore(Path vaultRoot, JsonStore jsonStore, Clock clock, Function<String, String> envLookup) {
        this.secretsFile = vaultRoot.resolve("secrets.json");
        this.quarantineDir = vaultRoot.resolve("quarantine");
        this.jsonStore = jsonStore;
        this.clock = clock;
        this.envLookup = envLookup;
    }

    public SecretsData load() {
        if (!Files.exists(secretsFile)) {
            return SecretsData.empty();
        }
        try {
            SecretsData data = jsonStore.read(secretsFile, SecretsData.class);
            return new SecretsData(clean(data.jamendoClientId()), clean(data.youtubeApiKey()));
        } catch (VaultException ex) {
            LOG.warning("Quarantining unreadable secrets.json: " + ex.getMessage());
            AtomicFiles.quarantine(secretsFile, quarantineDir, clock);
            return SecretsData.empty();
        }
    }

    public void save(SecretsData data) throws VaultException {
        SecretsData sanitized = new SecretsData(clean(data.jamendoClientId()), clean(data.youtubeApiKey()));
        jsonStore.write(secretsFile, sanitized);
        AtomicFiles.restrictToOwner(secretsFile);
    }

    public Optional<String> getJamendoClientId() {
        String stored = load().jamendoClientId();
        if (!stored.isBlank()) {
            return Optional.of(stored);
        }
        String env = clean(envLookup.apply(ENV_JAMENDO_CLIENT_ID));
        return env.isBlank() ? Optional.empty() : Optional.of(env);
    }

    public Optional<String> getYoutubeApiKey() {
        String stored = load().youtubeApiKey();
        if (!stored.isBlank()) {
            return Optional.of(stored);
        }
        String env = clean(envLookup.apply(ENV_YOUTUBE_API_KEY));
        return env.isBlank() ? Optional.empty() : Optional.of(env);
    }

    private static String clean(String value) {
        return value == null ? "" : value.trim();
    }
}
