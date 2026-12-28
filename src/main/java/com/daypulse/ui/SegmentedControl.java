package com.daypulse.ui;

import javafx.beans.property.IntegerProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.ReadOnlyIntegerProperty;
import javafx.beans.property.SimpleIntegerProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.geometry.Bounds;
import javafx.geometry.NodeOrientation;
import javafx.geometry.Pos;
import javafx.scene.AccessibleRole;
import javafx.scene.control.Button;
import javafx.scene.control.ContentDisplay;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Compact pill segmented selector with a GPU-gliding spring indicator behind the active option,
 * optional Lucide icons, RTL support, and full keyboard arrow/Home/End navigation.
 */
public class SegmentedControl<T> extends StackPane {

    public record Segment<T>(T value, String label, SvgIcons.Icon icon) {
        public Segment(T value, String label) {
            this(value, label, null);
        }
    }

    private final List<Segment<T>> items = new ArrayList<>();
    private final List<Button> itemButtons = new ArrayList<>();

    private final Region indicator = new Region();
    private final HBox row = new HBox(2);

    private final IntegerProperty selectedIndex = new SimpleIntegerProperty(-1);
    private final ObjectProperty<T> selectedValue = new SimpleObjectProperty<>(null);
    private final ObjectProperty<ModernSlider.AccentTone> accentTone =
            new SimpleObjectProperty<>(ModernSlider.AccentTone.AMBER);

    private final Motion.SpringValue xSpring = new Motion.SpringValue(0, 32.0);
    private final Motion.SpringValue wSpring = new Motion.SpringValue(0, 32.0);
    private final FrameClock.FrameListener frameListener = this::onFrame;
    private boolean animating;
    private boolean indicatorPrimed;
    private boolean syncingSelection;

    public SegmentedControl() {
        this(Collections.emptyList());
    }

    public SegmentedControl(List<Segment<T>> initialItems) {
        getStyleClass().addAll("segmented-control", ModernSlider.AccentTone.AMBER.styleClass());
        setAlignment(Pos.CENTER_LEFT);
        setMinWidth(Region.USE_PREF_SIZE);
        setFocusTraversable(true);
        setAccessibleRole(AccessibleRole.TAB_PANE);
        setAccessibleText("Segmented control");

        indicator.getStyleClass().add("segmented-indicator");
        indicator.setManaged(false);
        indicator.setMouseTransparent(true);
        indicator.setVisible(false);

        row.getStyleClass().add("segmented-row");
        row.setAlignment(Pos.CENTER_LEFT);

        getChildren().addAll(indicator, row);

        accentTone.addListener((obs, oldTone, newTone) -> {
            if (oldTone != null) {
                getStyleClass().remove(oldTone.styleClass());
            }
            if (newTone != null && !getStyleClass().contains(newTone.styleClass())) {
                getStyleClass().add(newTone.styleClass());
            }
        });

        selectedIndex.addListener((obs, ov, nv) -> {
            if (syncingSelection) {
                return;
            }
            int idx = nv.intValue();
            applySelectionIndex(idx, true);
        });

        selectedValue.addListener((obs, ov, nv) -> {
            if (syncingSelection) {
                return;
            }
            int idx = indexOfValue(nv);
            if (idx >= 0) {
                applySelectionIndex(idx, true);
            }
        });

        addEventHandler(KeyEvent.KEY_PRESSED, event -> {
            if (isDisabled() || items.isEmpty()) {
                return;
            }
            boolean rtl = getEffectiveNodeOrientation() == NodeOrientation.RIGHT_TO_LEFT;
            int next = nextIndexForKey(getSelectedIndex(), items.size(), event.getCode(), rtl);
            if (next >= 0 && next != getSelectedIndex()) {
                selectIndex(next);
                event.consume();
            }
        });

        sceneProperty().addListener((obs, ov, nv) -> {
            if (nv == null) {
                stopLoop();
            }
        });

        if (initialItems != null && !initialItems.isEmpty()) {
            setItems(initialItems);
        }
    }

    /**
     * Pure helper: resolves target segment index from keyboard navigation keys respecting RTL order.
     */
    public static int nextIndexForKey(int current, int count, KeyCode key, boolean rtl) {
        if (count <= 0 || key == null) {
            return -1;
        }
        int safeCurrent = current < 0 ? 0 : Math.min(current, count - 1);
        switch (key) {
            case RIGHT:
                return rtl ? Math.max(0, safeCurrent - 1) : Math.min(count - 1, safeCurrent + 1);
            case LEFT:
                return rtl ? Math.min(count - 1, safeCurrent + 1) : Math.max(0, safeCurrent - 1);
            case HOME:
                return 0;
            case END:
                return count - 1;
            default:
                return safeCurrent;
        }
    }

