package chat;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class ChatServer {
    private final int port;
    private final List<ClientHandler> clients = new ArrayList<ClientHandler>();
    private final Set<String> names = new HashSet<String>();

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
            new ClientHandler(this, socket).start();
        }
    }

    synchronized boolean tryAdd(ClientHandler handler, String name) {
        String key = name.toLowerCase();
        if (names.contains(key)) {
            return false;
        }
        names.add(key);
        clients.add(handler);
        return true;
    }

    void announceMessage(ClientHandler handler, String text) {
        sendAll("MSG " + handler.name() + " " + text);
    }

    void announceJoin(ClientHandler handler) {
        sendAll("JOIN " + handler.name());
    }

    void drop(ClientHandler handler) {
        boolean removed;
        String name = handler.name();
        synchronized (this) {
            removed = clients.remove(handler);
            if (removed && name != null) {
                names.remove(name.toLowerCase());
            }
        }
        handler.closeQuietly();
        if (removed && name != null) {
            sendAll("LEAVE " + name);
        }
    }

    private void sendAll(String line) {
        List<ClientHandler> copy;
        synchronized (this) {
            copy = new ArrayList<ClientHandler>(clients);
        }
        for (int i = 0; i < copy.size(); i++) {
            copy.get(i).send(line);
        }
    }
}
