# DayPulse Architecture Guide

DayPulse follows a clean, layered desktop architecture structured around an OOP core engine (`com.daypulse.core`, `com.daypulse.data`, `com.daypulse.net`), domain service packages (`weather`, `read`, `cook`, `vitality`, `sound`, `web`), reusable JavaFX UI primitives (`ui`), and five workspace modules orchestrated by the Daily Rhythm Hub shell (`app`, `module`), operating with **zero API keys**.

**Strict Layer Boundary:** UI classes (`module`, `ui`, `app`) never execute raw HTTP calls, file writes, or direct `MediaPlayer` lifecycles. Every module calls typed domain services, which depend exclusively on interfaces injected via `AppContext`.

---

## Package Responsibilities

| Package | Responsibility |
|---|---|
| `com.daypulse.app` | Composition root (`AppContext`), `DayPulseApp`, `Launcher`, `ShellController`, `ModuleRegistry` |
| `com.daypulse.core` | `DayPulseModule` base class, `DigestContributor`, `AppEventBus`, `DayPulseEvent`, `Settings`, `StreakTracker`, `MotionSettings` |
| `com.daypulse.module` | Five workspace UI modules + `DigestOverlay`, `SettingsOverlay`, `DevDemoPanel`, `ControlsGalleryOverlay`, `OnboardingOverlay` |
| `com.daypulse.weather` | `WeatherProvider` decorator chain, `OpenMeteoWeatherProvider`, `CachedWeatherProvider`, `CommuteAdvisor`, `SkyState` |
| `com.daypulse.read` | `FeedService`, `ArticleExtractor`, `AnalysisAxis` hierarchy, `LanguageAnalyzer`, `WikipediaService`, `RsvpController` |
| `com.daypulse.cook` | `RecipeSource`, `TheMealDbRecipeSource`, `RecipeScraper`, `IngredientParser`, `RecipeScaler`, `AirFryerConverter`, `IngredientSubstituter`, `NutritionService`, `TimelineScheduler`, `TimelineRunner` |
| `com.daypulse.vitality` | `Beverage` hierarchy, `BeverageCatalog`, `CaffeineModel`, `SleepVerdict`, `FocusTimer` |
| `com.daypulse.sound` | `Station` record, `StationSource` (`RadioBrowserSource`, `CuratedStationSource`), `StationFilter`, `AudioBackend`, `PlayerEngine` (reconnect backoff + ducking), `StationVaultStore`, `M3uCodec`, `Equalizer`, `SleepTimer`, `MoodMapper`, `ArtworkCache`, `ArtColorExtractor` |
| `com.daypulse.web` | `DigestBuilder` (inline SVG + CSP HTML), `WebViewFactory` (JS off, external link guard), `HtmlEscape` |
| `com.daypulse.data` | `Vault`, `AtomicFiles`, `CacheStore<T>`, `JsonStore` |
| `com.daypulse.net` | `HttpGateway` interface, `JdkHttpGateway` (timeouts, retries, 3 MB cap, http/https guard) |
| `com.daypulse.ui` | Motion system (`Motion`, `MotionTokens`, `SpringValue`), single `FrameClock` (`AnimationTimer` pulse hub), `PerfTracker`, `PerfHudOverlay`, `PrismDiagnostics`, `AutopilotBenchmark`, layout/canvas primitives (`GlassPane`, `FloatingDock`, `MiniPlayer`, `SkyRenderer`, `TuningDialCanvas`, `StripChart`, `CaffeineWaveCanvas`, `TimelineCanvas`, `RadarChartCanvas`) |
| `com.daypulse.ui.controls` | Reusable accessible JavaFX control kit (`ModernSlider`, `ModernSliderSkin`, `RangeSlider`, `ToggleSwitch`, `SegmentedControl<T>`, `AnimatedTabs`, `Stepper`, `IconButton`, `ModernComboBox<T>`, `ModernTooltip`, `InAppDialog`, `ToastStack`, `ProgressRing`, `SmoothScroll`, `StateBanner`, `SvgIcons`) |
| `com.daypulse.util` | `AppLogging`, `Result<T>`, `TimeUtil`, typed domain exceptions (`NetworkUnavailableException`, `ParseFailedException`, `VaultException`) |

---

## Class Diagram

