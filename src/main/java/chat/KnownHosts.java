package chat;

import chat.crypto.Keys;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;

public final class KnownHosts {
    public enum Status {
        NEW, KNOWN, CHANGED
    }

    private final Path file;

    public KnownHosts(Path file) {
        this.file = file;
    }

    public Status check(String host, int port, byte[] serverKey) throws IOException {
        String entry = host + ":" + port;
        String fingerprint = Keys.fingerprint(serverKey);
        if (Files.exists(file)) {
            List<String> lines = Files.readAllLines(file);
            for (String line : lines) {
                String[] parts = line.trim().split(" ");
                if (parts.length == 2 && parts[0].equals(entry)) {
                    return parts[1].equals(fingerprint) ? Status.KNOWN : Status.CHANGED;
                }
            }
        }
        Path parent = file.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Files.writeString(file, entry + " " + fingerprint + "\n", StandardOpenOption.CREATE,
                StandardOpenOption.APPEND);
        return Status.NEW;
    }

    public String expected(String host, int port) throws IOException {
        if (!Files.exists(file)) {
            return null;
        }
        for (String line : Files.readAllLines(file)) {
            String[] parts = line.trim().split(" ");
            if (parts.length == 2 && parts[0].equals(host + ":" + port)) {
                return parts[1];
            }
        }
        return null;
    }
}
