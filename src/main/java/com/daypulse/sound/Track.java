package com.daypulse.sound;

import java.util.Objects;

/**
 * Abstract base class for playable audio items across local files, Creative Commons tracks,
 * and live internet radio streams.
 */
public abstract class Track {

    private final String id;
    private final String title;
    private final String artist;
    private final String album;
    private final String artworkUri;
    private final String sourceLabel;
    private final String licenseLabel;

    protected Track(
            String id,
            String title,
            String artist,
            String album,
            String artworkUri,
            String sourceLabel,
            String licenseLabel) {
        this.id = Objects.requireNonNull(id, "id must not be null");
        this.title = (title == null || title.isBlank()) ? "Untitled" : title.trim();
        this.artist = (artist == null || artist.isBlank()) ? "Unknown Artist" : artist.trim();
        this.album = album == null ? "" : album.trim();
        this.artworkUri = artworkUri == null ? "" : artworkUri.trim();
        this.sourceLabel = sourceLabel == null ? "" : sourceLabel.trim();
        this.licenseLabel = licenseLabel == null ? "" : licenseLabel.trim();
    }

    public String getId() {
        return id;
    }

    public String getTitle() {
        return title;
    }

    public String getArtist() {
        return artist;
    }

    public String getAlbum() {
        return album;
    }

    public String getArtworkUri() {
        return artworkUri;
    }

    public String getSourceLabel() {
        return sourceLabel;
    }

    public String getLicenseLabel() {
        return licenseLabel;
    }

    /**
     * Playable URI passed to {@link AudioBackend} ({@code file://} or {@code http(s)://}).
     */
    public abstract String getMediaUri();

    /**
     * Returns {@code true} for finite tracks that support seeking; {@code false} for live radio.
     */
    public abstract boolean isSeekable();

    /**
     * Track duration in milliseconds, or {@code -1} when unknown or live.
     */
    public abstract long getDurationMillis();

    public abstract String getSourceType();

    public boolean isLiveStream() {
        return !isSeekable();
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof Track other)) {
            return false;
        }
        return id.equals(other.id) && getSourceType().equals(other.getSourceType());
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, getSourceType());
    }
}
