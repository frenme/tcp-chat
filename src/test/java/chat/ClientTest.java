package chat;

import chat.crypto.Identity;
import chat.proto.Packet;
import chat.proto.Type;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.PipedReader;
import java.io.PipedWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientTest {
    @TempDir
    Path home;

    private final Identity identity = Identity.generate();
    private final List<String> output = Collections.synchronizedList(new ArrayList<>());
    private final List<ChatConnection> open = new ArrayList<>();
    private NioServer server;
    private int port;
    private PipedWriter typed;
    private ChatClient client;
    private Thread thread;
    private final AtomicInteger exit = new AtomicInteger(-1);

    @BeforeEach
    void setUp() throws Exception {
        ServerOptions options = new ServerOptions();
        options.port = 0;
        options.idleTimeoutMillis = 800;
        server = new NioServer(options, identity, Clock.systemUTC());
        port = server.start();
    }

    @AfterEach
    void tearDown() throws Exception {
        for (ChatConnection connection : open) {
            connection.close();
        }
        if (typed != null) {
            typed.close();
        }
        if (thread != null) {
            thread.join(5_000);
        }
        server.stop();
    }

    private void startClient(String name) throws Exception {
        ChatClient.Options options = new ChatClient.Options();
        options.host = "127.0.0.1";
        options.port = port;
        options.name = name;
        options.home = home;
        options.readTimeoutMillis = 3_000;
        options.pingMillis = 200;
        options.backoff = new Backoff(20, 100, new Random(1));
        client = new ChatClient(options, output::add);
        typed = new PipedWriter();
        BufferedReader keyboard = new BufferedReader(new PipedReader(typed));
        thread = new Thread(() -> exit.set(client.run(keyboard)));
        thread.start();
    }

    private void type(String line) throws IOException {
        typed.write(line + "\n");
        typed.flush();
    }

    private void awaitOutput(String text) throws Exception {
        long end = System.currentTimeMillis() + 5_000;
        while (System.currentTimeMillis() < end) {
            synchronized (output) {
                for (String line : output) {
                    if (line.contains(text)) {
                        return;
                    }
                }
            }
            Thread.sleep(20);
        }
        throw new AssertionError("no output with '" + text + "' in " + output);
    }

    private ChatConnection login(String name) throws IOException {
        ChatConnection connection = ChatConnection.connect("127.0.0.1", port, 3_000, key -> { });
        open.add(connection);
        connection.send(Packet.of(Type.LOGIN, name));
        while (connection.receive().type() != Type.WELCOME) {
            continue;
        }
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

    private static Packet untilChat(ChatConnection connection, String text) throws IOException {
        for (int i = 0; i < 100; i++) {
            Packet packet = connection.receive();
            if (packet.type() == Type.CHAT && packet.text(3).equals(text)) {
                return packet;
            }
        }
        throw new AssertionError("no chat " + text);
    }

    @Test
    void connectsPrintsAndSends() throws Exception {
        startClient("alice");
        awaitOutput("connected as alice (new)");
        awaitOutput("new server key");
        ChatConnection bob = login("bob");
        awaitOutput("bob joined");
        bob.send(Packet.of(Type.SAY, "lobby", "hello alice"));
        awaitOutput("bob: hello alice");
        type("hi bob");
        untilChat(bob, "hi bob");
        type("/w bob secret");
        assertEquals("secret", until(bob, Type.PRIVATE).text(2));
        type("/rooms");
        awaitOutput("rooms: lobby:2");
        type("/nope");
        awaitOutput("unknown command /nope");
        type("/quit");
        thread.join(5_000);
        assertEquals(0, exit.get());
    }

    @Test
    void joinSwitchesRoom() throws Exception {
        startClient("alice");
        awaitOutput("connected as alice");
        ChatConnection bob = login("bob");
        bob.send(Packet.of(Type.JOIN_ROOM, "chess"));
        type("/join chess");
        awaitOutput("#chess members");
        type("e4");
        untilChat(bob, "e4");
        type("/leave");
        awaitOutput("you left");
        type("back in lobby");
        untilChat(bob, "back in lobby");
    }

    @Test
    void reconnectsAndGetsMissedMessages() throws Exception {
        startClient("alice");
        awaitOutput("connected as alice (new)");
        ChatConnection bob = login("bob");
        bob.send(Packet.of(Type.SAY, "lobby", "before"));
        awaitOutput("bob: before");
        client.breakLink();
        bob.send(Packet.of(Type.SAY, "lobby", "while away"));
        awaitOutput("connected as alice (resumed)");
        awaitOutput("bob: while away");
        long seen = output.stream().filter(line -> line.contains("bob: before")).count();
        assertEquals(1, seen);
        type("back");
        untilChat(bob, "back");
    }

    @Test
    void keepsTryingWhileServerIsDown() throws Exception {
        startClient("alice");
        awaitOutput("connected as alice");
        server.stop();
        awaitOutput("reconnecting in");
        awaitOutput("disconnected");
        server = new NioServer(optionsFor(port), identity, Clock.systemUTC());
        server.start();
        awaitOutput("session expired");
        awaitOutput("connected as alice (new)");
    }

    private static ServerOptions optionsFor(int port) {
        ServerOptions options = new ServerOptions();
        options.port = port;
        return options;
    }

    @Test
    void takenNameStopsTheClient() throws Exception {
        login("alice");
        startClient("alice");
        awaitOutput("error: name taken");
        thread.join(5_000);
        assertEquals(1, exit.get());
    }

    @Test
    void changedServerKeyStopsTheClient() throws Exception {
        Files.writeString(home.resolve("known_hosts"), "127.0.0.1:" + port + " " + "0".repeat(64) + "\n");
        startClient("alice");
        awaitOutput("error: server key changed");
        thread.join(5_000);
        assertEquals(1, exit.get());
        assertTrue(output.stream().noneMatch(line -> line.startsWith("connected")));
    }

    @Test
    void pingsKeepIdleLinkOpen() throws Exception {
        startClient("alice");
        awaitOutput("connected as alice");
        Thread.sleep(2_000);
        assertTrue(output.stream().noneMatch(line -> line.startsWith("disconnected")), output.toString());
    }

}
