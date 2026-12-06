package com.daypulse.sound;

/**
 * Structured filter and sort criteria passed to any {@link StationSource}.
 */
public record StationQuery(
        String searchText,
        String tag,
        String country,
        String language,
        StationSort sort,
        boolean httpsOnly,
        int minBitrate,
        int limit) {

    public StationQuery {
        searchText = searchText == null ? "" : searchText.trim();
        tag = tag == null ? "" : tag.trim();
        country = country == null ? "" : country.trim();
        language = language == null ? "" : language.trim();
        sort = sort != null ? sort : StationSort.VOTES;
        minBitrate = Math.max(0, minBitrate);
        limit = limit <= 0 ? 50 : Math.min(100, limit);
    }

    public static StationQuery ofMoodTag(String tag) {
        return new StationQuery("", tag, "", "", StationSort.VOTES, false, 0, 40);
    }

    public static StationQuery forCountry(String country, boolean httpsOnly) {
        return new StationQuery("", "", country, "", StationSort.VOTES, httpsOnly, 0, 50);
    }

    public static StationQuery all(boolean httpsOnly) {
        return new StationQuery("", "", "", "", StationSort.VOTES, httpsOnly, 0, 60);
    }
}
