package com.daypulse.logic;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure RSVP (Rapid Serial Visual Presentation) timing and Optimal Recognition Point (ORP) engine.
 * Driven strictly by elapsed nanoseconds from an FX {@code AnimationTimer} without sleeping.
 */
public class RsvpController {

    public record RsvpWord(String prefix, String orpChar, String suffix, double pauseMultiplier) {
        public String fullWord() {
            return prefix + orpChar + suffix;
        }
    }

    public static final int MIN_WPM = 200;
    public static final int MAX_WPM = 600;
    public static final int STEP_WPM = 25;

    private List<RsvpWord> words = List.of();
    private int currentIndex = 0;
    private int wpm = 300;
    private boolean playing = false;
    private long accumulatedNanos = 0L;

    public void loadText(String text) {
        this.playing = false;
        this.currentIndex = 0;
        this.accumulatedNanos = 0L;
        if (text == null || text.isBlank()) {
            this.words = List.of();
            return;
        }
        String[] tokens = text.trim().split("\\s+");
        List<RsvpWord> parsed = new ArrayList<>(tokens.length);
        for (String token : tokens) {
            if (!token.isBlank()) {
                parsed.add(toRsvpWord(token));
            }
        }
        this.words = List.copyOf(parsed);
    }

    public static RsvpWord toRsvpWord(String token) {
        String clean = token.trim();
        int len = clean.length();
        int orpIdx = computeOrpIndex(clean);
        String prefix = "";
        if (orpIdx > 0) {
            prefix = clean.substring(0, orpIdx);
        }
        String orp = "";
        if (len > 0) {
            orp = clean.substring(orpIdx, Math.min(len, orpIdx + 1));
        }
        String suffix = "";
        if (orpIdx + 1 < len) {
            suffix = clean.substring(orpIdx + 1);
        }

        double multiplier = 1.0;
        char last = clean.charAt(len - 1);
        if (last == '.' || last == '!' || last == '?' || last == '”' || last == '"') {
            multiplier = 1.9;
        } else if (last == ',' || last == ';' || last == ':') {
            multiplier = 1.4;
        }
        int alphaLen = clean.replaceAll("[^\\p{L}\\p{N}]", "").length();
        if (alphaLen >= 9) {
            multiplier *= 1.25;
        }
        return new RsvpWord(prefix, orp, suffix, multiplier);
    }

    static int computeOrpIndex(String token) {
        int len = token.length();
        if (len <= 1) {
            return 0;
        }
        if (len <= 5) {
            return 1;
        }
        if (len <= 9) {
            return 2;
        }
        if (len <= 13) {
            return 3;
        }
        return 4;
    }

    /**
     * Advances state using elapsed nanoseconds from an AnimationTimer frame.
     *
     * @return {@code true} if the current displayed word index changed.
     */
    public boolean onFrame(long elapsedNanos) {
        if (!playing || words.isEmpty()) {
            return false;
        }
        accumulatedNanos += Math.max(0L, elapsedNanos);
        boolean advanced = false;
        while (playing && currentIndex < words.size()) {
            long wordDurationNanos = nanosForWord(words.get(currentIndex));
            if (accumulatedNanos < wordDurationNanos) {
                break;
            }
            accumulatedNanos -= wordDurationNanos;
            if (currentIndex + 1 < words.size()) {
                currentIndex++;
                advanced = true;
            } else {
                playing = false;
                accumulatedNanos = 0L;
                break;
            }
        }
        return advanced;
    }

    public long nanosForWord(RsvpWord word) {
        double baseNanos = 60_000_000_000.0 / wpm;
        return Math.round(baseNanos * word.pauseMultiplier());
    }

    public void play() {
        if (!words.isEmpty()) {
            if (currentIndex >= words.size() - 1) {
                currentIndex = 0;
            }
            accumulatedNanos = 0L;
            playing = true;
        }
    }

    public void pause() {
        playing = false;
        accumulatedNanos = 0L;
    }

    public void togglePlayPause() {
        if (playing) {
            pause();
        } else {
            play();
        }
    }

    public void rewindTenWords() {
        currentIndex = Math.max(0, currentIndex - 10);
        accumulatedNanos = 0L;
    }

    public void seekToIndex(int idx) {
        if (words.isEmpty()) {
            currentIndex = 0;
            return;
        }
        currentIndex = Math.max(0, Math.min(words.size() - 1, idx));
        accumulatedNanos = 0L;
    }

    public void setWpm(int nextWpm) {
        int clamped = Math.max(MIN_WPM, Math.min(MAX_WPM, nextWpm));
        this.wpm = Math.round(clamped / (float) STEP_WPM) * STEP_WPM;
    }

    public int getWpm() {
        return wpm;
    }

    public boolean isPlaying() {
        return playing;
    }

    public int getCurrentIndex() {
        return currentIndex;
    }

    public int getWordCount() {
        return words.size();
    }

    public RsvpWord getCurrentWord() {
        if (words.isEmpty() || currentIndex >= words.size()) {
            return new RsvpWord("", "", "", 1.0);
        }
        return words.get(currentIndex);
    }

    public int getEstimatedRemainingSeconds() {
        if (words.isEmpty() || currentIndex >= words.size()) {
            return 0;
        }
        long nanos = 0L;
        for (int i = currentIndex; i < words.size(); i++) {
            nanos += nanosForWord(words.get(i));
        }
        return (int) Math.ceil(nanos / 1_000_000_000.0);
    }
}
