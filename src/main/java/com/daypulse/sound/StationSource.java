package com.daypulse.sound;

import com.daypulse.util.NetworkUnavailableException;
import com.daypulse.util.ParseFailedException;

import java.util.List;

/**
 * Polymorphic source abstraction for live internet radio station catalogs.
 */
public interface StationSource {

    String getSourceName();

    boolean worksOffline();

    List<Station> fetchStations(StationQuery query)
            throws NetworkUnavailableException, ParseFailedException;
}
