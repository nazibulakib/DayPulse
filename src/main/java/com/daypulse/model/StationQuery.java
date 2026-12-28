package com.daypulse.model;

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
        if (searchText == null) {
            searchText = "";
        } else {
            searchText = searchText.trim();
        }
        if (tag == null) {
            tag = "";
        } else {
            tag = tag.trim();
        }
        if (country == null) {
            country = "";
        } else {
            country = country.trim();
        }
        if (language == null) {
            language = "";
        } else {
            language = language.trim();
        }
        if (sort == null) {
            sort = StationSort.VOTES;
        }
        minBitrate = Math.max(0, minBitrate);
        if (limit <= 0) {
            limit = 50;
        } else {
            limit = Math.min(100, limit);
        }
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
