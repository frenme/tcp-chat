package chat;

import chat.proto.Packet;
import chat.proto.Type;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CommandsTest {
    @Test
    void plainTextGoesToCurrentRoom() {
        Commands.Result result = Commands.parse("  hello there ", "chess");
        assertEquals(Commands.Action.SEND, result.action);
        assertEquals(Packet.of(Type.SAY, "chess", "hello there"), result.packet);
    }

    @Test
    void blankLineDoesNothing() {
        assertEquals(Commands.Action.NONE, Commands.parse("   ", "lobby").action);
    }

    @Test
    void joinAlsoSwitchesRoom() {
        Commands.Result result = Commands.parse("/join Chess", "lobby");
        assertEquals(Packet.of(Type.JOIN_ROOM, "Chess"), result.packet);
        assertEquals("chess", result.text);
    }

    @Test
    void whisperKeepsWholeText() {
        Commands.Result result = Commands.parse("/w bob see you   at five", "lobby");
        assertEquals(Packet.of(Type.WHISPER, "bob", "see you   at five"), result.packet);
    }

    @Test
    void leaveAndWhoDefaultToCurrentRoom() {
        assertEquals(Packet.of(Type.LEAVE_ROOM, "chess"), Commands.parse("/leave", "chess").packet);
        assertEquals(Packet.of(Type.LIST, "who", "chess"), Commands.parse("/who", "chess").packet);
        assertEquals(Packet.of(Type.LIST, "who", "side"), Commands.parse("/who side", "chess").packet);
        assertEquals(Packet.of(Type.LIST, "rooms"), Commands.parse("/rooms", "chess").packet);
    }

    @Test
    void roomSwitchIsLocal() {
        Commands.Result result = Commands.parse("/room Side", "lobby");
        assertEquals(Commands.Action.SWITCH, result.action);
        assertEquals("side", result.text);
    }

    @Test
    void quitHelpStats() {
        assertEquals(Commands.Action.QUIT, Commands.parse("/QUIT", "lobby").action);
        assertEquals(Commands.Action.HELP, Commands.parse("/help", "lobby").action);
        assertEquals(Packet.of(Type.STATS), Commands.parse("/stats", "lobby").packet);
    }

    @Test
    void badInputGivesError() {
        assertEquals(Commands.Action.ERROR, Commands.parse("/join", "lobby").action);
        assertEquals(Commands.Action.ERROR, Commands.parse("/w bob", "lobby").action);
        assertEquals(Commands.Action.ERROR, Commands.parse("/room", "lobby").action);
        Commands.Result unknown = Commands.parse("/dance", "lobby");
        assertEquals(Commands.Action.ERROR, unknown.action);
        assertEquals("unknown command /dance, try /help", unknown.text);
    }
}
