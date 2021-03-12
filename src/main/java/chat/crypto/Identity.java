package chat.crypto;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.PrivateKey;

public final class Identity {
    private final PrivateKey privateKey;
    private final byte[] publicBytes;

    private Identity(PrivateKey privateKey, byte[] publicBytes) {
        this.privateKey = privateKey;
        this.publicBytes = publicBytes;
    }

    public static Identity generate() {
        KeyPair pair = Keys.generate();
        return new Identity(pair.getPrivate(), Keys.publicBytes(pair.getPublic()));
    }

    public static Identity fromPrivate(byte[] scalar) throws GeneralSecurityException {
        PrivateKey key = Keys.privateFrom(scalar);
        return new Identity(key, Keys.publicOf(key));
    }

    public static Identity loadOrCreate(Path file) throws IOException {
        if (Files.exists(file)) {
            try {
                return fromPrivate(Hex.decode(Files.readString(file).trim()));
            } catch (GeneralSecurityException | IllegalArgumentException e) {
                throw new IOException("bad key file " + file, e);
            }
        }
        Identity identity = generate();
        Path parent = file.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        try {
            Files.createFile(file, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
        } catch (UnsupportedOperationException e) {
            Files.createFile(file);
        }
        Files.writeString(file, Hex.encode(Keys.privateBytes(identity.privateKey)) + "\n");
        return identity;
    }

    public PrivateKey privateKey() {
        return privateKey;
    }

    public byte[] publicBytes() {
        return publicBytes.clone();
    }

    public String fingerprint() {
        return Keys.fingerprint(publicBytes);
    }
}
