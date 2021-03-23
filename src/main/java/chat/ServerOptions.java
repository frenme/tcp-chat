package chat;

import java.nio.file.Path;

public final class ServerOptions {
    public int port = 5000;
    public Path keyFile = Path.of("server.key");
    public long resumeWindowMillis = 60_000L;
    public long handshakeTimeoutMillis = 5_000L;
    public long idleTimeoutMillis = 60_000L;
    public int maxPendingBytes = 256 * 1024;
    public long shutdownGraceMillis = 3_000L;
}
