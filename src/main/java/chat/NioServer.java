package chat;

import chat.crypto.Identity;
import chat.crypto.SecureSession;
import chat.crypto.ServerHandshake;
import chat.proto.FrameCodec;
import chat.proto.Packet;
import chat.proto.ProtocolException;
import chat.proto.Type;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.StandardSocketOptions;
import java.nio.ByteBuffer;
import java.nio.channels.SelectionKey;
import java.nio.channels.Selector;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

public final class NioServer {
    private static final System.Logger LOG = System.getLogger("chat.server");

    private final ServerOptions options;
    private final ServerHandshake handshake;
    private final Clock clock;
    private final Hub hub;
    private final Set<Link> links = new HashSet<>();
    private final List<Link> doomed = new ArrayList<>();
    private final ByteBuffer readBuffer = ByteBuffer.allocate(16 * 1024);
    private Selector selector;
    private ServerSocketChannel server;
    private Thread thread;
    private volatile boolean stopping;
    private long lastSweep;
    private long shutdownDeadline;

    public NioServer(ServerOptions options, Identity identity, Clock clock) {
        this.options = options;
        this.handshake = new ServerHandshake(identity);
        this.clock = clock;
        this.hub = new Hub(clock, options.resumeWindowMillis);
    }

    public Hub hub() {
        return hub;
    }

    public int start() throws IOException {
        selector = Selector.open();
        server = ServerSocketChannel.open();
        server.setOption(StandardSocketOptions.SO_REUSEADDR, true);
        server.configureBlocking(false);
        server.bind(new InetSocketAddress(options.port));
        server.register(selector, SelectionKey.OP_ACCEPT);
        thread = new Thread(this::loop, "chat-io");
        thread.start();
        int port = ((InetSocketAddress) server.getLocalAddress()).getPort();
        LOG.log(System.Logger.Level.INFO, "listening on port {0}", String.valueOf(port));
        return port;
    }

    public void stop() throws InterruptedException {
        stopping = true;
        selector.wakeup();
        thread.join(15_000);
    }

    private void loop() {
        try {
            while (true) {
                selector.select(100);
                if (stopping) {
                    if (shutdownStep()) {
                        break;
                    }
                }
                Iterator<SelectionKey> it = selector.selectedKeys().iterator();
                while (it.hasNext()) {
                    SelectionKey key = it.next();
                    it.remove();
                    handleKey(key);
                    flushDoomed();
                }
                hub.tick();
                sweep();
                flushDoomed();
            }
        } catch (IOException | RuntimeException e) {
            LOG.log(System.Logger.Level.ERROR, "io loop failed", e);
        } finally {
            for (Link link : new ArrayList<>(links)) {
                drop(link, "server stopped");
            }
            try {
                server.close();
                selector.close();
            } catch (IOException e) {
                LOG.log(System.Logger.Level.DEBUG, "close failed", e);
            }
        }
    }

    private void handleKey(SelectionKey key) {
        Link link = (Link) key.attachment();
        try {
            if (!key.isValid()) {
                return;
            }
            if (key.isAcceptable()) {
                accept();
                return;
            }
            if (key.isReadable()) {
                read(link);
            }
            if (key.isValid() && key.isWritable()) {
                write(link);
            }
        } catch (IOException | RuntimeException e) {
            LOG.log(System.Logger.Level.DEBUG, "link failed", e);
            if (link != null) {
                drop(link, String.valueOf(e.getMessage()));
            }
        }
    }

    private void accept() throws IOException {
        SocketChannel channel = server.accept();
        if (channel == null) {
            return;
        }
        channel.configureBlocking(false);
        channel.setOption(StandardSocketOptions.TCP_NODELAY, true);
        Link link = new Link(channel);
        link.key = channel.register(selector, SelectionKey.OP_READ, link);
        links.add(link);
        hub.stats().accepted.increment();
    }

    private void read(Link link) throws IOException {
        readBuffer.clear();
        int n = link.channel.read(readBuffer);
        if (n < 0) {
            drop(link, "closed by peer");
            return;
        }
        if (n == 0) {
            return;
        }
        hub.stats().bytesIn.add(n);
        link.lastRead = clock.millis();
        try {
            for (byte[] frame : link.decoder.feed(readBuffer.array(), 0, n)) {
                if (link.dead || link.closing) {
                    break;
                }
                process(link, frame);
            }
        } catch (ProtocolException e) {
            LOG.log(System.Logger.Level.DEBUG, "protocol error: {0}", e.getMessage());
            drop(link, e.getMessage());
        }
    }

