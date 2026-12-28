package com.daypulse.ui;

import com.daypulse.logic.AiContextBuilder;
import com.daypulse.logic.AppContext;
import com.daypulse.logic.ModuleRegistry;
import com.daypulse.model.MotionSettings;
import com.daypulse.model.ThemeMode;
import com.daypulse.fetcher.GeminiAssistantFetcher;
import com.daypulse.exception.NetworkUnavailableException;
import com.daypulse.io.HtmlEscape;
import javafx.animation.FadeTransition;
import javafx.animation.ParallelTransition;
import javafx.application.Platform;
import javafx.concurrent.Worker;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.ScrollBar;
import javafx.scene.control.TextField;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.web.WebView;
import javafx.util.Duration;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.safety.Safelist;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Right-side 440px slide-over drawer hosting DayPulse AI powered by the Google Gemini REST API
 * with live cross-module context quick-prompts, Jsoup-sanitized HTML chat bubbles inside a
 * JS-disabled {@link WebView}, inline API key setup, and deterministic offline fallback.
 */
public class AiAssistantDrawer extends StackPane {

    private static final double DRAWER_WIDTH = 440.0;

    private static final Safelist AI_HTML_SAFELIST = Safelist.none()
            .addTags("h4", "p", "ul", "ol", "li", "strong", "em", "br", "code");

    private enum StatusKind {
        CONNECTED,
        THINKING,
        OFFLINE
    }

    private enum BubbleKind {
        USER,
        ASSISTANT,
        OFFLINE_FALLBACK
    }

    private record ChatBubble(BubbleKind kind, String rawContent, String subtitle) {
    }

    private final Region scrim = new Region();
    private final VBox drawer = new VBox(10);
    private final StackPane webContainer = new StackPane();

    private final AppContext context;
    private final ModuleRegistry registry;
    private final Supplier<AiContextBuilder.ShellState> shellStateSupplier;
    private final MotionSettings motionSettings;
    private final GeminiAssistantFetcher fetcher;
    private final Consumer<String> externalOpener;
    private final Consumer<String> toastNotifier;

    private final List<ChatBubble> history = new ArrayList<>();
    private final List<Button> quickPromptButtons = new ArrayList<>();

    private WebView webView;
    private Label statusPill;
    private Label keySourceLabel;
    private VBox keySetupBar;
    private PasswordField apiKeyField;
    private TextField promptField;
    private IconButton sendButton;
    private IconButton keyToggleButton;

    private ThemeMode themeMode = ThemeMode.DARK;
    private boolean open = false;
    private boolean inFlight = false;
    private boolean keyBarVisible = false;
    private boolean pendingRenderOnSettle = false;
    private boolean autoScrollPending = false;
    private boolean scrollBarHooked = false;
    private String latestRenderedHtml = "";
    private Runnable onCloseCallback;

    private final Motion.SpringValue drawerXSpring = new Motion.SpringValue(DRAWER_WIDTH, 24.0);
    private final FrameClock.FrameListener drawerFrameListener = this::onDrawerSpringTick;
    private boolean drawerAnimating = false;
    private FadeTransition activeScrimFade;
    private Motion.HeavyHandle activeHeavy;

    public AiAssistantDrawer(
            AppContext context,
            ModuleRegistry registry,
            GeminiAssistantFetcher fetcher,
            Consumer<String> externalOpener,
            Consumer<String> toastNotifier) {
        this(context, registry, null, fetcher, externalOpener, toastNotifier);
    }

