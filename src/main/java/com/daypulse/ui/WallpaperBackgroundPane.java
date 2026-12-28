package com.daypulse.ui;

import com.daypulse.model.ThemeMode;
import javafx.animation.FadeTransition;
import javafx.animation.PauseTransition;
import javafx.beans.value.ChangeListener;
import javafx.geometry.Rectangle2D;
import javafx.scene.CacheHint;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.util.Duration;

import java.io.IOException;
import java.net.JarURLConnection;
import java.net.URL;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * Full-bleed background wallpaper slideshow used on non-weather workspaces
 * (VeriRead, CookShift, Study &amp; Focus, and SoundPulse Radio).
 * Cycles every 10 seconds through theme-specific wallpapers under
 * {@code /images/wallpapers/light/} and {@code /images/wallpapers/dark/}
 * using asynchronous image loading, cover-ratio cropping, and GPU opacity crossfades.
 */
public class WallpaperBackgroundPane extends StackPane {

    public static final Duration SLIDE_INTERVAL = Duration.seconds(10);
    private static final Duration CROSSFADE_DURATION = Duration.millis(850);
    private static final double REQUESTED_MAX_WIDTH = 1920.0;
    private static final double REQUESTED_MAX_HEIGHT = 1080.0;

    private final ImageView backView = new ImageView();
    private final ImageView frontView = new ImageView();
    private final Region readabilityScrim = new Region();
    private final PauseTransition slideTimer = new PauseTransition(SLIDE_INTERVAL);

    private ThemeMode themeMode = ThemeMode.DARK;
    private boolean active = false;
    private boolean reduceMotion = false;

    private List<String> lightUrls = List.of();
    private List<String> darkUrls = List.of();
    private List<String> activeUrls = List.of();
    private int currentIndex = -1;

    private FadeTransition activeFade;
    private Image pendingImage;
    private ChangeListener<Number> pendingProgressListener;
    private ChangeListener<Boolean> pendingErrorListener;

    public WallpaperBackgroundPane() {
        setMouseTransparent(true);
        setPickOnBounds(false);

        configureImageView(backView);
        configureImageView(frontView);
        frontView.setOpacity(0.0);

        readabilityScrim.setMouseTransparent(true);
        getChildren().addAll(backView, frontView, readabilityScrim);

        slideTimer.setOnFinished(e -> advanceSlide());
        reloadCatalog();
        applyScrimStyle();
    }

    private static void configureImageView(ImageView view) {
        view.setManaged(false);
        view.setPreserveRatio(true);
        view.setSmooth(true);
        view.setCache(true);
        view.setCacheHint(CacheHint.SPEED);
    }

    /**
     * Re-scans the {@code light} and {@code dark} wallpaper folders cleanly.
     */
    public void reloadCatalog() {
        this.lightUrls = discoverWallpapers("light");
        this.darkUrls = discoverWallpapers("dark");
        selectThemePlaylist();
    }

    public void setThemeMode(ThemeMode mode) {
        ThemeMode next = mode != null ? mode : ThemeMode.DARK;
        if (this.themeMode == next && !activeUrls.isEmpty()) {
            return;
        }
        this.themeMode = next;
        applyScrimStyle();
        selectThemePlaylist();
    }

    public void setReduceMotion(boolean reduceMotion) {
        this.reduceMotion = reduceMotion;
    }

    public void setActive(boolean active) {
        if (this.active == active) {
            return;
        }
        this.active = active;
        if (active) {
            if (activeUrls.isEmpty()) {
                reloadCatalog();
            }
            if (currentIndex < 0 && !activeUrls.isEmpty()) {
                showImageAt(0, false);
            }
            restartTimerIfNeeded();
        } else {
            slideTimer.stop();
        }
    }

    public int getWallpaperCount(ThemeMode mode) {
        return mode == ThemeMode.LIGHT ? lightUrls.size() : darkUrls.size();
    }

    @Override
    protected void layoutChildren() {
        super.layoutChildren();
        double w = getWidth();
        double h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        layoutCoverView(backView, w, h);
        layoutCoverView(frontView, w, h);
        readabilityScrim.resizeRelocate(0, 0, w, h);
    }

