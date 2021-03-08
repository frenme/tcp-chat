package chat;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.Socket;

public final class ChatClient {
    private ChatClient() {
    }

    public static void main(String[] args) throws IOException {
        if (args.length != 3) {
            System.out.println("usage: java -cp target/chat-1.0.jar chat.ChatClient <host> <port> <name>");
            System.exit(2);
            return;
        }
        String host = args[0];
        int port = Integer.parseInt(args[1]);
        String name = args[2];
        Socket socket = new Socket(host, port);
        BufferedReader input = new BufferedReader(new InputStreamReader(socket.getInputStream(), "UTF-8"));
        final BufferedWriter output = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), "UTF-8"));
        output.write("NAME " + name);
        output.write("\n");
        output.flush();
        String reply = input.readLine();
        if (reply == null || !"OK".equals(reply)) {
            System.out.println(reply == null ? "error: no reply" : reply);
            return;
        }
        Thread printer = new Thread(new Runnable() {
            public void run() {
                try {
                    String line;
                    while ((line = input.readLine()) != null) {
                        System.out.println(line);
                    }
                } catch (IOException ex) {
                    return;
                }
            }
        });
        printer.setDaemon(true);
        printer.start();
        BufferedReader keyboard = new BufferedReader(new InputStreamReader(System.in, "UTF-8"));
        String typed;
        while ((typed = keyboard.readLine()) != null) {
            output.write(typed);
            output.write("\n");
            output.flush();
            if ("QUIT".equals(typed)) {
                break;
            }
        }
        socket.close();
    }
}
