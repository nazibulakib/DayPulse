package com.daypulse.weather;

import com.daypulse.core.CityLocation;
import com.daypulse.util.ParseFailedException;
import com.daypulse.util.TimeUtil;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Adapter translating raw Open-Meteo JSON responses into immutable DayPulse domain records.
 */
public final class OpenMeteoAdapter {

    private OpenMeteoAdapter() {
    }

    public static ForecastData parseForecast(String json, Instant fetchedAt) throws ParseFailedException {
        JsonObject root = parseObject(json, "forecast");
        String timezone = optString(root, "timezone", "UTC");

        JsonObject hourly = root.getAsJsonObject("hourly");
        if (hourly == null) {
            throw new ParseFailedException("Open-Meteo forecast missing 'hourly' section.");
        }

        JsonArray times = hourly.getAsJsonArray("time");
        JsonArray temps = hourly.getAsJsonArray("temperature_2m");
        JsonArray precipProbs = hourly.getAsJsonArray("precipitation_probability");
        JsonArray uvs = hourly.getAsJsonArray("uv_index");
        JsonArray codes = hourly.getAsJsonArray("weather_code");
        JsonArray clouds = hourly.getAsJsonArray("cloud_cover");

        if (times == null || temps == null) {
            throw new ParseFailedException("Open-Meteo forecast missing hourly time/temperature arrays.");
        }

        List<ForecastData.HourForecast> points = new ArrayList<>(times.size());
        for (int i = 0; i < times.size(); i++) {
            LocalDateTime dt = LocalDateTime.parse(times.get(i).getAsString());
            double temp = optDouble(temps, i, 20.0);
            int precip = (int) Math.round(optDouble(precipProbs, i, 0.0));
            double uv = optDouble(uvs, i, 0.0);
            WeatherCondition cond = WeatherCondition.fromWmoCode((int) Math.round(optDouble(codes, i, 0.0)));
            int cloud = (int) Math.round(optDouble(clouds, i, cond.getDefaultCloudCover() * 100.0));
            points.add(new ForecastData.HourForecast(dt, temp, clampPercent(precip), Math.max(0.0, uv), cond, clampPercent(cloud)));
        }

        JsonObject current = root.getAsJsonObject("current");
        double currentTemp = current != null && current.has("temperature_2m") && !current.get("temperature_2m").isJsonNull()
                ? current.get("temperature_2m").getAsDouble()
                : (points.isEmpty() ? 20.0 : points.get(0).temperatureCelsius());
        WeatherCondition currentCond = current != null && current.has("weather_code") && !current.get("weather_code").isJsonNull()
                ? WeatherCondition.fromWmoCode(current.get("weather_code").getAsInt())
                : (points.isEmpty() ? WeatherCondition.CLEAR : points.get(0).condition());
        int currentCloud = current != null && current.has("cloud_cover") && !current.get("cloud_cover").isJsonNull()
                ? clampPercent(current.get("cloud_cover").getAsInt())
                : (int) Math.round(currentCond.getDefaultCloudCover() * 100.0);

        LocalTime sunrise = LocalTime.of(6, 0);
        LocalTime sunset = LocalTime.of(18, 0);
        JsonObject daily = root.getAsJsonObject("daily");
        if (daily != null) {
            sunrise = parseDailyTime(daily.getAsJsonArray("sunrise"), sunrise);
            sunset = parseDailyTime(daily.getAsJsonArray("sunset"), sunset);
        }

        return new ForecastData(
                timezone,
                currentTemp,
                currentCond,
                currentCloud,
                sunrise,
                sunset,
                List.copyOf(points),
                fetchedAt);
    }

    public static AirQuality parseAirQuality(String json, Instant fetchedAt) throws ParseFailedException {
        JsonObject root = parseObject(json, "air quality");
        String timezone = optString(root, "timezone", "UTC");

        JsonObject hourly = root.getAsJsonObject("hourly");
        if (hourly == null) {
            throw new ParseFailedException("Open-Meteo air quality missing 'hourly' section.");
        }
        JsonArray times = hourly.getAsJsonArray("time");
        JsonArray pm25Arr = hourly.getAsJsonArray("pm2_5");
        JsonArray aqiArr = hourly.getAsJsonArray("us_aqi");
        if (times == null) {
            throw new ParseFailedException("Open-Meteo air quality missing hourly time array.");
        }

        List<AirQuality.HourAirQuality> points = new ArrayList<>(times.size());
        for (int i = 0; i < times.size(); i++) {
            LocalDateTime dt = LocalDateTime.parse(times.get(i).getAsString());
            double pm25 = optDouble(pm25Arr, i, 0.0);
            int usAqi = (int) Math.round(optDouble(aqiArr, i, 25.0));
            points.add(new AirQuality.HourAirQuality(dt, Math.max(0.0, pm25), Math.max(0, usAqi)));
        }
        return new AirQuality(timezone, List.copyOf(points), fetchedAt);
    }

