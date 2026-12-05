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

4. **Theme Architecture & Fake Glass**
   - JavaFX lacks native backdrop blur on translucent regions; `GlassPane` and `Card` simulate glass using top-to-bottom translucent linear gradients, 1 px borders, and Gaussian drop shadows.
   - `dark.css` and `light.css` define semantic `-dp-*` lookup color variables consumed by `base.css` and `components.css`, making theme switching instantaneous and isolated.

5. **Vector Iconography (`SVGPath`)**
   - All dock, header, and overlay icons are built via `javafx.scene.shape.SVGPath` in `com.daypulse.ui.Icons`, avoiding third-party icon libraries while remaining crisp at any display DPI.

6. **WebView Hardening (`WebViewFactory` & `HtmlEscape`)**
   - All `WebView` panels disable JavaScript (`setJavaScriptEnabled(false)`), escape dynamic strings with `HtmlEscape.escape(...)`, and intercept link clicks using W3C DOM `click` listeners plus a `locationProperty` navigation guard so allowed `http://`/`https://` links open exclusively in the OS browser via `HostServices`.