    public AiAssistantDrawer(
            AppContext context,
            ModuleRegistry registry,
            Supplier<AiContextBuilder.ShellState> shellStateSupplier,
            GeminiAssistantFetcher fetcher,
            Consumer<String> externalOpener,
            Consumer<String> toastNotifier) {
        this.context = context;
        this.registry = registry;
        this.shellStateSupplier = shellStateSupplier;
        this.motionSettings = context.getMotionSettings();
        this.fetcher = fetcher;
        this.externalOpener = externalOpener;
        this.toastNotifier = toastNotifier;

        setVisible(false);
        setManaged(false);
        setPickOnBounds(true);
        setMinSize(0, 0);

        scrim.getStyleClass().add("scrim");
        scrim.setOpacity(0.0);
        scrim.setOnMouseClicked(e -> close());

        drawer.getStyleClass().add("ai-drawer");
        drawer.setPrefWidth(DRAWER_WIDTH);
        drawer.setMaxWidth(DRAWER_WIDTH);
        drawer.setMinSize(360, 0);
        drawer.setMaxHeight(Double.MAX_VALUE);
        drawer.setTranslateX(DRAWER_WIDTH);
        drawer.setPadding(new Insets(14, 16, 12, 16));

        keySetupBar = buildKeySetupBar();
        keySetupBar.setVisible(false);
        keySetupBar.setManaged(false);

        webContainer.setMinSize(0, 0);
        VBox.setVgrow(webContainer, Priority.ALWAYS);

        drawer.getChildren().addAll(
                buildHeader(),
                buildModelBar(),
                keySetupBar,
                buildQuickPromptChips(),
                webContainer,
                buildInputBar());

        StackPane.setAlignment(drawer, Pos.CENTER_RIGHT);
        getChildren().addAll(scrim, drawer);

        appendWelcomeBubble();
        refreshConnectionStatus();

        sceneProperty().addListener((o, ov, nv) -> {
            if (nv == null) {
                stopDrawerSpring();
            }
        });
    }

    public boolean isOpen() {
        return open;
    }

    public void setOnCloseCallback(Runnable onCloseCallback) {
        this.onCloseCallback = onCloseCallback;
    }

    public void setThemeMode(ThemeMode mode) {
        this.themeMode = mode == null ? ThemeMode.DARK : mode;
        if (webView != null && open) {
            renderConversation();
        }
    }

    public void prewarm() {
        if (webView == null) {
            ensureWebView();
            renderConversation();
        }
    }

    public void toggle() {
        if (open) {
            close();
        } else {
            open();
        }
    }

    public void open() {
        if (open) {
            return;
        }
        open = true;
        refreshConnectionStatus();
        ensureWebView();

        setVisible(true);
        setManaged(true);

        boolean reduce = motionSettings.isReduceMotion() || Motion.isReduceMotion();
        stopDrawerSpring();
        if (activeScrimFade != null) {
            activeScrimFade.stop();
        }

        if (!reduce && !latestRenderedHtml.isEmpty()) {
            pendingRenderOnSettle = true;
        } else {
            pendingRenderOnSettle = false;
            renderConversation();
        }

        Duration scrimDur = reduce ? Motion.INSTANT : Motion.BASE;
        FadeTransition fadeScrim = new FadeTransition(scrimDur, scrim);
        fadeScrim.setFromValue(scrim.getOpacity());
        fadeScrim.setToValue(1.0);
        fadeScrim.setInterpolator(Motion.DECELERATE);
        activeScrimFade = fadeScrim;
        fadeScrim.play();

        if (!reduce) {
            activeHeavy = Motion.tryAcquireHeavy();
        }
        if (reduce || activeHeavy == null) {
            drawer.setTranslateX(0.0);
            drawerXSpring.snapTo(0.0);
            drawer.setOpacity(0.0);
            FadeTransition fadeDrawer = new FadeTransition(Motion.INSTANT, drawer);
            fadeDrawer.setToValue(1.0);
            fadeDrawer.setInterpolator(Motion.DECELERATE);
            fadeDrawer.play();
            Platform.runLater(() -> promptField.requestFocus());
        } else {
            Motion.enableSpeedCache(drawer);
            drawer.setOpacity(1.0);
            drawerXSpring.snapTo(DRAWER_WIDTH);
            drawerXSpring.setTarget(0.0);
            drawer.setTranslateX(DRAWER_WIDTH);
            startDrawerSpring();
        }
    }

