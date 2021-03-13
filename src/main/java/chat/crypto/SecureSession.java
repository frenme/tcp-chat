package chat.crypto;

import chat.proto.ProtocolException;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.security.GeneralSecurityException;

public final class SecureSession {
    public static final int OVERHEAD = 16;

    private final SecretKeySpec sendKey;
    private final SecretKeySpec recvKey;
    private long sent;
    private long received;

    public SecureSession(SessionKeys keys) {
        this.sendKey = new SecretKeySpec(keys.send, "ChaCha20");
        this.recvKey = new SecretKeySpec(keys.recv, "ChaCha20");
    }

    public byte[] seal(byte[] plain) throws ProtocolException {
        return run(Cipher.ENCRYPT_MODE, sendKey, sent++, plain);
    }

    public byte[] open(byte[] sealed) throws ProtocolException {
        return run(Cipher.DECRYPT_MODE, recvKey, received++, sealed);
    }

    private static byte[] run(int mode, SecretKeySpec key, long counter, byte[] data) throws ProtocolException {
        byte[] nonce = new byte[12];
        for (int i = 0; i < 8; i++) {
            nonce[11 - i] = (byte) (counter >>> (8 * i));
        }
        try {
            Cipher cipher = Cipher.getInstance("ChaCha20-Poly1305");
            cipher.init(mode, key, new IvParameterSpec(nonce));
            return cipher.doFinal(data);
        } catch (GeneralSecurityException e) {
            throw new ProtocolException("bad frame");
        }
    }
}
