# DayPulse Examiner & Viva Defense Notes

This guide maps every core Object-Oriented Programming (OOP) concept, Java language feature, and software design pattern used in DayPulse directly to concrete source classes, followed by likely examiner questions and crisp, student-defendable answers.

---

## 1. OOP Concepts -> Exact Classes

| Concept | Where It Appears in DayPulse | Why This Choice Works |
|---|---|---|
| **Encapsulation** | `PlayerEngine`, `Vault`, `CaffeineModel`, `PlaybackQueue`, `SecretsStore`, `Settings` | Internal mutable state (active `MediaPlayer`, queue index, ducking factor, secret keys) is `private` and changed only through validated public methods, preserving invariants such as atomic disk writes and volume bounds (`[0.0, 1.0]`). |
| **Inheritance (`abstract` base classes)** | `DayPulseModule` (`MorningPulseModule`, `VeriReadModule`, `CookShiftModule`, `VitalityModule`, `SoundPulseModule`)<br>`Track` (`LocalTrack`, `RemoteTrack`, `RadioStationTrack`)<br>`AnalysisAxis` (5 signal subclasses)<br>`Beverage` (`Tea`, `Espresso`, `IcedCoffee`, `EnergyDrink`, `CustomDrink`)<br>`Visualizer` (`BarsVisualizer`, `CircularVisualizer`, `WaveVisualizer`) | Shared identity, common helpers, and invariant contracts live once in the superclass while letting each subtype specialize only its distinct behavior (`buildView()`, `isSeekable()`, `score()`, `drawFrame()`). |
| **Polymorphism** | `ShellController` & `ModuleRegistry` hold `DayPulseModule` references<br>`PlayerEngine` operates on `Track` without downcasting for play/duration/seekability<br>`LanguageAnalyzer` iterates `List<AnalysisAxis>` calling `score(article)`<br>`SoundPulseModule` switches between `Visualizer` subtypes cleanly | Adding a 6th workspace, a 4th visualizer, or a 6th language signal requires zero `if/else` type chains in the callers—just registering a new subclass instance. |
| **Interfaces & Abstraction** | `DigestContributor`, `HttpGateway`, `WeatherProvider`, `MusicSource`, `AudioBackend`, `RecipeSource`, `MoodMapper` | Decouples high-level business logic from OS/network/audio runtime details so deterministic unit tests can inject `FakeHttpGateway`, `FakeAudioBackend`, or fixture providers with zero real network or sound card access. |
| **Composition over Inheritance** | `AppContext` holds `Vault`, `HttpGateway`, `AppEventBus`, `PlayerEngine`, and services; `ShellController` composes `SkyRenderer`, `FloatingDock`, `MiniPlayer`, `DigestOverlay`, `SettingsOverlay` | Avoids fragile deep inheritance trees and lets modules share one `Clock`, `Vault`, and `PlayerEngine` cleanly. |
| **Generics** | `CacheStore<T>`, `Result<T>`, `AppEventBus.subscribe(Class<T>, Consumer<T>)`, `ListCell<T>` | Provides compile-time type safety across cached records (`WeatherSnapshot`, `Article`, `Recipe`), type-safe result wrappers, and event subscriptions without unsafe casts. |
| **Immutable Records & Sealed Types** | `Settings`, `CityLocation`, `WeatherSnapshot`, `HourlyPoint`, `Article`, `Recipe`, `Ingredient`, `DrinkLog`, `DigestSection`, `sealed interface DayPulseEvent` | Models DTOs and domain events as transparent immutable snapshots that can be passed safely from background worker threads to the JavaFX Application Thread without defensive locking. |
| **Enums with Behavior** | `ThemePreference.resolve(...)`, `ThemeMode`, `AqiCategory`, `RepeatMode`, `SkyPhase`, `WeatherCondition`, `EqPreset` | Encapsulates domain rules directly alongside each constant (such as preset EQ curves or sun-phase transitions) instead of scattered switch tables. |
| **File I/O & Atomic Persistence** | `Vault`, `AtomicFiles`, `JsonStore`, `SecretsStore`, `PlaylistStore`, `M3uCodec`, `ArtworkCache`, `CacheStore<T>` | Uses `java.nio.file` + `BufferedReader`/`BufferedWriter` with UTF-8, writes to temporary files followed by atomic `Files.move(..., ATOMIC_MOVE, REPLACE_EXISTING)`, and quarantines unreadable JSON instead of crashing on startup. |
| **Structured Exception Handling** | `NetworkUnavailableException`, `ParseFailedException`, `VaultException`, `MissingClientIdException` | Wraps technical failures into typed, user-friendly exceptions while logging full details to `~/.daypulse/logs/`. No raw stack traces are exposed in UI dialogs or labels. |

