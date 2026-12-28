package com.daypulse.logic;

import javafx.application.Platform;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;
import com.daypulse.interfaces.AudioBackend;
import com.daypulse.model.Station;

/**
 * macOS {@link AudioBackend} driving Apple's native {@code AVPlayer} via {@code osascript -l JavaScript}
 * so live HTTP/HTTPS radio streams honor real-time volume scaling and muting cleanly.
 *
 * <p>OpenJFX's {@code AVFMediaPlayer} fixes {@code AVPlayer.volume = 1.0} internally and delegates
 * gain attenuation to an {@code MTAudioProcessingTap}, which AVFoundation does not run on unseekable
 * live HTTP streams. Driving {@code AVPlayer.volume} directly restores full 0–100% loudness control,
 * with automatic fallback to {@link JavaFxAudioBackend} if the helper cannot launch.
 */
public class MacAvAudioBackend implements AudioBackend {

    private static final Logger LOG = Logger.getLogger(MacAvAudioBackend.class.getName());
    private static final String DEFAULT_OSASCRIPT = "/usr/bin/osascript";

    private static final String JXA_SCRIPT = String.join("\n",
            "ObjC.import(\"Foundation\");",
            "$.NSBundle.bundleWithPath(\"/System/Library/Frameworks/AVFoundation.framework\").load;",
            "ObjC.bindFunction(\"poll\", [\"int\", [\"void *\", \"int\", \"int\"]]);",
            "ObjC.bindFunction(\"read\", [\"long\", [\"int\", \"void *\", \"long\"]]);",
            "var pfd = $.NSMutableData.dataWithLength(8);",
            "var pfdPtr = pfd.mutableBytes;",
            "var oneByte = $.NSString.stringWithString(\"\\u0001\").dataUsingEncoding($.NSASCIIStringEncoding);",
            "var stdoutHandle = $.NSFileHandle.fileHandleWithStandardOutput;",
            "function emit(line) {",
            "  var s = $.NSString.stringWithString(line + \"\\n\");",
            "  stdoutHandle.writeData(s.dataUsingEncoding($.NSUTF8StringEncoding));",
            "}",
            "var AVPlayer = $.NSClassFromString(\"AVPlayer\");",
            "var AVPlayerItem = $.NSClassFromString(\"AVPlayerItem\");",
            "var player = AVPlayer.alloc.init;",
            "player.volume = 0.75;",
            "var currentGen = 0;",
            "var lastStatus = -1;",
            "var lastTcs = -1;",
            "var lastMeta = \"\";",
            "var activeOpen = false;",
            "var pausedByUser = false;",
            "var quitRequested = false;",
            "var buf = $.NSMutableData.dataWithLength(4096);",
            "var ptr = buf.mutableBytes;",
            "var pending = \"\";",
            "function handleCmd(line) {",
            "  if (!line) return;",
            "  if (line === \"QUIT\") {",
            "    quitRequested = true;",
            "    activeOpen = false;",
            "    player.pause;",
            "    player.replaceCurrentItemWithPlayerItem($());",
            "    return;",
            "  }",
            "  if (line === \"PAUSE\") { pausedByUser = true; player.pause; return; }",
            "  if (line === \"PLAY\") { pausedByUser = false; player.play; return; }",
            "  if (line === \"STOP\") {",
            "    activeOpen = false;",
            "    pausedByUser = false;",
            "    player.pause;",
            "    player.replaceCurrentItemWithPlayerItem($());",
            "    return;",
            "  }",
            "  if (line.indexOf(\"VOL \") === 0) {",
            "    var v = parseFloat(line.substring(4));",
            "    if (!isNaN(v)) {",
            "      if (v < 0) v = 0;",
            "      if (v > 1) v = 1;",
            "      player.volume = v;",
            "    }",
            "    return;",
            "  }",
            "  if (line.indexOf(\"MUTE \") === 0) {",
            "    player.muted = (line.substring(5).trim() === \"1\");",
            "    return;",
            "  }",
            "  if (line.indexOf(\"OPEN \") === 0) {",
            "    var p1 = line.indexOf(\" \", 5);",
            "    var p2 = p1 > 0 ? line.indexOf(\" \", p1 + 1) : -1;",
            "    var p3 = p2 > 0 ? line.indexOf(\" \", p2 + 1) : -1;",
            "    if (p1 < 0 || p2 < 0 || p3 < 0) return;",
            "    currentGen = parseInt(line.substring(5, p1), 10) || 0;",
            "    var vol = parseFloat(line.substring(p1 + 1, p2));",
            "    if (isNaN(vol)) vol = 0.75;",
            "    var muted = line.substring(p2 + 1, p3) === \"1\";",
            "    var urlStr = line.substring(p3 + 1).trim();",
            "    lastStatus = -1; lastTcs = -1; lastMeta = \"\";",
            "    activeOpen = true; pausedByUser = false;",
            "    var url = $.NSURL.URLWithString(urlStr);",
            "    if (!url) {",
            "      emit(\"ERROR \" + currentGen + \" Invalid stream URL\");",
            "      activeOpen = false;",
            "      return;",
            "    }",
            "    var item = AVPlayerItem.playerItemWithURL(url);",
            "    player.replaceCurrentItemWithPlayerItem(item);",
            "    player.volume = vol;",
            "    player.muted = muted;",
            "    player.play;",
            "  }",
            "}",
            "while (!quitRequested) {",
            "  pfd.resetBytesInRange({location: 0, length: 8});",
            "  pfd.replaceBytesInRangeWithBytes({location: 4, length: 1}, oneByte.bytes);",
            "  var ready = $.poll(pfdPtr, 1, 0);",
            "  if (ready > 0) {",
            "    var n = $.read(0, ptr, 4096);",
            "    if (n <= 0) { player.pause; break; }",
            "    var chunk = $.NSData.dataWithBytesLength(ptr, n);",
            "    pending += ObjC.unwrap($.NSString.alloc.initWithDataEncoding(chunk, $.NSUTF8StringEncoding));",
            "    var nl;",
            "    while ((nl = pending.indexOf(\"\\n\")) >= 0) {",
            "      var cmd = pending.substring(0, nl).trim();",
            "      pending = pending.substring(nl + 1);",
            "      handleCmd(cmd);",
            "      if (quitRequested) break;",
            "    }",
            "  }",
            "  if (quitRequested) break;",
            "  if (activeOpen && player.currentItem) {",
            "    var item = player.currentItem;",
            "    var st = Number(item.status);",
            "    var tcs = Number(player.timeControlStatus);",
            "    if (st !== lastStatus) {",
            "      lastStatus = st;",
            "      if (st === 1) {",
            "        emit(\"READY \" + currentGen);",
            "      } else if (st === 2) {",
            "        var msg = (item.error && item.error.localizedDescription)",
            "          ? ObjC.unwrap(item.error.localizedDescription) : \"Stream playback error\";",
            "        emit(\"ERROR \" + currentGen + \" \" + msg.replace(/\\r?\\n/g, \" \"));",
            "      }",
            "    }",
            "    if (st === 1 && !pausedByUser && tcs !== lastTcs) {",
            "      lastTcs = tcs;",
            "      if (tcs === 1) emit(\"BUFFERING \" + currentGen + \" 1\");",
            "      else if (tcs === 2) emit(\"BUFFERING \" + currentGen + \" 0\");",
            "    }",
            "    var metaArr = item.timedMetadata;",
            "    if (metaArr && Number(metaArr.count) > 0) {",
            "      var m0 = metaArr.objectAtIndex(0);",
            "      var mv = m0.stringValue ? ObjC.unwrap(m0.stringValue) : \"\";",
            "      if (mv && mv !== lastMeta) {",
            "        lastMeta = mv;",
            "        emit(\"META \" + currentGen + \" \" + mv.replace(/\\r?\\n/g, \" \"));",
            "      }",
            "    }",
            "  }",
            "  $.NSRunLoop.currentRunLoop.runUntilDate($.NSDate.dateWithTimeIntervalSinceNow(0.025));",
            "}"
    );

