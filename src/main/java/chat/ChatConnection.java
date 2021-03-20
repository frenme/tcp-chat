package chat;

import chat.crypto.ClientHandshake;
import chat.crypto.SecureSession;
import chat.proto.FrameCodec;
import chat.proto.Packet;
import chat.proto.ProtocolException;

import java.io.Closeable;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;

public final class ChatConnection implements Closeable {
    public interface HostCheck {
        void verify(byte[] serverKey) throws IOException;
    }

    private final Socket socket;
    private final DataInputStream in;
    private final OutputStream out;
    private final SecureSession session;

    private ChatConnection(Socket socket, DataInputStream in, OutputStream out, SecureSession session) {
        this.socket = socket;
        this.in = in;
        this.out = out;
        this.session = session;
    }

    public static ChatConnection connect(String host, int port, int timeoutMillis, HostCheck check)
            throws IOException {
        Socket socket = new Socket();
        try {
            socket.connect(new InetSocketAddress(host, port), 5_000);
            socket.setTcpNoDelay(true);
            socket.setSoTimeout(timeoutMillis);
            DataInputStream in = new DataInputStream(socket.getInputStream());
            OutputStream out = socket.getOutputStream();
            ClientHandshake handshake = new ClientHandshake();
            out.write(FrameCodec.frame(handshake.hello().encode()));
            out.flush();
            SecureSession session = new SecureSession(handshake.finish(Packet.decode(readFrame(in))));
            check.verify(handshake.serverStatic());
            return new ChatConnection(socket, in, out, session);
        } catch (IOException | RuntimeException e) {
            socket.close();
            throw e;
        }
    }

    private static byte[] readFrame(DataInputStream in) throws IOException {
        int size = in.readInt();
        if (size <= 0 || size > FrameCodec.MAX_BODY) {
            throw new ProtocolException("bad frame size");
        }
        byte[] body = new byte[size];
        in.readFully(body);
        return body;
    }

    public void send(Packet packet) throws IOException {
        synchronized (out) {
            out.write(FrameCodec.frame(session.seal(packet.encode())));
            out.flush();
        }
    }

    public Packet receive() throws IOException {
        return Packet.decode(session.open(readFrame(in)));
    }

    @Override
    public void close() {
        try {
            socket.close();
        } catch (IOException e) {
            return;
        }
    }
}
