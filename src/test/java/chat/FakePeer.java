package chat;

import chat.proto.Packet;
import chat.proto.Type;

import java.util.ArrayList;
import java.util.List;

final class FakePeer implements Hub.Peer {
    final List<Packet> got = new ArrayList<>();
    String closed;

    @Override
    public void send(Packet packet) {
        got.add(packet);
    }

    @Override
    public void close(String reason) {
        closed = reason;
    }

    List<Packet> ofType(Type type) {
        List<Packet> out = new ArrayList<>();
        for (Packet p : got) {
            if (p.type() == type) {
                out.add(p);
            }
        }
        return out;
    }

    Packet last() {
        return got.get(got.size() - 1);
    }

    void clear() {
        got.clear();
    }
}