    private void applyScrimStyle() {
        if (themeMode == ThemeMode.LIGHT) {
            setStyle("-fx-background-color: #F4EFE6;");
            readabilityScrim.setStyle("-fx-background-color: rgba(247, 244, 238, 0.48);");
        } else {
            setStyle("-fx-background-color: #0B0F18;");
            readabilityScrim.setStyle("-fx-background-color: rgba(11, 15, 24, 0.56);");
        }
    }

    private void selectThemePlaylist() {
        List<String> target = themeMode == ThemeMode.LIGHT ? lightUrls : darkUrls;
        this.activeUrls = target;
        this.currentIndex = -1;
        stopPendingAndTransition();

        if (activeUrls.isEmpty()) {
            backView.setImage(null);
            frontView.setImage(null);
            frontView.setOpacity(0.0);
            slideTimer.stop();
            return;
        }
        showImageAt(0, active && !isReduceMotionActive());
        restartTimerIfNeeded();
    }

    private void advanceSlide() {
        if (!active || activeUrls.size() <= 1) {
            return;
        }
        int nextIndex = (currentIndex + 1) % activeUrls.size();
        showImageAt(nextIndex, !isReduceMotionActive());
        restartTimerIfNeeded();
    }

    private void restartTimerIfNeeded() {
        slideTimer.stop();
        if (active && activeUrls.size() > 1) {
            slideTimer.playFromStart();
        }
    }

    private void showImageAt(int index, boolean animate) {
        if (index < 0 || index >= activeUrls.size()) {
            return;
        }
        this.currentIndex = index;
        String url = activeUrls.get(index);
        stopPendingAndTransition();

        Image nextImg = new Image(url, REQUESTED_MAX_WIDTH, REQUESTED_MAX_HEIGHT, true, true, true);
        if (!nextImg.isBackgroundLoading() || nextImg.getProgress() >= 1.0) {
            if (!nextImg.isError()) {
                applyLoadedImage(nextImg, animate);
            }
            return;
        }

        pendingImage = nextImg;
        pendingProgressListener = (obs, oldVal, newVal) -> {
            if (newVal != null && newVal.doubleValue() >= 1.0 && !nextImg.isError()) {
                clearPendingListeners();
                applyLoadedImage(nextImg, animate);
            }
        };
        pendingErrorListener = (obs, oldVal, err) -> {
            if (Boolean.TRUE.equals(err)) {
                clearPendingListeners();
            }
        };
        nextImg.progressProperty().addListener(pendingProgressListener);
        nextImg.errorProperty().addListener(pendingErrorListener);
    }

    private void applyLoadedImage(Image nextImg, boolean animate) {
        double w = getWidth();
        double h = getHeight();

        if (!animate || backView.getImage() == null) {
            backView.setImage(nextImg);
            backView.setOpacity(1.0);
            frontView.setImage(null);
            frontView.setOpacity(0.0);
            if (w > 0 && h > 0) {
                layoutCoverView(backView, w, h);
            }
            return;
        }

        frontView.setImage(nextImg);
        frontView.setOpacity(0.0);
        if (w > 0 && h > 0) {
            layoutCoverView(frontView, w, h);
        }

        FadeTransition fade = new FadeTransition(CROSSFADE_DURATION, frontView);
        fade.setFromValue(0.0);
        fade.setToValue(1.0);
        fade.setInterpolator(Motion.STANDARD);
        fade.setOnFinished(e -> {
            backView.setImage(nextImg);
            backView.setOpacity(1.0);
            if (getWidth() > 0 && getHeight() > 0) {
                layoutCoverView(backView, getWidth(), getHeight());
            }
            frontView.setImage(null);
            frontView.setOpacity(0.0);
            activeFade = null;
        });
        activeFade = fade;
        fade.play();
    }

    private void stopPendingAndTransition() {
        clearPendingListeners();
        if (activeFade != null) {
            activeFade.stop();
            activeFade = null;
        }
    }

    private void clearPendingListeners() {
        if (pendingImage != null) {
            if (pendingProgressListener != null) {
                pendingImage.progressProperty().removeListener(pendingProgressListener);
            }
            if (pendingErrorListener != null) {
                pendingImage.errorProperty().removeListener(pendingErrorListener);
            }
        }
        pendingImage = null;
        pendingProgressListener = null;
        pendingErrorListener = null;
    }