    public void close() {
        if (!open) {
            return;
        }
        open = false;
        boolean reduce = motionSettings.isReduceMotion() || Motion.isReduceMotion();
        stopDrawerSpring();
        if (activeScrimFade != null) {
            activeScrimFade.stop();
        }

        FadeTransition fadeScrim = new FadeTransition(reduce ? Motion.INSTANT : Motion.FAST, scrim);
        fadeScrim.setFromValue(scrim.getOpacity());
        fadeScrim.setToValue(0.0);
        fadeScrim.setInterpolator(Motion.ACCELERATE);
        activeScrimFade = fadeScrim;

        if (reduce) {
            FadeTransition fadeDrawer = new FadeTransition(Motion.INSTANT, drawer);
            fadeDrawer.setToValue(0.0);
            fadeDrawer.setInterpolator(Motion.ACCELERATE);
            ParallelTransition group = new ParallelTransition(fadeScrim, fadeDrawer);
            group.setOnFinished(e -> finishClose());
            group.play();
        } else {
            Motion.enableSpeedCache(drawer);
            fadeScrim.play();
            drawerXSpring.snapTo(drawer.getTranslateX());
            drawerXSpring.setTarget(DRAWER_WIDTH);
            startDrawerSpring();
        }
    }

    public void refreshConnectionStatus() {
        if (inFlight) {
            applyStatusPill(StatusKind.THINKING, "Thinking...");
            return;
        }
        boolean simOffline = context.getDemoOverrides().simulateOffline();
        if (!simOffline && fetcher.hasApiKey()) {
            applyStatusPill(StatusKind.CONNECTED, "Connected");
        } else {
            applyStatusPill(StatusKind.OFFLINE, "Offline Fallback");
        }
        if (keySourceLabel != null) {
            if (simOffline) {
                keySourceLabel.setText("Simulated offline");
            } else if (fetcher.hasEnvApiKey()) {
                keySourceLabel.setText("Key: GEMINI_API_KEY env");
            } else if (fetcher.hasApiKey()) {
                keySourceLabel.setText("Key: api-key.txt");
            } else {
                keySourceLabel.setText("No API key set");
            }
        }
    }

    private HBox buildHeader() {
        StackPane sparkBadge = new StackPane(SvgIcons.sized(SvgIcons.Icon.SPARKLES, 15));
        sparkBadge.getStyleClass().add("ai-header-badge");

        Label title = new Label("DayPulse AI");
        title.getStyleClass().addAll("font-serif", "type-18", "dp-text");
        title.setMinWidth(Region.USE_PREF_SIZE);

        statusPill = new Label("Offline Fallback");
        statusPill.getStyleClass().addAll("ai-status-pill", "type-11", "type-semibold");
        statusPill.setMinWidth(Region.USE_PREF_SIZE);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        keyToggleButton = new IconButton(
                SvgIcons.Icon.KEY,
                "Configure Gemini API Key",
                "API Key Setup");
        keyToggleButton.setOnAction(e -> toggleKeySetupBar());

        IconButton clearChatBtn = new IconButton(
                SvgIcons.Icon.TRASH,
                "Clear conversation",
                "Clear Chat");
        clearChatBtn.setOnAction(e -> clearChat());

        IconButton closeBtn = new IconButton(
                SvgIcons.Icon.CLOSE,
                "Close DayPulse AI",
                "Close (Esc)");
        closeBtn.setOnAction(e -> close());

        HBox header = new HBox(6, sparkBadge, title, statusPill, spacer, keyToggleButton, clearChatBtn, closeBtn);
        header.setAlignment(Pos.CENTER_LEFT);
        return header;
    }

    private HBox buildModelBar() {
        Chip modelBadge = new Chip("Gemini 3.5 Flash Lite", "chip-primary", null);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        keySourceLabel = new Label("No API key set");
        keySourceLabel.getStyleClass().addAll("type-11", "text-muted");
        keySourceLabel.setMinWidth(Region.USE_PREF_SIZE);

        HBox bar = new HBox(10, modelBadge, spacer, keySourceLabel);
        bar.setAlignment(Pos.CENTER_LEFT);
        return bar;
    }

