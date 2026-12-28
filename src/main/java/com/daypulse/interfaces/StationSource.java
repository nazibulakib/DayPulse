package com.daypulse.interfaces;

import com.daypulse.exception.NetworkUnavailableException;
import com.daypulse.exception.ParseFailedException;

import java.util.List;
import com.daypulse.model.Station;
import com.daypulse.model.StationQuery;

/**
 * Polymorphic source abstraction for live internet radio station catalogs.
 */
public interface StationSource {

    String getSourceName();

    boolean worksOffline();

    List<Station> fetchStations(StationQuery query)
            throws NetworkUnavailableException, ParseFailedException;
}
