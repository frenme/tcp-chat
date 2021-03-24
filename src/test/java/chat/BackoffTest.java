package chat;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertTrue;

class BackoffTest {
    @Test
    void growsAndStaysInsideBounds() {
        Backoff backoff = new Backoff(100, 10_000, new Random(7));
        long expected = 100;
        for (int i = 0; i < 6; i++) {
            long delay = backoff.next();
            assertTrue(delay >= expected / 2 && delay <= expected, delay + " vs " + expected);
            expected *= 2;
        }
    }

    @Test
    void neverExceedsCap() {
        Backoff backoff = new Backoff(100, 1_000, new Random(1));
        for (int i = 0; i < 100; i++) {
            assertTrue(backoff.next() <= 1_000);
        }
    }

    @Test
    void resetStartsOver() {
        Backoff backoff = new Backoff(100, 10_000, new Random(3));
        for (int i = 0; i < 8; i++) {
            backoff.next();
        }
        backoff.reset();
        assertTrue(backoff.next() <= 100);
    }

    @Test
    void jitterSpreadsValues() {
        Backoff backoff = new Backoff(1_000, 1_000, new Random(5));
        long min = Long.MAX_VALUE;
        long max = 0;
        for (int i = 0; i < 200; i++) {
            long delay = backoff.next();
            min = Math.min(min, delay);
            max = Math.max(max, delay);
        }
        assertTrue(max - min > 200);
        assertTrue(min >= 500 && max <= 1_000);
    }
}
