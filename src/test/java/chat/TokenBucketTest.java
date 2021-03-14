package chat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TokenBucketTest {
    @Test
    void allowsBurstThenBlocks() {
        TestClock clock = new TestClock(0);
        TokenBucket bucket = new TokenBucket(clock, 3, 1.0);
        assertTrue(bucket.tryTake());
        assertTrue(bucket.tryTake());
        assertTrue(bucket.tryTake());
        assertFalse(bucket.tryTake());
    }

    @Test
    void refillsWithTime() {
        TestClock clock = new TestClock(0);
        TokenBucket bucket = new TokenBucket(clock, 2, 1.0);
        bucket.tryTake();
        bucket.tryTake();
        assertFalse(bucket.tryTake());
        clock.advance(500);
        assertFalse(bucket.tryTake());
        clock.advance(500);
        assertTrue(bucket.tryTake());
        assertFalse(bucket.tryTake());
    }

    @Test
    void neverExceedsCapacity() {
        TestClock clock = new TestClock(0);
        TokenBucket bucket = new TokenBucket(clock, 2, 1.0);
        clock.advance(60_000);
        assertTrue(bucket.tryTake());
        assertTrue(bucket.tryTake());
        assertFalse(bucket.tryTake());
    }
}
