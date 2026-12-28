package com.daypulse.ui;

import javafx.beans.property.IntegerProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.ReadOnlyIntegerProperty;
import javafx.beans.property.SimpleIntegerProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.geometry.Bounds;
import javafx.geometry.NodeOrientation;
import javafx.geometry.Pos;
import javafx.scene.AccessibleRole;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ContentDisplay;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Tab strip with a spring-animated accent underline bar gliding beneath active tabs,
 * optional lazy tab content crossfading via {@link Motion}, Lucide icons, per-tab disable
 * support, and RTL-aware keyboard navigation.
 */
public class AnimatedTabs extends VBox {

    public static final class TabSpec {
        private final String id;
        private final String label;
        private final SvgIcons.Icon icon;
        private final Supplier<Node> contentSupplier;
        private Node cachedContent;
        private boolean disabled;

        public TabSpec(String id, String label, SvgIcons.Icon icon, Supplier<Node> contentSupplier) {
            this.id = Objects.requireNonNull(id);
            this.label = label == null ? id : label;
            this.icon = icon;
            this.contentSupplier = contentSupplier;
        }

        public TabSpec(String id, String label, Node staticContent) {
            this(id, label, null, staticContent == null ? null : () -> staticContent);
        }

        public String id() {
            return id;
        }

        public String label() {
            return label;
        }

        public SvgIcons.Icon icon() {
            return icon;
        }

        public boolean isDisabled() {
            return disabled;
        }

        Node resolveContent() {
            if (cachedContent == null && contentSupplier != null) {
                cachedContent = contentSupplier.get();
            }
            return cachedContent;
        }
    }

    private final List<TabSpec> tabs = new ArrayList<>();
    private final List<Button> tabButtons = new ArrayList<>();

    private final StackPane headerPane = new StackPane();
    private final HBox tabBar = new HBox(4);
    private final Region underline = new Region();
    private final StackPane contentHost = new StackPane();

    private final IntegerProperty selectedIndex = new SimpleIntegerProperty(-1);
    private final StringProperty selectedTabId = new SimpleStringProperty(null);
    private final ObjectProperty<ModernSlider.AccentTone> accentTone =
            new SimpleObjectProperty<>(ModernSlider.AccentTone.AMBER);

    private final Motion.SpringValue xSpring = new Motion.SpringValue(0, 32.0);
    private final Motion.SpringValue wSpring = new Motion.SpringValue(0, 32.0);
    private final FrameClock.FrameListener frameListener = this::onFrame;

    private boolean animating;
    private boolean underlinePrimed;
    private boolean syncingSelection;
    private boolean showContent = true;

    public AnimatedTabs() {
        getStyleClass().addAll("animated-tabs", ModernSlider.AccentTone.AMBER.styleClass());
        setSpacing(10);
        setFocusTraversable(true);
        setAccessibleRole(AccessibleRole.TAB_PANE);
        setAccessibleText("Tab switcher");

        tabBar.getStyleClass().add("animated-tabs-bar");
        tabBar.setAlignment(Pos.CENTER_LEFT);

        underline.getStyleClass().add("animated-tabs-underline");
        underline.setManaged(false);
        underline.setMouseTransparent(true);
        underline.setMinSize(1.0, 2.5);
        underline.setPrefSize(1.0, 2.5);
        underline.setMaxSize(1.0, 2.5);
        underline.setVisible(false);

        headerPane.getStyleClass().add("animated-tabs-header");
        headerPane.setAlignment(Pos.CENTER_LEFT);
        headerPane.getChildren().addAll(tabBar, underline);

        contentHost.getStyleClass().add("animated-tabs-content");
        VBox.setVgrow(contentHost, Priority.ALWAYS);

        getChildren().addAll(headerPane, contentHost);

        accentTone.addListener((obs, oldTone, newTone) -> {
            if (oldTone != null) {
                getStyleClass().remove(oldTone.styleClass());
            }
            if (newTone != null && !getStyleClass().contains(newTone.styleClass())) {
                getStyleClass().add(newTone.styleClass());
            }
        });

        selectedIndex.addListener((obs, ov, nv) -> {
            if (!syncingSelection) {
                selectIndex(nv.intValue(), ov == null ? -1 : ov.intValue());
            }
        });

        selectedTabId.addListener((obs, ov, nv) -> {
            if (!syncingSelection && nv != null) {
                selectTab(nv);
            }
        });

        addEventHandler(KeyEvent.KEY_PRESSED, event -> {
            if (isDisabled() || tabs.isEmpty()) {
                return;
            }
            boolean rtl = getEffectiveNodeOrientation() == NodeOrientation.RIGHT_TO_LEFT;
            boolean[] disabledFlags = new boolean[tabs.size()];
            for (int i = 0; i < tabs.size(); i++) {
                disabledFlags[i] = tabs.get(i).isDisabled();
            }
            int next = nextEnabledIndex(getSelectedIndex(), disabledFlags, event.getCode(), rtl);
            if (next >= 0 && next != getSelectedIndex()) {
                selectIndex(next, getSelectedIndex());
                event.consume();
            }
        });

        sceneProperty().addListener((obs, ov, nv) -> {
            if (nv == null) {
                stopLoop();
            }
        });
    }

