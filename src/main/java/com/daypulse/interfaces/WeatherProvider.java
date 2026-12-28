package com.daypulse.interfaces;

import com.daypulse.model.CityLocation;
import com.daypulse.exception.NetworkUnavailableException;
import com.daypulse.exception.ParseFailedException;
import com.daypulse.model.AirQuality;
import com.daypulse.model.ForecastData;
import com.daypulse.model.WeatherSnapshot;

// Interface for fetching weather and air quality data
public interface WeatherProvider {

    ForecastData fetchForecast(CityLocation city) throws NetworkUnavailableException, ParseFailedException;

    AirQuality fetchAirQuality(CityLocation city) throws NetworkUnavailableException, ParseFailedException;

    WeatherSnapshot fetchSnapshot(CityLocation city) throws NetworkUnavailableException, ParseFailedException;
}
