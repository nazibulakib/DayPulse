package com.daypulse.abstracts;

import javafx.scene.Node;

import com.daypulse.interfaces.DigestContributor;
import com.daypulse.model.DigestSection;

/**
 * Abstract base class for every DayPulse workspace module.
 * Implements a Template Method lifecycle so the shell and dock operate
 * on all modules polymorphically without knowing concrete module internals.
 */
public abstract class DayPulseModule implements DigestContributor {

    private final String id;
    private final String title;
    private final String subtitle;
    private final String accentClass;
    private Node cachedView;

    protected DayPulseModule(String id, String title, String subtitle, String accentClass) {
        if (id == null) {
            throw new IllegalArgumentException("id must not be null");
        }
        if (title == null) {
            throw new IllegalArgumentException("title must not be null");
        }
        if (subtitle == null) {
            throw new IllegalArgumentException("subtitle must not be null");
        }
        if (accentClass == null) {
            throw new IllegalArgumentException("accentClass must not be null");
        }
        this.id = id;
        this.title = title;
        this.subtitle = subtitle;
        this.accentClass = accentClass;
    }

    /**
     * Stable identifier used for navigation and persistence.
     */
    public String getId() {
        return id;
    }

    /**
     * Human-readable workspace name displayed in tooltips and headers.
     */
    public String getTitle() {
        return title;
    }

    /**
     * Short calm description of the workspace's purpose.
     */
    public String getSubtitle() {
        return subtitle;
    }

    /**
     * CSS chip/accent modifier class (for example {@code chip-amber}).
     */
    public String getAccentClass() {
        return accentClass;
    }

    /**
     * Returns the cached workspace root node, creating it on first access via {@link #buildView()}.
     */
    public final Node getView() {
        if (cachedView == null) {
            cachedView = buildView();
        }
        return cachedView;
    }

    /**
     * Creates the JavaFX icon node rendered inside the floating dock.
     */
    public abstract Node createIcon();

    /**
     * Builds the module's root UI subtree once (called lazily by {@link #getView()}).
     */
    protected abstract Node buildView();

    /**
     * Lifecycle hook invoked when this workspace becomes visible.
     * Subclasses start animation loops or refresh stale views here.
     */
    public void onShow() {
        // Default no-op for static modules.
    }

    /**
     * Lifecycle hook invoked when another workspace replaces this one.
     * Subclasses pause visual animation loops here while keeping background audio alive.
     */
    public void onHide() {
        // Default no-op for static modules.
    }

    /**
     * Triggers an explicit refresh of the workspace data.
     */
    public void refresh() {
        // Default no-op until modules wire live services in Phases 2-7.
    }

    @Override
    public DigestSection toDigestSection() {
        return new DigestSection(
                id,
                title,
                "#7CC4FF",
                "<p>" + com.daypulse.io.HtmlEscape.escape(subtitle) + "</p>",
                subtitle,
                0);
    }
}
