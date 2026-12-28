# DayPulse

A local-first Java 21 and JavaFX desktop companion combining weather and commute planning, RSS and article reading with RSVP speed-reading, recipe scaling, caffeine and study focus tracking, and live audio playback in one window.

Built in pure Java and CSS (no FXML and no third-party UI widget libraries) with zero required API keys.

## Features

### 1. Morning Pulse (`Ctrl+1`)
- Live weather forecast, PM2.5, and US AQI from Open-Meteo (`OpenMeteoWeatherProvider`)
- Interactive 24-hour temperature, precipitation, and AQI strip chart (`Canvas`)
- Best contiguous outdoor window and gear suggestions (`CommuteAdvisor`)
- Time-of-day and weather-driven Living Sky backdrop with debounced city search and mood soundtrack chip

### 2. VeriRead (`Ctrl+2`)
- Configurable RSS/Atom headline reader (`feeds.json`) parsed via Jsoup XML parser
- Distraction-free article extraction (`TextFlow`, no arbitrary HTML in `WebView`)
- 5-axis writing-style analyzer (`SensationalismAxis`, `EmotionalIntensityAxis`, `HeadlineBodyMismatchAxis`, `AttributionAxis`, `BalanceHedgingAxis`) with clickable phrase highlighting
- Wikimedia REST API context cards and a 200–600 WPM RSVP ORP speed reader

### 3. CookShift (`Ctrl+3`)
- Recipe search via TheMealDB API and schema.org JSON-LD URL scraping (`RecipeScraper`)
- Fraction-friendly ingredient parser and serving scaler with Imperial/Metric conversion
- Air Fryer converter (`-25 °F` / `-20%` time) and dietary ingredient substitutions
- Per-serving nutrition estimates via Open Food Facts and multi-dish Kitchen Timeline scheduling

### 4. Vitality & Focus (`Ctrl+4`)
- Exponential caffeine decay curve (`C(t) = Σ d·0.5^((t - t_i)/h)`) with bedtime safety verdict (`Great`, `OK`, `Risky`)
- "If I have another right now" curve preview across preset and custom beverages
- 25-minute and 50-minute Deep Focus sprint timer with automatic break transitions and player volume attenuation

### 5. SoundPulse (`Ctrl+5`)
- Unified `PlayerEngine` (`AudioBackend` abstraction) supporting local MP3/M4A/WAV libraries, live Radio Browser directory streams, and optional Jamendo Creative Commons search
- Drag-reorder playback queue, saved playlists, favorites, and UTF-8 `.m3u` import/export
- 10-band equalizer, 64-band 3-mode audio spectrum visualizer, artwork cache with dominant color extraction, and floating `MiniPlayer`

### 6. Daily Life Digest (`Ctrl+D`)
- Slide-over sandboxed `WebView` (`JavaScript` disabled; outbound links routed to the OS browser)
- Inline CSS, print stylesheet, and inline `<svg>` summary chart
- One-click standalone `.html` export and print support

## Tech Stack

- **Language:** Java 21 LTS (with `jdk25-plus-javafx` Maven profile for JDK 25+)
- **UI:** JavaFX `21.0.5` (`javafx-controls`, `javafx-graphics`, `javafx-web`, `javafx-media`) + CSS
- **Libraries:** Gson `2.11.0`, Jsoup `1.23.2`
- **Testing:** JUnit Jupiter `5.11.4`
- **APIs:** Open-Meteo (Forecast, Air Quality, Geocoding), Wikimedia REST v1, TheMealDB v1, Open Food Facts, Radio Browser, RSS/Atom feeds, and optional Jamendo v3.0

## Getting Started

### Prerequisites
- **JDK 21** (or newer)
- **Maven 3.8+**

### Run the Application
```bash
git clone https://github.com/<your-username>/DayPulse.git
cd DayPulse
mvn javafx:run
```

### Run Tests
```bash
# Run offline unit and integration tests (excludes @Tag("live") tests)
mvn test

# Include live network smoke tests
mvn test -Dtest.excludedGroups=none
```

### Optional Jamendo Client ID
DayPulse runs out of the box with zero API keys. To enable Jamendo Creative Commons music search in **SoundPulse -> Jamendo**, provide a free Read-Only Client ID from the Jamendo Developer Portal in any of these places:
- **SoundPulse -> Jamendo -> Setup Card**
- **Settings -> Optional Jamendo Client ID**
- `~/.daypulse/secrets.json` (`"jamendoClientId"`) or environment variable `DAYPULSE_JAMENDO_CLIENT_ID`

## Keyboard Shortcuts

| Shortcut | Action |
| --- | --- |
| `Ctrl+1` – `Ctrl+5` | Switch between workspaces |
| `Ctrl+D` | Toggle Daily Life Digest |
| `Ctrl+Shift+D` | Toggle Dev / Demo Panel (weather, AQI, time-of-day, offline simulation) |
| `Esc` | Close active overlay |
| `Space`, `Left`/`Right`, `Up`/`Down`, `M` | Player play/pause, seek, volume, and mute (outside text inputs) |

## Packaging (macOS)

Build a standalone macOS `.app` or `.dmg` bundle using JDK `jpackage`:

```bash
chmod +x scripts/package-macos.sh
./scripts/package-macos.sh          # builds dist/DayPulse.app
./scripts/package-macos.sh dmg      # builds dist/DayPulse-*.dmg
```

## Project Structure

```text
src/main/java/com/daypulse/
├── app/        # Launcher, JavaFX Application, AppContext, ShellController
├── core/       # Event bus, base module, settings, daily records, streaks
├── module/     # Five workspace views and overlays
├── weather/    # Open-Meteo client, caching, commute advisor, Living Sky state
├── read/       # RSS reader, article extractor, 5-axis analyzer, RSVP, Wikipedia
├── cook/       # Recipe sources, scraper, scaler, nutrition, kitchen timeline
├── vitality/   # Caffeine decay model, beverage hierarchy, focus timer
├── sound/      # Player engine, equalizer, spectrum, radio/local/Jamendo sources
├── web/        # HTML digest builder, escaping, sandboxed WebView factory
├── data/       # Vault storage, atomic file I/O, JSON & TTL cache stores
├── net/        # HttpGateway abstraction and JDK HttpClient implementation
├── ui/         # Custom JavaFX controls, charts, dock, motion, visualizers
└── util/       # Logging, time utilities, custom checked exceptions
```

All user settings, caches, playlists, and daily records are stored locally under `~/.daypulse/`. No analytics or telemetry are collected.
