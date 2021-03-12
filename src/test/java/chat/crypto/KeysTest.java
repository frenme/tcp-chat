package chat.crypto;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyPair;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class KeysTest {
    @Test
    void rawEncodingRoundTrips() throws Exception {
        for (int i = 0; i < 20; i++) {
            KeyPair pair = Keys.generate();
            byte[] pub = Keys.publicBytes(pair.getPublic());
            assertEquals(32, pub.length);
            assertArrayEquals(pub, Keys.publicBytes(Keys.publicFrom(pub)));
            byte[] scalar = Keys.privateBytes(pair.getPrivate());
            assertArrayEquals(pub, Keys.publicOf(Keys.privateFrom(scalar)));
        }
    }

    @Test
    void bothSidesAgree() throws Exception {
        KeyPair a = Keys.generate();
        KeyPair b = Keys.generate();
        byte[] ab = Keys.agree(a.getPrivate(), b.getPublic());
        byte[] ba = Keys.agree(b.getPrivate(), a.getPublic());
        assertArrayEquals(ab, ba);
        assertNotEquals(Hex.encode(ab), Hex.encode(Keys.agree(a.getPrivate(), Keys.generate().getPublic())));
    }

    @Test
    void rejectsWeakPoints() throws Exception {
        KeyPair a = Keys.generate();
        assertThrows(GeneralSecurityException.class, () -> Keys.agree(a.getPrivate(), Keys.publicFrom(new byte[32])));
        assertThrows(GeneralSecurityException.class, () -> Keys.publicFrom(new byte[31]));
    }

    @Test
    void fingerprintIsStable() {
        byte[] pub = Keys.publicBytes(Keys.generate().getPublic());
        assertEquals(64, Keys.fingerprint(pub).length());
        assertEquals(Keys.fingerprint(pub), Keys.fingerprint(pub.clone()));
    }

    @Test
    void identityIsSavedAndLoaded(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("nested").resolve("server.key");
        Identity first = Identity.loadOrCreate(file);
        assertEquals(65, Files.readString(file).length());
        Identity second = Identity.loadOrCreate(file);
        assertArrayEquals(first.publicBytes(), second.publicBytes());
        assertEquals(first.fingerprint(), second.fingerprint());
    }

    @Test
    void brokenKeyFileIsRejected(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("server.key");
        Files.writeString(file, "not a key\n");
        assertThrows(java.io.IOException.class, () -> Identity.loadOrCreate(file));
    }
}