    public void setItems(List<Segment<T>> newItems) {
        items.clear();
        itemButtons.clear();
        row.getChildren().clear();
        indicatorPrimed = false;
        indicator.setVisible(false);

        if (newItems != null) {
            items.addAll(newItems);
        }

        for (int i = 0; i < items.size(); i++) {
            final int index = i;
            Segment<T> seg = items.get(i);
            Button btn = new Button(seg.label());
            btn.getStyleClass().addAll("segmented-item", "type-12", "type-medium");
            btn.setFocusTraversable(false);
            btn.setMinWidth(Region.USE_PREF_SIZE);
            btn.setMaxWidth(Double.MAX_VALUE);
            HBox.setHgrow(btn, Priority.SOMETIMES);
            if (seg.icon() != null) {
                btn.setGraphic(SvgIcons.sized(seg.icon(), 14));
                btn.setGraphicTextGap(6);
                btn.setContentDisplay(ContentDisplay.LEFT);
            }
            btn.setOnAction(e -> {
                requestFocus();
                selectIndex(index);
            });
            itemButtons.add(btn);
            row.getChildren().add(btn);
        }

        if (!items.isEmpty()) {
            int restored = indexOfValue(getSelectedValue());
            applySelectionIndex(restored >= 0 ? restored : 0, false);
        } else {
            syncingSelection = true;
            selectedIndex.set(-1);
            selectedValue.set(null);
            syncingSelection = false;
        }
        requestLayout();
    }

    public void addItem(T value, String label) {
        addItem(value, label, null);
    }

    public void addItem(T value, String label, SvgIcons.Icon icon) {
        List<Segment<T>> copy = new ArrayList<>(items);
        copy.add(new Segment<>(value, label, icon));
        setItems(copy);
    }

    public void selectIndex(int index) {
        applySelectionIndex(index, true);
    }

    public int getSelectedIndex() {
        return selectedIndex.get();
    }

    public ReadOnlyIntegerProperty selectedIndexProperty() {
        return selectedIndex;
    }

    public T getSelectedValue() {
        return selectedValue.get();
    }

    public void setSelectedValue(T value) {
        int idx = indexOfValue(value);
        if (idx >= 0) {
            applySelectionIndex(idx, true);
        } else {
            selectedValue.set(value);
        }
    }

    public ObjectProperty<T> selectedValueProperty() {
        return selectedValue;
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

    public List<Segment<T>> getItems() {
        return Collections.unmodifiableList(items);
    }

    private int indexOfValue(T target) {
        for (int i = 0; i < items.size(); i++) {
            if (Objects.equals(items.get(i).value(), target)) {
                return i;
            }
        }
        return -1;
    }

    private void applySelectionIndex(int index, boolean animate) {
        if (index < 0 || index >= items.size()) {
            return;
        }
        syncingSelection = true;
        selectedIndex.set(index);
        selectedValue.set(items.get(index).value());
        syncingSelection = false;

        for (int i = 0; i < itemButtons.size(); i++) {
            Button btn = itemButtons.get(i);
            boolean active = (i == index);
            btn.getStyleClass().remove("segmented-item-active");
            if (active) {
                btn.getStyleClass().add("segmented-item-active");
            }
        }
        updateIndicatorTarget(animate && indicatorPrimed);
    }

    @Override
    protected void layoutChildren() {
        super.layoutChildren();
        updateIndicatorTarget(false);
    }

    private void updateIndicatorTarget(boolean animate) {
        int idx = getSelectedIndex();
        if (idx < 0 || idx >= itemButtons.size()) {
            indicator.setVisible(false);
            return;
        }
        Button activeBtn = itemButtons.get(idx);
        Bounds b = activeBtn.getBoundsInParent();
        double w = b.getWidth();
        double h = b.getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        double targetX = row.getLayoutX() + b.getMinX();
        double targetY = row.getLayoutY() + b.getMinY();
        indicator.setVisible(true);
        indicator.setLayoutY(targetY);

        if (!indicatorPrimed || !animate || Motion.isReduceMotion()) {
            indicatorPrimed = true;
            xSpring.snapTo(targetX);
            wSpring.snapTo(w);
            stopLoop();
            indicator.resize(w, h);
            indicator.setTranslateX(targetX);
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
        int idx = getSelectedIndex();
        double h = (idx >= 0 && idx < itemButtons.size()) ? itemButtons.get(idx).getHeight() : indicator.getHeight();
        if (h > 0) {
            indicator.resize(Math.max(4, wSpring.getValue()), h);
        }
        indicator.setTranslateX(xSpring.getValue());
        if (!xMoving && !wMoving) {
            stopLoop();
        }
    }
}
