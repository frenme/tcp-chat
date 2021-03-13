package chat.crypto;

import chat.proto.ProtocolException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.security.SecureRandom;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SecureSessionTest {
    private SecureSession client;
    private SecureSession server;

    @BeforeEach
    void setUp() {
        byte[] a = new byte[32];
        byte[] b = new byte[32];
        SecureRandom random = new SecureRandom();
        random.nextBytes(a);
        random.nextBytes(b);
        client = new SecureSession(new SessionKeys(a, b));
        server = new SecureSession(new SessionKeys(b, a));
    }

    @Test
    void bothDirectionsWork() throws Exception {
        byte[] hello = "hello".getBytes();
        byte[] sealed = client.seal(hello);
        assertEquals(hello.length + SecureSession.OVERHEAD, sealed.length);
        assertFalse(new String(sealed).contains("hello"));
        assertArrayEquals(hello, server.open(sealed));
        assertArrayEquals("back".getBytes(), client.open(server.seal("back".getBytes())));
    }

    @Test
    void sameTextGivesDifferentCiphertext() throws Exception {
        byte[] one = client.seal("same".getBytes());
        byte[] two = client.seal("same".getBytes());
        assertFalse(java.util.Arrays.equals(one, two));
    }

    @Test
    void tamperedFrameIsRejected() throws Exception {
        byte[] sealed = client.seal("text".getBytes());
        sealed[2] ^= 1;
        assertThrows(ProtocolException.class, () -> server.open(sealed));
    }

    @Test
    void replayAndReorderAreRejected() throws Exception {
        byte[] first = client.seal("one".getBytes());
        byte[] second = client.seal("two".getBytes());
        assertThrows(ProtocolException.class, () -> server.open(second));
        SecureSession fresh = new SecureSession(new SessionKeys(new byte[32], new byte[32]));
        assertThrows(ProtocolException.class, () -> fresh.open(first));
    }

    @Test
    void replayOfSameFrameFails() throws Exception {
        byte[] sealed = client.seal("one".getBytes());
        assertArrayEquals("one".getBytes(), server.open(sealed));
        assertThrows(ProtocolException.class, () -> server.open(sealed));
    }

    @Test
    void shortInputIsRejected() {
        assertThrows(ProtocolException.class, () -> server.open(new byte[5]));
    }

    @Test
    void emptyPlaintextWorks() throws Exception {
        assertEquals(0, server.open(client.seal(new byte[0])).length);
    }
}
