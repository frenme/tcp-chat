package chat;

import java.util.Random;

public final class Backoff {
    private final long base;
    private final long cap;
    private final Random random;
    private int attempt;

    public Backoff(long base, long cap, Random random) {
        this.base = base;
        this.cap = cap;
        this.random = random;
    }

    public long next() {
        long exp = Math.min(cap, base << Math.min(attempt, 20));
        attempt++;
        long half = exp / 2;
        return half + (long) (random.nextDouble() * (exp - half + 1));
    }

    public void reset() {
        attempt = 0;
    }
}
