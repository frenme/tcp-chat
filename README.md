A chat server and client in Java over plain TCP, with an encrypted channel. The client and the server do a key handshake. The server prints its key fingerprint and the client remembers it in ~/.tcp-chat/known_hosts.

    mvn package
    java -cp target/chat-1.0.jar chat.ChatServer 5000
    java -cp target/chat-1.0.jar chat.ChatClient localhost 5000 alice

Commands: /join, /leave, /room, /rooms, /who, /w, /stats, /help, /quit. docker compose up runs the server on 5000 and keeps its data in a volume.