    private VBox buildKeySetupBar() {
        Label hint = new Label("Gemini API key (stored locally in gitignored api-key.txt):");
        hint.getStyleClass().addAll("type-11", "text-muted");
        hint.setWrapText(true);

        apiKeyField = new PasswordField();
        apiKeyField.setPromptText("Paste Gemini API key...");
        apiKeyField.getStyleClass().add("dp-field");
        apiKeyField.setOnAction(e -> handleSaveKey());
        HBox.setHgrow(apiKeyField, Priority.ALWAYS);

        Button saveBtn = new Button("Save Key");
        saveBtn.getStyleClass().addAll("dp-primary-btn", "type-12");
        saveBtn.setMinWidth(Region.USE_PREF_SIZE);
        saveBtn.setOnAction(e -> handleSaveKey());

        Button clearBtn = new Button("Clear");
        clearBtn.getStyleClass().addAll("dp-secondary-btn", "type-12");
        clearBtn.setMinWidth(Region.USE_PREF_SIZE);
        clearBtn.setOnAction(e -> handleClearKey());

        HBox row = new HBox(8, apiKeyField, saveBtn, clearBtn);
        row.setAlignment(Pos.CENTER_LEFT);

        VBox box = new VBox(6, hint, row);
        box.getStyleClass().add("ai-key-bar");
        return box;
    }

    private FlowPane buildQuickPromptChips() {
        FlowPane flow = new FlowPane(6, 6);
        flow.setPrefWrapLength(DRAWER_WIDTH - 36);

        Button summarizeBtn = createQuickChip(
                "Summarize My Day",
                "Give me a 4-bullet DayPulse briefing combining today's weather/AQI, headlines, recipe plan, Study & Focus tasks, and radio status.");
        Button explainArticleBtn = createQuickChip(
                "Explain Article",
                "Summarize the active VeriRead article in 3 concise, plain-English sentences.");
        Button swapIngredientsBtn = createQuickChip(
                "Swap Ingredients",
                "Suggest smart kitchen substitutions and review the Celsius cooking steps and macros for the active CookShift recipe.");
        Button planFocusBtn = createQuickChip(
                "Plan Focus",
                "Prioritize my pending Study & Focus tasks, suggest a sprint schedule around today's best outdoor break window, and recommend focus radio.");

        flow.getChildren().addAll(summarizeBtn, explainArticleBtn, swapIngredientsBtn, planFocusBtn);
        return flow;
    }

    private Button createQuickChip(String label, String promptText) {
        Button btn = new Button(label);
        btn.getStyleClass().addAll("ai-prompt-chip", "type-11");
        btn.setTooltip(ModernTooltip.create("Send prompt with live DayPulse session context"));
        btn.setOnAction(e -> submitPrompt(label, promptText));
        MotionTokens.installPressScale(btn, () -> motionSettings.isReduceMotion() || Motion.isReduceMotion());
        quickPromptButtons.add(btn);
        return btn;
    }

    private HBox buildInputBar() {
        promptField = new TextField();
        promptField.setPromptText("Ask about weather, articles, recipes, tasks, or radio...");
        promptField.getStyleClass().addAll("dp-field", "ai-prompt-field");
        promptField.setOnAction(e -> submitTypedPrompt());
        HBox.setHgrow(promptField, Priority.ALWAYS);

        sendButton = new IconButton(
                SvgIcons.Icon.SEND,
                "Send prompt",
                "Send to DayPulse AI");
        sendButton.getStyleClass().add("ai-send-btn");
        sendButton.setMinWidth(Region.USE_PREF_SIZE);
        sendButton.setOnAction(e -> submitTypedPrompt());

        HBox bar = new HBox(8, promptField, sendButton);
        bar.setAlignment(Pos.CENTER_LEFT);
        return bar;
    }

    private void toggleKeySetupBar() {
        keyBarVisible = !keyBarVisible;
        keySetupBar.setVisible(keyBarVisible);
        keySetupBar.setManaged(keyBarVisible);
        keyToggleButton.setActiveToggled(keyBarVisible);
        if (keyBarVisible) {
            Platform.runLater(() -> apiKeyField.requestFocus());
        }
    }

