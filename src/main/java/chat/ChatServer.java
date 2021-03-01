package chat;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;

public final class ChatServer {
    private final int port;

    public ChatServer(int port) {
        this.port = port;
    }

    public static void main(String[] args) throws IOException {
        int port = 5000;
        if (args.length > 0) {
            port = Integer.parseInt(args[0]);
        }
        ChatServer server = new ChatServer(port);
        ServerSocket listening = server.listen();
        System.out.println("listening " + listening.getLocalPort());
        server.acceptLoop(listening);
    }

    ServerSocket listen() throws IOException {
        return new ServerSocket(port);
    }

    void acceptLoop(ServerSocket listening) throws IOException {
        while (true) {
            Socket socket = listening.accept();
            new ClientHandler(socket).start();
        }
    }
}
