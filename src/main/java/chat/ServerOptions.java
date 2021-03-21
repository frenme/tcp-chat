package chat;

import java.nio.file.Path;

public final class ServerOptions {
    public int port = 5000;
    public Path keyFile = Path.of("server.key");
    public long resumeWindowMillis = 60_000L;
}
