package chat;

import chat.crypto.Keys;
import chat.proto.Packet;
import chat.proto.Type;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.ZoneId;
import java.util.Random;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

public final class ChatClient {
    public static final class Options {
        public String host;
        public int port;
        public String name;
        public Path home;
        public long readTimeoutMillis = 45_000L;
        public long pingMillis = 20_000L;
        public Backoff backoff = new Backoff(500, 15_000, new Random());
    }

    static final class Fatal extends IOException {
        Fatal(String message) {
            super(message);
        }
    }

    private final Options options;
    private final Consumer<String> out;
    private final KnownHosts hosts;
    private final Render render = new Render(ZoneId.systemDefault());
    private volatile ChatConnection current;
    private volatile boolean quitting;
    private volatile String token = "";
    private volatile long lastSeq;
    private volatile String room = Hub.LOBBY;
    private volatile int exit;
    private Thread runner;

    public ChatClient(Options options, Consumer<String> out) {
        this.options = options;
        this.out = out;
        this.hosts = new KnownHosts(options.home.resolve("known_hosts"));
    }

    public static void main(String[] args) throws IOException {
        if (args.length != 3) {
            System.out.println("usage: java -cp chat.jar chat.ChatClient <host> <port> <name>");
            System.exit(2);
            return;
        }
        Options options = new Options();
        options.host = args[0];
        options.port = Integer.parseInt(args[1]);
        options.name = args[2];
        options.home = Path.of(System.getProperty("user.home"), ".tcp-chat");
        ChatClient client = new ChatClient(options, System.out::println);
        BufferedReader keyboard = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        System.exit(client.run(keyboard));
    }

    public int run(BufferedReader input) {
        runner = Thread.currentThread();
        Thread reader = new Thread(() -> readInput(input), "chat-input");
        reader.setDaemon(true);
        reader.start();
        ScheduledExecutorService pinger = Executors.newSingleThreadScheduledExecutor(task -> {
            Thread thread = new Thread(task, "chat-ping");
            thread.setDaemon(true);
            return thread;
        });
        pinger.scheduleAtFixedRate(this::ping, options.pingMillis, options.pingMillis, TimeUnit.MILLISECONDS);
        networkLoop();
        pinger.shutdownNow();
        return exit;
    }

    private void ping() {
        ChatConnection connection = current;
        if (connection == null) {
            return;
        }
        try {
            connection.send(Packet.of(Type.PING));
        } catch (IOException e) {
            connection.close();
        }
    }

    void breakLink() {
        ChatConnection connection = current;
        if (connection != null) {
            connection.close();
        }
    }

    private void readInput(BufferedReader input) {
        try {
            String line;
            while (!quitting && (line = input.readLine()) != null) {
                handleLine(line);
            }
        } catch (IOException e) {
            out.accept("input closed");
        }
        quit();
    }

    private void handleLine(String line) {
        Commands.Result result = Commands.parse(line, room);
        switch (result.action) {
            case SEND:
                transmit(result.packet);
                if (result.packet.type() == Type.JOIN_ROOM && result.text != null) {
                    room = result.text;
                }
                if (result.packet.type() == Type.LEAVE_ROOM) {
                    leftRoom(result.packet);
                }
                break;
            case SWITCH:
                room = result.text;
                out.accept("talking in #" + room);
                break;
            case HELP:
            case ERROR:
                out.accept(result.text);
                break;
            case QUIT:
                quit();
                break;
            default:
                break;
        }
    }

    private void leftRoom(Packet packet) {
        try {
            if (packet.text(0).equalsIgnoreCase(room)) {
                room = Hub.LOBBY;
            }
        } catch (IOException e) {
            return;
        }
    }

    private ChatConnection awaitConnection() {
        for (int i = 0; i < 50 && !quitting; i++) {
            ChatConnection connection = current;
            if (connection != null) {
                return connection;
            }
            try {
                Thread.sleep(100);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return null;
            }
        }
        return current;
    }

    private void transmit(Packet packet) {
        ChatConnection connection = awaitConnection();
        if (connection == null) {
            out.accept("not connected");
            return;
        }
        try {
            connection.send(packet);
        } catch (IOException e) {
            connection.close();
        }
    }

    private void quit() {
        if (quitting) {
            return;
        }
        quitting = true;
        ChatConnection connection = current;
        if (connection != null) {
            try {
                connection.send(Packet.of(Type.BYE));
            } catch (IOException e) {
                out.accept("could not say bye");
            }
            connection.close();
        }
        if (runner != null) {
            runner.interrupt();
        }
    }

    private void networkLoop() {
        while (!quitting) {
            try {
                ChatConnection connection = connect();
                if (connection != null) {
                    options.backoff.reset();
                    current = connection;
                    readLoop(connection);
                }
            } catch (Fatal e) {
                out.accept("error: " + e.getMessage());
                exit = 1;
                quitting = true;
            } catch (IOException e) {
                if (!quitting) {
                    out.accept("disconnected: " + e.getMessage());
                }
            } finally {
                current = null;
            }
            if (quitting) {
                break;
            }
            long delay = options.backoff.next();
            out.accept("reconnecting in " + delay + " ms");
            try {
                Thread.sleep(delay);
            } catch (InterruptedException e) {
                break;
            }
        }
    }

    private ChatConnection connect() throws IOException {
        ChatConnection connection = ChatConnection.connect(options.host, options.port,
                (int) options.readTimeoutMillis, this::verifyHost);
        connection.send(Packet.of(Type.LOGIN, options.name, token, String.valueOf(lastSeq)));
        Packet first = connection.receive();
        if (first.type() == Type.ERROR) {
            connection.close();
            if (first.text(0).equals("401") && !token.isEmpty()) {
                token = "";
                out.accept("session expired, logging in again");
                return null;
            }
            throw new Fatal(first.text(1));
        }
        handle(first);
        return connection;
    }

    private void verifyHost(byte[] key) throws IOException {
        KnownHosts.Status status = hosts.check(options.host, options.port, key);
        if (status == KnownHosts.Status.NEW) {
            out.accept("new server key " + Keys.fingerprint(key) + " saved");
        } else if (status == KnownHosts.Status.CHANGED) {
            throw new Fatal("server key changed, expected "
                    + hosts.expected(options.host, options.port) + " got " + Keys.fingerprint(key));
        }
    }

    private void readLoop(ChatConnection connection) throws IOException {
        while (!quitting) {
            handle(connection.receive());
        }
    }

    private void handle(Packet packet) throws IOException {
        if (packet.type() == Type.WELCOME) {
            token = packet.text(1);
        } else if (packet.type() == Type.CHAT) {
            lastSeq = Math.max(lastSeq, packet.number(0));
        }
        String line = render.line(packet);
        if (line != null) {
            out.accept(line);
        }
    }
}