    private final Object lock = new Object();
    private final Consumer<Runnable> uiDispatcher;
    private final String osascriptPath;
    private AudioBackend fallbackBackend;
    private boolean useFallback = false;

    private Process process;
    private BufferedWriter commandWriter;
    private Path scriptPath;
    private Thread readerThread;
    private Thread shutdownHook;

    private Station currentStation;
    private Listener currentListener;
    private Equalizer lastEqualizer;
    private double lastEffectiveVolume = 0.75;
    private boolean lastMuted = false;
    private long activeGeneration = 0L;
    private boolean disposed = false;

    public MacAvAudioBackend() {
        this(new Consumer<Runnable>() {
            @Override
            public void accept(Runnable task) {
                Platform.runLater(task);
            }
        }, null, DEFAULT_OSASCRIPT);
    }

    MacAvAudioBackend(
            Consumer<Runnable> uiDispatcher,
            AudioBackend fallbackBackend,
            String osascriptPath) {
        if (uiDispatcher != null) {
            this.uiDispatcher = uiDispatcher;
        } else {
            this.uiDispatcher = new Consumer<Runnable>() {
                @Override
                public void accept(Runnable task) {
                    task.run();
                }
            };
        }
        this.fallbackBackend = fallbackBackend;
        if (osascriptPath != null && !osascriptPath.isBlank()) {
            this.osascriptPath = osascriptPath;
        } else {
            this.osascriptPath = DEFAULT_OSASCRIPT;
        }
    }

