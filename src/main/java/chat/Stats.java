package chat;

import java.time.Clock;
import java.util.concurrent.atomic.LongAdder;

public final class Stats {
    public final LongAdder accepted = new LongAdder();
    public final LongAdder messages = new LongAdder();
    public final LongAdder bytesIn = new LongAdder();
    public final LongAdder bytesOut = new LongAdder();

    private final Clock clock;
    private final long started;

    public Stats(Clock clock) {
        this.clock = clock;
        this.started = clock.millis();
    }

    public String line(int online, int rooms) {
        return "uptime=" + (clock.millis() - started) / 1000 + "s online=" + online + " rooms=" + rooms
                + " accepted=" + accepted.sum() + " messages=" + messages.sum()
                + " in=" + bytesIn.sum() + " out=" + bytesOut.sum();
    }
}
