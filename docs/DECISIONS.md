# DayPulse Architecture & Design Decisions

## Phase 0 — Setup & Design System

1. **Java 21 LTS Target + Automatic JavaFX Profile (`pom.xml`)**
   - The host machine has JDK 21 LTS (`21.0.12.1`) and JDK 17 LTS installed, while Homebrew's `mvn` wrapper defaults to JDK 27 when `JAVA_HOME` is unset.
   - `pom.xml` sets `<maven.compiler.release>21</maven.compiler.release>` and defaults `<javafx.version>` to `21.0.5` (LTS). A Maven `<jdk>[25,)</jdk>` profile automatically selects JavaFX `27.0.1` if Maven executes on JDK 25+, so `mvn javafx:run` works reliably both under `JAVA_HOME` JDK 21 and default `mvn`.

2. **Classpath Execution Mode (`Launcher`)**
   - Per project constraints, no `module-info.java` is used.
   - `javafx-maven-plugin` (`0.0.8`) is configured with `<runtimePathOption>CLASSPATH</runtimePathOption>` and points to `com.daypulse.app.Launcher`, a non-`Application` entry point that delegates to `DayPulseApp.launchApp(args)`. This avoids JavaFX's `Application`-subclass module-path startup error while preserving full access to `javafx-controls`, `javafx-graphics`, `javafx-web`, and `javafx-media`.

3. **Static TrueType Fonts + Bundled Licenses (`src/main/resources/fonts/`)**
   - JavaFX Prism renders static `.ttf` files consistently across macOS, Windows, and Linux, whereas variable font axes are not uniformly supported in JavaFX 21.
   - Bundled static weights of **Inter** (`Regular`, `Medium`, `SemiBold`, `Bold`) for UI and **Source Serif 4** (`Regular`, `Semibold`, `Bold`) for editorial headers and large numerals, along with their SIL Open Font License 1.1 files (`Inter-OFL.txt`, `SourceSerif4-OFL.txt`).

4. **Theme Architecture & Simulated Glass Surfaces**
   - JavaFX lacks native backdrop blur on translucent regions; `GlassPane` and `Card` simulate glass using top-to-bottom translucent linear gradients, 1 px borders, and Gaussian drop shadows.
   - `dark.css` and `light.css` define semantic `-dp-*` lookup color variables consumed by `base.css` and `components.css`, making theme switching instantaneous and isolated.

5. **Vector Iconography (`SVGPath`)**
   - All dock, header, and overlay icons are built via `javafx.scene.shape.SVGPath` in `com.daypulse.ui.Icons`, avoiding third-party icon libraries while remaining crisp at any display DPI.

6. **WebView Hardening (`WebViewFactory` & `HtmlEscape`)**
   - All `WebView` panels disable JavaScript (`setJavaScriptEnabled(false)`), escape dynamic strings with `HtmlEscape.escape(...)`, and intercept link clicks using W3C DOM `click` listeners plus a `locationProperty` navigation guard so allowed `http://`/`https://` links open exclusively in the OS browser via `HostServices`.

## Phase 1 — Core Engine

7. **Explicit Redirect Loop & Streaming Byte Cap in `JdkHttpGateway`**
   - Rather than relying on `HttpClient`'s implicit `Redirect.NORMAL` (whose hop limit uses a global system property and buffers unbounded strings before inspection), `JdkHttpGateway` configures `Redirect.NEVER` and handles up to 5 redirect hops manually, validating every `Location` target against `http`/`https` and enforcing the 3 MB body cap while streaming.

8. **Gson `java.time` Adapters & Defensive Record Sanitization**
   - `JsonStore` registers explicit `TypeAdapter` instances for `Instant`, `LocalDate`, `LocalTime`, and `ZoneId` to avoid JDK module-access failures (`InaccessibleObjectException`).
   - `Settings.sanitized()` repairs null fields (from partial JSON edits) and clamps `caffeineHalfLifeHours` (`3.0–8.0`) and `textScalePercent` (`90–130`).

9. **Proportional `em` Typography for 90–130% Text Scaling**
   - `base.css` defines `.type-12` through `.type-72` in `em` units relative to `.root`'s `14px` baseline so adjusting the Settings text-size slider scales the entire UI proportionally via root `-fx-font-size`.

10. **Meaningful Daily Streak Definition (`DailyRecord` & `StreakTracker`)**
    - A day counts toward the streak when at least one meaningful action is recorded (`viewedPulse`, `drinksLogged > 0`, `articlesRead > 0`, `focusSessionsCompleted > 0`, `recipesScaled > 0`, or `listeningSeconds >= 600`). Corrupt vault/cache files are quarantined into `~/.daypulse/quarantine/` instead of crashing startup.

## Phase 2 — Morning Pulse

