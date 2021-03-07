package chat;

import org.junit.Test;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.ServerSocket;
import java.net.Socket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class ChatTest {
    @Test
    public void rejectsBlankName() {
        assertNull(Names.clean("   "));
        assertNull(Names.clean("bad name"));
        assertEquals("alice", Names.clean(" alice "));
    }

    @Test
    public void twoClientsTalk() throws Exception {
        ChatServer server = new ChatServer(0);
        ServerSocket listening = server.listen();
        Thread thread = new Thread(new Runnable() {
            public void run() {
                try {
                    server.acceptLoop(listening);
                } catch (Exception ex) {
                    return;
                }
            }
        });
        thread.setDaemon(true);
        thread.start();
        int port = listening.getLocalPort();
        Link alice = Link.open(port, "alice");
        assertEquals("OK", alice.read());
        assertEquals("JOIN alice", alice.read());
        Link bob = Link.open(port, "Bob");
        assertEquals("OK", bob.read());
        assertEquals("JOIN Bob", bob.read());
        assertEquals("JOIN Bob", alice.read());
        Link again = Link.open(port, "bob");
        assertEquals("ERR name", again.read());
        again.socket.close();
        bob.send("hi there");
        assertEquals("MSG Bob hi there", alice.read());
        assertEquals("MSG Bob hi there", bob.read());
        bob.send("QUIT");
        assertEquals("LEAVE Bob", alice.read());
        alice.send("QUIT");
        listening.close();
        alice.socket.close();
        bob.socket.close();
    }

    private static final class Link {
        private final Socket socket;
        private final BufferedReader input;
        private final BufferedWriter output;

        private Link(Socket socket) throws Exception {
            this.socket = socket;
            this.input = new BufferedReader(new InputStreamReader(socket.getInputStream(), "UTF-8"));
            this.output = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), "UTF-8"));
        }

        static Link open(int port, String name) throws Exception {
            Socket socket = new Socket("127.0.0.1", port);
            socket.setSoTimeout(3000);
            Link link = new Link(socket);
            link.send("NAME " + name);
            return link;
        }

        void send(String line) throws Exception {
            output.write(line);
            output.write("\n");
            output.flush();
        }

        String read() throws Exception {
            return input.readLine();
        }
    }
}