    /**
     * Pure helper: resolves next enabled tab index for keyboard navigation respecting RTL order.
     */
    public static int nextEnabledIndex(int current, boolean[] disabledFlags, KeyCode key, boolean rtl) {
        if (disabledFlags == null || disabledFlags.length == 0 || key == null) {
            return -1;
        }
        int n = disabledFlags.length;
        int safeCurrent = current < 0 ? 0 : Math.min(current, n - 1);

        int step;
        switch (key) {
            case RIGHT:
                step = rtl ? -1 : 1;
                break;
            case LEFT:
                step = rtl ? 1 : -1;
                break;
            case HOME:
                step = 1;
                break;
            case END:
                step = -1;
                break;
            default:
                step = 0;
                break;
        }
        if (step == 0) {
            return safeCurrent;
        }
        if (key == KeyCode.HOME) {
            for (int i = 0; i < n; i++) {
                if (!disabledFlags[i]) {
                    return i;
                }
            }
            return -1;
        }
        if (key == KeyCode.END) {
            for (int i = n - 1; i >= 0; i--) {
                if (!disabledFlags[i]) {
                    return i;
                }
            }
            return -1;
        }
        for (int i = safeCurrent + step; i >= 0 && i < n; i += step) {
            if (!disabledFlags[i]) {
                return i;
            }
        }
        return safeCurrent;
    }

    public void setShowContent(boolean visible) {
        this.showContent = visible;
        contentHost.setVisible(visible);
        contentHost.setManaged(visible);
    }

    public void setTabs(List<TabSpec> specs) {
        tabs.clear();
        tabButtons.clear();
        tabBar.getChildren().clear();
        contentHost.getChildren().clear();
        underlinePrimed = false;
        underline.setVisible(false);

        if (specs != null) {
            tabs.addAll(specs);
        }

        for (int i = 0; i < tabs.size(); i++) {
            final int index = i;
            TabSpec spec = tabs.get(i);
            Button btn = new Button(spec.label());
            btn.getStyleClass().addAll("animated-tab-btn", "type-13", "type-medium");
            btn.setFocusTraversable(false);
            btn.setDisable(spec.isDisabled());
            if (spec.icon() != null) {
                btn.setGraphic(SvgIcons.sized(spec.icon(), 14));
                btn.setGraphicTextGap(6);
                btn.setContentDisplay(ContentDisplay.LEFT);
            }
            btn.setOnAction(e -> {
                requestFocus();
                selectIndex(index, getSelectedIndex());
            });
            tabButtons.add(btn);
            tabBar.getChildren().add(btn);
        }

        int initial = firstEnabledIndex();
        if (initial >= 0) {
            selectIndex(initial, -1);
        }
        requestLayout();
    }

    public void addTab(String id, String label, SvgIcons.Icon icon, Node content) {
        List<TabSpec> copy = new ArrayList<>(tabs);
        copy.add(new TabSpec(id, label, icon, content == null ? null : () -> content));
        setTabs(copy);
    }

    public void setTabDisable(int index, boolean disabled) {
        if (index < 0 || index >= tabs.size()) {
            return;
        }
        tabs.get(index).disabled = disabled;
        tabButtons.get(index).setDisable(disabled);
    }

    public void selectTab(String id) {
        for (int i = 0; i < tabs.size(); i++) {
            if (Objects.equals(tabs.get(i).id(), id) && !tabs.get(i).isDisabled()) {
                selectIndex(i, getSelectedIndex());
                return;
            }
        }
    }

    public void selectIndex(int index) {
        selectIndex(index, getSelectedIndex());
    }