11. **Dual-TTL Decorator (`CachedWeatherProvider`)**
    - Open-Meteo Forecast (`forecast_days=2`) and Air Quality (`pm2_5`, `us_aqi`) are fetched separately and cached under distinct namespaces (`15 min` vs `30 min` TTL per spec), then joined by local hour into `WeatherSnapshot`. If offline, stale entries serve cleanly with `fromCache = true` and a `"Last updated"` indicator.

12. **Contiguous 2-Hour Commute Scoring (`CommuteAdvisor`)**
    - Scans sliding 2-hour contiguous windows (120 min, exceeding the 60 min minimum; 1-hour fallback if fewer than 2 hours exist) across the next 24 h, scoring lower US AQI, lower precipitation probability, configurable temperature comfort (`18–27 °C` default), UV <= `6.0`, and a daylight bonus.

13. **Pooled-Particle Living Sky (`SkyRenderer`)**
    - Stars (90), clouds (16), and raindrops (160) are pre-allocated once to eliminate per-frame allocations inside `AnimationTimer`, capping updates at 30 FPS when off Morning Pulse and pausing completely when minimized or under Reduce Motion.

## Phase 3 — Vitality & Focus

14. **Caffeine Pharmacokinetics Simplification (`CaffeineModel`)**
    - Uses instant absorption at `consumedAt` with configurable half-life (`3.0–8.0 h`, default `5.0 h`): `C(t) = sum(dose * 0.5^((t - t_dose)/halfLife))`. Early-morning bedtimes before `06:00` roll onto the next calendar day so late sleepers see accurate bedtime projections.
    - `SleepVerdict` grades bedtime levels as `GREAT` (`<= 60%` of sleep threshold), `OK` (`<= 100%`), or `RISKY` (`> 100%`, default `50 mg` threshold).

15. **Polymorphic Beverage Catalog (`Beverage` & `BeverageCatalog`)**
    - Seeds `~/.daypulse/beverages.json` from bundled `resources/data/beverages.json` so users can customize defaults while the code operates polymorphically over `Tea`, `Espresso`, `IcedCoffee`, `EnergyDrink`, and `CustomDrink`.

## Phase 4 & Phase 5 — SoundPulse Foundations (Historical Notes)

16. **`AudioBackend` Seam & MediaPlayer Resource Discipline**
    - `PlayerEngine` delegates all media calls to the `AudioBackend` interface (`JavaFxAudioBackend` in production, `FakeAudioBackend` in unit tests).
    - `JavaFxAudioBackend` holds a strong reference to `activePlayer` (preventing GC stops) and explicitly calls `dispose()` before every `MediaPlayer` replacement, reapplying volume, mute, 10-band EQ (`-24..+12 dB`), and 64-band `AudioSpectrumListener` (`-60 dB` threshold).

17. **Off-Thread Spectrum Isolation (`SpectrumNormalizer`)**
    - Because JavaFX invokes `AudioSpectrumListener.spectrumDataUpdate(...)` on a native media thread and reuses `float[] magnitudes`, `JavaFxAudioBackend` copies and normalizes raw dB magnitudes immediately to `0.0..1.0` before marshaling onto the FX thread via `Platform.runLater`.

18. **Radio Browser Discovery & Codec Filtering (`RadioBrowserSource`)**
    - Discovers active mirrors via `all.api.radio-browser.info` DNS lookup with static mirror fallbacks, filters out codecs unsupported by JavaFX Media (e.g., OGG/Opus/FLAC unless HLS), caches directory responses for 15 minutes, and asynchronously pings `/json/url/{stationuuid}` per Radio Browser etiquette.

19. **Unified Radio Persistence (`StationVaultStore` & `M3uCodec`)**
    - Persists favorite radio stations, 6 quick-tune preset slots (populated automatically from favorites), and a deduplicated 20-entry listening history under `~/.daypulse/`, paired with UTF-8 `#EXTM3U` import/export via `M3uCodec`.

20. **Thumbnail-Only Logo Cache & Adaptive Accent Tinting (`ArtworkCache`, `ArtColorExtractor`)**
    - `ArtworkCache` downloads bounded station favicon images (`<= 2 MB`, 7-day TTL) into `~/.daypulse/cache/artwork/` over `HttpGateway` and explicitly refuses to persist HTML pages or remote audio streams.
    - `ArtColorExtractor` extracts dominant colors via `PixelReader`—filtering out near-black, near-white, and desaturated pixels—to tint visualizers and gradient fallbacks deterministically when a station lacks a favicon.

21. **Data-Driven Weather Radio Moods (`WeatherMoodMapper` & `mood-tags.json`)**
    - `WeatherMoodMapper` loads weather/phase mood pairings from `/data/mood-tags.json`, powering the clickable mood chip on `MorningPulseModule` (`MoodSoundtrackRequested`) to pick the highest-rated working radio station matching the current weather and solar phase.

