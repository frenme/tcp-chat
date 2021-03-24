package chat;

import chat.proto.Packet;
import chat.proto.Type;
import org.junit.jupiter.api.Test;

import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class RenderTest {
    private final Render render = new Render(ZoneOffset.UTC);

    @Test
    void chatLine() throws Exception {
        Packet chat = Packet.of(Type.CHAT, "5", "lobby", "alice", "hi", "3661000");
        assertEquals("[01:01:01] #lobby alice: hi", render.line(chat));
    }

    @Test
    void privateLine() throws Exception {
        Packet message = Packet.of(Type.PRIVATE, "alice", "bob", "psst", "60000");
        assertEquals("[00:01:00] (private) alice -> bob: psst", render.line(message));
    }

    @Test
    void noticesAndLists() throws Exception {
        assertEquals("* #lobby bob joined", render.line(Packet.of(Type.NOTICE, "lobby", "bob joined")));
        assertEquals("* uptime=1s", render.line(Packet.of(Type.NOTICE, "*", "uptime=1s")));
        assertEquals("#lobby members: alice, bob", render.line(Packet.of(Type.ROSTER, "lobby", "alice", "bob")));
        assertEquals("rooms: lobby:2, side:1", render.line(Packet.of(Type.ROOMS, "lobby:2", "side:1")));
    }

    @Test
    void errorsAndWelcome() throws Exception {
        assertEquals("error 429: slow down", render.line(Packet.of(Type.ERROR, "429", "slow down")));
        assertEquals("kicked: flood", render.line(Packet.of(Type.KICK, "flood")));
        assertEquals("connected as alice (new)", render.line(Packet.of(Type.WELCOME, "alice", "tok", "1", "new")));
    }

    @Test
    void pongIsHidden() throws Exception {
        assertNull(render.line(Packet.of(Type.PONG)));
    }
}
