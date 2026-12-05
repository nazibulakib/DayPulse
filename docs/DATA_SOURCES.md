# DayPulse External Data Sources & Attribution

All network providers used by DayPulse are accessed purely for non-commercial university/personal desktop usage with a descriptive User-Agent (`DayPulse/1.0 (university project)`).

## Weather, Air Quality & Geocoding — Open-Meteo
- **Checked:** 2026-12-05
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
- **Checked:** 2026-12-05
- **Discovery & Endpoints:**
  - Server mirror discovery via DNS lookup on `all.api.radio-browser.info` (fallback `https://de1.api.radio-browser.info`)
  - Search: `/json/stations/search` (`tag`, `countrycode`, `language`, `name`, `hidebroken=true`, `order=clickcount`, `reverse=true`, `limit`)
  - Click counter etiquette: `GET /json/url/{stationuuid}` when a user starts listening to a station
- **Terms & License:** Community-curated radio directory and API distributed under open-source terms (AGPL-3.0 / public community directory); individual radio streams remain subject to each broadcaster's stream terms.
- **Requirements:** Always identify requests with a descriptive `User-Agent` (`DayPulse/1.0 (university project)`); filter streams to JavaFX-playable codecs (`MP3`, `AAC`, `MP4`, `HLS`); stream directly without recording or saving audio to disk.

## Creative Commons Music — Jamendo API v3.0
- **Checked:** 2026-12-05
- **Endpoint:** `https://api.jamendo.com/v3.0/tracks/`
  (`client_id`, `format=json`, `audioformat=mp32`, `include=licenses`, `fuzzytags`, `search`, `order`, `limit`)
- **Terms & License:** Non-commercial / student Read-Only tier allows up to 35,000 API calls/month (`https://devportal.jamendo.com/`). Every track carries a Creative Commons license (`license_ccurl`) and must display artist/title/license attribution without claiming ownership or downloading/ripping streams.
- **Credentials:** Requires a user-supplied free `client_id` stored locally in `~/.daypulse/secrets.json` (configured in Settings or the SoundPulse setup card) or `DAYPULSE_JAMENDO_CLIENT_ID`. DayPulse operates fully without it.

## Recipes — TheMealDB & schema.org Recipe Pages
- **Checked:** 2026-12-05
- **TheMealDB Endpoints (v1 free test key `1`):**
  - Search by meal name: `https://www.themealdb.com/api/json/v1/1/search.php?s=<query>`
  - Lookup meal by ID: `https://www.themealdb.com/api/json/v1/1/lookup.php?i=<idMeal>`
  - Random meal: `https://www.themealdb.com/api/json/v1/1/random.php`
  - List categories: `https://www.themealdb.com/api/json/v1/1/categories.php`
- **Terms & License:** Test key `1` is strictly for local/educational/non-app-store projects (`https://www.themealdb.com/api.php`). Official API responses may be modified into domain recipes, while direct HTML scraping of `themealdb.com` itself is prohibited; custom recipe photography links back to the source.
- **User-Supplied Recipe URLs:** Parsed via `RecipeScraper` using schema.org JSON-LD (`Recipe` / `@graph` / `HowToStep`) with a respectful HTML fallback and clear paywall/bot-block error reporting without bypassing paywalls or anti-bot gates.

## Ingredient Nutrition — Open Food Facts
- **Checked:** 2026-12-05
- **Endpoints:**
  - Full-text search (`Search-a-licious` public search JSON): `https://search.openfoodfacts.org/search?q=<query>&page_size=<n>&fields=code,product_name,product_name_en,nutriments`
  - Product lookup by barcode (v2): `https://world.openfoodfacts.org/api/v2/product/<barcode>.json?fields=code,product_name,nutriments`
- **Terms & License:** Open Food Facts database text and nutrition facts are licensed under the **Open Database License (ODbL)**; product photos (if shown) carry **CC BY-SA**. All requests must include a descriptive `User-Agent` (`DayPulse/1.0 (university project)`), and UI screens displaying Open Food Facts nutrition estimates must credit `Open Food Facts (ODbL)`.

## Context Summaries — Wikimedia / Wikipedia REST API v1
- **Checked:** 2026-12-05
- **Endpoint:** `https://en.wikipedia.org/api/rest_v1/page/summary/<title>`
- **Terms & License:** All text extracts are licensed under **CC BY-SA 4.0 / GFDL**; Wikimedia strictly enforces a unique descriptive `User-Agent` (`DayPulse/1.0 (university project)`) and fair-use serial requests with client-side caching (DayPulse caches summaries 24 hours).

## News Headlines & Articles — Curated RSS Feeds
- **Checked:** 2026-12-05
- **Default Feed Catalog (`src/main/resources/data/feeds.json`):**
  - The Daily Star (Bangladesh): `https://www.thedailystar.net/news/bangladesh/rss.xml`
  - Prothom Alo English (Bangladesh): `https://en.prothomalo.com/feed`
  - BBC News Asia & World: `https://feeds.bbci.co.uk/news/world/asia/rss.xml`, `https://feeds.bbci.co.uk/news/world/rss.xml`
  - NPR World: `https://feeds.npr.org/1004/rss.xml`
  - Ars Technica: `https://feeds.arstechnica.com/arstechnica/index`
- **Attribution & Integrity:** Articles preserve source name, URL link (opening externally via system browser), and clear non-judgmental writing-style signal disclaimers. Paywalls and anti-bot checks are never bypassed.