## Phase 6 — CookShift

23. **Polymorphic Recipe Sources & Schema.org Extraction (`TheMealDbRecipeSource`, `RecipeScraper`)**
    - Both classes implement `RecipeSource` and normalize results into the immutable `Recipe` record (`Ingredient` + `RecipeStep`).
    - `RecipeScraper` prefers JSON-LD (`@type` matching `"Recipe"` inside root objects, root arrays, and `@graph`, including `HowToStep`/`HowToSection` and `ISO-8601` durations), falls back to Jsoup semantic HTML selectors, and rejects HTTP 401/402/403 or CAPTCHA/bot challenge pages cleanly without bypassing paywalls or anti-bot gates.

24. **Open Food Facts Endpoint Routing (`OpenFoodFactsClient`, `NutritionService`)**
    - Because `/api/v2/search?search_terms=...` currently gates keyword searches behind an Open Food Facts account page, `OpenFoodFactsClient` routes keyword queries to the public `https://search.openfoodfacts.org/search` JSON endpoint (`fields` filtered, 24 h cache TTL via `Vault`) and supports v2 product barcode JSON lookups, always pairing output with the bundled USDA/staple baseline and ODbL disclaimer.

25. **Synchronized Backward-Scheduled Kitchen Timeline (`TimelineScheduler`, `TimelineRunner`, `TimelineCanvas`)**
    - Aligns 1+ dishes so every lane finishes together at `T_max = max(D_i)` (`startOffset = T_max - D_i`), merges overlapping non-passive steps into busy-moment warnings, and drives live alerts that chime (`AudioClip`), duck `PlayerEngine` (`0.35`, `2.2s`), and publish `DayPulseEvent.KitchenAlertFired`.

## Phase 7 — VeriRead

26. **XML Feed Parsing & Pure-Text Article Extraction (`FeedService`, `ArticleExtractor`)**
    - Parses configurable RSS 2.0 / Atom feeds (`feeds.json`) strictly with `Jsoup.parse(xml, "", Parser.xmlParser())`, supporting 2-digit and 4-digit RFC-1123 and ISO-8601 publication timestamps and 15-minute `Vault` caching.
    - `ArticleExtractor` prefers schema.org `NewsArticle` JSON-LD + semantic `<article>` containers before falling back to a link-penalized paragraph-density heuristic, strips navigation/ads/comments, and renders prose in pure JavaFX `TextFlow` without injecting external HTML into WebViews; outbound URLs open via `HostServices`.

27. **Five Polymorphic Writing-Style Signal Axes (`AnalysisAxis`, `LanguageAnalyzer`, `RadarChartCanvas`)**
    - Models all five dimensions (`SensationalismAxis`, `EmotionalIntensityAxis`, `HeadlineBodyMismatchAxis`, `AttributionAxis`, `BalanceHedgingAxis`) as concrete subclasses of `AnalysisAxis` evaluated polymorphically by `LanguageAnalyzer`.
    - Strictly labels outputs as **"Language signals"** (writing-style patterns normalized per 100 words alongside an explicit disclaimer) rather than factual judgments or ratings. Clicking any axis or pentagon vertex highlights the exact matched trigger phrases inside `Article Reader`.

28. **Serial Wikimedia REST Summaries (`EntityExtractor`, `WikipediaService`)**
    - Extracts up to 3 capitalized multi-word entity candidates and queries `en.wikipedia.org/api/rest_v1/page/summary/` sequentially using DayPulse's descriptive `User-Agent` and 24-hour disk caching, handling `standard`, `disambiguation`, and HTTP `404` states cleanly.

29. **Calibrated ORP RSVP Reader (`RsvpController`)**
    - Computes optimal fixation letters (`computeOrpIndex`) and punctuation/long-word timing multipliers (`1.4x` clause, `1.9x` sentence end, `1.25x` >= 9 letters), driven strictly by elapsed nanoseconds in `AnimationTimer` (`200–600 WPM`, step `25`) without sleeping threads.

## Phase 8 — Daily Digest, Cross-Module Polish & Packaging

30. **Zero-Network Digest Generation & Defense-in-Depth XSS Sanitization (`DigestBuilder`, `DigestOverlay`)**
    - `DigestBuilder` compiles a standalone HTML5 document containing inlined `digest.css`, `print.css`, metrics, inline `<svg>` sparkline, sorted workspace cards, and attribution links (`<meta http-equiv="Content-Security-Policy" content="default-src 'none'; style-src 'unsafe-inline'; img-src 'none'; script-src 'none';">`).
    - Every dynamic field passes through `HtmlEscape.escape(...)` in module contributors AND Jsoup `Safelist` cleaning in `DigestBuilder.sanitizeSectionHtml(...)`, ensuring scraped content cannot inject scripts, event handlers, or network fetches in either the sandboxed `WebView` or exported `.html` files.

