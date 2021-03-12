package chat.crypto;

import javax.crypto.KeyAgreement;
import java.math.BigInteger;
import java.security.GeneralSecurityException;
import java.security.InvalidKeyException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.interfaces.XECPrivateKey;
import java.security.interfaces.XECPublicKey;
import java.security.spec.NamedParameterSpec;
import java.security.spec.XECPrivateKeySpec;
import java.security.spec.XECPublicKeySpec;

public final class Keys {
    public static final int SIZE = 32;
    private static final byte[] BASE_POINT = new byte[SIZE];

    static {
        BASE_POINT[0] = 9;
    }

    private Keys() {
    }

    public static KeyPair generate() {
        try {
            return KeyPairGenerator.getInstance("X25519").generateKeyPair();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public static byte[] publicBytes(PublicKey key) {
        byte[] be = ((XECPublicKey) key).getU().toByteArray();
        byte[] le = new byte[SIZE];
        for (int i = 0; i < SIZE && i < be.length; i++) {
            le[i] = be[be.length - 1 - i];
        }
        return le;
    }

    public static byte[] privateBytes(PrivateKey key) {
        return ((XECPrivateKey) key).getScalar().orElseThrow(() -> new IllegalStateException("no scalar"));
    }

    public static PublicKey publicFrom(byte[] raw) throws GeneralSecurityException {
        if (raw.length != SIZE) {
            throw new InvalidKeyException("bad key size");
        }
        byte[] be = new byte[SIZE + 1];
        for (int i = 0; i < SIZE; i++) {
            be[SIZE - i] = raw[i];
        }
        be[1] &= 0x7f;
        XECPublicKeySpec spec = new XECPublicKeySpec(NamedParameterSpec.X25519, new BigInteger(be));
        return KeyFactory.getInstance("XDH").generatePublic(spec);
    }

    public static PrivateKey privateFrom(byte[] raw) throws GeneralSecurityException {
        if (raw.length != SIZE) {
            throw new InvalidKeyException("bad key size");
        }
        return KeyFactory.getInstance("XDH").generatePrivate(new XECPrivateKeySpec(NamedParameterSpec.X25519, raw));
    }

    public static byte[] publicOf(PrivateKey key) throws GeneralSecurityException {
        return agree(key, publicFrom(BASE_POINT));
    }

    public static byte[] agree(PrivateKey priv, PublicKey pub) throws GeneralSecurityException {
        KeyAgreement agreement = KeyAgreement.getInstance("X25519");
        agreement.init(priv);
        agreement.doPhase(pub, true);
        byte[] secret = agreement.generateSecret();
        if (MessageDigest.isEqual(secret, new byte[secret.length])) {
            throw new InvalidKeyException("weak shared secret");
        }
        return secret;
    }

    public static String fingerprint(byte[] publicKey) {
        try {
            return Hex.encode(MessageDigest.getInstance("SHA-256").digest(publicKey));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