    /**
     * Converts linear slider gain in {@code [0, 1]} to a smooth perceptual amplitude curve for CoreAudio.
     */
    public static double toPerceptualGain(double linearVolume) {
        double clamped = Math.max(0.0, Math.min(1.0, linearVolume));
        if (clamped <= 0.001) {
            return 0.0;
        }
        return Math.pow(clamped, 1.8);
    }

    /**
     * Parses a helper stdout event line of the form {@code <TYPE> <GEN> [payload]} cleanly.
     */
    static ProtocolEvent parseProtocolLine(String line) {
        if (line == null) {
            return null;
        }
        String trimmed = line.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        int sp1 = trimmed.indexOf(' ');
        if (sp1 < 0) {
            return null;
        }
        String type = trimmed.substring(0, sp1);
        int sp2 = trimmed.indexOf(' ', sp1 + 1);
        String genToken;
        String payload;
        if (sp2 < 0) {
            genToken = trimmed.substring(sp1 + 1);
            payload = "";
        } else {
            genToken = trimmed.substring(sp1 + 1, sp2);
            payload = trimmed.substring(sp2 + 1).trim();
        }
        long gen;
        try {
            gen = Long.parseLong(genToken);
        } catch (NumberFormatException ex) {
            return null;
        }
        return new ProtocolEvent(type, gen, payload);
    }

    record ProtocolEvent(String type, long generation, String payload) {
    }

    @Override
    public void open(
            Station station,
            Listener listener,
            double effectiveVolume,
            boolean muted,
            Equalizer equalizer) {
        if (station == null) {
            return;
        }
        synchronized (lock) {
            this.disposed = false;
            this.currentStation = station;
            this.currentListener = listener;
            this.lastEffectiveVolume = Math.max(0.0, Math.min(1.0, effectiveVolume));
            this.lastMuted = muted;
            this.lastEqualizer = equalizer;
            this.activeGeneration++;

            if (useFallback) {
                getOrCreateFallback().open(station, listener, effectiveVolume, muted, equalizer);
                return;
            }
            if (!ensureProcessStarted()) {
                activateFallbackAndOpenLocked();
                return;
            }
            String safeUrl = station.effectiveStreamUrl().replace('\r', ' ').replace('\n', ' ').trim();
            int muteFlag = 0;
            if (muted) {
                muteFlag = 1;
            }
            String cmd = String.format(
                    Locale.ROOT,
                    "OPEN %d %.4f %d %s",
                    activeGeneration,
                    toPerceptualGain(lastEffectiveVolume),
                    muteFlag,
                    safeUrl);
            if (!sendCommandLocked(cmd)) {
                activateFallbackAndOpenLocked();
            }
        }
    }

    @Override
    public void play() {
        synchronized (lock) {
            if (useFallback) {
                getOrCreateFallback().play();
                return;
            }
            if (process != null && process.isAlive()) {
                sendCommandLocked("PLAY");
            }
        }
    }

