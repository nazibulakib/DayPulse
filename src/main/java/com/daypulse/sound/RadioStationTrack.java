package com.daypulse.sound;

/**
 * Live internet radio stream discovered through Radio Browser.
 * Live streams have no seek bar or finite duration.
 */
public class RadioStationTrack extends Track {

    private final String stationUuid;
    private final String streamUrl;
    private final String countryCode;
    private final String codec;
    private final int bitrate;
    private final String tags;

    public RadioStationTrack(
            String stationUuid,
            String name,
            String countryCode,
            String codec,
            int bitrate,
            String tags,
            String faviconUrl,
            String streamUrl) {
        super(
                "radio:" + stationUuid,
                name,
                buildStationSubtitle(countryCode, codec, bitrate),
                tags == null ? "" : tags,
                faviconUrl,
                "Radio",
                "Live broadcast stream");
        this.stationUuid = stationUuid;
        this.streamUrl = streamUrl;
        this.countryCode = countryCode == null ? "" : countryCode;
        this.codec = codec == null ? "" : codec;
        this.bitrate = Math.max(0, bitrate);
        this.tags = tags == null ? "" : tags;
    }

    public String getStationUuid() {
        return stationUuid;
    }

    public String getStreamUrl() {
        return streamUrl;
    }

    public String getCountryCode() {
        return countryCode;
    }

    public String getCodec() {
        return codec;
    }

    public int getBitrate() {
        return bitrate;
    }

    public String getTags() {
        return tags;
    }

    @Override
    public String getMediaUri() {
        return streamUrl;
    }

    @Override
    public boolean isSeekable() {
        return false;
    }

    @Override
    public long getDurationMillis() {
        return -1L;
    }

    @Override
    public String getSourceType() {
        return "RADIO";
    }

    private static String buildStationSubtitle(String countryCode, String codec, int bitrate) {
        StringBuilder sb = new StringBuilder();
        if (countryCode != null && !countryCode.isBlank()) {
            sb.append(countryCode);
        }
        if (codec != null && !codec.isBlank()) {
            if (!sb.isEmpty()) {
                sb.append(" · ");
            }
            sb.append(codec);
        }
        if (bitrate > 0) {
            sb.append(" ").append(bitrate).append(" kbps");
        }
        return sb.isEmpty() ? "Live Radio" : sb.toString();
    }
}
