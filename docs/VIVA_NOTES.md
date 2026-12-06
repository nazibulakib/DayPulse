# DayPulse Examiner & Viva Defense Notes

This guide maps every core Object-Oriented Programming (OOP) concept, Java language feature, and software design pattern used in DayPulse directly to concrete source classes, followed by likely examiner questions and crisp, student-defendable answers.

---

## 1. OOP Concepts -> Exact Classes

| Concept | Where It Appears in DayPulse | Why This Choice Works |
|---|---|---|
| **Encapsulation** | `PlayerEngine`, `Vault`, `CaffeineModel`, `StationVaultStore`, `Settings` | Internal mutable state (active `MediaPlayer`, reconnect attempts, ducking/sustain volume factors, atomic file locks) is `private` and changed only through validated public methods, preserving invariants such as volume bounds (`[0.0, 1.0]`). |
| **Inheritance (`abstract` base classes)** | `DayPulseModule` (`MorningPulseModule`, `VeriReadModule`, `CookShiftModule`, `VitalityModule`, `SoundPulseModule`)<br>`AnalysisAxis` (5 signal subclasses)<br>`Beverage` (`Tea`, `Espresso`, `IcedCoffee`, `EnergyDrink`, `CustomDrink`)<br>`Visualizer` (`CircularVisualizer`, `BarsVisualizer`, `WaveVisualizer`) | Shared lifecycle, helpers, and smoothing logic live once in the abstract parent while each concrete subtype specializes only its distinct rendering or scoring step (`buildView()`, `score()`, `drawFrame()`). |
| **Polymorphism** | `ShellController` & `ModuleRegistry` manage `DayPulseModule` references<br>`StationSource` swaps `RadioBrowserSource`, `CuratedStationSource`, or test doubles uniformly<br>`AudioBackend` abstracts `JavaFxAudioBackend` vs `FakeAudioBackend`<br>`SoundPulseModule` switches between `Visualizer` subclasses cleanly<br>`WeatherMoodMapper` implements `MoodMapper` | Adding a 6th workspace module, another station directory source, a 4th visualizer style, or an alternate mood mapper requires zero `if/else` type branching in the shell or UI callers. |
| **Interfaces & Abstraction** | `DigestContributor`, `StationSource`, `AudioBackend`, `MoodMapper`, `HttpGateway`, `WeatherProvider`, `RecipeSource` | Decouples core application logic from OS networking and live JavaFX media hardware so JUnit 5 unit tests can swap in deterministic in-memory test doubles without network or audio hardware. |
| **Composition over Inheritance** | `AppContext` holds `Vault`, `HttpGateway`, `AppEventBus`, `StationVaultStore`, `PlayerEngine`; `ShellController` composes `SkyRenderer`, `FloatingDock`, `MiniPlayer`, `DigestOverlay` | Avoids brittle inheritance trees while letting modules share one `Clock`, one `Vault`, and one radio `PlayerEngine`. |
| **Generics** | `CacheStore<T>`, `Result<T>`, `AppEventBus.subscribe(Class<T>, Consumer<T>)`, `ListCell<Station>` | Guarantees compile-time type safety across disk-cached records (`WeatherSnapshot`, `Article`, `Recipe`), event dispatching, and station UI cells without unchecked casts. |
| **Immutable Records & Sealed Types** | `Station`, `StationQuery`, `Settings`, `CityLocation`, `DailyRecord`, `WeatherSnapshot`, `Article`, `Recipe`, `DrinkLog`, `DigestSection`, `sealed interface DayPulseEvent` | Passes immutable state snapshots safely from background `Task` threads onto the JavaFX Application Thread without defensive synchronization locks. |
| **Enums with Behavior** | `ThemePreference.resolve(...)`, `ThemeMode`, `AqiCategory`, `StationSort`, `SkyPhase`, `WeatherCondition`, `EqPreset` | Keeps domain math (like equalizer frequency curves or sunrise/sunset theme resolution) encapsulated with the enum constants themselves. |
| **File I/O & Atomic Persistence** | `Vault`, `AtomicFiles`, `JsonStore`, `StationVaultStore`, `M3uCodec`, `ArtworkCache`, `CacheStore<T>` | Uses `java.nio.file` + `BufferedReader`/`BufferedWriter` in UTF-8, writes temp files followed by `Files.move(..., ATOMIC_MOVE, REPLACE_EXISTING)`, and quarantines corrupt JSON files safely under `~/.daypulse/quarantine/`. |
| **Structured Exception Handling** | `NetworkUnavailableException`, `ParseFailedException`, `VaultException` | Translates technical network/IO exceptions into clear user messages while logging full diagnostics into `~/.daypulse/logs/`. No stack traces ever leak into the GUI. |

---

## 2. Design Patterns Index