    private void handleSaveKey() {
        String key = apiKeyField.getText();
        try {
            fetcher.saveApiKey(key);
            apiKeyField.clear();
            keyBarVisible = false;
            keySetupBar.setVisible(false);
            keySetupBar.setManaged(false);
            keyToggleButton.setActiveToggled(false);
            refreshConnectionStatus();
            if (fetcher.hasApiKey()) {
                toastNotifier.accept("Gemini API key saved to api-key.txt");
            } else {
                toastNotifier.accept("Saved empty key — Offline Fallback active");
            }
        } catch (Exception ex) {
            toastNotifier.accept("Failed saving API key: " + ex.getMessage());
        }
    }

    private void handleClearKey() {
        try {
            fetcher.clearApiKey();
            apiKeyField.clear();
            refreshConnectionStatus();
            toastNotifier.accept(fetcher.hasEnvApiKey()
                    ? "Cleared api-key.txt (using GEMINI_API_KEY env var)"
                    : "Cleared api-key.txt — Offline Fallback active");
        } catch (Exception ex) {
            toastNotifier.accept("Could not clear api-key.txt: " + ex.getMessage());
        }
    }

    private void clearChat() {
        if (inFlight) {
            return;
        }
        history.clear();
        appendWelcomeBubble();
        renderConversation();
    }

    private void appendWelcomeBubble() {
        history.add(new ChatBubble(
                BubbleKind.ASSISTANT,
                "<h4>Welcome to DayPulse AI</h4>"
                        + "<p>Tap a quick-prompt chip above or ask anything across the whole app: "
                        + "Morning Pulse weather, VeriRead articles &amp; headlines, CookShift recipes, Study &amp; Focus tasks, or SoundPulse radio.</p>",
                "Session Ready"));
    }

    private void submitTypedPrompt() {
        String text = promptField.getText();
        if (text == null || text.isBlank()) {
            Motion.shake(promptField);
            return;
        }
        String trimmed = text.trim();
        promptField.clear();
        submitPrompt(trimmed, trimmed);
    }

    private void submitPrompt(String displayUserText, String fullPrompt) {
        if (inFlight) {
            return;
        }
        AiContextBuilder.ShellState shellState = shellStateSupplier != null ? shellStateSupplier.get() : null;
        String snapshot = AiContextBuilder.buildLiveSnapshot(context, registry, shellState);
        String recentConversation = buildRecentConversationText();
        boolean simOffline = context.getDemoOverrides().simulateOffline();
        String chosenModel = fetcher.getSelectedModel();

        history.add(new ChatBubble(BubbleKind.USER, displayUserText, chosenModel));
        setRequestInFlight(true);
        ensureWebView();
        renderConversation();

        Thread worker = new Thread(() -> {
            try {
                String htmlReply = fetcher.askAssistant(fullPrompt, snapshot, recentConversation, simOffline);
                String safeHtml = sanitizeAiHtml(htmlReply);
                Platform.runLater(() -> {
                    history.add(new ChatBubble(BubbleKind.ASSISTANT, safeHtml, chosenModel));
                    setRequestInFlight(false);
                    refreshConnectionStatus();
                    renderConversation();
                });
            } catch (NetworkUnavailableException offlineEx) {
                String fallbackHtml = AiContextBuilder.buildOfflineSummaryHtml(
                        context, registry, offlineEx.getMessage());
                String safeFallback = sanitizeAiHtml(fallbackHtml);
                Platform.runLater(() -> {
                    toastNotifier.accept("DayPulse AI offline fallback: " + offlineEx.getMessage());
                    history.add(new ChatBubble(BubbleKind.OFFLINE_FALLBACK, safeFallback, "Local Offline Briefing"));
                    setRequestInFlight(false);
                    applyStatusPill(StatusKind.OFFLINE, "Offline Fallback");
                    if (keySourceLabel != null && context.getDemoOverrides().simulateOffline()) {
                        keySourceLabel.setText("Simulated offline");
                    }
                    renderConversation();
                });
            } catch (Exception unexpectedEx) {
                String fallbackHtml = AiContextBuilder.buildOfflineSummaryHtml(
                        context, registry, "Unexpected error: " + unexpectedEx.getMessage());
                String safeFallback = sanitizeAiHtml(fallbackHtml);
                Platform.runLater(() -> {
                    toastNotifier.accept("DayPulse AI unavailable — showing offline summary");
                    history.add(new ChatBubble(BubbleKind.OFFLINE_FALLBACK, safeFallback, "Local Offline Briefing"));
                    setRequestInFlight(false);
                    applyStatusPill(StatusKind.OFFLINE, "Offline Fallback");
                    renderConversation();
                });
            }
        }, "daypulse-gemini-ai");
        worker.setDaemon(true);
        worker.start();
    }