---

## 2. Design Patterns Index

| Pattern | Exact Classes | Problem Solved |
|---|---|---|
| **Template Method** | `DayPulseModule` (`getView()` lazily invokes abstract `buildView()`), `Visualizer` (`render()` computes smoothing + calls abstract `drawFrame()`) | Guarantees consistent view caching, spectrum attack/decay smoothing, and `Reduce Motion` handling across every subclass. |
| **Decorator** | `CachedWeatherProvider` wrapping `WeatherProvider` (`OpenMeteoWeatherProvider`) | Adds TTL disk caching (`15m` forecast / `30m` AQI) and stale offline fallback transparently without modifying `OpenMeteoWeatherProvider`. |
| **Adapter** | `OpenMeteoAdapter`, `TheMealDbRecipeSource`, `JamendoSource`, `RadioBrowserSource`, `OpenFoodFactsClient` | Translates external provider JSON schemas into clean internal immutable records (`WeatherSnapshot`, `Recipe`, `Track`) decoupled from upstream field renames. |
| **Observer** | `AppEventBus` (`DayPulseEvent` hierarchy), `PlayerEngine.Observer` (`ShellController`, `SoundPulseModule`) | Keeps modules decoupled: `MorningPulseModule` publishes `WeatherUpdated` without knowing about `SkyRenderer`, `VitalityModule`, or `SoundPulseModule`'s mood chip. |
| **Strategy** | `MoodMapper` / `WeatherMoodMapper`, `ShuffleStrategy`, `Visualizer` modes, `AnalysisAxis` | Allows swappable algorithms (mood mapping, no-repeat shuffle bag ordering, audio visualization rendering) at runtime. |
| **State** | `PlayerEngine` (`PlayerState`: `IDLE`, `LOADING`, `PLAYING`, `PAUSED`, `BUFFERING`, `STOPPED`, `ERROR`), `FocusTimer` (`FocusPhase`: `IDLE`, `FOCUS`, `SHORT_BREAK`, `LONG_BREAK`) | Enforces legal transitions, automatic reconnect on transient radio drops, auto-skip with pause after 3 consecutive failures, and clean UI synchronization. |
| **Facade** | `Vault`, `DigestBuilder`, `AppContext` | Hides multi-file disk management, atomic moves, and multi-section HTML assembly behind simple single-method calls. |

---

## 3. Likely Examiner Viva Questions & Model Answers

### Q1. Why did you create `DayPulseModule` as an `abstract` class implementing `DigestContributor`, instead of just using plain `Node` panels?
**Answer:** The shell (`ShellController` and `FloatingDock`) needs to manage all five workspaces uniformly—lazily building UI trees on first visit (`getView()`), starting animations in `onShow()`, stopping animations and cancelling in-flight tasks in `onHide()`, and collecting summaries via `toDigestSection()`. Because `DayPulseModule` captures this shared contract via Template Method, `ShellController` works purely against the base type without any module-specific `instanceof` checks.

### Q2. How do you ensure `JavaFX Application Thread` responsiveness and safe audio updates?
**Answer:** Every network fetch, JSON/HTML parse, directory scan, and image decode runs inside a background `javafx.concurrent.Task` on a daemon thread, cancelled if the user navigates away (`onHide()`) or switches city. Results return strictly via `Platform.runLater(...)`. For audio, JavaFX invokes `AudioSpectrumListener` from native/background threads and reuses its `float[] magnitudes` buffer, so `JavaFxAudioBackend` copies and normalizes the array immediately off-thread before marshaling the immutable snapshot onto the FX thread.

