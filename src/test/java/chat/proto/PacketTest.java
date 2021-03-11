package chat.proto;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PacketTest {
    @Test
    void roundTripText() throws Exception {
        Packet p = Packet.of(Type.CHAT, "12", "lobby", "alice", "privet \u043c\u0438\u0440");
        Packet back = Packet.decode(p.encode());
        assertEquals(p, back);
        assertEquals(Type.CHAT, back.type());
        assertEquals(12, back.number(0));
        assertEquals("privet \u043c\u0438\u0440", back.text(3));
    }

    @Test
    void emptyAndLongFields() throws Exception {
        String longText = "x".repeat(300);
        Packet p = Packet.of(Type.SAY, "", longText);
        Packet back = Packet.decode(p.encode());
        assertEquals(2, back.size());
        assertEquals("", back.text(0));
        assertEquals(longText, back.text(1));
    }

    @Test
    void rawBytes() throws Exception {
        byte[] key = new byte[32];
        key[5] = 7;
        Packet back = Packet.decode(Packet.raw(Type.HELLO, "1".getBytes(), key).encode());
        assertArrayEquals(key, back.bytes(1));
    }

    @Test
    void noFields() throws Exception {
        Packet back = Packet.decode(Packet.of(Type.PING).encode());
        assertEquals(0, back.size());
    }

    @Test
    void rejectsBrokenInput() {
        assertThrows(ProtocolException.class, () -> Packet.decode(new byte[0]));
        assertThrows(ProtocolException.class, () -> Packet.decode(new byte[] {99}));
        assertThrows(ProtocolException.class, () -> Packet.decode(new byte[] {20, 5, 1, 2}));
        assertThrows(ProtocolException.class, () -> Packet.decode(new byte[] {20, (byte) 0x80}));
        assertThrows(ProtocolException.class, () -> Packet.decode(new byte[] {20, -1, -1, -1, -1, -1, 1}));
    }

    @Test
    void missingFieldAndBadNumber() throws Exception {
        Packet p = Packet.of(Type.SAY, "abc");
        assertThrows(ProtocolException.class, () -> p.text(1));
        assertThrows(ProtocolException.class, () -> p.number(0));
    }
}
