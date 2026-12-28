package com.daypulse.logic;

import java.util.ArrayList;
import java.util.List;
import com.daypulse.abstracts.AnalysisAxis;
import com.daypulse.model.Article;

/**
 * Orchestrates all five {@link AnalysisAxis} subclasses polymorphically to compute
 * non-judgmental writing-style Language Signals.
 */
public class LanguageAnalyzer {

    public static final String PANEL_TITLE = "Language signals";
    public static final String DISCLAIMER =
            "These are automated writing-style signals (tone, sourcing density, and framing) — not truth or accuracy ratings.";

    public record LanguageReport(
            List<AnalysisAxis.AxisResult> axes,
            String panelTitle,
            String disclaimer) {
    }

    private final List<AnalysisAxis> axes = List.of(
            new SensationalismAxis(),
            new EmotionalIntensityAxis(),
            new HeadlineBodyMismatchAxis(),
            new AttributionAxis(),
            new BalanceHedgingAxis()
    );

    public LanguageReport analyze(Article article) {
        List<AnalysisAxis.AxisResult> results = new ArrayList<>(axes.size());
        for (AnalysisAxis axis : axes) {
            results.add(axis.score(article));
        }
        return new LanguageReport(List.copyOf(results), PANEL_TITLE, DISCLAIMER);
    }

    public List<AnalysisAxis> getAxes() {
        return axes;
    }
}