### Q3. Explain the difference between `Track`, `AudioBackend`, and `PlayerEngine`. How do you unit test audio without speakers?
**Answer:** `Track` models polymorphic metadata (`LocalTrack` is seekable with known/discovered duration; `RadioStationTrack` is a non-seekable live stream; `RemoteTrack` handles Jamendo CC streams). `AudioBackend` isolates the low-level media primitive (`JavaFxAudioBackend` wraps JavaFX `MediaPlayer` and disposes it on every track switch). `PlayerEngine` owns the higher-level state machine, queue, EQ, volume/ducking math, sleep timer, and state persistence. In JUnit 5 tests (`PlayerEngineTest`), we pass `FakeAudioBackend` and a mutable `Clock`, testing the 3-second previous rule, 3-error auto-pause, ducking restoration, sleep timer fade-out, and 50 consecutive track disposals cleanly without audio hardware.

### Q4. How does `CachedWeatherProvider` apply the Decorator pattern, and what happens when the user goes offline?
**Answer:** `CachedWeatherProvider` implements the exact `WeatherProvider` interface while holding a delegate `WeatherProvider`. On fetch, it checks `CacheStore` TTLs (`15 min` weather, `30 min` AQI); if expired or missing, it calls the delegate `OpenMeteoWeatherProvider`. If offline mode is active (`DemoOverrides.simulateOffline()`) or `JdkHttpGateway` throws `NetworkUnavailableException`, `CachedWeatherProvider` checks for any stale cached snapshot in `~/.daypulse/cache/` and returns it marked `fromCache = true`, which triggers coral `"Offline (cached)"` badges instead of crashing.

### Q5. How is `AtomicFiles` safer than `Files.writeString`, and why do you quarantine corrupt files?
**Answer:** If power drops or the app exits mid-write, direct writes leave truncated JSON files that crash subsequent launches. `AtomicFiles` writes via `BufferedWriter` into a sibling `.tmp` file first and atomically swaps it into place with `Files.move(..., ATOMIC_MOVE, REPLACE_EXISTING)` (falling back gracefully if the filesystem forbids cross-mount atomic move). On read, if a user manually edits `settings.json` into invalid JSON, `Vault` moves the bad file into `~/.daypulse/quarantine/` with a timestamp suffix, logs a warning, and returns safe defaults so the app still launches.

### Q6. Why doesn't VeriRead inject scraped article HTML into a `WebView`? How is the Daily Digest `WebView` secured?
**Answer:** Arbitrary web pages contain tracking scripts, auto-playing media, and XSS payloads. `ArticleExtractor` parses HTML with Jsoup offline into plain paragraph strings and renders them using native JavaFX `TextFlow`. The Daily Digest `WebView` (`WebViewFactory`) disables JavaScript completely (`engine.setJavaScriptEnabled(false)`), intercepts navigation requests to open `http(s)://` links externally via `HostServices`, escapes every dynamic field through `HtmlEscape.escape(...)`, scrubs sections via Jsoup `Safelist`, and sets a strict `<meta http-equiv="Content-Security-Policy" content="default-src 'none'; style-src 'unsafe-inline'; img-src 'none'; script-src 'none';">` header so exported `.html` digests make zero network requests.

### Q7. Explain how `CaffeineModel` computes curves and why you accept an injectable `Clock` + city `ZoneId`.
**Answer:** `CaffeineModel` applies exponential decay superposition \( C(t) = \sum_i d_i \cdot 0.5^{(t - t_i)/h} \) across every drink logged today in the user's **chosen city timezone** (`TimeUtil.nowInZone(clock, city.zoneId())`) rather than the computer's OS timezone, keeping sunrise/sunset bands and bedtime verdicts accurate if the user switches cities (e.g., Dhaka to London). Injecting `java.time.Clock` lets unit tests freeze or advance time deterministically without `Thread.sleep()`.