    @Override
    public void pause() {
        synchronized (lock) {
            if (useFallback) {
                getOrCreateFallback().pause();
                return;
            }
            if (process != null && process.isAlive()) {
                sendCommandLocked("PAUSE");
            }
        }
    }

    @Override
    public void stop() {
        synchronized (lock) {
            activeGeneration++;
            if (useFallback) {
                getOrCreateFallback().stop();
                return;
            }
            if (process != null && process.isAlive()) {
                sendCommandLocked("STOP");
            }
        }
    }

    @Override
    public void setVolume(double effectiveVolume) {
        synchronized (lock) {
            this.lastEffectiveVolume = Math.max(0.0, Math.min(1.0, effectiveVolume));
            if (useFallback) {
                getOrCreateFallback().setVolume(this.lastEffectiveVolume);
                return;
            }
            if (process != null && process.isAlive()) {
                String cmd = String.format(Locale.ROOT, "VOL %.4f", toPerceptualGain(this.lastEffectiveVolume));
                sendCommandLocked(cmd);
            }
        }
    }

    @Override
    public void setMute(boolean muted) {
        synchronized (lock) {
            this.lastMuted = muted;
            if (useFallback) {
                getOrCreateFallback().setMute(muted);
                return;
            }
            if (process != null && process.isAlive()) {
                if (muted) {
                    sendCommandLocked("MUTE 1");
                } else {
                    sendCommandLocked("MUTE 0");
                }
            }
        }
    }

    @Override
    public void applyEqualizer(Equalizer equalizer) {
        synchronized (lock) {
            this.lastEqualizer = equalizer;
            if (useFallback) {
                getOrCreateFallback().applyEqualizer(equalizer);
            }
        }
    }

    @Override
    public void dispose() {
        Process toStop;
        BufferedWriter writerToClose;
        Path tempScript;
        Thread hookToRemove;
        synchronized (lock) {
            disposed = true;
            activeGeneration++;
            currentListener = null;
            currentStation = null;
            if (fallbackBackend != null) {
                try {
                    fallbackBackend.dispose();
                } catch (Exception ex) {
                    LOG.log(Level.FINE, "Error disposing fallback backend", ex);
                }
            }
            toStop = process;
            writerToClose = commandWriter;
            tempScript = scriptPath;
            hookToRemove = shutdownHook;
            process = null;
            commandWriter = null;
            scriptPath = null;
            shutdownHook = null;
        }
        if (hookToRemove != null) {
            try {
                Runtime.getRuntime().removeShutdownHook(hookToRemove);
            } catch (IllegalStateException ignored) {
                // JVM already shutting down.
            }
        }
        terminateHelper(toStop, writerToClose, tempScript);
    }

    private boolean ensureProcessStarted() {
        if (process != null && process.isAlive()) {
            return true;
        }
        try {
            if (scriptPath == null || !Files.exists(scriptPath)) {
                scriptPath = Files.createTempFile("daypulse-av-", ".js");
                Files.writeString(scriptPath, JXA_SCRIPT, StandardCharsets.UTF_8);
            }
            ProcessBuilder pb = new ProcessBuilder(osascriptPath, "-l", "JavaScript", scriptPath.toString());
            pb.redirectErrorStream(false);
            Process launched = pb.start();
            this.process = launched;
            this.commandWriter = new BufferedWriter(
                    new OutputStreamWriter(launched.getOutputStream(), StandardCharsets.UTF_8));
            installShutdownHookLocked();
            startReaderThread(launched);
            return true;
        } catch (IOException ex) {
            LOG.log(Level.INFO, "macOS AVPlayer helper unavailable ({0}); using JavaFxAudioBackend fallback",
                    ex.getMessage());
            return false;
        }
    }

    private void installShutdownHookLocked() {
        if (shutdownHook != null) {
            return;
        }
        Thread hook = new Thread(new Runnable() {
            @Override
            public void run() {
                dispose();
            }
        }, "daypulse-av-shutdown");
        shutdownHook = hook;
        try {
            Runtime.getRuntime().addShutdownHook(hook);
        } catch (IllegalStateException ignored) {
            shutdownHook = null;
        }
    }

