package com.daypulse.fetcher;

import com.daypulse.model.CityLocation;
import com.daypulse.model.CacheEntry;
import com.daypulse.io.CacheStore;
import com.daypulse.io.Vault;
import com.daypulse.exception.NetworkUnavailableException;
import com.daypulse.exception.ParseFailedException;
import com.daypulse.exception.VaultException;

import java.time.Clock;
import java.time.Duration;
import java.util.Locale;
import java.util.logging.Level;
import java.util.logging.Logger;
import com.daypulse.interfaces.WeatherProvider;
import com.daypulse.model.AirQuality;
import com.daypulse.model.ForecastData;
import com.daypulse.model.WeatherSnapshot;

/**
 * Decorator wrapping any {@link WeatherProvider} with disk-backed TTL caches
 * (15 minutes for weather forecasts, 30 minutes for air quality) and stale offline fallback.
 */
public class CachedWeatherProvider implements WeatherProvider {

    private static final Logger LOG = Logger.getLogger(CachedWeatherProvider.class.getName());

    public static final Duration FORECAST_TTL = Duration.ofMinutes(15);
    public static final Duration AIR_QUALITY_TTL = Duration.ofMinutes(30);

    private final WeatherProvider delegate;
    private final CacheStore<ForecastData> forecastCache;
    private final CacheStore<AirQuality> airQualityCache;
    private final Clock clock;

    public CachedWeatherProvider(WeatherProvider delegate, Vault vault, Clock clock) {
        this.delegate = delegate;
        this.forecastCache = vault.cache("weather-forecast", ForecastData.class);
        this.airQualityCache = vault.cache("weather-aqi", AirQuality.class);
        this.clock = clock;
    }

    @Override
    public ForecastData fetchForecast(CityLocation city)
            throws NetworkUnavailableException, ParseFailedException {
        return resolveForecast(city).data();
    }

    @Override
    public AirQuality fetchAirQuality(CityLocation city)
            throws NetworkUnavailableException, ParseFailedException {
        return resolveAirQuality(city).data();
    }

    @Override
    public WeatherSnapshot fetchSnapshot(CityLocation city)
            throws NetworkUnavailableException, ParseFailedException {
        CachedResult<ForecastData> forecast = resolveForecast(city);
        CachedResult<AirQuality> airQuality = resolveAirQuality(city);
        boolean offlineCached = forecast.fromCache() || airQuality.fromCache();
        return OpenMeteoAdapter.assembleSnapshot(city, forecast.data(), airQuality.data(), clock, offlineCached);
    }

    private CachedResult<ForecastData> resolveForecast(CityLocation city)
            throws NetworkUnavailableException, ParseFailedException {
        String key = cacheKey(city);
        CacheEntry<ForecastData> fresh = forecastCache.getIfFresh(key);
        if (fresh != null) {
            return new CachedResult<>(fresh.value(), false);
        }
        try {
            ForecastData live = delegate.fetchForecast(city);
            saveQuietly(forecastCache, key, live, FORECAST_TTL);
            return new CachedResult<>(live, false);
        } catch (NetworkUnavailableException | ParseFailedException ex) {
            CacheEntry<ForecastData> stale = forecastCache.getStale(key);
            if (stale != null) {
                return new CachedResult<>(stale.value(), true);
            }
            throw ex;
        }
    }

    private CachedResult<AirQuality> resolveAirQuality(CityLocation city)
            throws NetworkUnavailableException, ParseFailedException {
        String key = cacheKey(city);
        CacheEntry<AirQuality> fresh = airQualityCache.getIfFresh(key);
        if (fresh != null) {
            return new CachedResult<>(fresh.value(), false);
        }
        try {
            AirQuality live = delegate.fetchAirQuality(city);
            saveQuietly(airQualityCache, key, live, AIR_QUALITY_TTL);
            return new CachedResult<>(live, false);
        } catch (NetworkUnavailableException | ParseFailedException ex) {
            CacheEntry<AirQuality> stale = airQualityCache.getStale(key);
            if (stale != null) {
                return new CachedResult<>(stale.value(), true);
            }
            throw ex;
        }
    }

    private <T> void saveQuietly(CacheStore<T> store, String key, T value, Duration ttl) {
        try {
            store.put(key, value, ttl);
        } catch (VaultException ex) {
            LOG.log(Level.WARNING, "Unable to cache weather data for " + key, ex);
        }
    }

    private static String cacheKey(CityLocation city) {
        return String.format(Locale.ROOT, "%.3f,%.3f", city.latitude(), city.longitude());
    }

    private record CachedResult<T>(T data, boolean fromCache) {
    }
}
