package chat.crypto;

import chat.proto.Packet;
import chat.proto.ProtocolException;
import chat.proto.Type;

import java.security.GeneralSecurityException;
import java.security.KeyPair;

public final class ServerHandshake {
    public static final class Result {
        public final Packet reply;
        public final SessionKeys keys;

        Result(Packet reply, SessionKeys keys) {
            this.reply = reply;
            this.keys = keys;
        }
    }

    private final Identity identity;

    public ServerHandshake(Identity identity) {
        this.identity = identity;
    }

    public Result accept(Packet hello) throws ProtocolException {
        if (hello.type() != Type.HELLO) {
            throw new ProtocolException("expected hello");
        }
        if (hello.number(0) != Handshake.VERSION) {
            throw new ProtocolException("unsupported version");
        }
        byte[] clientEphemeral = hello.bytes(1);
        try {
            KeyPair ephemeral = Keys.generate();
            byte[] serverEphemeral = Keys.publicBytes(ephemeral.getPublic());
            byte[] serverStatic = identity.publicBytes();
            var clientKey = Keys.publicFrom(clientEphemeral);
            byte[] ephemeralSecret = Keys.agree(ephemeral.getPrivate(), clientKey);
            byte[] staticSecret = Keys.agree(identity.privateKey(), clientKey);
            byte[] transcript = Handshake.transcript(clientEphemeral, serverEphemeral, serverStatic);
            byte[] prk = Handshake.schedule(transcript, ephemeralSecret, staticSecret);
            Packet reply = Packet.raw(Type.HELLO_REPLY, serverEphemeral, serverStatic, Handshake.tag(prk, transcript));
            return new Result(reply, Handshake.keys(prk, false));
        } catch (GeneralSecurityException e) {
            throw new ProtocolException("bad key");
        }
    }
}
