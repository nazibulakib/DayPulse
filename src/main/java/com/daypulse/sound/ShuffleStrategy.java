package com.daypulse.sound;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * No-repeat shuffle bag: yields every index in {@code 0..size-1} once in random order
 * before refilling, avoiding back-to-back repeats when a new round begins.
 */
public class ShuffleStrategy {

    private final Random random;
    private final List<Integer> bag = new ArrayList<>();
    private int lastIndex = -1;

    public ShuffleStrategy() {
        this(new Random());
    }

    public ShuffleStrategy(Random random) {
        this.random = random;
    }

    public synchronized void reset(int currentIndex) {
        bag.clear();
        this.lastIndex = currentIndex;
    }

    public synchronized int nextIndex(int queueSize, int currentIndex) {
        if (queueSize <= 0) {
            return -1;
        }
        if (queueSize == 1) {
            return 0;
        }
        bag.removeIf(idx -> idx < 0 || idx >= queueSize || idx == currentIndex);
        if (bag.isEmpty()) {
            refill(queueSize, currentIndex);
        }
        int next = bag.remove(0);
        lastIndex = next;
        return next;
    }

    private void refill(int queueSize, int currentIndex) {
        for (int i = 0; i < queueSize; i++) {
            if (i != currentIndex) {
                bag.add(i);
            }
        }
        Collections.shuffle(bag, random);
        if (bag.size() > 1 && bag.get(0) == lastIndex) {
            Collections.swap(bag, 0, 1);
        }
    }
}