    private String buildRecentConversationText() {
        if (history.size() <= 1) {
            return "";
        }
        List<String> lines = new ArrayList<>();
        int count = 0;
        for (int i = history.size() - 1; i >= 0 && count < 6; i--) {
            ChatBubble b = history.get(i);
            if (b.kind() == BubbleKind.OFFLINE_FALLBACK || "Session Ready".equals(b.subtitle())) {
                continue;
            }
            String plain = Jsoup.parse(b.rawContent()).text().trim();
            if (plain.isEmpty()) {
                continue;
            }
            if (plain.length() > 360) {
                plain = plain.substring(0, 357) + "...";
            }
            String speaker = b.kind() == BubbleKind.USER ? "User" : "DayPulse AI";
            lines.add(0, speaker + ": " + plain);
            count++;
        }
        return String.join("\n", lines);
    }

    private void setRequestInFlight(boolean active) {
        this.inFlight = active;
        if (promptField != null) {
            promptField.setDisable(active);
        }
        if (sendButton != null) {
            sendButton.setDisable(active);
        }
        for (Button chip : quickPromptButtons) {
            chip.setDisable(active);
        }
        if (active) {
            applyStatusPill(StatusKind.THINKING, "Thinking...");
        } else if (open) {
            Platform.runLater(() -> promptField.requestFocus());
        }
    }

    private void applyStatusPill(StatusKind kind, String text) {
        if (statusPill == null) {
            return;
        }
        statusPill.getStyleClass().removeAll("ai-status-connected", "ai-status-thinking", "ai-status-offline");
        switch (kind) {
            case CONNECTED:
                statusPill.getStyleClass().add("ai-status-connected");
                break;
            case THINKING:
                statusPill.getStyleClass().add("ai-status-thinking");
                break;
            case OFFLINE:
            default:
                statusPill.getStyleClass().add("ai-status-offline");
                break;
        }
        statusPill.setText(text);
    }

    private void ensureWebView() {
        if (webView == null) {
            webView = WebViewFactory.createSandboxed(externalOpener);
            webView.setPageFill(Color.TRANSPARENT);
            webView.setMinSize(0, 0);
            webView.setPrefHeight(200);
            webView.getEngine().getLoadWorker().stateProperty().addListener((obs, ov, nv) -> {
                if (nv == Worker.State.SUCCEEDED) {
                    scrollWebViewToBottom();
                }
            });
            webContainer.getChildren().setAll(webView);
        }
    }

    private void scrollWebViewToBottom() {
        if (webView == null) {
            return;
        }
        autoScrollPending = true;
        applyScrollBarBottom();
        javafx.animation.PauseTransition settle = new javafx.animation.PauseTransition(Duration.millis(180));
        settle.setOnFinished(e -> applyScrollBarBottom());
        settle.play();
    }

    private void applyScrollBarBottom() {
        if (webView == null || !autoScrollPending) {
            return;
        }
        Set<Node> bars = webView.lookupAll(".scroll-bar");
        for (Node node : bars) {
            if (node instanceof ScrollBar) {
                ScrollBar sb = (ScrollBar) node;
                if (sb.getOrientation() != Orientation.VERTICAL) {
                    continue;
                }
                if (!scrollBarHooked) {
                    scrollBarHooked = true;
                    sb.maxProperty().addListener((obs, ov, nv) -> {
                        if (autoScrollPending && nv.doubleValue() > 0.0) {
                            sb.setValue(nv.doubleValue());
                            autoScrollPending = false;
                        }
                    });
                }
                if (sb.getMax() > 0.0) {
                    sb.setValue(sb.getMax());
                    autoScrollPending = false;
                }
            }
        }
    }

