package chat;

import chat.crypto.Identity;
import chat.proto.Packet;
import chat.proto.Type;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

class ServerTest {
    private final Identity identity = Identity.generate();
    private final List<ChatConnection> open = new ArrayList<>();
    private NioServer server;
    private int port;

    private void start(ServerOptions options) throws Exception {
        server = new NioServer(options, identity, Clock.systemUTC());
        port = server.start();
    }

    private void start() throws Exception {
        ServerOptions options = new ServerOptions();
        options.port = 0;
        start(options);
    }

    @AfterEach
    void tearDown() throws Exception {
        for (ChatConnection connection : open) {
            connection.close();
        }
        if (server != null) {
            server.stop();
        }
    }

    private ChatConnection connect() throws IOException {
        ChatConnection connection = ChatConnection.connect("127.0.0.1", port, 3_000, key -> { });
        open.add(connection);
        return connection;
    }

    private ChatConnection login(String name) throws IOException {
        ChatConnection connection = connect();
        connection.send(Packet.of(Type.LOGIN, name));
        Packet welcome = until(connection, Type.WELCOME);
        assertEquals(name, welcome.text(0));
        return connection;
    }

    private static Packet until(ChatConnection connection, Type type) throws IOException {
        for (int i = 0; i < 100; i++) {
            Packet packet = connection.receive();
            if (packet.type() == type) {
                return packet;
            }
        }
        throw new AssertionError("no " + type);
    }

    private static void assertClosed(Socket socket) throws IOException {
        socket.setSoTimeout(3_000);
        InputStream in = socket.getInputStream();
        try {
            assertEquals(-1, in.read());
        } catch (SocketTimeoutException e) {
            fail("socket stayed open");
        } catch (IOException e) {
            return;
        }
    }

    @Test
    void twoClientsTalk() throws Exception {
        start();
        ChatConnection alice = login("alice");
        ChatConnection bob = login("bob");
        until(alice, Type.NOTICE);
        bob.send(Packet.of(Type.SAY, "lobby", "hello alice"));
        Packet chat = until(alice, Type.CHAT);
        assertEquals("bob", chat.text(2));
        assertEquals("hello alice", chat.text(3));
        until(bob, Type.CHAT);
    }

    @Test
    void duplicateNameIsRefused() throws Exception {
        start();
        login("alice");
        ChatConnection second = connect();
        second.send(Packet.of(Type.LOGIN, "Alice"));
        Packet error = until(second, Type.ERROR);
        assertEquals("409", error.text(0));
    }

    @Test
    void whisperAndHistoryWork() throws Exception {
        start();
        ChatConnection alice = login("alice");
        ChatConnection bob = login("bob");
        alice.send(Packet.of(Type.SAY, "lobby", "first"));
        until(alice, Type.CHAT);
        until(bob, Type.CHAT);
        bob.send(Packet.of(Type.WHISPER, "alice", "psst"));
        assertEquals("psst", until(alice, Type.PRIVATE).text(2));
        ChatConnection carol = login("carol");
        assertEquals("first", until(carol, Type.CHAT).text(3));
    }

    @Test
    void sessionCanBeResumedAfterDrop() throws Exception {
        start();
        ChatConnection alice = connect();
        alice.send(Packet.of(Type.LOGIN, "alice"));
        String token = until(alice, Type.WELCOME).text(1);
        ChatConnection bob = login("bob");
        bob.send(Packet.of(Type.SAY, "lobby", "one"));
        long seen = until(alice, Type.CHAT).number(0);
        alice.close();
        bob.send(Packet.of(Type.SAY, "lobby", "two"));
        until(bob, Type.CHAT);
        ChatConnection back = connect();
        back.send(Packet.of(Type.LOGIN, "alice", token, String.valueOf(seen)));
        assertEquals("resumed", until(back, Type.WELCOME).text(3));
        assertEquals("two", until(back, Type.CHAT).text(3));
    }

    @Test
    void garbageClosesTheLink() throws Exception {
        start();
        try (Socket socket = new Socket("127.0.0.1", port)) {
            socket.getOutputStream().write(new byte[] {(byte) 0xff, (byte) 0xff, (byte) 0xff, (byte) 0xff, 1, 2});
            assertClosed(socket);
        }
    }

    @Test
    void brokenHelloClosesTheLink() throws Exception {
        start();
        try (Socket socket = new Socket("127.0.0.1", port)) {
            socket.getOutputStream().write(new byte[] {0, 0, 0, 3, 1, 0, 0});
            assertClosed(socket);
        }
    }

    @Test
    void forgedFrameAfterHandshakeClosesTheLink() throws Exception {
        start();
        ChatConnection alice = login("alice");
        ChatConnection other = login("bob");
        other.send(Packet.of(Type.SAY, "lobby", "x"));
        assertEquals("x", until(alice, Type.CHAT).text(3));
        assertEquals(2, server.hub().online());
        try (Socket socket = new Socket("127.0.0.1", port)) {
            socket.getOutputStream().write(new byte[] {0, 0, 0, 20, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20});
            assertClosed(socket);
        }
    }

    @Test
    void wrongHostKeyIsRefusedByClient() throws Exception {
        start();
        assertThrows(IOException.class, () -> ChatConnection.connect("127.0.0.1", port, 3_000, key -> {
            throw new IOException("not trusted");
        }));
    }

    @Test
    void silentSocketIsDroppedAfterHandshakeTimeout() throws Exception {
        ServerOptions options = new ServerOptions();
        options.port = 0;
        options.handshakeTimeoutMillis = 300;
        start(options);
        try (Socket socket = new Socket("127.0.0.1", port)) {
            assertClosed(socket);
        }
    }

    @Test
    void idleClientIsKicked() throws Exception {
        ServerOptions options = new ServerOptions();
        options.port = 0;
        options.idleTimeoutMillis = 400;
        start(options);
        ChatConnection alice = login("alice");
        assertEquals("idle", until(alice, Type.KICK).text(0));
        assertThrows(IOException.class, alice::receive);
        assertTrue(server.hub().online() <= 1);
    }

    @Test
    void pingKeepsLinkAlive() throws Exception {
        ServerOptions options = new ServerOptions();
        options.port = 0;
        options.idleTimeoutMillis = 600;
        start(options);
        ChatConnection alice = login("alice");
        for (int i = 0; i < 8; i++) {
            Thread.sleep(200);
            alice.send(Packet.of(Type.PING));
            assertEquals(Type.PONG, until(alice, Type.PONG).type());
        }
    }

    @Test
    void stopSaysGoodbyeToClients() throws Exception {
        start();
        ChatConnection alice = login("alice");
        ChatConnection bob = login("bob");
        server.stop();
        assertEquals("shutdown", until(alice, Type.KICK).text(0));
        assertEquals("shutdown", until(bob, Type.KICK).text(0));
        assertThrows(EOFException.class, alice::receive);
        server = null;
    }

}
