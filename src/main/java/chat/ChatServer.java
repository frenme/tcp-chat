package chat;

import chat.crypto.Identity;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Clock;

public final class ChatServer {
    private ChatServer() {
    }

    public static void main(String[] args) throws IOException {
        ServerOptions options = new ServerOptions();
        if (args.length > 0) {
            options.port = Integer.parseInt(args[0]);
        }
        if (args.length > 1) {
            options.keyFile = Path.of(args[1]);
        }
        Identity identity = Identity.loadOrCreate(options.keyFile);
        NioServer server = new NioServer(options, identity, Clock.systemUTC());
        int port = server.start();
        System.out.println("listening " + port);
        System.out.println("server key " + identity.fingerprint());
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try {
                server.stop();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }));
    }
}
