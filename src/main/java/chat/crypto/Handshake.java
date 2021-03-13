package chat.crypto;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

final class Handshake {
    static final int VERSION = 1;
    private static final byte[] LABEL = "tcp-chat/1".getBytes(StandardCharsets.US_ASCII);

    private Handshake() {
    }

    static byte[] transcript(byte[] clientEphemeral, byte[] serverEphemeral, byte[] serverStatic) {
        try {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            sha.update(LABEL);
            sha.update(clientEphemeral);
            sha.update(serverEphemeral);
            sha.update(serverStatic);
            return sha.digest();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    static byte[] schedule(byte[] transcript, byte[] ephemeralSecret, byte[] staticSecret) {
        byte[] ikm = new byte[ephemeralSecret.length + staticSecret.length];
        System.arraycopy(ephemeralSecret, 0, ikm, 0, ephemeralSecret.length);
        System.arraycopy(staticSecret, 0, ikm, ephemeralSecret.length, staticSecret.length);
        return Hkdf.extract(transcript, ikm);
    }

    static SessionKeys keys(byte[] prk, boolean client) {
        byte[] c2s = Hkdf.expand(prk, "c2s".getBytes(StandardCharsets.US_ASCII), 32);
        byte[] s2c = Hkdf.expand(prk, "s2c".getBytes(StandardCharsets.US_ASCII), 32);
        return client ? new SessionKeys(c2s, s2c) : new SessionKeys(s2c, c2s);
    }

    static byte[] tag(byte[] prk, byte[] transcript) {
        byte[] key = Hkdf.expand(prk, "confirm".getBytes(StandardCharsets.US_ASCII), 32);
        return Hkdf.hmac(key, transcript);
    }
}
