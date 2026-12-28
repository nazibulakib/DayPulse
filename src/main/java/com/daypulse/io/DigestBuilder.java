package com.daypulse.io;

import com.daypulse.model.DailyRecord;
import com.daypulse.model.DigestSection;
import com.daypulse.model.StreakState;
import com.daypulse.model.TemperatureUnit;
import com.daypulse.model.ThemeMode;
import com.daypulse.model.HourlyPoint;
import com.daypulse.model.WeatherSnapshot;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.safety.Safelist;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Generates self-contained, standalone Daily Life Digest HTML documents with inlined CSS,
 * inline print stylesheet, inline SVG sparklines, and strict XSS sanitization.
 * Produces zero network requests when opened inside the WebView or exported as {@code .html}.
 */
public final class DigestBuilder {

    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("EEEE, MMMM d, yyyy");
    private static final String COMBINED_CSS = readResource("/web/digest.css") + "\n" + readResource("/web/print.css");

    /**
     * Strict safelist for trusted internal {@link DigestSection} markup blocks:
     * forbids scripts, external images, iframes, styles with URLs, and inline event handlers.
     */
    private static final Safelist SECTION_SAFELIST = new Safelist()
            .addTags("p", "strong", "em", "b", "i", "ul", "ol", "li", "br", "span", "div", "a")
            .addAttributes("a", "href")
            .addAttributes("span", "class")
            .addProtocols("a", "href", "http", "https");

    private DigestBuilder() {
    }

    /**
     * Renders complete standalone Digest HTML ready for both sandboxed WebView display and local {@code .html} export.
     */
    public static String buildHtml(
            ThemeMode themeMode,
            String cityName,
            LocalDate date,
            StreakState streak,
            DailyRecord todayRecord,
            List<DigestSection> rawSections,
            WeatherSnapshot weatherSnapshot,
            TemperatureUnit tempUnit) {
        String css = COMBINED_CSS;
        ThemeMode effectiveTheme = themeMode;
        if (effectiveTheme == null) {
            effectiveTheme = ThemeMode.DARK;
        }
        String cityText = "Dhaka";
        if (cityName != null && !cityName.isBlank()) {
            cityText = cityName;
        }
        String safeCity = HtmlEscape.escape(cityText);
        LocalDate effectiveDate = date;
        if (effectiveDate == null) {
            effectiveDate = LocalDate.now();
        }
        String safeDate = HtmlEscape.escape(effectiveDate.format(DATE_FORMAT));

        StreakState s = streak;
        if (s == null) {
            s = StreakState.empty();
        }
        DailyRecord r = todayRecord;
        if (r == null) {
            r = DailyRecord.empty(LocalDate.now());
        }

        StringBuilder html = new StringBuilder(4096);
        html.append("<!DOCTYPE html>\n<html lang=\"en\">\n<head>\n")
                .append("  <meta charset=\"UTF-8\">\n")
                .append("  <meta http-equiv=\"Content-Security-Policy\" content=\"default-src 'none'; style-src 'unsafe-inline'; img-src 'none'; script-src 'none';\">\n")
                .append("  <title>DayPulse Daily Digest — ").append(safeDate).append("</title>\n")
                .append("  <style>\n").append(css).append("\n")
                .append("  .metrics-grid{display:grid;grid-template-columns:repeat(3,1fr);gap:8px;margin-bottom:14px;}\n")
                .append("  .metric-box{background:var(--surface);border:1px solid var(--border);border-radius:12px;padding:10px 12px;}\n")
                .append("  .metric-val{font-size:16px;font-weight:700;color:var(--text);}\n")
                .append("  .metric-lbl{font-size:11px;color:var(--muted);}\n")
                .append("  .accent-dot{display:inline-block;width:8px;height:8px;border-radius:99px;margin-right:6px;}\n")
                .append("  ul{padding-left:18px;margin-top:6px;} li{margin-bottom:4px;}\n")
                .append("  </style>\n</head>\n")
                .append("<body class=\"").append(effectiveTheme.getWebClass()).append("\">\n");

        html.append("  <header class=\"masthead\">\n")
                .append("    <div class=\"kicker\">DAYPULSE DAILY DIGEST</div>\n")
                .append("    <h1>Your Daily Rhythm Summary</h1>\n")
                .append("    <div class=\"subtitle\">").append(safeDate)
                .append(" &middot; ").append(safeCity)
                .append(" &middot; ").append(s.currentStreak()).append("-day streak</div>\n")
                .append("  </header>\n\n");

        html.append("  <section class=\"metrics-grid\">\n")
                .append(metricTile("Tasks Completed", String.valueOf(r.tasksCompleted())))
                .append(metricTile("Focus Mins", r.focusMinutes() + " min"))
                .append(metricTile("Radio Listening", (r.listeningSeconds() / 60L) + " min"))
                .append(metricTile("Stations Tuned", String.valueOf(r.stationsListenedCount())))
                .append(metricTile("Articles / Recipes", (r.articlesRead() + r.recipesScaled()) + ""))
                .append(metricTile("Best Streak", s.longestStreak() + " days"))
                .append("  </section>\n\n");

        html.append(buildInlineSvgWeatherCard(weatherSnapshot, tempUnit));

        List<DigestSection> sorted = new ArrayList<>();
        if (rawSections != null) {
            for (int i = 0; i < rawSections.size(); i++) {
                DigestSection candidate = rawSections.get(i);
                if (candidate != null) {
                    sorted.add(candidate);
                }
            }
            for (int i = 0; i < sorted.size() - 1; i++) {
                for (int j = i + 1; j < sorted.size(); j++) {
                    if (sorted.get(j).order() < sorted.get(i).order()) {
                        DigestSection tmp = sorted.get(i);
                        sorted.set(i, sorted.get(j));
                        sorted.set(j, tmp);
                    }
                }
            }
        }

        for (DigestSection sec : sorted) {
            if (sec == null) {
                continue;
            }
            String safeAccent = sanitizeHexColor(sec.accentHex());
            String safeTitle = HtmlEscape.escape(sec.title());
            String cleanBody = sanitizeSectionHtml(sec.summaryHtml());
            html.append("  <section class=\"card\">\n")
                    .append("    <div class=\"card-title\"><span class=\"accent-dot\" style=\"background:")
                    .append(safeAccent).append(";\"></span>").append(safeTitle).append("</div>\n")
                    .append("    ").append(cleanBody).append("\n")
                    .append("  </section>\n\n");
        }

        html.append("  <footer>\n")
                .append("    <strong>Data sources &amp; attribution:</strong> ")
                .append("<a href=\"https://open-meteo.com\">Open-Meteo</a> (CC BY 4.0) &middot; ")
                .append("<a href=\"https://en.wikipedia.org\">Wikipedia REST API</a> (CC BY-SA 4.0) &middot; ")
                .append("<a href=\"https://www.themealdb.com\">TheMealDB</a> (API v1) &middot; ")
                .append("<a href=\"https://world.openfoodfacts.org\">Open Food Facts</a> (ODbL) &middot; ")
                .append("<a href=\"https://www.radio-browser.info\">Radio Browser</a> &middot; curated RSS feeds.\n")
                .append("    <div style=\"margin-top:6px;\">Self-contained local export &middot; zero telemetry &middot; zero external network requests.</div>\n")
                .append("  </footer>\n</body>\n</html>");

        return html.toString();
    }