    private boolean isReduceMotionActive() {
        return reduceMotion || Motion.isReduceMotion();
    }

    private static void layoutCoverView(ImageView view, double paneW, double paneH) {
        Image img = view.getImage();
        if (img == null || img.getWidth() <= 0 || img.getHeight() <= 0) {
            view.setViewport(null);
            view.resizeRelocate(0, 0, paneW, paneH);
            return;
        }
        double imgW = img.getWidth();
        double imgH = img.getHeight();
        double targetRatio = paneW / paneH;
        double imgRatio = imgW / imgH;

        double cropW;
        double cropH;
        if (imgRatio > targetRatio) {
            cropH = imgH;
            cropW = imgH * targetRatio;
        } else {
            cropW = imgW;
            cropH = imgW / targetRatio;
        }
        double cropX = Math.max(0.0, (imgW - cropW) * 0.5);
        double cropY = Math.max(0.0, (imgH - cropH) * 0.5);
        view.setViewport(new Rectangle2D(cropX, cropY, cropW, cropH));
        view.setFitWidth(paneW);
        view.setFitHeight(paneH);
        view.resizeRelocate(0, 0, paneW, paneH);
    }

    /**
     * Discovers up to all {@code .jpg}, {@code .jpeg}, and {@code .png} images inside
     * {@code /images/wallpapers/<subDir>/} in sorted filename order, working cleanly both
     * from IntelliJ/Maven folders and packaged macOS {@code .app} JARs.
     */
    static List<String> discoverWallpapers(String subDir) {
        List<String> urls = new ArrayList<>();
        String resourcePrefix = "/images/wallpapers/" + subDir;
        URL dirUrl = WallpaperBackgroundPane.class.getResource(resourcePrefix);

        if (dirUrl != null && "file".equalsIgnoreCase(dirUrl.getProtocol())) {
            try {
                Path folder = Path.of(dirUrl.toURI());
                collectFromDirectory(folder, urls);
            } catch (Exception ignored) {
                // Fall back to source directory or JAR scan below.
            }
        } else if (dirUrl != null && "jar".equalsIgnoreCase(dirUrl.getProtocol())) {
            collectFromJar(dirUrl, "images/wallpapers/" + subDir + "/", urls);
        }

        if (urls.isEmpty()) {
            Path localSrcFolder = Path.of("src/main/resources/images/wallpapers", subDir);
            if (Files.isDirectory(localSrcFolder)) {
                collectFromDirectory(localSrcFolder, urls);
            }
        }

        Collections.sort(urls, String.CASE_INSENSITIVE_ORDER);
        return List.copyOf(urls);
    }

    static void collectFromDirectory(Path dir, List<String> out) {
        if (!Files.isDirectory(dir)) {
            return;
        }
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir)) {
            for (Path entry : stream) {
                if (Files.isRegularFile(entry)) {
                    String name = entry.getFileName().toString();
                    if (isSupportedImageName(name)) {
                        out.add(entry.toUri().toString());
                    }
                }
            }
        } catch (IOException ignored) {
            // Keep graceful empty fallback if folder cannot be read.
        }
    }

    private static void collectFromJar(URL dirUrl, String entryPrefix, List<String> out) {
        try {
            JarURLConnection conn = (JarURLConnection) dirUrl.openConnection();
            try (JarFile jar = conn.getJarFile()) {
                Enumeration<JarEntry> entries = jar.entries();
                while (entries.hasMoreElements()) {
                    JarEntry entry = entries.nextElement();
                    String entryName = entry.getName();
                    if (!entry.isDirectory() && entryName.startsWith(entryPrefix)) {
                        String fileName = entryName.substring(entryPrefix.length());
                        if (!fileName.contains("/") && isSupportedImageName(fileName)) {
                            URL res = WallpaperBackgroundPane.class.getResource("/" + entryName);
                            if (res != null) {
                                out.add(res.toExternalForm());
                            }
                        }
                    }
                }
            }
        } catch (IOException ignored) {
            // Keep graceful empty fallback if JAR inspection fails.
        }
    }

    private static boolean isSupportedImageName(String name) {
        if (name == null || name.startsWith(".")) {
            return false;
        }
        String lower = name.toLowerCase(Locale.ROOT);
        return lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png");
    }
}