    private void renderConversation() {
        if (webView == null) {
            return;
        }
        String html = buildTranscriptHtml();
        if (html.equals(latestRenderedHtml)) {
            return;
        }
        latestRenderedHtml = html;
        webView.getEngine().loadContent(html);
    }

    private String buildTranscriptHtml() {
        boolean light = themeMode == ThemeMode.LIGHT;
        String bg = light ? "#FAF7F1" : "#0F162A";
        String cardBg = light ? "#FFFFFF" : "#151E34";
        String cardBorder = light ? "rgba(27,34,51,0.12)" : "rgba(255,255,255,0.08)";
        String fallbackBorder = light ? "rgba(180,83,9,0.34)" : "rgba(255,176,32,0.34)";
        String text = light ? "#1B2233" : "#E8ECF4";
        String muted = light ? "#556075" : "#9AA4B8";
        String userBg = light ? "#B45309" : "#3B82F6";
        String userText = "#FFFFFF";
        String accent = light ? "#D97706" : "#38BDF8";

        StringBuilder sb = new StringBuilder();
        sb.append("<!DOCTYPE html><html lang=\"en\"><head><meta charset=\"UTF-8\">");
        sb.append("<meta http-equiv=\"Content-Security-Policy\" content=\"default-src 'none'; style-src 'unsafe-inline';\">");
        sb.append("<style>");
        sb.append("* { box-sizing: border-box; }");
        sb.append("html, body { margin: 0; padding: 4px 14px 24px 14px; background: ").append(bg).append("; color: ").append(text)
                .append("; font-family: -apple-system, BlinkMacSystemFont, \"Segoe UI\", \"Inter\", sans-serif; font-size: 13.5px; line-height: 1.5; }");
        sb.append("::-webkit-scrollbar { width: 5px; }");
        sb.append("::-webkit-scrollbar-track { background: transparent; }");
        sb.append("::-webkit-scrollbar-thumb { background: rgba(148, 163, 184, 0.35); border-radius: 999px; }");
        sb.append(".feed { display: flex; flex-direction: column; gap: 10px; }");
        sb.append(".msg-row { display: flex; flex-direction: column; }");
        sb.append(".msg-row.user { align-items: flex-end; }");
        sb.append(".msg-row.ai { align-items: flex-start; }");
        sb.append(".bubble { max-width: 92%; padding: 10px 13px; border-radius: 14px; word-wrap: break-word; }");
        sb.append(".bubble.user { background: ").append(userBg).append("; color: ").append(userText)
                .append("; border-bottom-right-radius: 4px; font-weight: 500; }");
        sb.append(".bubble.ai { background: ").append(cardBg).append("; border: 1px solid ").append(cardBorder)
                .append("; border-bottom-left-radius: 4px; }");
        sb.append(".bubble.offline { background: ").append(cardBg).append("; border: 1px solid ").append(fallbackBorder)
                .append("; border-bottom-left-radius: 4px; }");
        sb.append(".meta { font-size: 10.5px; color: ").append(muted).append("; margin: 3px 4px 0 4px; letter-spacing: 0.02em; }");
        sb.append(".bubble h4 { margin: 0 0 6px 0; font-size: 14px; color: ").append(accent).append("; }");
        sb.append(".bubble p { margin: 0 0 6px 0; }");
        sb.append(".bubble p:last-child { margin-bottom: 0; }");
        sb.append(".bubble ul, .bubble ol { margin: 4px 0 6px 18px; padding: 0; }");
        sb.append(".bubble li { margin: 3px 0; }");
        sb.append(".bubble strong { font-weight: 600; }");
        sb.append(".thinking-dots { display: inline-flex; gap: 5px; align-items: center; padding: 4px 2px; }");
        sb.append(".dot { width: 7px; height: 7px; border-radius: 50%; background: ").append(accent)
                .append("; animation: pulseDot 1.1s infinite ease-in-out; }");
        sb.append(".dot:nth-child(2) { animation-delay: 0.18s; }");
        sb.append(".dot:nth-child(3) { animation-delay: 0.36s; }");
        sb.append("@keyframes pulseDot { 0%, 80%, 100% { opacity: 0.25; transform: scale(0.85); } 40% { opacity: 1.0; transform: scale(1.1); } }");
        sb.append("</style></head><body><div class=\"feed\">");

        for (ChatBubble bubble : history) {
            if (bubble.kind() == BubbleKind.USER) {
                sb.append("<div class=\"msg-row user\"><div class=\"bubble user\">")
                        .append(HtmlEscape.escape(bubble.rawContent()))
                        .append("</div><div class=\"meta\">You</div></div>");
            } else {
                String cls = bubble.kind() == BubbleKind.OFFLINE_FALLBACK ? "offline" : "ai";
                String metaLabel = bubble.subtitle() == null || bubble.subtitle().isBlank()
                        ? "DayPulse AI"
                        : "DayPulse AI · " + HtmlEscape.escape(bubble.subtitle());
                sb.append("<div class=\"msg-row ai\"><div class=\"bubble ").append(cls).append("\">")
                        .append(bubble.rawContent())
                        .append("</div><div class=\"meta\">").append(metaLabel).append("</div></div>");
            }
        }

        if (inFlight) {
            sb.append("<div class=\"msg-row ai\"><div class=\"bubble ai\">")
                    .append("<div class=\"thinking-dots\"><span class=\"dot\"></span><span class=\"dot\"></span><span class=\"dot\"></span></div>")
                    .append("</div><div class=\"meta\">Thinking...</div></div>");
        }

        sb.append("</div></body></html>");
        return sb.toString();
    }