31. **Non-Intrusive Focus Audio & Break Attenuation (`MoodSoundtrackRequested.switchWorkspace`, `PlayerEngine.setSustainedAttenuation`)**
    - `DayPulseEvent.MoodSoundtrackRequested` carries `boolean switchWorkspace`: Morning Pulse's mood chip (`true`) navigates to SoundPulse, while Vitality's Deep Focus sprint toggle (`false`) starts background focus tracks without pulling the user away from their timer.
    - `PlayerEngine` separates `sustainFactor` (for break lowering) from transient alert `duckFactor` (2.2 s chime ducking), publishing `ListeningLogged` heartbeats to `StreakTracker`.

## Phase 9 — Polish, Performance, Accessibility & Production Readiness

32. **WCAG AA Contrast Tokens & Full-Control Keyboard Focus Rings (`dark.css`, `light.css`, `base.css`, `components.css`)**
    - Raised `-dp-text-subtle` contrast above 5.0:1 on both `#0B1020` (`#808BA6`) and `#F7F4EE` (`#5D677B`), and split `.dp-primary-btn` ink via `-dp-primary-btn-text` (`#0B1020` on `#FFB86B` dark amber, `#FFFFFF` on `#B45309` light amber for `> 5.0:1` contrast).
    - Extended `:focused` ring styling to sliders, combo boxes, check boxes, text fields, list views, menu buttons, tab headers, and the keyboard-activatable `MiniPlayer`, paired with `setAccessibleText` labels across non-text controls.

33. **Low-Allocation Canvas Loops & Minimize / Reduce-Motion Discipline (`SkyRenderer`, `Visualizer`, `FocusRingCanvas`, `ShellController`)**
    - Replaced per-frame `Color.web` / `Color.rgb` / `Color.interpolate` / gradient / `Font` allocations in `SkyRenderer`, `BarsVisualizer`, `CircularVisualizer` (precomputed trig + 48-spoke palette LUT), `WaveVisualizer`, and `FocusRingCanvas` with static constants and dirty-checked cached paints.
    - Guarded `ShellController.windowMinimized` so preference updates while iconified never restart background timers, stopped `SoundPulseModule`'s `AnimationTimer` whenever `Reduce Motion` is active, and added a 1.5 s snapshot fade crossfade (`crossfadeTheme`) on automatic or manual theme shifts (respecting `Reduce Motion`).

34. **Unified City Propagation & Live Audio/Timeline Sync (`MorningPulseModule`, `CookShiftModule`, `VeriReadModule`, `SoundPulseModule`)**
    - Wired `SettingsChanged` and `WeatherUpdated` across modules: changing home city now refreshes Morning Pulse forecasts (even before `loadedCity` finishes), updates `VitalityModule` sunrise/sunset daylight bands, aligns `CookShiftModule`'s Kitchen Timeline clock to the city timezone, refreshes `VeriReadModule`'s relative timestamps/loading indicator, and updates SoundPulse's clickable `"City Mood"` chip.
    - Added macOS native bundle packaging (`scripts/package-macos.sh`) alongside complete Mermaid architecture diagrams (`docs/ARCHITECTURE.md`) and examiner defense notes (`docs/VIVA_NOTES.md`).

## Phase 10 — Radio-Only SoundPulse Refinement (`radio-only` branch)

35. **Key-Free Radio-Only Architecture (`Station`, `StationSource`, `CuratedStationSource`)**
    - Removed file-based local scanning, third-party key stores, and track queue/shuffle/repeat mechanics so DayPulse functions as a cohesive zero-key live radio companion without storing secrets or managing file-tree libraries.
    - Introduced the immutable `Station` record and `StationSource` interface implemented by `RadioBrowserSource` (live directory) and `CuratedStationSource` (bundled 20-station catalog checked reachable against live stream headers on `2026-12-05`).
    - Simplified `PlayerEngine` to manage live station tuning, exponential reconnect backoff (`1, 2, 4, 8 s`, max 5 tries) with a `"Try a similar station"` action, daily per-station listening stats in `DailyRecord`, 6 quick-tune favorite presets (`1–6`), and a visual FM dial (`TuningDialCanvas`) with non-audio shimmer while buffering.

36. **Native JavaFX Stream Metadata Without Custom ICY Parsing (`JavaFxAudioBackend`)**
    - Observed live Shoutcast/Icecast HTTP streams rely on inline byte-interleaved ICY metadata frames that require custom socket framing if parsed manually. Per design constraints, `JavaFxAudioBackend` listens strictly to JavaFX `Media.getMetadata()` changes (`MapChangeListener`) to surface native container/stream song titles when exposed by JavaFX Media, and cleanly omits the song-title banner otherwise without adding a custom ICY stream parser.








