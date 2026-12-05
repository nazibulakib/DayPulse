package com.daypulse.sound;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

/**
 * Stateful playback queue supporting shuffle bag ordering, repeat modes,
 * drag-reorder, play-next insertion, removal, and playback history.
 */
public class PlaybackQueue {

    private static final int MAX_HISTORY = 50;

    private final List<Track> items = new ArrayList<>();
    private final List<Track> history = new ArrayList<>();
    private final ShuffleStrategy shuffleStrategy;

    private int currentIndex = -1;
    private RepeatMode repeatMode = RepeatMode.OFF;
    private boolean shuffle = false;

    public PlaybackQueue() {
        this(new ShuffleStrategy());
    }

    public PlaybackQueue(ShuffleStrategy shuffleStrategy) {
        this.shuffleStrategy = shuffleStrategy;
    }

    public List<Track> getItems() {
        return Collections.unmodifiableList(items);
    }

    public List<Track> getHistory() {
        return Collections.unmodifiableList(history);
    }

    public int getCurrentIndex() {
        return currentIndex;
    }

    public Optional<Track> getCurrentTrack() {
        if (currentIndex < 0 || currentIndex >= items.size()) {
            return Optional.empty();
        }
        return Optional.of(items.get(currentIndex));
    }

    public RepeatMode getRepeatMode() {
        return repeatMode;
    }

    public void setRepeatMode(RepeatMode repeatMode) {
        this.repeatMode = repeatMode != null ? repeatMode : RepeatMode.OFF;
    }

    public boolean isShuffle() {
        return shuffle;
    }

    public void setShuffle(boolean shuffle) {
        this.shuffle = shuffle;
        shuffleStrategy.reset(currentIndex);
    }

    public void replaceAll(List<Track> tracks, int startIndex) {
        items.clear();
        if (tracks != null) {
            items.addAll(tracks);
        }
        if (items.isEmpty()) {
            currentIndex = -1;
        } else {
            currentIndex = Math.max(0, Math.min(items.size() - 1, startIndex));
            recordHistory(items.get(currentIndex));
        }
        shuffleStrategy.reset(currentIndex);
    }

    public void addToQueue(Track track) {
        if (track == null) {
            return;
        }
        items.add(track);
        if (currentIndex < 0) {
            currentIndex = 0;
            recordHistory(track);
        }
    }

    public void playNext(Track track) {
        if (track == null) {
            return;
        }
        if (items.isEmpty() || currentIndex < 0) {
            addToQueue(track);
            return;
        }
        items.add(currentIndex + 1, track);
    }

    public Optional<Track> selectIndex(int index) {
        if (index < 0 || index >= items.size()) {
            return Optional.empty();
        }
        currentIndex = index;
        Track chosen = items.get(currentIndex);
        recordHistory(chosen);
        shuffleStrategy.reset(currentIndex);
        return Optional.of(chosen);
    }

    public void updateTrackAt(int index, Track replacement) {
        if (index >= 0 && index < items.size() && replacement != null) {
            items.set(index, replacement);
        }
    }

    public void move(int fromIndex, int toIndex) {
        if (fromIndex < 0 || fromIndex >= items.size() || toIndex < 0 || toIndex >= items.size() || fromIndex == toIndex) {
            return;
        }
        Track moved = items.remove(fromIndex);
        items.add(toIndex, moved);
        if (currentIndex == fromIndex) {
            currentIndex = toIndex;
        } else if (fromIndex < currentIndex && toIndex >= currentIndex) {
            currentIndex--;
        } else if (fromIndex > currentIndex && toIndex <= currentIndex) {
            currentIndex++;
        }
    }

    public boolean removeAt(int index) {
        if (index < 0 || index >= items.size()) {
            return false;
        }
        boolean removedCurrent = (index == currentIndex);
        items.remove(index);
        if (items.isEmpty()) {
            currentIndex = -1;
        } else if (index < currentIndex) {
            currentIndex--;
        } else if (currentIndex >= items.size()) {
            currentIndex = items.size() - 1;
        }
        return removedCurrent;
    }

    public void clear() {
        items.clear();
        currentIndex = -1;
        shuffleStrategy.reset(-1);
    }

    public Optional<Track> advanceNext(boolean userRequested) {
        if (items.isEmpty()) {
            return Optional.empty();
        }
        if (!userRequested && repeatMode == RepeatMode.ONE && currentIndex >= 0) {
            return Optional.of(items.get(currentIndex));
        }
        if (shuffle) {
            int nextIdx = shuffleStrategy.nextIndex(items.size(), currentIndex);
            if (nextIdx >= 0) {
                currentIndex = nextIdx;
                Track track = items.get(currentIndex);
                recordHistory(track);
                return Optional.of(track);
            }
            return Optional.empty();
        }
        int nextIdx = currentIndex + 1;
        if (nextIdx >= items.size()) {
            if (repeatMode == RepeatMode.ALL) {
                nextIdx = 0;
            } else {
                return Optional.empty();
            }
        }
        currentIndex = nextIdx;
        Track track = items.get(currentIndex);
        recordHistory(track);
        return Optional.of(track);
    }

    public Optional<Track> stepPrevious() {
        if (items.isEmpty()) {
            return Optional.empty();
        }
        int prevIdx = currentIndex - 1;
        if (prevIdx < 0) {
            prevIdx = (repeatMode == RepeatMode.ALL) ? items.size() - 1 : 0;
        }
        currentIndex = prevIdx;
        Track track = items.get(currentIndex);
        recordHistory(track);
        return Optional.of(track);
    }

    private void recordHistory(Track track) {
        history.remove(track);
        history.add(0, track);
        if (history.size() > MAX_HISTORY) {
            history.remove(history.size() - 1);
        }
    }
}
