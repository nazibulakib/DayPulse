package com.daypulse.sound;

import java.nio.file.Path;

/**
 * Audio track stored on the local filesystem ({@code .mp3}, {@code .m4a}, {@code .aac}, {@code .wav}, {@code .aiff}).
 * Duration and embedded tags are populated lazily on first playback.
 */
public class LocalTrack extends Track {

    private final String filePath;
    private final long durationMillis;

    public LocalTrack(String filePath, String title, String artist, String album, long durationMillis) {
        super("local:" + filePath, title, artist, album, "", "Local", "Personal file");
        this.filePath = filePath;
        this.durationMillis = durationMillis;
    }

    public String getFilePath() {
        return filePath;
    }

    @Override
    public String getMediaUri() {
        return Path.of(filePath).toUri().toString();
    }

    @Override
    public boolean isSeekable() {
        return true;
    }

    @Override
    public long getDurationMillis() {
        return durationMillis;
    }

    @Override
    public String getSourceType() {
        return "LOCAL";
    }

    public LocalTrack withMetadata(String newTitle, String newArtist, String newAlbum, long newDurationMillis) {
        return new LocalTrack(
                filePath,
                (newTitle == null || newTitle.isBlank()) ? getTitle() : newTitle,
                (newArtist == null || newArtist.isBlank()) ? getArtist() : newArtist,
                (newAlbum == null || newAlbum.isBlank()) ? getAlbum() : newAlbum,
                newDurationMillis > 0 ? newDurationMillis : this.durationMillis);
    }
}