    /**
     * Strips accidental markdown fences and sanitizes Gemini HTML using Jsoup's restricted tag whitelist.
     */
    public static String sanitizeAiHtml(String rawHtml) {
        if (rawHtml == null || rawHtml.isBlank()) {
            return "<p>No content returned.</p>";
        }
        String cleaned = rawHtml.trim();
        if (cleaned.startsWith("```")) {
            int firstNewline = cleaned.indexOf('\n');
            if (firstNewline >= 0) {
                cleaned = cleaned.substring(firstNewline + 1);
            }
            if (cleaned.endsWith("```")) {
                cleaned = cleaned.substring(0, cleaned.length() - 3);
            }
        }
        Document.OutputSettings outSettings = new Document.OutputSettings().prettyPrint(false);
        String sanitized = Jsoup.clean(cleaned.trim(), "", AI_HTML_SAFELIST, outSettings);
        return sanitized.isBlank()
                ? "<p>" + HtmlEscape.escape(cleaned.trim()) + "</p>"
                : sanitized;
    }

    private void startDrawerSpring() {
        if (!drawerAnimating) {
            drawerAnimating = true;
            FrameClock.getInstance().register(drawerFrameListener);
        }
    }

    private void stopDrawerSpring() {
        if (drawerAnimating) {
            drawerAnimating = false;
            FrameClock.getInstance().unregister(drawerFrameListener);
        }
        Motion.clearSpeedCache(drawer);
        if (activeHeavy != null) {
            activeHeavy.finish();
            activeHeavy = null;
        }
    }

    private void onDrawerSpringTick(double dtSeconds, long nowNanos) {
        boolean moving = drawerXSpring.step(dtSeconds);
        drawer.setTranslateX(drawerXSpring.getValue());
        if (!moving) {
            stopDrawerSpring();
            if (!open) {
                finishClose();
            } else {
                drawer.setTranslateX(0.0);
                if (pendingRenderOnSettle) {
                    pendingRenderOnSettle = false;
                    renderConversation();
                }
                Platform.runLater(() -> promptField.requestFocus());
            }
        }
    }

    private void finishClose() {
        setVisible(false);
        setManaged(false);
        drawer.setOpacity(1.0);
        drawer.setTranslateX(DRAWER_WIDTH);
        if (onCloseCallback != null) {
            onCloseCallback.run();
        }
    }
}
