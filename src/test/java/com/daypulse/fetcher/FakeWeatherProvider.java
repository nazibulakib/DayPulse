package com.daypulse.fetcher;

import com.daypulse.model.CityLocation;
import com.daypulse.exception.NetworkUnavailableException;
import com.daypulse.exception.ParseFailedException;

import java.time.Clock;
import com.daypulse.interfaces.WeatherProvider;
import com.daypulse.model.AirQuality;
import com.daypulse.model.ForecastData;
import com.daypulse.model.WeatherSnapshot;

/**
 * Deterministic {@link WeatherProvider} double for tests.
 */
public class FakeWeatherProvider implements WeatherProvider {

    private final Clock clock;
    private ForecastData forecast;
    private AirQuality airQuality;
    private Exception failure;
    private int forecastCalls = 0;
    private int airQualityCalls = 0;

    public FakeWeatherProvider(Clock clock) {
        this.clock = clock;
    }

    public FakeWeatherProvider withData(ForecastData forecast, AirQuality airQuality) {
        this.forecast = forecast;
        this.airQuality = airQuality;
        this.failure = null;
        return this;
    }

    public FakeWeatherProvider failingWith(Exception ex) {
        this.failure = ex;
        return this;
    }

    public int getForecastCalls() {
        return forecastCalls;
    }

    public int getAirQualityCalls() {
        return airQualityCalls;
    }

    @Override
    public ForecastData fetchForecast(CityLocation city)
            throws NetworkUnavailableException, ParseFailedException {
        forecastCalls++;
        throwIfFailed();
        return forecast;
    }

    @Override
    public AirQuality fetchAirQuality(CityLocation city)
            throws NetworkUnavailableException, ParseFailedException {
        airQualityCalls++;
        throwIfFailed();
        return airQuality;
    }

    @Override
    public WeatherSnapshot fetchSnapshot(CityLocation city)
            throws NetworkUnavailableException, ParseFailedException {
        ForecastData f = fetchForecast(city);
        AirQuality aq = fetchAirQuality(city);
        return OpenMeteoAdapter.assembleSnapshot(city, f, aq, clock, false);
    }

    private void throwIfFailed() throws NetworkUnavailableException, ParseFailedException {
        if (failure instanceof NetworkUnavailableException net) {
            throw net;
        }
        if (failure instanceof ParseFailedException parse) {
            throw parse;
        }
    }
}
