package com.daypulse.sound;

/**
 * Finite remote audio track (for example Creative Commons streams from Jamendo).
 */
public class RemoteTrack extends Track {

    private final String streamUrl;
    private final long durationMillis;

    public RemoteTrack(
            String id,
            String title,
            String artist,
            String album,
            String artworkUri,
            String streamUrl,
            long durationMillis,
            String sourceLabel,
            String licenseLabel) {
        super(id, title, artist, album, artworkUri, sourceLabel, licenseLabel);
        this.streamUrl = streamUrl;
        this.durationMillis = durationMillis;
    }

    public String getStreamUrl() {
        return streamUrl;
    }

    @Override
    public String getMediaUri() {
        return streamUrl;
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
        return "REMOTE";
    }
}
