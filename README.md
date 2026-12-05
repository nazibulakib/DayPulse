# DayPulse

**DayPulse** is a calm, local-first all-in-one JavaFX desktop companion built with Java 21 LTS compatibility, pure Java + CSS UI architecture (zero FXML, zero third-party UI libraries), and core Object-Oriented Programming patterns.

## Five Workspaces + Daily Life Digest

1. **Morning Pulse (`Ctrl+1`)** — Live weather, PM2.5 / US AQI, 24-hour strip chart (`Canvas`), best contiguous outdoor window (`CommuteAdvisor`), pooled-particle Living Sky animation, debounced city search, and clickable mood soundtrack chip.
2. **VeriRead (`Ctrl+2`)** — Curated XML RSS reader (`feeds.json` via Jsoup XML parser), distraction-free JSON-LD / paragraph-density article extraction (`TextFlow`, no HTML in WebView), 5-axis polymorphic **"Language signals"** radar with clickable phrase highlighting, Wikimedia REST context cards, and an `AnimationTimer` 200–600 WPM RSVP ORP speed reader.
3. **CookShift (`Ctrl+3`)** — TheMealDB API + schema.org JSON-LD recipe URL scraper, fraction-friendly parser & scaler (`1–12+` servings, Imperial ↔ Metric), Air Fryer converter (`-25 °F` / `-20%` time), dietary ingredient substituter, Open Food Facts (ODbL) nutrition estimation, and synchronized multi-dish backward-scheduled Kitchen Timeline with ducked chimes.
4. **Vitality & Focus (`Ctrl+4`)** — Caffeine decay curve (`C(t) = Σ d·0.5^((t - t_i)/h)`) with bedtime safety verdict (`Great`, `OK`, `Risky`), "If I have another right now" dashed preview, 25m / 50m Deep Focus sprints, focus music trigger, and break volume lowering.
5. **SoundPulse (`Ctrl+5`)** — Unified `PlayerEngine` (`AudioBackend` abstraction), local MP3/M4A/WAV scanner, live Radio Browser directory (`all.api.radio-browser.info` mirror discovery + codec filter), optional Jamendo CC v3.0 browser, drag-reorder queue, playlists, favorites, UTF-8 `.m3u` import/export, 10-band `AudioEqualizer`, 64-band `AudioSpectrumListener` 3-mode visualizer, artwork cache + `PixelReader` accent extraction, and floating `MiniPlayer`.
6. **Daily Life Digest (`Ctrl+D`)** — Slide-over sandboxed `WebView` (`JavaScript` disabled, outbound links intercepted to OS browser via `HostServices`), inline CSS + `print.css` + inline `<svg>` chart, **Export `.html`** (zero external requests), and **Print**.

## Shortcuts

- `Ctrl+1..5`: Switch workspaces
- `Ctrl+D`: Toggle Daily Digest
- `Ctrl+Shift+D`: Toggle Dev / Demo Panel (weather, AQI, time-of-day, simulate offline)
- `Esc`: Close overlays
- `Space`, `Left/Right`, `Up/Down`, `M` (outside text inputs): Player controls

## Quick Start

Requires **JDK 21 LTS** (or JDK 25+ via the auto-activated `jdk25-plus-javafx` Maven profile) and **Maven**.

```bash
# Run full automated test suite (offline deterministic)
mvn test

# Include @Tag("live") network integration tests
mvn test -Dtest.excludedGroups=none

# Launch desktop application
mvn javafx:run
```

## Optional Jamendo Client ID

DayPulse runs cleanly with **zero API keys**. To enable optional on-demand Creative Commons music search in **SoundPulse -> Jamendo**, add a free Read-Only Client ID (`https://devportal.jamendo.com/`) in any of three places:
- **SoundPulse -> Jamendo -> Setup Card**
- **Settings (gear icon) -> Optional Jamendo Client ID**
- `~/.daypulse/secrets.json` (`"jamendoClientId"`) or env var `DAYPULSE_JAMENDO_CLIENT_ID`

## Packaging (`jpackage`)

Run the included macOS packaging script (which builds `target/mods/` and bundles a native `DayPulse.app` via JDK `jpackage` using [daypulse-icon.png](file:///Users/nazibulislam/Documents/DayPulse/src/main/resources/images/icon/daypulse-icon.png)):

```bash
chmod +x scripts/package-macos.sh
./scripts/package-macos.sh          # creates dist/DayPulse.app
# ./scripts/package-macos.sh dmg    # optional installer image
```

## Project Structure & Documentation

- `src/main/java/com/daypulse/` — `app`, `core`, `module`, `weather`, `read`, `cook`, `vitality`, `sound`, `web`, `data`, `net`, `ui`, `util`
- `src/main/resources/` — CSS themes (`dark.css`, `light.css`, `base.css`, `components.css`), fonts (`Inter`, `Source Serif 4`), audio chime, web templates, and static data catalogs
- `screenshots/` — Presentation screenshots folder for lab submission
- [Architecture & Sequence Diagrams](file:///Users/nazibulislam/Documents/DayPulse/docs/ARCHITECTURE.md)
- [Examiner Viva Notes](file:///Users/nazibulislam/Documents/DayPulse/docs/VIVA_NOTES.md)
- [Engineering Decisions](file:///Users/nazibulislam/Documents/DayPulse/docs/DECISIONS.md)
- [Data Sources & Attribution](file:///Users/nazibulislam/Documents/DayPulse/docs/DATA_SOURCES.md)

*(Data and cache directories reside exclusively under `~/.daypulse/`. Zero analytics or telemetry.)*
