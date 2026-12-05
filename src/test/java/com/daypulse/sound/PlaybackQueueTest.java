package com.daypulse.sound;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class PlaybackQueueTest {

    private static LocalTrack track(String n) {
        return new LocalTrack("/tmp/" + n + ".mp3", n, "Artist " + n, "", 180_000);
    }

    @Test
    void shuffleBagVisitsEveryTrackBeforeRepeating() {
        PlaybackQueue queue = new PlaybackQueue(new ShuffleStrategy(new Random(7L)));
        List<Track> tracks = List.of(track("A"), track("B"), track("C"), track("D"));
        queue.replaceAll(tracks, 0);
        queue.setShuffle(true);

        Set<String> seenFirstRound = new HashSet<>();
        seenFirstRound.add(queue.getCurrentTrack().orElseThrow().getTitle());
        for (int i = 0; i < 3; i++) {
            Track next = queue.advanceNext(false).orElseThrow();
            assertTrue(seenFirstRound.add(next.getTitle()), "Duplicate before full bag drained: " + next.getTitle());
        }
        assertEquals(4, seenFirstRound.size());
    }

    @Test
    void supportsRepeatModesPlayNextMoveRemoveAndHistory() {
        PlaybackQueue queue = new PlaybackQueue();
        Track a = track("A");
        Track b = track("B");
        Track c = track("C");
        queue.replaceAll(List.of(a, b, c), 0);

        // Repeat ONE stays on A when auto-advancing, advances when user clicks Next
        queue.setRepeatMode(RepeatMode.ONE);
        assertEquals(a, queue.advanceNext(false).orElseThrow());
        assertEquals(b, queue.advanceNext(true).orElseThrow());

        // Repeat ALL wraps from C back to A
        queue.setRepeatMode(RepeatMode.ALL);
        assertEquals(c, queue.advanceNext(false).orElseThrow());
        assertEquals(a, queue.advanceNext(false).orElseThrow());

        // Move item & playNext
        Track d = track("D");
        queue.playNext(d);
        assertEquals(d, queue.getItems().get(1));

        queue.move(1, 3);
        assertEquals(d, queue.getItems().get(3));

        assertFalse(queue.removeAt(3));
        assertEquals(3, queue.getItems().size());
        assertFalse(queue.getHistory().isEmpty());
    }
}
