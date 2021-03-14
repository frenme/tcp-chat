package chat;

import java.time.Clock;

public final class TokenBucket {
    private final Clock clock;
    private final int capacity;
    private final double perSecond;
    private double tokens;
    private long last;

    public TokenBucket(Clock clock, int capacity, double perSecond) {
        this.clock = clock;
        this.capacity = capacity;
        this.perSecond = perSecond;
        this.tokens = capacity;
        this.last = clock.millis();
    }

    public boolean tryTake() {
        long now = clock.millis();
        tokens = Math.min(capacity, tokens + (now - last) * perSecond / 1000.0);
        last = now;
        if (tokens >= 1) {
            tokens -= 1;
            return true;
        }
        return false;
    }
}