| Pattern | Exact Classes | Problem Solved |
|---|---|---|
| **Template Method** | `DayPulseModule` (`getView()` lazily invokes abstract `buildView()`), `Visualizer` (`render()` computes smoothing + calls abstract `drawFrame()`) | Enforces one-time lazy view creation, uniform spectrum attack/decay smoothing, and `Reduce Motion` compliance across all subtypes. |
| **Decorator** | `CachedWeatherProvider` wrapping `WeatherProvider` (`OpenMeteoWeatherProvider`) | Adds TTL disk caching (`15m` weather / `30m` AQI) and stale offline fallback transparently without modifying live API parsing code. |
| **Adapter** | `RadioBrowserSource`, `CuratedStationSource`, `OpenMeteoAdapter`, `TheMealDbRecipeSource`, `OpenFoodFactsClient` | Maps diverse external JSON payloads into normalized domain records (`Station`, `WeatherSnapshot`, `Recipe`), insulating UI code from upstream schema quirks. |
| **Observer** | `AppEventBus` (`DayPulseEvent` hierarchy), `PlayerEngine.Observer` (`ShellController`, `SoundPulseModule`) | Lets `MorningPulseModule`, `VitalityModule`, and `CookShiftModule` trigger radio tuning, volume ducking, or Digest updates cleanly through events without tight coupling. |
| **Strategy** | `MoodMapper` (`WeatherMoodMapper`), `StationSource`, `Visualizer` modes, `AnalysisAxis` | Allows runtime swapping of mood-tag mapping, directory source selection (live vs curated offline), and spectrum visualizers. |
| **State** | `PlayerEngine` (`PlayerState`: `IDLE`, `LOADING`, `PLAYING`, `PAUSED`, `BUFFERING`, `ERROR`), `FocusTimer` (`FocusPhase`) | Manages legal playback transitions, exponential reconnect backoff (`1, 2, 4, 8 s`, max 5 tries), alert ducking, and synchronized UI badges. |
| **Facade** | `Vault`, `DigestBuilder`, `AppContext` | Hides multi-file atomic storage, dependency wiring, and standalone HTML Digest generation behind crisp APIs. |

---

## 3. Likely Examiner Viva Questions & Model Answers

### Q1. Why did you create `DayPulseModule` as an `abstract` class implementing `DigestContributor`, instead of just using plain `Node` panels?
**Answer:** `ShellController` and `FloatingDock` manage all five workspaces polymorphically through `DayPulseModule`. Calling `getView()`, `onShow()`, `onHide()`, and `toDigestSection()` lets the shell lazily build views, stop expensive `AnimationTimer` loops when switching tabs, and assemble the Daily Digest without any `instanceof` branching.

### Q2. Explain how `StationSource`, `AudioBackend`, and `Visualizer` demonstrate polymorphism in SoundPulse Radio.
**Answer:** `StationSource` is implemented by both `RadioBrowserSource` (live directory discovery via `all.api.radio-browser.info`) and `CuratedStationSource` (bundled 20-station offline catalog), allowing seamless fallback when offline. `AudioBackend` hides JavaFX `MediaPlayer` behind an interface (`JavaFxAudioBackend` vs `FakeAudioBackend`) so unit tests run reconnect backoff and 50-station `dispose()` checks without speakers. `Visualizer` uses Template Method smoothing in the base class and delegates rendering polymorphically to `CircularVisualizer`, `BarsVisualizer`, and `WaveVisualizer`.

### Q3. How does `MoodMapper` follow the Strategy pattern across workspaces?
**Answer:** `MoodMapper` defines `mapMood(WeatherCondition, SkyPhase)` implemented by `WeatherMoodMapper` reading configurable `/data/mood-tags.json`. Clicking the mood chip on `MorningPulseModule` or starting a Deep Focus sprint in `VitalityModule` emits a `MoodSoundtrackRequested` event, which `SoundPulseModule` resolves to the highest-voted working station matching the strategy's tag without coupling weather logic to radio internals.

### Q4. How do you ensure `JavaFX Application Thread` responsiveness and handle live stream resilience?
**Answer:** Every HTTP query, station logo fetch, and RSS/recipe parse runs inside daemon `Task` threads and marshals UI changes cleanly via `Platform.runLater(...)`. JavaFX `AudioSpectrumListener` buffers are copied and normalized immediately off-thread in `JavaFxAudioBackend`. When a live radio stream drops, `PlayerEngine` enters `BUFFERING` and schedules reconnect attempts with exponential backoff (`1, 2, 4, 8 s`, max 5 tries) before surfacing a `"Try a similar station"` action if all retries fail.

### Q5. Why did you omit a custom ICY metadata byte parser and rely on `Media.getMetadata()`?
**Answer:** Shoutcast/Icecast inline metadata (`Icy-MetaData`) multiplexes text frames directly inside raw audio bytes, which would require bypassing JavaFX `MediaPlayer`'s HTTP transport with a custom local proxy/framer. Instead, `JavaFxAudioBackend` registers a listener on `Media.getMetadata()`, displaying song titles cleanly if JavaFX surfaces them and omitting the title banner otherwise.

### Q6. How is `AtomicFiles` safer than `Files.writeString`, and why do you quarantine corrupt files?
**Answer:** Writing directly risks leaving half-written JSON if power fails. `AtomicFiles` writes via `BufferedWriter` into a `.tmp` sibling and atomically moves it over the target (`Files.move(..., ATOMIC_MOVE, REPLACE_EXISTING)`). On read, any corrupt `settings.json`, `radio-favorites.json`, or cache entry is quarantined into `~/.daypulse/quarantine/` so DayPulse always starts cleanly with defaults.
