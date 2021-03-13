package chat.crypto;

import chat.proto.Packet;
import chat.proto.ProtocolException;
import chat.proto.Type;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class HandshakeTest {
    private final Identity server = Identity.generate();

    @Test
    void bothSidesGetMirroredKeys() throws Exception {
        ClientHandshake client = new ClientHandshake();
        ServerHandshake.Result accepted = new ServerHandshake(server).accept(client.hello());
        SessionKeys clientKeys = client.finish(accepted.reply);
        assertArrayEquals(clientKeys.sendKey(), accepted.keys.recvKey());
        assertArrayEquals(clientKeys.recvKey(), accepted.keys.sendKey());
        assertNotEquals(Hex.encode(clientKeys.sendKey()), Hex.encode(clientKeys.recvKey()));
        assertArrayEquals(server.publicBytes(), client.serverStatic());
    }

    @Test
    void everyHandshakeGivesFreshKeys() throws Exception {
        ClientHandshake a = new ClientHandshake();
        ClientHandshake b = new ClientHandshake();
        SessionKeys ka = a.finish(new ServerHandshake(server).accept(a.hello()).reply);
        SessionKeys kb = b.finish(new ServerHandshake(server).accept(b.hello()).reply);
        assertNotEquals(Hex.encode(ka.sendKey()), Hex.encode(kb.sendKey()));
    }

    @Test
    void impostorWithCopiedPublicKeyIsRejected() throws Exception {
        Identity impostor = Identity.generate();
        ClientHandshake client = new ClientHandshake();
        Packet forged = new ServerHandshake(impostor).accept(client.hello()).reply;
        Packet withRealKey = Packet.raw(Type.HELLO_REPLY, forged.bytes(0), server.publicBytes(), forged.bytes(2));
        ProtocolException e = assertThrows(ProtocolException.class, () -> client.finish(withRealKey));
        assertEquals("server identity check failed", e.getMessage());
    }

    @Test
    void tamperedReplyIsRejected() throws Exception {
        ClientHandshake client = new ClientHandshake();
        Packet reply = new ServerHandshake(server).accept(client.hello()).reply;
        byte[] tag = reply.bytes(2).clone();
        tag[0] ^= 1;
        Packet tampered = Packet.raw(Type.HELLO_REPLY, reply.bytes(0), reply.bytes(1), tag);
        assertThrows(ProtocolException.class, () -> client.finish(tampered));
    }

    @Test
    void badHelloIsRejected() {
        ServerHandshake handshake = new ServerHandshake(server);
        assertThrows(ProtocolException.class, () -> handshake.accept(Packet.of(Type.PING)));
        assertThrows(ProtocolException.class, () -> handshake.accept(Packet.raw(Type.HELLO, "2".getBytes(), new byte[32])));
        assertThrows(ProtocolException.class, () -> handshake.accept(Packet.raw(Type.HELLO, "1".getBytes(), new byte[5])));
        assertThrows(ProtocolException.class, () -> handshake.accept(Packet.raw(Type.HELLO, "1".getBytes(), new byte[32])));
    }

    @Test
    void clientRejectsWrongReplyShape() {
        ClientHandshake client = new ClientHandshake();
        assertThrows(ProtocolException.class, () -> client.finish(Packet.of(Type.PING)));
        assertThrows(ProtocolException.class, () -> client.finish(Packet.of(Type.HELLO_REPLY, "a", "b")));
    }
}