    private void process(Link link, byte[] frame) throws ProtocolException {
        if (link.session == null) {
            ServerHandshake.Result result = handshake.accept(Packet.decode(frame));
            link.enqueue(FrameCodec.frame(result.reply.encode()));
            link.session = new SecureSession(result.keys);
            link.conn = hub.open(link);
            return;
        }
        hub.handle(link.conn, Packet.decode(link.session.open(frame)));
    }

    private void write(Link link) throws IOException {
        java.nio.ByteBuffer buffer;
        while ((buffer = link.queue.peek()) != null) {
            int n = link.channel.write(buffer);
            hub.stats().bytesOut.add(n);
            if (buffer.hasRemaining()) {
                return;
            }
            link.queue.done();
        }
        if (link.closing) {
            drop(link, "closed");
        } else {
            link.key.interestOps(SelectionKey.OP_READ);
        }
    }

    private void drop(Link link, String reason) {
        if (link.dead) {
            return;
        }
        link.dead = true;
        links.remove(link);
        link.key.cancel();
        try {
            link.channel.close();
        } catch (IOException e) {
            LOG.log(System.Logger.Level.DEBUG, "close failed", e);
        }
        if (link.conn != null) {
            hub.disconnected(link.conn);
        }
        LOG.log(System.Logger.Level.DEBUG, "dropped link: {0}", reason);
    }

    private void flushDoomed() {
        while (!doomed.isEmpty()) {
            Link link = doomed.remove(doomed.size() - 1);
            drop(link, link.failure);
        }
    }

    private void sweep() {
        long now = clock.millis();
        if (now - lastSweep < 100) {
            return;
        }
        lastSweep = now;
        for (Link link : new ArrayList<>(links)) {
            if (link.dead || link.closing) {
                continue;
            }
            if (link.session == null) {
                if (now - link.createdAt > options.handshakeTimeoutMillis) {
                    link.fail("handshake timeout");
                }
            } else if (now - link.lastRead > options.idleTimeoutMillis) {
                link.send(Packet.of(Type.KICK, "idle"));
                link.close("idle");
            }
        }
    }

    private boolean shutdownStep() {
        long now = clock.millis();
        if (shutdownDeadline == 0) {
            shutdownDeadline = now + options.shutdownGraceMillis;
            try {
                server.close();
            } catch (IOException e) {
                LOG.log(System.Logger.Level.DEBUG, "close failed", e);
            }
            for (Link link : new ArrayList<>(links)) {
                if (link.session == null) {
                    link.fail("server stopping");
                } else {
                    link.send(Packet.of(Type.KICK, "shutdown"));
                    link.close("shutdown");
                }
            }
            flushDoomed();
        }
        return links.isEmpty() || now >= shutdownDeadline;
    }

    private final class Link implements Hub.Peer {
        final SocketChannel channel;
        final FrameCodec.Decoder decoder = new FrameCodec.Decoder();
        final WriteQueue queue = new WriteQueue(options.maxPendingBytes);
        final long createdAt;
        long lastRead;
        SelectionKey key;
        SecureSession session;
        Hub.Conn conn;
        boolean closing;
        boolean dead;
        String failure;

        Link(SocketChannel channel) {
            this.channel = channel;
            this.createdAt = clock.millis();
            this.lastRead = createdAt;
        }

        @Override
        public void send(Packet packet) {
            if (dead || closing || failure != null || session == null) {
                return;
            }
            try {
                enqueue(FrameCodec.frame(session.seal(packet.encode())));
            } catch (ProtocolException e) {
                fail(e.getMessage());
            }
        }

        @Override
        public void close(String reason) {
            if (dead || closing || failure != null) {
                return;
            }
            closing = true;
            if (queue.isEmpty()) {
                fail(reason);
            } else {
                key.interestOps(SelectionKey.OP_WRITE);
            }
        }

        void enqueue(byte[] frame) {
            if (dead || failure != null) {
                return;
            }
            if (!queue.offer(frame)) {
                fail("slow consumer");
                return;
            }
            key.interestOps(key.interestOps() | SelectionKey.OP_WRITE);
        }

        void fail(String reason) {
            if (failure == null && !dead) {
                failure = reason;
                doomed.add(this);
            }
        }
    }
}
