package chat;

import chat.proto.Packet;
import chat.proto.Type;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HubTest {
    private final TestClock clock = new TestClock(1_000_000L);
    private Hub hub;

    @BeforeEach
    void setUp() {
        hub = new Hub(clock);
    }

    private static final class User {
        final FakePeer peer = new FakePeer();
        Hub.Conn conn;
    }

    private User login(String name) throws Exception {
        User user = new User();
        user.conn = hub.open(user.peer);
        hub.handle(user.conn, Packet.of(Type.LOGIN, name));
        return user;
    }

    private void send(User user, Packet packet) {
        hub.handle(user.conn, packet);
    }

    private void say(User user, String room, String text) {
        send(user, Packet.of(Type.SAY, room, text));
    }

    private void slowSay(User user, String room, String text) {
        say(user, room, text);
        clock.advance(1_000);
    }

    private static String code(FakePeer peer) throws Exception {
        List<Packet> errors = peer.ofType(Type.ERROR);
        return errors.isEmpty() ? null : errors.get(errors.size() - 1).text(0);
    }

    @Test
    void loginWelcomesAndJoinsLobby() throws Exception {
        User alice = login("Alice");
        Packet welcome = alice.peer.got.get(0);
        assertEquals(Type.WELCOME, welcome.type());
        assertEquals("Alice", welcome.text(0));
        assertEquals("new", welcome.text(3));
        Packet roster = alice.peer.ofType(Type.ROSTER).get(0);
        assertEquals("lobby", roster.text(0));
        assertEquals("Alice", roster.text(1));
        assertEquals(1, hub.online());
    }

    @Test
    void rejectsDuplicateAndBadNames() throws Exception {
        login("alice");
        User dup = login("ALICE");
        assertEquals("409", code(dup.peer));
        User bad = login("bad name");
        assertEquals("400", code(bad.peer));
        User blank = login("   ");
        assertEquals("400", code(blank.peer));
        assertEquals(1, hub.online());
    }

    @Test
    void loginIsRequiredFirst() throws Exception {
        User user = new User();
        user.conn = hub.open(user.peer);
        hub.handle(user.conn, Packet.of(Type.SAY, "lobby", "hi"));
        assertEquals("401", code(user.peer));
    }

    @Test
    void badPacketGivesError() throws Exception {
        User alice = login("alice");
        send(alice, Packet.of(Type.SAY));
        assertEquals("400", code(alice.peer));
        send(alice, Packet.of(Type.CHAT, "1"));
        assertEquals("400", code(alice.peer));
    }

    @Test
    void sayReachesEveryoneInRoom() throws Exception {
        User alice = login("alice");
        User bob = login("bob");
        alice.peer.clear();
        bob.peer.clear();
        say(bob, "lobby", "  hello there ");
        for (User user : new User[] {alice, bob}) {
            Packet chat = user.peer.ofType(Type.CHAT).get(0);
            assertEquals("lobby", chat.text(1));
            assertEquals("bob", chat.text(2));
            assertEquals("hello there", chat.text(3));
        }
        assertEquals(alice.peer.ofType(Type.CHAT).get(0).number(0), bob.peer.ofType(Type.CHAT).get(0).number(0));
    }

    @Test
    void sequenceNumbersGrow() throws Exception {
        User alice = login("alice");
        alice.peer.clear();
        say(alice, "lobby", "one");
        say(alice, "lobby", "two");
        List<Packet> chats = alice.peer.ofType(Type.CHAT);
        assertTrue(chats.get(1).number(0) > chats.get(0).number(0));
    }

    @Test
    void sayChecksRoomAndText() throws Exception {
        User alice = login("alice");
        User bob = login("bob");
        send(bob, Packet.of(Type.JOIN_ROOM, "side"));
        say(alice, "side", "hi");
        assertEquals("403", code(alice.peer));
        say(alice, "nope", "hi");
        assertEquals("403", code(alice.peer));
        say(alice, "lobby", "   ");
        assertEquals("400", code(alice.peer));
        say(alice, "lobby", "x".repeat(501));
        assertEquals("400", code(alice.peer));
        say(alice, "bad room!", "hi");
        assertEquals("403", code(alice.peer));
    }

    @Test
    void joinAndLeaveRooms() throws Exception {
        User alice = login("alice");
        User bob = login("bob");
        send(alice, Packet.of(Type.JOIN_ROOM, "Chess"));
        send(bob, Packet.of(Type.JOIN_ROOM, "chess"));
        assertEquals("joined", alice.peer.ofType(Type.NOTICE).get(alice.peer.ofType(Type.NOTICE).size() - 1).text(1).split(" ")[1]);
        say(bob, "chess", "e4");
        assertEquals("e4", alice.peer.ofType(Type.CHAT).get(0).text(3));
        send(bob, Packet.of(Type.LEAVE_ROOM, "chess"));
        assertEquals("bob left", alice.peer.last().text(1));
        say(bob, "chess", "again");
        assertEquals("403", code(bob.peer));
        send(alice, Packet.of(Type.LEAVE_ROOM, "chess"));
        send(alice, Packet.of(Type.LIST, "rooms"));
        assertEquals("lobby:2", alice.peer.last().text(0));
        assertEquals(1, alice.peer.last().size());
    }

    @Test
    void joinValidatesRoomName() throws Exception {
        User alice = login("alice");
        send(alice, Packet.of(Type.JOIN_ROOM, "bad room"));
        assertEquals("400", code(alice.peer));
        send(alice, Packet.of(Type.JOIN_ROOM, "x".repeat(25)));
        assertEquals("400", code(alice.peer));
        alice.peer.clear();
        for (int i = 0; i < 9; i++) {
            send(alice, Packet.of(Type.JOIN_ROOM, "room" + i));
        }
        assertNull(code(alice.peer));
        send(alice, Packet.of(Type.JOIN_ROOM, "one-more"));
        assertEquals("403", code(alice.peer));
    }

    @Test
    void whoAndRoomsLists() throws Exception {
        User alice = login("alice");
        login("bob");
        send(alice, Packet.of(Type.LIST, "who", "lobby"));
        Packet who = alice.peer.last();
        assertEquals(Type.ROSTER, who.type());
        assertEquals(3, who.size());
        send(alice, Packet.of(Type.LIST, "rooms"));
        assertEquals("lobby:2", alice.peer.last().text(0));
        send(alice, Packet.of(Type.LIST, "who", "ghost"));
        assertEquals("404", code(alice.peer));
        send(alice, Packet.of(Type.LIST, "other"));
        assertEquals("400", code(alice.peer));
    }

    @Test
    void pingGetsPong() throws Exception {
        User alice = login("alice");
        send(alice, Packet.of(Type.PING));
        assertEquals(Type.PONG, alice.peer.last().type());
    }

    @Test
    void byeClosesAndAnnouncesLeave() throws Exception {
        User alice = login("alice");
        User bob = login("bob");
        alice.peer.clear();
        send(bob, Packet.of(Type.BYE));
        assertEquals("bye", bob.peer.closed);
        assertEquals("bob left", alice.peer.last().text(1));
        assertEquals(1, hub.online());
        User again = login("bob");
        assertEquals(Type.WELCOME, again.peer.got.get(0).type());
    }

    @Test
    void lateJoinerGetsHistory() throws Exception {
        User alice = login("alice");
        for (int i = 0; i < 25; i++) {
            slowSay(alice, "lobby", "m" + i);
        }
        User bob = login("bob");
        List<Packet> chats = bob.peer.ofType(Type.CHAT);
        assertEquals(20, chats.size());
        assertEquals("m5", chats.get(0).text(3));
        assertEquals("m24", chats.get(19).text(3));
        assertEquals(Type.ROSTER, bob.peer.got.get(1).type());
        assertEquals(Type.CHAT, bob.peer.got.get(2).type());
    }

    @Test
    void historyIsPerRoom() throws Exception {
        User alice = login("alice");
        send(alice, Packet.of(Type.JOIN_ROOM, "side"));
        say(alice, "side", "secret");
        User bob = login("bob");
        assertTrue(bob.peer.ofType(Type.CHAT).isEmpty());
        send(bob, Packet.of(Type.JOIN_ROOM, "side"));
        assertEquals("secret", bob.peer.ofType(Type.CHAT).get(0).text(3));
    }

    @Test
    void whisperReachesBothSides() throws Exception {
        User alice = login("alice");
        User bob = login("bob");
        User carol = login("carol");
        alice.peer.clear();
        bob.peer.clear();
        carol.peer.clear();
        send(alice, Packet.of(Type.WHISPER, "BOB", " psst "));
        Packet got = bob.peer.ofType(Type.PRIVATE).get(0);
        assertEquals("alice", got.text(0));
        assertEquals("bob", got.text(1));
        assertEquals("psst", got.text(2));
        assertEquals(got, alice.peer.ofType(Type.PRIVATE).get(0));
        assertTrue(carol.peer.got.isEmpty());
    }

    @Test
    void whisperErrors() throws Exception {
        User alice = login("alice");
        send(alice, Packet.of(Type.WHISPER, "ghost", "hi"));
        assertEquals("404", code(alice.peer));
        login("bob");
        send(alice, Packet.of(Type.WHISPER, "bob", "  "));
        assertEquals("400", code(alice.peer));
    }

    @Test
    void whisperToSelfArrivesOnce() throws Exception {
        User alice = login("alice");
        alice.peer.clear();
        send(alice, Packet.of(Type.WHISPER, "alice", "note"));
        assertEquals(1, alice.peer.ofType(Type.PRIVATE).size());
    }

    private static String token(User user) throws Exception {
        return user.peer.got.get(0).text(1);
    }

    private User resume(String name, String token, long lastSeq) throws Exception {
        User user = new User();
        user.conn = hub.open(user.peer);
        hub.handle(user.conn, Packet.of(Type.LOGIN, name, token, String.valueOf(lastSeq)));
        return user;
    }

    @Test
    void welcomeCarriesToken() throws Exception {
        User alice = login("alice");
        assertEquals(32, token(alice).length());
        assertFalse(token(alice).equals(token(login("bob"))));
    }

    @Test
    void disconnectedMemberKeepsNameAndRooms() throws Exception {
        User alice = login("alice");
        User bob = login("bob");
        alice.peer.clear();
        hub.disconnected(bob.conn);
        assertEquals("bob lost connection", alice.peer.last().text(1));
        assertEquals(2, hub.online());
        assertEquals("409", code(login("bob").peer));
    }

    @Test
    void resumeReplaysMissedMessages() throws Exception {
        User alice = login("alice");
        User bob = login("bob");
        say(bob, "lobby", "before");
        long seen = alice.peer.ofType(Type.CHAT).get(0).number(0);
        String token = token(alice);
        hub.disconnected(alice.conn);
        say(bob, "lobby", "while away 1");
        say(bob, "lobby", "while away 2");
        bob.peer.clear();
        User back = resume("alice", token, seen);
        assertEquals("resumed", back.peer.got.get(0).text(3));
        List<Packet> chats = back.peer.ofType(Type.CHAT);
        assertEquals(2, chats.size());
        assertEquals("while away 1", chats.get(0).text(3));
        assertEquals("while away 2", chats.get(1).text(3));
        assertEquals("alice is back", bob.peer.last().text(1));
        say(back, "lobby", "hello again");
        assertEquals("hello again", bob.peer.ofType(Type.CHAT).get(0).text(3));
    }

    @Test
    void resumeMergesRoomsInOrder() throws Exception {
        User alice = login("alice");
        User bob = login("bob");
        send(alice, Packet.of(Type.JOIN_ROOM, "side"));
        send(bob, Packet.of(Type.JOIN_ROOM, "side"));
        String token = token(alice);
        hub.disconnected(alice.conn);
        say(bob, "side", "s1");
        say(bob, "lobby", "l1");
        say(bob, "side", "s2");
        User back = resume("alice", token, 0);
        List<Packet> chats = back.peer.ofType(Type.CHAT);
        assertEquals("s1", chats.get(0).text(3));
        assertEquals("l1", chats.get(1).text(3));
        assertEquals("s2", chats.get(2).text(3));
    }

    @Test
    void wrongTokenOrNameIsRejected() throws Exception {
        User alice = login("alice");
        login("bob");
        hub.disconnected(alice.conn);
        assertEquals("401", code(resume("alice", "deadbeef", 0).peer));
        assertEquals("401", code(resume("bob", token(alice), 0).peer));
    }

    @Test
    void detachedMemberExpires() throws Exception {
        User alice = login("alice");
        User bob = login("bob");
        String token = token(alice);
        hub.disconnected(alice.conn);
        clock.advance(59_000);
        hub.tick();
        assertEquals(2, hub.online());
        bob.peer.clear();
        clock.advance(2_000);
        hub.tick();
        assertEquals(1, hub.online());
        assertEquals("alice left", bob.peer.last().text(1));
        assertEquals("401", code(resume("alice", token, 0).peer));
        assertEquals(Type.WELCOME, login("alice").peer.got.get(0).type());
    }

    @Test
    void byeDoesNotAllowResume() throws Exception {
        User alice = login("alice");
        String token = token(alice);
        send(alice, Packet.of(Type.BYE));
        assertEquals("401", code(resume("alice", token, 0).peer));
    }

    @Test
    void liveSessionIsTakenOver() throws Exception {
        User alice = login("alice");
        User bob = login("bob");
        String token = token(alice);
        say(bob, "lobby", "hi");
        User second = resume("alice", token, 0);
        assertEquals("resumed", second.peer.got.get(0).text(3));
        assertEquals("session taken over", alice.peer.closed);
        hub.disconnected(alice.conn);
        assertEquals(2, hub.online());
        say(second, "lobby", "still me");
        assertEquals("still me", bob.peer.last().text(3));
    }

    @Test
    void floodIsLimited() throws Exception {
        User alice = login("alice");
        alice.peer.clear();
        for (int i = 0; i < 5; i++) {
            say(alice, "lobby", "m" + i);
        }
        assertNull(code(alice.peer));
        say(alice, "lobby", "too fast");
        assertEquals("429", code(alice.peer));
        assertEquals(5, alice.peer.ofType(Type.CHAT).size());
        clock.advance(1_000);
        say(alice, "lobby", "ok again");
        assertEquals(6, alice.peer.ofType(Type.CHAT).size());
    }

    @Test
    void whisperCountsTowardsLimit() throws Exception {
        User alice = login("alice");
        login("bob");
        for (int i = 0; i < 5; i++) {
            send(alice, Packet.of(Type.WHISPER, "bob", "x"));
        }
        send(alice, Packet.of(Type.WHISPER, "bob", "x"));
        assertEquals("429", code(alice.peer));
    }

    @Test
    void persistentFloodIsKicked() throws Exception {
        User alice = login("alice");
        User bob = login("bob");
        bob.peer.clear();
        for (int i = 0; i < 20; i++) {
            say(alice, "lobby", "spam");
        }
        assertEquals("flood", alice.peer.closed);
        assertEquals("flood", alice.peer.ofType(Type.KICK).get(0).text(0));
        assertEquals(1, hub.online());
        assertEquals("alice left", bob.peer.last().text(1));
    }

    @Test
    void slowSenderIsNotKicked() throws Exception {
        User alice = login("alice");
        for (int i = 0; i < 50; i++) {
            say(alice, "lobby", "m" + i);
            clock.advance(600);
        }
        assertNull(alice.peer.closed);
        assertNull(code(alice.peer));
    }

    @Test
    void statsCommandReportsCounters() throws Exception {
        User alice = login("alice");
        say(alice, "lobby", "one");
        say(alice, "lobby", "two");
        clock.advance(5_000);
        send(alice, Packet.of(Type.STATS));
        String line = alice.peer.last().text(1);
        assertTrue(line.contains("online=1"), line);
        assertTrue(line.contains("rooms=1"), line);
        assertTrue(line.contains("messages=2"), line);
        assertTrue(line.contains("uptime=5s"), line);
    }

    @Test
    void announceGoesToRoom() throws Exception {
        User alice = login("alice");
        alice.peer.clear();
        hub.announce("lobby", "maintenance");
        assertEquals("maintenance", alice.peer.last().text(1));
        hub.announce("nowhere", "ignored");
        assertEquals(1, alice.peer.got.size());
    }
}