    private void startReaderThread(final Process launched) {
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                readStdoutLoop(launched);
            }
        }, "daypulse-mac-av-events");
        t.setDaemon(true);
        this.readerThread = t;
        t.start();
    }

    private void readStdoutLoop(Process launched) {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(launched.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                ProtocolEvent event = parseProtocolLine(line);
                if (event != null) {
                    dispatchEvent(event);
                }
            }
        } catch (IOException ignored) {
            // Stream closes naturally on dispose/shutdown.
        }
        boolean unexpectedExit;
        Listener listenerSnapshot;
        long genSnapshot;
        synchronized (lock) {
            unexpectedExit = !disposed && launched == process && !useFallback;
            listenerSnapshot = currentListener;
            genSnapshot = activeGeneration;
            if (launched == process) {
                process = null;
                commandWriter = null;
            }
        }
        if (unexpectedExit && listenerSnapshot != null) {
            final long expectedGen = genSnapshot;
            runOnUi(new Runnable() {
                @Override
                public void run() {
                    synchronized (lock) {
                        if (disposed || expectedGen != activeGeneration || currentListener == null) {
                            return;
                        }
                        useFallback = true;
                        activateFallbackAndOpenLocked();
                    }
                }
            });
        }
    }

    private void dispatchEvent(final ProtocolEvent event) {
        final Listener target;
        synchronized (lock) {
            if (disposed || event.generation() != activeGeneration || currentListener == null) {
                return;
            }
            target = currentListener;
        }
        runOnUi(new Runnable() {
            @Override
            public void run() {
                synchronized (lock) {
                    if (disposed || event.generation() != activeGeneration) {
                        return;
                    }
                }
                if ("READY".equals(event.type())) {
                    target.onReady(new HashMap<>());
                } else if ("BUFFERING".equals(event.type())) {
                    target.onBuffering("1".equals(event.payload()));
                } else if ("META".equals(event.type())) {
                    if (!event.payload().isEmpty()) {
                        Map<String, Object> meta = new HashMap<>();
                        meta.put("title", event.payload());
                        target.onStreamMetadata(meta);
                    }
                } else if ("ERROR".equals(event.type())) {
                    String errMsg = "Stream playback failed";
                    if (!event.payload().isEmpty()) {
                        errMsg = event.payload();
                    }
                    target.onError(errMsg);
                }
            }
        });
    }

    private boolean sendCommandLocked(String cmd) {
        if (commandWriter == null) {
            return false;
        }
        try {
            commandWriter.write(cmd);
            commandWriter.newLine();
            commandWriter.flush();
            return true;
        } catch (IOException ex) {
            LOG.log(Level.FINE, "Failed sending command to macOS AVPlayer helper: " + cmd, ex);
            return false;
        }
    }

    private void activateFallbackAndOpenLocked() {
        useFallback = true;
        if (currentStation != null) {
            getOrCreateFallback().open(
                    currentStation,
                    currentListener,
                    lastEffectiveVolume,
                    lastMuted,
                    lastEqualizer);
            getOrCreateFallback().play();
        }
    }

    private AudioBackend getOrCreateFallback() {
        if (fallbackBackend == null) {
            fallbackBackend = new JavaFxAudioBackend();
        }
        return fallbackBackend;
    }

    private void runOnUi(Runnable task) {
        try {
            uiDispatcher.accept(task);
        } catch (IllegalStateException ex) {
            task.run();
        }
    }

    private static void terminateHelper(Process proc, BufferedWriter writer, Path tempScript) {
        if (writer != null) {
            try {
                writer.write("QUIT");
                writer.newLine();
                writer.flush();
                writer.close();
            } catch (IOException ignored) {
                // Pipe already closed.
            }
        }
        if (proc != null) {
            try {
                if (!proc.waitFor(180, TimeUnit.MILLISECONDS)) {
                    proc.destroyForcibly();
                }
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                proc.destroyForcibly();
            }
        }
        if (tempScript != null) {
            try {
                Files.deleteIfExists(tempScript);
            } catch (IOException ignored) {
                // Ignore cleanup error.
            }
        }
    }
}