```mermaid
classDiagram
    class DigestContributor {
        <<interface>>
        +toDigestSection() DigestSection
    }

    class DayPulseModule {
        <<abstract>>
        -String id
        -String title
        -Node cachedView
        +getView() Node
        #buildView()* Node
        +onShow() void
        +onHide() void
        +refresh() void
    }

    DayPulseModule ..|> DigestContributor
    DayPulseModule <|-- MorningPulseModule
    DayPulseModule <|-- VeriReadModule
    DayPulseModule <|-- CookShiftModule
    DayPulseModule <|-- VitalityModule
    DayPulseModule <|-- SoundPulseModule

    class ShellController {
        -AppContext context
        -ModuleRegistry registry
        -SkyRenderer skyPane
        -FloatingDock dock
        -MiniPlayer miniPlayer
        -PerfHudOverlay perfHud
        -ControlsGalleryOverlay controlsGallery
        +selectModule(DayPulseModule) void
        +setWindowMinimized(boolean) void
        +startAutopilotBenchmark(boolean) void
    }
    ShellController --> ModuleRegistry
    ShellController --> AppContext
    ShellController --> PerfHudOverlay
    ShellController --> ControlsGalleryOverlay
    ShellController ..> MotionTokens
    FrameClock o-- SkyRenderer
    FrameClock o-- FloatingDock

    class FrameClock {
        <<singleton>>
        -AnimationTimer timer
        -PerfTracker perfTracker
        +register(FrameListener) void
        +unregister(FrameListener) void
    }

    class Motion {
        <<utility>>
        +INSTANT Duration
        +FAST Duration
        +BASE Duration
        +SLOW Duration
        +stagger(List, ...) void
        +enableSpeedCache(Node) void
    }
    Motion *-- SpringValue

    class ModernSlider {
        +AccentTone accentTone
        #createDefaultSkin() Skin
    }
    class ModernSliderSkin
    Slider <|-- ModernSlider
    SkinBase~Slider~ <|-- ModernSliderSkin
    ModernSlider o-- ModernSliderSkin
    Control <|-- RangeSlider
    CheckBox <|-- ToggleSwitch
    Button <|-- IconButton
    ComboBox <|-- ModernComboBox
    ModernSlider --> SvgIcons
    IconButton --> SvgIcons
    InAppDialog --> SvgIcons
    FrameClock o-- ModernSliderSkin
    FrameClock o-- ToggleSwitch
    FrameClock o-- SegmentedControl
    FrameClock o-- AnimatedTabs
    FrameClock o-- ProgressRing

    class WeatherProvider {
        <<interface>>
        +fetchWeather(CityLocation) WeatherSnapshot
    }
    WeatherProvider <|.. OpenMeteoWeatherProvider
    WeatherProvider <|.. CachedWeatherProvider
    CachedWeatherProvider o-- WeatherProvider
    CachedWeatherProvider --> Vault

    class HttpGateway {
        <<interface>>
        +get(String, Map, long) HttpResponseData
    }
    HttpGateway <|.. JdkHttpGateway

    class AnalysisAxis {
        <<abstract>>
        +score(Article)* AxisResult
    }
    AnalysisAxis <|-- SensationalismAxis
    AnalysisAxis <|-- EmotionalIntensityAxis
    AnalysisAxis <|-- HeadlineBodyMismatchAxis
    AnalysisAxis <|-- AttributionAxis
    AnalysisAxis <|-- BalanceHedgingAxis
    LanguageAnalyzer --> AnalysisAxis

    class Beverage {
        <<abstract>>
        +getDefaultCaffeineMg() double
    }
    Beverage <|-- Tea
    Beverage <|-- Espresso
    Beverage <|-- IcedCoffee
    Beverage <|-- EnergyDrink
    Beverage <|-- CustomDrink

    class RecipeSource {
        <<interface>>
        +search(String) List~Recipe~
    }
    RecipeSource <|.. TheMealDbRecipeSource
    RecipeSource <|.. RecipeScraper

    class StationSource {
        <<interface>>
        +fetchStations(StationQuery) List~Station~
    }
    StationSource <|.. RadioBrowserSource
    StationSource <|.. CuratedStationSource

    class MoodMapper {
        <<interface>>
        +mapMood(WeatherCondition, SkyPhase) MoodProfile
    }
    MoodMapper <|.. WeatherMoodMapper

    class AudioBackend {
        <<interface>>
        +open(Station, Listener, ...) void
        +play() void
        +pause() void
        +dispose() void
    }
    AudioBackend <|.. JavaFxAudioBackend
    PlayerEngine --> AudioBackend
    PlayerEngine --> StationVaultStore

    class Visualizer {
        <<abstract>>
        +render(...) void
        #drawFrame(...)* void
    }
    Visualizer <|-- CircularVisualizer
    Visualizer <|-- BarsVisualizer
    Visualizer <|-- WaveVisualizer
    SoundPulseModule --> PlayerEngine
    SoundPulseModule --> Visualizer
    SoundPulseModule --> StationSource
```

---

## Sequence Diagrams

### 1. Module Lifecycle & Switching

