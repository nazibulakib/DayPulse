package com.daypulse.weather;

import com.daypulse.core.CityLocation;
import com.daypulse.util.NetworkUnavailableException;
import com.daypulse.util.ParseFailedException;

/**
 * Service abstraction for fetching forecast and air-quality data.
 * Implemented by {@link OpenMeteoWeatherProvider}, {@link CachedWeatherProvider}, and {@link FakeWeatherProvider}.
 */
public interface WeatherProvider {

    ForecastData fetchForecast(CityLocation city) throws NetworkUnavailableException, ParseFailedException;

    AirQuality fetchAirQuality(CityLocation city) throws NetworkUnavailableException, ParseFailedException;

    WeatherSnapshot fetchSnapshot(CityLocation city) throws NetworkUnavailableException, ParseFailedException;
}
