package com.daypulse.sound;

import com.daypulse.util.NetworkUnavailableException;
import com.daypulse.util.ParseFailedException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Stream;

/**
 * Recursively scans user-selected local folders for JavaFX-supported audio files
 * ({@code .mp3}, {@code .m4a}, {@code .aac}, {@code .wav}, {@code .aiff}) without
 * instantiating {@code MediaPlayer} during scanning. Works 100% offline.
 */
public class LocalLibrarySource implements MusicSource {

    private static final Logger LOG = Logger.getLogger(LocalLibrarySource.class.getName());
    private static final Set<String> SUPPORTED_EXTENSIONS = Set.of(".mp3", ".m4a", ".aac", ".wav", ".aiff");

    private final Supplier<List<String>> foldersSupplier;

    public LocalLibrarySource(Supplier<List<String>> foldersSupplier) {
        this.foldersSupplier = foldersSupplier;
    }

    @Override
    public String getSourceName() {
        return "Local Library";
    }

    @Override
    public boolean worksOffline() {
        return true;
    }

    @Override
    public List<Track> browse(String query, String tag, String countryCode)
            throws NetworkUnavailableException, ParseFailedException {
        List<Track> all = scanFolders(foldersSupplier.get());
        if (query == null || query.isBlank()) {
            return all;
        }
        String q = query.trim().toLowerCase(Locale.ROOT);
        return all.stream()
                .filter(t -> t.getTitle().toLowerCase(Locale.ROOT).contains(q)
                        || t.getArtist().toLowerCase(Locale.ROOT).contains(q))
                .toList();
    }

    public List<Track> scanFolders(List<String> folders) {
        if (folders == null || folders.isEmpty()) {
            return List.of();
        }
        Set<Path> seenFiles = new LinkedHashSet<>();
        List<Track> tracks = new ArrayList<>();

        for (String folderStr : folders) {
            if (folderStr == null || folderStr.isBlank()) {
                continue;
            }
            Path root = Path.of(folderStr.trim());
            if (!Files.isDirectory(root)) {
                continue;
            }
            try (Stream<Path> walk = Files.walk(root, 8)) {
                walk.filter(Files::isRegularFile)
                        .filter(LocalLibrarySource::isSupportedFile)
                        .sorted(Comparator.comparing(Path::toString))
                        .forEach(path -> {
                            Path normalized = path.toAbsolutePath().normalize();
                            if (seenFiles.add(normalized)) {
                                tracks.add(fromPath(normalized));
                            }
                        });
            } catch (IOException ex) {
                LOG.log(Level.WARNING, "Failed scanning music folder: " + root, ex);
            }
        }
        return List.copyOf(tracks);
    }

    public static boolean isSupportedFile(Path path) {
        String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
        for (String ext : SUPPORTED_EXTENSIONS) {
            if (name.endsWith(ext)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Derives fallback Artist and Title metadata from filenames like {@code Artist - Title.mp3}.
     */
    public static LocalTrack fromPath(Path file) {
        String rawName = file.getFileName().toString();
        int dot = rawName.lastIndexOf('.');
        String stem = dot > 0 ? rawName.substring(0, dot) : rawName;

        String artist = "Local Library";
        String title = stem;
        int sep = stem.indexOf(" - ");
        if (sep > 0 && sep + 3 < stem.length()) {
            artist = stem.substring(0, sep).trim();
            title = stem.substring(sep + 3).trim();
        }
        return new LocalTrack(file.toString(), title, artist, "", -1L);
    }
}
