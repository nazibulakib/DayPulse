# DayPulse

**DayPulse** is a calm, local-first all-in-one JavaFX desktop companion built with Java 21 LTS compatibility, pure Java + CSS UI architecture (zero FXML, zero third-party UI libraries), core Object-Oriented Programming patterns, and **zero required API keys**.

## Five Workspaces + Daily Life Digest

1. **Morning Pulse (`Ctrl+1`)** — Live weather, PM2.5 / US AQI, 24-hour strip chart (`Canvas`), best contiguous outdoor window (`CommuteAdvisor`), pooled-particle Living Sky animation, debounced city search, and a clickable weather-mood radio chip.
2. **VeriRead (`Ctrl+2`)** — Curated XML RSS reader (`feeds.json` via Jsoup XML parser), distraction-free JSON-LD / paragraph-density article extraction (`TextFlow`, no HTML in WebView), 5-axis polymorphic **"Language signals"** radar with clickable phrase highlighting, Wikimedia REST context cards, and an `AnimationTimer` 200–600 WPM RSVP ORP speed reader.
3. **CookShift (`Ctrl+3`)** — TheMealDB API + schema.org JSON-LD recipe URL scraper, fraction-friendly parser & scaler (`1–12+` servings, Imperial ↔ Metric), Air Fryer converter (`-25 °F` / `-20%` time), dietary ingredient substituter, Open Food Facts (ODbL) nutrition estimation, and synchronized multi-dish backward-scheduled Kitchen Timeline with ducked chimes.
4. **Vitality & Focus (`Ctrl+4`)** — Caffeine decay curve (`C(t) = Σ d·0.5^((t - t_i)/h)`) with bedtime safety verdict (`Great`, `OK`, `Risky`), "If I have another right now" dashed preview, 25m / 50m Deep Focus sprints, optional focus radio trigger (mood or preset `1–6`), and break volume lowering.
5. **SoundPulse Radio (`Ctrl+5`)** — Live internet radio tuner (`AudioBackend` + `StationSource`), Radio Browser live directory (`all.api.radio-browser.info` mirror discovery) + bundled 20-station offline fallback catalog (`curated-stations.json`), tabs (`For You`, `Bangladesh`, `Genres`, `Countries`, `Languages`, `Search`, `Favorites`, `History`), HTTPS / codec / min-bitrate filtering, 6 quick-tune presets (`1–6`), FM tuning-dial animation, pulsing `LIVE` badge, 10-band `AudioEqualizer`, 64-band `AudioSpectrumListener` 3-mode visualizer, M3U favorites import/export, exponential reconnect backoff (`1, 2, 4, 8 s`, max 5 tries), and floating radio `MiniPlayer`.
6. **Daily Life Digest (`Ctrl+D`)** — Slide-over sandboxed `WebView` (`JavaScript` disabled, outbound links intercepted to OS browser via `HostServices`), inline CSS + `print.css` + inline `<svg>` chart, stations listened / minutes / top station summary, **Export `.html`** (zero external requests), and **Print**.

## Shortcuts

- `Ctrl+1..5`: Switch workspaces
- `Ctrl+D`: Toggle Daily Digest
- `Ctrl+Shift+D`: Toggle Dev / Demo Panel (weather, AQI, time-of-day, simulate offline)
- `Esc`: Close overlays
- `1..6` (when SoundPulse is focused, outside text fields): Quick-tune favorite preset slot `1–6`
- `Space`, `Up/Down`, `M` (outside text inputs): Radio play/pause, volume, and mute

## Quick Start (Zero API Keys Required)

DayPulse works completely out of the box with **zero API keys, client IDs, or accounts**. Requires **JDK 21 LTS** (or JDK 25+ via the auto-activated `jdk25-plus-javafx` Maven profile) and **Maven**:

```bash
# Run full automated test suite (offline deterministic)
mvn test

# Include @Tag("live") network integration tests
mvn test -Dtest.excludedGroups=none

# Launch desktop application
mvn javafx:run
```

## Packaging (`jpackage`)

Run the included macOS packaging script (which builds `target/mods/` and bundles a native `DayPulse.app` via JDK `jpackage` using [daypulse-icon.png](file:///Users/nazibulislam/Documents/DayPulse/src/main/resources/images/icon/daypulse-icon.png)):

```bash
chmod +x scripts/package-macos.sh
./scripts/package-macos.sh          # creates dist/DayPulse.app
# ./scripts/package-macos.sh dmg    # optional installer image
```

## Project Structure & Documentation

- `src/main/java/com/daypulse/` — `app`, `core`, `module`, `weather`, `read`, `cook`, `vitality`, `sound`, `web`, `data`, `net`, `ui`, `util`
- `src/main/resources/` — CSS themes (`dark.css`, `light.css`, `base.css`, `components.css`), fonts (`Inter`, `Source Serif 4`), audio chime, web templates, and static data catalogs (`curated-stations.json`, `feeds.json`, etc.)
- `screenshots/` — Presentation screenshots folder for lab submission
- [Architecture & Sequence Diagrams](file:///Users/nazibulislam/Documents/DayPulse/docs/ARCHITECTURE.md)
- [Examiner Viva Notes](file:///Users/nazibulislam/Documents/DayPulse/docs/VIVA_NOTES.md)
- [Engineering Decisions](file:///Users/nazibulislam/Documents/DayPulse/docs/DECISIONS.md)
- [Data Sources & Attribution](file:///Users/nazibulislam/Documents/DayPulse/docs/DATA_SOURCES.md)

*(All preferences, favorites, presets, radio history, and cache directories reside exclusively under `~/.daypulse/`. Zero analytics or telemetry.)*
