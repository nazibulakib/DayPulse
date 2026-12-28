package com.daypulse.fetcher;

import com.daypulse.model.CityLocation;
import com.daypulse.interfaces.HttpGateway;
import com.daypulse.model.HttpResponseData;
import com.daypulse.exception.NetworkUnavailableException;
import com.daypulse.exception.ParseFailedException;

import java.time.Clock;
import java.util.Locale;
import com.daypulse.interfaces.WeatherProvider;
import com.daypulse.model.AirQuality;
import com.daypulse.model.ForecastData;
import com.daypulse.model.WeatherSnapshot;

/**
 * Live {@link WeatherProvider} querying Open-Meteo's Forecast and Air Quality APIs.
 */
public class OpenMeteoWeatherProvider implements WeatherProvider {

    private static final String FORECAST_TEMPLATE =
            "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f"
                    + "&current=temperature_2m,weather_code,cloud_cover,precipitation,is_day"
                    + "&hourly=temperature_2m,precipitation_probability,uv_index,weather_code,cloud_cover"
                    + "&daily=sunrise,sunset&timezone=auto&forecast_days=2";

    private static final String AIR_QUALITY_TEMPLATE =
            "https://air-quality-api.open-meteo.com/v1/air-quality?latitude=%.4f&longitude=%.4f"
                    + "&hourly=pm2_5,us_aqi&timezone=auto&forecast_days=2";

    private final HttpGateway http;
    private final Clock clock;

    public OpenMeteoWeatherProvider(HttpGateway http, Clock clock) {
        this.http = http;
        this.clock = clock;
    }

    @Override
    public ForecastData fetchForecast(CityLocation city)
            throws NetworkUnavailableException, ParseFailedException {
        String url = String.format(Locale.ROOT, FORECAST_TEMPLATE, city.latitude(), city.longitude());
        HttpResponseData response = http.get(url);
        if (!response.isSuccess()) {
            throw new NetworkUnavailableException("Weather service returned HTTP " + response.statusCode());
        }
        return OpenMeteoAdapter.parseForecast(response.body(), clock.instant());
    }

    @Override
    public AirQuality fetchAirQuality(CityLocation city)
            throws NetworkUnavailableException, ParseFailedException {
        String url = String.format(Locale.ROOT, AIR_QUALITY_TEMPLATE, city.latitude(), city.longitude());
        HttpResponseData response = http.get(url);
        if (!response.isSuccess()) {
            throw new NetworkUnavailableException("Air-quality service returned HTTP " + response.statusCode());
        }
        return OpenMeteoAdapter.parseAirQuality(response.body(), clock.instant());
    }

    @Override
    public WeatherSnapshot fetchSnapshot(CityLocation city)
            throws NetworkUnavailableException, ParseFailedException {
        ForecastData forecast = fetchForecast(city);
        AirQuality airQuality = fetchAirQuality(city);
        return OpenMeteoAdapter.assembleSnapshot(city, forecast, airQuality, clock, false);
    }
}
