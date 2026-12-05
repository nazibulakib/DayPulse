# DayPulse External Data Sources & Attribution

All network providers used by DayPulse are accessed purely for non-commercial university/personal desktop usage with a descriptive User-Agent (`DayPulse/1.0 (university project)`).

## Weather, Air Quality & Geocoding — Open-Meteo
- **Verified:** 2026-12-05
- **Endpoints:**
  - Forecast: `https://api.open-meteo.com/v1/forecast`
    (`latitude`, `longitude`, `current=temperature_2m,weather_code,cloud_cover,precipitation,is_day`, `hourly=temperature_2m,precipitation_probability,uv_index,weather_code,cloud_cover`, `daily=sunrise,sunset`, `timezone=auto`, `forecast_days=2`)
  - Air Quality: `https://air-quality-api.open-meteo.com/v1/air-quality`
    (`latitude`, `longitude`, `hourly=pm2_5,us_aqi`, `timezone=auto`, `forecast_days=2`)
  - Geocoding: `https://geocoding-api.open-meteo.com/v1/search`
    (`name`, `count`, `language=en`, `format=json`)
- **Terms & License:** Open-Meteo data outputs are licensed under **Creative Commons Attribution 4.0 International (CC BY 4.0)** (`https://open-meteo.com/en/terms`). Free public tier is restricted to non-commercial applications (personal, educational, and student projects).
- **Attribution Required:** Credit Open-Meteo (`Weather data by Open-Meteo.com (CC BY 4.0)`) in Settings > About and the Daily Digest footer.
- **Rate Limits (Free Public API):** 600 calls/minute, 5,000 calls/hour, 10,000 calls/day per IP; DayPulse caches weather for 15 minutes and air quality for 30 minutes to minimize requests.

## Internet Radio — Radio Browser API
- **Verified:** 2026-12-05
- **Discovery & Endpoints:**
  - Server mirror discovery via DNS lookup on `all.api.radio-browser.info` (fallback `https://de1.api.radio-browser.info`)
  - Search: `/json/stations/search` (`tag`, `countrycode`, `language`, `name`, `hidebroken=true`, `order=clickcount`, `reverse=true`, `limit`)
  - Click counter etiquette: `GET /json/url/{stationuuid}` when a user starts listening to a station
- **Terms & License:** Community-curated radio directory and API distributed under open-source terms (AGPL-3.0 / public community directory); individual radio streams remain subject to each broadcaster's stream terms.
- **Requirements:** Always identify requests with a descriptive `User-Agent` (`DayPulse/1.0 (university project)`); filter streams to JavaFX-playable codecs (`MP3`, `AAC`, `MP4`, `HLS`); stream directly without recording or saving audio to disk.

## Creative Commons Music — Jamendo API v3.0
- **Verified:** 2026-12-05
- **Endpoint:** `https://api.jamendo.com/v3.0/tracks/`
  (`client_id`, `format=json`, `audioformat=mp32`, `include=licenses`, `fuzzytags`, `search`, `order`, `limit`)
- **Terms & License:** Non-commercial / student Read-Only tier allows up to 35,000 API calls/month (`https://devportal.jamendo.com/`). Every track carries a Creative Commons license (`license_ccurl`) and must display artist/title/license attribution without claiming ownership or downloading/ripping streams.
- **Credentials:** Requires a user-supplied free `client_id` stored locally in `~/.daypulse/secrets.json` (configured in Settings or the SoundPulse setup card) or `DAYPULSE_JAMENDO_CLIENT_ID`. DayPulse operates fully without it.