    /**
     * Cleans section fragments so no script, remote image, iframe, or inline JS handler can survive.
     */
    public static String sanitizeSectionHtml(String rawHtml) {
        if (rawHtml == null || rawHtml.isBlank()) {
            return "<p>No activity recorded yet today.</p>";
        }
        return Jsoup.clean(rawHtml, "https://daypulse.local", SECTION_SAFELIST,
                new Document.OutputSettings().prettyPrint(false));
    }

    private static String metricTile(String label, String val) {
        return "    <div class=\"metric-box\"><div class=\"metric-val\">"
                + HtmlEscape.escape(val) + "</div><div class=\"metric-lbl\">"
                + HtmlEscape.escape(label) + "</div></div>\n";
    }

    private static String buildInlineSvgWeatherCard(WeatherSnapshot snapshot, TemperatureUnit unit) {
        if (snapshot == null || snapshot.next24Hours() == null || snapshot.next24Hours().size() < 2) {
            return "";
        }
        List<HourlyPoint> hours = snapshot.next24Hours();
        TemperatureUnit effectiveUnit = unit;
        if (effectiveUnit == null) {
            effectiveUnit = TemperatureUnit.CELSIUS;
        }

        double min = Double.MAX_VALUE;
        double max = -Double.MAX_VALUE;
        for (HourlyPoint p : hours) {
            double v = effectiveUnit.formatValue(p.temperatureCelsius());
            min = Math.min(min, v);
            max = Math.max(max, v);
        }
        double span = Math.max(1.0, max - min);
        double w = 340.0;
        double h = 58.0;
        StringBuilder pts = new StringBuilder();
        for (int i = 0; i < hours.size(); i++) {
            double v = effectiveUnit.formatValue(hours.get(i).temperatureCelsius());
            double x = (i / (double) Math.max(1, hours.size() - 1)) * (w - 16.0) + 8.0;
            double y = h - 8.0 - ((v - min) / span) * (h - 18.0);
            if (!pts.isEmpty()) {
                pts.append(' ');
            }
            pts.append(String.format(Locale.ROOT, "%.1f,%.1f", x, y));
        }
        String rangeLbl = String.format(Locale.ROOT, "Next 24h range: %.0f–%.0f%s (Inline SVG)",
                min, max, effectiveUnit.getSymbol());

        return "  <section class=\"card\">\n"
                + "    <div class=\"card-title\">24-Hour Temperature Curve</div>\n"
                + "    <svg viewBox=\"0 0 340 58\" width=\"100%\" height=\"58\" role=\"img\" aria-label=\"Temperature sparkline\">\n"
                + "      <polyline fill=\"none\" stroke=\"#ffb86b\" stroke-width=\"2.5\" stroke-linecap=\"round\" points=\""
                + pts + "\"/>\n"
                + "    </svg>\n"
                + "    <div class=\"subtitle\">" + HtmlEscape.escape(rangeLbl) + "</div>\n"
                + "  </section>\n\n";
    }

    private static String sanitizeHexColor(String hex) {
        if (hex != null && hex.matches("#[0-9a-fA-F]{6}")) {
            return hex;
        }
        return "#7cc4ff";
    }

    private static String readResource(String path) {
        try (InputStream stream = DigestBuilder.class.getResourceAsStream(path)) {
            if (stream == null) {
                return "";
            }
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException ex) {
            return "";
        }
    }
}
