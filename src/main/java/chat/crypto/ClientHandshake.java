package chat.crypto;

import chat.proto.Packet;
import chat.proto.ProtocolException;
import chat.proto.Type;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.MessageDigest;

public final class ClientHandshake {
    private final KeyPair ephemeral = Keys.generate();
    private final byte[] clientEphemeral = Keys.publicBytes(ephemeral.getPublic());
    private byte[] serverStatic;

    public Packet hello() {
        return Packet.raw(Type.HELLO, String.valueOf(Handshake.VERSION).getBytes(StandardCharsets.US_ASCII),
                clientEphemeral);
    }

    public SessionKeys finish(Packet reply) throws ProtocolException {
        if (reply.type() != Type.HELLO_REPLY || reply.size() != 3) {
            throw new ProtocolException("expected hello reply");
        }
        byte[] serverEphemeral = reply.bytes(0);
        byte[] staticKey = reply.bytes(1);
        byte[] tag = reply.bytes(2);
        try {
            byte[] ephemeralSecret = Keys.agree(ephemeral.getPrivate(), Keys.publicFrom(serverEphemeral));
            byte[] staticSecret = Keys.agree(ephemeral.getPrivate(), Keys.publicFrom(staticKey));
            byte[] transcript = Handshake.transcript(clientEphemeral, serverEphemeral, staticKey);
            byte[] prk = Handshake.schedule(transcript, ephemeralSecret, staticSecret);
            if (!MessageDigest.isEqual(Handshake.tag(prk, transcript), tag)) {
                throw new ProtocolException("server identity check failed");
            }
            serverStatic = staticKey;
            return Handshake.keys(prk, true);
        } catch (GeneralSecurityException e) {
            throw new ProtocolException("bad key");
        }
    }

    public byte[] serverStatic() {
        return serverStatic.clone();
    }
}