    public static List<CityLocation> parseGeocoding(String json) throws ParseFailedException {
        JsonObject root = parseObject(json, "geocoding");
        if (!root.has("results") || root.get("results").isJsonNull()) {
            return List.of();
        }
        JsonArray results = root.getAsJsonArray("results");
        List<CityLocation> cities = new ArrayList<>(results.size());
        for (JsonElement elem : results) {
            if (!elem.isJsonObject()) {
                continue;
            }
            JsonObject obj = elem.getAsJsonObject();
            String name = optString(obj, "name", "");
            if (name.isBlank()) {
                continue;
            }
            String admin1 = optString(obj, "admin1", "");
            String country = optString(obj, "country", "");
            String region = !admin1.isBlank() && !admin1.equalsIgnoreCase(name)
                    ? admin1 + (country.isBlank() ? "" : ", " + country)
                    : country;
            double lat = obj.has("latitude") ? obj.get("latitude").getAsDouble() : 0.0;
            double lon = obj.has("longitude") ? obj.get("longitude").getAsDouble() : 0.0;
            String tz = optString(obj, "timezone", "UTC");
            cities.add(new CityLocation(name, region, lat, lon, tz));
        }
        return List.copyOf(cities);
    }

    /**
     * Merges forecast and air-quality series into a 24-hour aligned {@link WeatherSnapshot}
     * anchored at the city's current hour.
     */
    public static WeatherSnapshot assembleSnapshot(
            CityLocation city,
            ForecastData forecast,
            AirQuality airQuality,
            Clock clock,
            boolean fromCache) {
        Map<LocalDateTime, AirQuality.HourAirQuality> aqByTime = new HashMap<>();
        for (AirQuality.HourAirQuality h : airQuality.hourly()) {
            aqByTime.put(h.localTime(), h);
        }

        String zone = (city.zoneId() != null && !city.zoneId().isBlank())
                ? city.zoneId()
                : forecast.timezoneId();
        ZonedDateTime cityNow = TimeUtil.nowInZone(clock, zone);
        LocalDateTime currentHour = cityNow.toLocalDateTime().truncatedTo(ChronoUnit.HOURS);

        List<ForecastData.HourForecast> allHours = forecast.hourly();
        int startIndex = 0;
        for (int i = 0; i < allHours.size(); i++) {
            if (!allHours.get(i).localTime().isBefore(currentHour)) {
                startIndex = i;
                break;
            }
        }
        if (allHours.size() >= 24 && startIndex + 24 > allHours.size()) {
            startIndex = allHours.size() - 24;
        }

        List<HourlyPoint> next24 = new ArrayList<>(24);
        int limit = Math.min(allHours.size(), startIndex + 24);
        for (int i = startIndex; i < limit; i++) {
            ForecastData.HourForecast f = allHours.get(i);
            AirQuality.HourAirQuality aq = aqByTime.get(f.localTime());
            double pm25 = aq != null ? aq.pm25() : 0.0;
            int usAqi = aq != null ? aq.usAqi() : 25;
            next24.add(new HourlyPoint(
                    f.localTime(),
                    f.temperatureCelsius(),
                    f.precipitationProbability(),
                    f.uvIndex(),
                    f.condition(),
                    f.cloudCoverPercent(),
                    pm25,
                    usAqi));
        }

        HourlyPoint currentPoint = next24.isEmpty() ? null : next24.get(0);
        Instant oldestFetch = forecast.fetchedAt().isBefore(airQuality.fetchedAt())
                ? forecast.fetchedAt()
                : airQuality.fetchedAt();

        CityLocation resolvedCity = new CityLocation(
                city.name(),
                city.country(),
                city.latitude(),
                city.longitude(),
                forecast.timezoneId());

        return new WeatherSnapshot(
                resolvedCity,
                forecast.currentTempCelsius(),
                forecast.currentCondition(),
                forecast.currentCloudCover(),
                currentPoint != null ? currentPoint.uvIndex() : 0.0,
                currentPoint != null ? currentPoint.pm25() : 0.0,
                currentPoint != null ? currentPoint.usAqi() : 25,
                forecast.sunrise(),
                forecast.sunset(),
                List.copyOf(next24),
                oldestFetch,
                fromCache);
    }

    private static JsonObject parseObject(String json, String context) throws ParseFailedException {
        try {
            JsonElement root = JsonParser.parseString(json);
            if (!root.isJsonObject()) {
                throw new ParseFailedException("Unexpected Open-Meteo " + context + " JSON shape.");
            }
            return root.getAsJsonObject();
        } catch (Exception ex) {
            if (ex instanceof ParseFailedException pfe) {
                throw pfe;
            }
            throw new ParseFailedException("Could not parse Open-Meteo " + context + " response.", ex);
        }
    }

    private static LocalTime parseDailyTime(JsonArray array, LocalTime fallback) {
        if (array == null || array.isEmpty() || array.get(0).isJsonNull()) {
            return fallback;
        }
        try {
            return LocalDateTime.parse(array.get(0).getAsString()).toLocalTime();
        } catch (Exception ignored) {
            return fallback;
        }
    }

    private static String optString(JsonObject obj, String key, String fallback) {
        if (obj == null || !obj.has(key) || obj.get(key).isJsonNull()) {
            return fallback;
        }
        return obj.get(key).getAsString();
    }

    private static double optDouble(JsonArray arr, int index, double fallback) {
        if (arr == null || index < 0 || index >= arr.size() || arr.get(index).isJsonNull()) {
            return fallback;
        }
        return arr.get(index).getAsDouble();
    }

    private static int clampPercent(int value) {
        return Math.max(0, Math.min(100, value));
    }
}
