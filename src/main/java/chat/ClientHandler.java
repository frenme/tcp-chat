package chat;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.Socket;

final class ClientHandler extends Thread {
    private final ChatServer server;
    private final Socket socket;
    private BufferedWriter writer;
    private String name;

    ClientHandler(ChatServer server, Socket socket) {
        this.server = server;
        this.socket = socket;
    }

    String name() {
        return name;
    }

    public void run() {
        try {
            BufferedReader reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), "UTF-8"));
            writer = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), "UTF-8"));
            String first = reader.readLine();
            if (first == null || !first.startsWith("NAME ")) {
                send("ERR name");
                return;
            }
            String cleaned = Names.clean(first.substring(5));
            if (cleaned == null || cleaned.length() == 0 || !server.tryAdd(this, cleaned)) {
                send("ERR name");
                return;
            }
            name = cleaned;
            send("OK");
            server.announceJoin(this);
            String line;
            while ((line = reader.readLine()) != null) {
                if ("QUIT".equals(line)) {
                    break;
                }
                server.announceMessage(this, line);
            }
        } catch (IOException ex) {
            return;
        } finally {
            server.drop(this);
        }
    }

    void send(String line) {
        if (writer == null) {
            return;
        }
        try {
            writer.write(line);
            writer.write("\n");
            writer.flush();
        } catch (IOException ex) {
            return;
        }
    }

    void closeQuietly() {
        try {
            socket.close();
        } catch (IOException ex) {
            return;
        }
    }
}