```mermaid
sequenceDiagram
    actor User
    participant Dock as FloatingDock / Shortcut
    participant Shell as ShellController
    participant Prev as Previous DayPulseModule
    participant Next as Incoming DayPulseModule
    participant Sky as SkyRenderer

    User->>Dock: Click icon or press Ctrl+1..5
    Dock->>Shell: selectModule(nextModule)
    Shell->>Dock: setActiveModuleIndex(index) (Spring indicator on FrameClock)
    Shell->>Prev: onHide() (unregisters FrameClock listeners, cancels tasks)
    Shell->>Next: getView() (pre-warmed / lazy buildView() once)
    Shell->>Sky: setCalmMode(nextIndex != 0)
    Shell->>Shell: updateMiniPlayer()
    Shell->>Shell: MotionTokens.transitionWorkspace (GPU translate+opacity with CacheHint.SPEED or instant)
    Shell->>Next: onShow() (registers active FrameClock listeners, renders state)
```

### 2. Weather Fetch -> Cache -> Multi-Module UI

```mermaid
sequenceDiagram
    participant Mod as MorningPulseModule
    participant Bg as Background Task
    participant CacheProv as CachedWeatherProvider
    participant Vault as Vault / CacheStore
    participant Live as OpenMeteoWeatherProvider
    participant Bus as AppEventBus
    participant UI as SkyRenderer / Vitality / SoundPulse

    Mod->>Mod: Show Skeleton loaders
    Mod->>Bg: Start daemon Task for target CityLocation
    Bg->>CacheProv: fetchWeather(city)
    CacheProv->>Vault: Read forecast & AQI TTL cache
    alt Fresh cache hit and online mode
        Vault-->>CacheProv: WeatherSnapshot (fromCache=false)
    else Cache miss or stale
        CacheProv->>Live: fetchWeather(city)
        alt Network succeeds
            Live-->>CacheProv: WeatherSnapshot (fresh)
            CacheProv->>Vault: atomic write JSON to cache
        else NetworkUnavailableException or Simulate Offline
            Vault-->>CacheProv: Stale WeatherSnapshot (fromCache=true)
        end
    end
    Bg-->>Mod: Platform.runLater -> renderCurrentState() + StripChart + CommuteAdvisor
    Mod->>Bus: publish(WeatherUpdated)
    Bus-->>UI: Update SkyState, Auto Theme, Vitality daylight band, SoundPulse mood chip
```

### 3. Live Radio Tuning, Reconnect Backoff & Spectrum Rendering

```mermaid
sequenceDiagram
    participant UI as SoundPulseModule
    participant Eng as PlayerEngine
    participant Back as JavaFxAudioBackend
    participant MP as JavaFX MediaPlayer
    participant Bus as AppEventBus
    participant Mini as MiniPlayer

    UI->>Eng: tune(station)
    Eng->>Eng: Record history (max 20) + reset reconnect counter
    Eng->>Back: open(station, callbacks, volume, muted, eq)
    Back->>Back: dispose() prior MediaPlayer first
    Back->>MP: new MediaPlayer(Media(resolvedUrl)) + AudioEqualizer + AudioSpectrumListener
    Back->>MP: play()
    Eng->>Bus: publish(StationTuned) + RadioBrowser click etiquette (/json/url/uuid)
    Bus-->>Mini: Update logo, name, pulsing LIVE badge, inline volume
    alt Stream drops / Media error
        MP-->>Eng: onError()
        Eng->>Eng: Exponential backoff (1s, 2s, 4s, 8s; max 5 retries)
        opt Exhausts 5 retries
            Eng-->>UI: onReconnectExhausted -> offer "Try a similar station"
        end
    end
    loop Every ~50 ms (background audio thread)
        MP-->>Back: spectrumDataUpdate(magnitudes[])
        Back->>Back: Copy & normalize dB -> [0..1] off FX thread
        Back->>Eng: Platform.runLater -> onSpectrum(normalized[])
    end
```

### 4. Daily Digest Generation & Zero-Network Export

```mermaid
sequenceDiagram
    actor User
    participant Shell as ShellController
    participant Overlay as DigestOverlay
    participant Reg as ModuleRegistry
    participant Builder as DigestBuilder
    participant WV as Sandboxed WebView
    participant Host as System Browser

    User->>Shell: Press Ctrl+D or click Digest button
    Shell->>Overlay: toggle() -> show()
    Overlay->>Overlay: Lazy WebViewFactory.createHardenedWebView(JS=false)
    Overlay->>Reg: getModules()
    loop For each DigestContributor
        Reg-->>Overlay: toDigestSection() (incl. stations tuned, minutes, top station)
    end
    Overlay->>Builder: buildHtml(city, date, theme, streak, metrics, sections)
    Builder->>Builder: Escapes text, Jsoup Safelist sanitize, inlines CSS + print.css + inline SVG + CSP meta
    Builder-->>Overlay: Complete standalone HTML5 string
    Overlay->>WV: getEngine().loadContent(html)
    alt User clicks external attribution link
        WV->>Overlay: Intercept https:// navigation -> cancel internal load
        Overlay->>Host: HostServices.showDocument(url)
    else User clicks Export .html
        Overlay->>Overlay: Atomic write standalone .html (zero network requests)
    end
```