    private void selectIndex(int index, int previousIndex) {
        if (index < 0 || index >= tabs.size() || tabs.get(index).isDisabled()) {
            return;
        }
        syncingSelection = true;
        selectedIndex.set(index);
        selectedTabId.set(tabs.get(index).id());
        syncingSelection = false;

        for (int i = 0; i < tabButtons.size(); i++) {
            Button btn = tabButtons.get(i);
            btn.getStyleClass().remove("animated-tab-btn-active");
            if (i == index) {
                btn.getStyleClass().add("animated-tab-btn-active");
            }
        }

        if (showContent) {
            Node nextContent = tabs.get(index).resolveContent();
            swapContent(nextContent, previousIndex >= 0 && previousIndex != index, index > previousIndex);
        }

        updateUnderlineTarget(underlinePrimed && previousIndex >= 0);
    }

    public int getSelectedIndex() {
        return selectedIndex.get();
    }

    public ReadOnlyIntegerProperty selectedIndexProperty() {
        return selectedIndex;
    }

    public String getSelectedTabId() {
        return selectedTabId.get();
    }

    public StringProperty selectedTabIdProperty() {
        return selectedTabId;
    }

    public ModernSlider.AccentTone getAccentTone() {
        return accentTone.get();
    }

    public void setAccentTone(ModernSlider.AccentTone tone) {
        accentTone.set(tone == null ? ModernSlider.AccentTone.AMBER : tone);
    }

    public ObjectProperty<ModernSlider.AccentTone> accentToneProperty() {
        return accentTone;
    }

    public List<TabSpec> getTabs() {
        return Collections.unmodifiableList(tabs);
    }

    private int firstEnabledIndex() {
        for (int i = 0; i < tabs.size(); i++) {
            if (!tabs.get(i).isDisabled()) {
                return i;
            }
        }
        return -1;
    }

    private void swapContent(Node nextContent, boolean animate, boolean forward) {
        if (nextContent == null) {
            contentHost.getChildren().clear();
            return;
        }
        if (contentHost.getChildren().size() == 1 && contentHost.getChildren().get(0) == nextContent) {
            return;
        }
        contentHost.getChildren().setAll(nextContent);
        if (animate && !Motion.isReduceMotion()) {
            double dir = getEffectiveNodeOrientation() == NodeOrientation.RIGHT_TO_LEFT
                    ? (forward ? -10.0 : 10.0)
                    : (forward ? 10.0 : -10.0);
            Motion.slideIn(nextContent, dir, 0, Motion.FAST);
        } else {
            nextContent.setOpacity(1.0);
            nextContent.setTranslateX(0.0);
        }
    }

    @Override
    protected void layoutChildren() {
        super.layoutChildren();
        updateUnderlineTarget(false);
    }

    private void updateUnderlineTarget(boolean animate) {
        int idx = getSelectedIndex();
        if (idx < 0 || idx >= tabButtons.size()) {
            underline.setVisible(false);
            return;
        }
        Button activeBtn = tabButtons.get(idx);
        Bounds b = activeBtn.getBoundsInParent();
        double w = Math.max(0, b.getWidth() - 12);
        if (w <= 0) {
            return;
        }
        double targetX = tabBar.getLayoutX() + b.getMinX() + 6;
        double barBottomY = headerPane.getHeight() - 3.0;
        underline.setVisible(true);
        underline.setLayoutY(Math.max(0, barBottomY));

        if (!underlinePrimed || !animate || Motion.isReduceMotion()) {
            underlinePrimed = true;
            xSpring.snapTo(targetX);
            wSpring.snapTo(w);
            stopLoop();
            applyUnderlineTransform(targetX, w);
        } else {
            xSpring.setTarget(targetX);
            wSpring.setTarget(w);
            startLoop();
        }
    }

    private void startLoop() {
        if (!animating) {
            animating = true;
            FrameClock.getInstance().register(frameListener);
        }
    }

    private void stopLoop() {
        if (animating) {
            animating = false;
            FrameClock.getInstance().unregister(frameListener);
        }
    }

    private void onFrame(double dtSeconds, long nowNanos) {
        boolean xMoving = xSpring.step(dtSeconds);
        boolean wMoving = wSpring.step(dtSeconds);
        applyUnderlineTransform(xSpring.getValue(), wSpring.getValue());
        if (!xMoving && !wMoving) {
            stopLoop();
        }
    }

    private void applyUnderlineTransform(double x, double width) {
        double safeW = Math.max(4.0, width);
        underline.setScaleX(safeW);
        underline.setTranslateX(x + (safeW - 1.0) * 0.5);
    }
}
