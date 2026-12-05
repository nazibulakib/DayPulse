package com.daypulse.sound;

import com.daypulse.util.NetworkUnavailableException;
import com.daypulse.util.ParseFailedException;

import java.util.List;

/**
 * Unified legal music source contract implemented by local libraries,
 * Radio Browser, and Creative Commons APIs.
 */
public interface MusicSource {

    String getSourceName();

    boolean worksOffline();

    List<Track> browse(String query, String tag, String countryCode)
            throws NetworkUnavailableException, ParseFailedException;
}
