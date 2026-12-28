package com.daypulse.fetcher;

import com.daypulse.model.CityLocation;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import com.daypulse.model.WeatherSnapshot;

@Tag("live")
class OpenMeteoLiveSmokeTest {

    @Test
    void fetchesLiveForecastAirQualityAndGeocodingFromOpenMeteo() throws Exception {
        JdkHttpGateway gateway = new JdkHttpGateway();
        OpenMeteoWeatherProvider provider = new OpenMeteoWeatherProvider(gateway, Clock.systemUTC());
        WeatherSnapshot snapshot = provider.fetchSnapshot(CityLocation.DHAKA);
        assertEquals(24, snapshot.next24Hours().size());
        assertNotNull(snapshot.sunrise());

        GeocodingService geo = new GeocodingService(gateway);
        List<CityLocation> results = geo.search("Dhaka");
        assertFalse(results.isEmpty());
    }
}
