package chat;

import chat.crypto.Keys;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class KnownHostsTest {
    private static byte[] newKey() {
        return Keys.publicBytes(Keys.generate().getPublic());
    }

    @Test
    void firstSeenIsSavedThenKnown(@TempDir Path dir) throws Exception {
        KnownHosts hosts = new KnownHosts(dir.resolve("sub").resolve("known_hosts"));
        byte[] key = newKey();
        assertEquals(KnownHosts.Status.NEW, hosts.check("example.org", 5000, key));
        assertEquals(KnownHosts.Status.KNOWN, hosts.check("example.org", 5000, key));
        assertEquals(Keys.fingerprint(key), hosts.expected("example.org", 5000));
    }

    @Test
    void changedKeyIsDetected(@TempDir Path dir) throws Exception {
        KnownHosts hosts = new KnownHosts(dir.resolve("known_hosts"));
        hosts.check("example.org", 5000, newKey());
        assertEquals(KnownHosts.Status.CHANGED, hosts.check("example.org", 5000, newKey()));
    }

    @Test
    void hostsAndPortsAreSeparate(@TempDir Path dir) throws Exception {
        KnownHosts hosts = new KnownHosts(dir.resolve("known_hosts"));
        assertEquals(KnownHosts.Status.NEW, hosts.check("a", 1, newKey()));
        assertEquals(KnownHosts.Status.NEW, hosts.check("a", 2, newKey()));
        assertEquals(KnownHosts.Status.NEW, hosts.check("b", 1, newKey()));
        assertEquals(3, Files.readAllLines(dir.resolve("known_hosts")).size());
        assertNull(hosts.expected("c", 1));
    }
}
