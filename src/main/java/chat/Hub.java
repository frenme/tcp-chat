package chat;

import chat.proto.Packet;
import chat.proto.ProtocolException;
import chat.proto.Type;
import chat.crypto.Hex;

import java.security.SecureRandom;
import java.time.Clock;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

public final class Hub {
    public static final String LOBBY = "lobby";
    private static final int MAX_TEXT = 500;
    private static final int MAX_ROOMS = 10;
    private static final int HISTORY_LIMIT = 200;
    private static final int REPLAY_ON_JOIN = 20;
    private static final int FLOOD_BURST = 5;
    private static final double FLOOD_RATE = 2.0;
    private static final int MAX_VIOLATIONS = 10;

    public interface Peer {
        void send(Packet packet);

        void close(String reason);
    }

    public static final class Conn {
        private final Peer peer;
        private Member member;

        private Conn(Peer peer) {
            this.peer = peer;
        }
    }

    private static final class Member {
        final String name;
        final String key;
        final Set<String> rooms = new TreeSet<>();
        Conn conn;
        String token = "";
        long detachedAt;
        TokenBucket bucket;
        int violations;

        Member(String name) {
            this.name = name;
            this.key = name.toLowerCase();
        }
    }

    private static final class Entry {
        final long seq;
        final String room;
        final String from;
        final String text;
        final long ts;

        Entry(long seq, String room, String from, String text, long ts) {
            this.seq = seq;
            this.room = room;
            this.from = from;
            this.text = text;
            this.ts = ts;
        }
    }

    private static final class Room {
        final String name;
        final Set<String> members = new TreeSet<>();
        final ArrayDeque<Entry> history = new ArrayDeque<>();

        Room(String name) {
            this.name = name;
        }
    }

    private final Clock clock;
    private final Map<String, Member> byName = new HashMap<>();
    private final Map<String, Room> rooms = new TreeMap<>();
    private long seq;
    private final Map<String, Member> byToken = new HashMap<>();
    private final SecureRandom random = new SecureRandom();
    private final long resumeWindowMillis;
    private final Stats stats;


    public Hub(Clock clock) {
        this(clock, 60_000L);
    }

    public Hub(Clock clock, long resumeWindowMillis) {
        this.clock = clock;
        this.resumeWindowMillis = resumeWindowMillis;
        this.stats = new Stats(clock);
    }

    public Conn open(Peer peer) {
        return new Conn(peer);
    }

    public Stats stats() {
        return stats;
    }

    public int online() {
        return byName.size();
    }

    public void handle(Conn conn, Packet packet) {
        try {
            if (conn.member == null) {
                login(conn, packet);
            } else {
                dispatch(conn, conn.member, packet);
            }
        } catch (ProtocolException e) {
            error(conn.peer, "400", "bad request");
        }
    }

    public void disconnected(Conn conn) {
        Member member = conn.member;
        if (member == null) {
            return;
        }
        conn.member = null;
        member.conn = null;
        member.detachedAt = clock.millis();
        for (String roomName : member.rooms) {
            Room room = rooms.get(roomName);
            if (room != null) {
                notice(room, member.name + " lost connection", member);
            }
        }
    }

    public void tick() {
        long now = clock.millis();
        for (Member member : new ArrayList<>(byName.values())) {
            if (member.conn == null && now - member.detachedAt > resumeWindowMillis) {
                leave(member);
            }
        }
    }

    public void announce(String roomName, String text) {
        Room room = rooms.get(roomName);
        if (room != null) {
            notice(room, text, null);
        }
    }

    private void login(Conn conn, Packet packet) throws ProtocolException {
        if (packet.type() != Type.LOGIN) {
            error(conn.peer, "401", "login first");
            return;
        }
        String name = Names.clean(packet.text(0));
        if (name == null) {
            error(conn.peer, "400", "bad name");
            return;
        }
        String token = packet.size() > 1 ? packet.text(1) : "";
        if (!token.isEmpty()) {
            long lastSeq = packet.size() > 2 ? packet.number(2) : 0;
            resume(conn, name, token, lastSeq);
            return;
        }
        Member member = new Member(name);
        if (byName.containsKey(member.key)) {
            error(conn.peer, "409", "name taken");
            return;
        }
        member.conn = conn;
        conn.member = member;
        byName.put(member.key, member);
        member.bucket = new TokenBucket(clock, FLOOD_BURST, FLOOD_RATE);
        member.token = newToken();
        byToken.put(member.token, member);
        String token0 = "";
        token0 = member.token;
        conn.peer.send(Packet.of(Type.WELCOME, member.name, token0, String.valueOf(clock.millis()), "new"));
        join(member, LOBBY);
    }

    private String newToken() {
        byte[] raw = new byte[16];
        random.nextBytes(raw);
        return Hex.encode(raw);
    }

    private void resume(Conn conn, String name, String token, long lastSeq) {
        Member member = byToken.get(token);
        if (member == null || !member.name.equalsIgnoreCase(name)) {
            error(conn.peer, "401", "unknown session");
            return;
        }
        if (member.conn != null) {
            Conn old = member.conn;
            member.conn = null;
            old.member = null;
            old.peer.close("session taken over");
        }
        member.conn = conn;
        member.detachedAt = 0;
        conn.member = member;
        conn.peer.send(Packet.of(Type.WELCOME, member.name, member.token, String.valueOf(clock.millis()), "resumed"));
        replay(member, lastSeq);
        for (String roomName : member.rooms) {
            Room room = rooms.get(roomName);
            if (room != null) {
                notice(room, member.name + " is back", member);
            }
        }
    }

    private void replay(Member member, long lastSeq) {
        List<Entry> missed = new ArrayList<>();
        for (String roomName : member.rooms) {
            Room room = rooms.get(roomName);
            if (room == null) {
                continue;
            }
            for (Entry entry : room.history) {
                if (entry.seq > lastSeq) {
                    missed.add(entry);
                }
            }
        }
        missed.sort(Comparator.comparingLong(e -> e.seq));
        for (Entry entry : missed) {
            send(member, chatPacket(entry));
        }
    }

    private void dispatch(Conn conn, Member member, Packet packet) throws ProtocolException {
        switch (packet.type()) {
            case SAY:
                say(member, packet);
                break;
            case WHISPER:
                whisper(member, packet);
                break;
            case JOIN_ROOM:
                joinCommand(member, packet);
                break;
            case LEAVE_ROOM:
                leaveCommand(member, packet);
                break;
            case LIST:
                list(member, packet);
                break;
            case PING:
                send(member, Packet.of(Type.PONG));
                break;
            case STATS:
                send(member, Packet.of(Type.NOTICE, "*", stats.line(byName.size(), rooms.size())));
                break;
            case BYE:
                leave(member);
                conn.peer.close("bye");
                break;
            default:
                error(conn.peer, "400", "unexpected " + packet.type());
        }
    }

    private void say(Member member, Packet packet) throws ProtocolException {
        String roomName = cleanRoom(packet.text(0));
        String text = packet.text(1).trim();
        if (!allow(member)) {
            return;
        }
        if (text.isEmpty() || text.length() > MAX_TEXT) {
            error(member, "400", "bad text");
            return;
        }
        Room room = roomName == null ? null : rooms.get(roomName);
        if (room == null || !room.members.contains(member.key)) {
            error(member, "403", "not in room");
            return;
        }
        Entry entry = new Entry(++seq, room.name, member.name, text, clock.millis());
        room.history.addLast(entry);
        while (room.history.size() > HISTORY_LIMIT) {
            room.history.removeFirst();
        }
        stats.messages.increment();
        broadcast(room, chatPacket(entry), null);
    }

    private void whisper(Member member, Packet packet) throws ProtocolException {
        String to = packet.text(0).trim().toLowerCase();
        String text = packet.text(1).trim();
        if (!allow(member)) {
            return;
        }
        if (text.isEmpty() || text.length() > MAX_TEXT) {
            error(member, "400", "bad text");
            return;
        }
        Member target = byName.get(to);
        if (target == null || target.conn == null) {
            error(member, "404", "no such user");
            return;
        }
        Packet message = Packet.of(Type.PRIVATE, member.name, target.name, text, String.valueOf(clock.millis()));
        send(target, message);
        if (target != member) {
            send(member, message);
        }
    }

    private void joinCommand(Member member, Packet packet) throws ProtocolException {
        String roomName = cleanRoom(packet.text(0));
        if (roomName == null) {
            error(member, "400", "bad room");
            return;
        }
        if (!member.rooms.contains(roomName) && member.rooms.size() >= MAX_ROOMS) {
            error(member, "403", "too many rooms");
            return;
        }
        join(member, roomName);
    }

    private void leaveCommand(Member member, Packet packet) throws ProtocolException {
        String roomName = cleanRoom(packet.text(0));
        Room room = roomName == null ? null : rooms.get(roomName);
        if (room == null || !room.members.contains(member.key)) {
            error(member, "404", "not in room");
            return;
        }
        room.members.remove(member.key);
        member.rooms.remove(room.name);
        notice(room, member.name + " left", member);
        send(member, Packet.of(Type.NOTICE, room.name, "you left"));
        dropIfEmpty(room);
    }

    private void list(Member member, Packet packet) throws ProtocolException {
        String kind = packet.text(0);
        if (kind.equals("rooms")) {
            List<String> out = new ArrayList<>();
            for (Room room : rooms.values()) {
                out.add(room.name + ":" + room.members.size());
            }
            send(member, Packet.of(Type.ROOMS, out.toArray(new String[0])));
        } else if (kind.equals("who")) {
            String roomName = cleanRoom(packet.text(1));
            Room room = roomName == null ? null : rooms.get(roomName);
            if (room == null) {
                error(member, "404", "no such room");
                return;
            }
            send(member, roster(room));
        } else {
            error(member, "400", "bad list kind");
        }
    }

    private void join(Member member, String roomName) {
        Room room = rooms.computeIfAbsent(roomName, Room::new);
        if (!room.members.add(member.key)) {
            return;
        }
        member.rooms.add(roomName);
        notice(room, member.name + " joined", member);
        send(member, roster(room));
        int skip = Math.max(0, room.history.size() - REPLAY_ON_JOIN);
        int index = 0;
        for (Entry entry : room.history) {
            if (index++ >= skip) {
                send(member, chatPacket(entry));
            }
        }
    }

    private void leave(Member member) {
        for (String roomName : new ArrayList<>(member.rooms)) {
            Room room = rooms.get(roomName);
            if (room != null) {
                room.members.remove(member.key);
                notice(room, member.name + " left", member);
                dropIfEmpty(room);
            }
        }
        member.rooms.clear();
        byName.remove(member.key);
        byToken.remove(member.token);
        if (member.conn != null) {
            member.conn.member = null;
            member.conn = null;
        }
    }

    private void dropIfEmpty(Room room) {
        if (room.members.isEmpty() && !room.name.equals(LOBBY)) {
            rooms.remove(room.name);
        }
    }

    private boolean allow(Member member) {
        if (member.bucket.tryTake()) {
            member.violations = 0;
            return true;
        }
        member.violations++;
        if (member.violations >= MAX_VIOLATIONS) {
            Conn conn = member.conn;
            send(member, Packet.of(Type.KICK, "flood"));
            leave(member);
            if (conn != null) {
                conn.peer.close("flood");
            }
            return false;
        }
        error(member, "429", "slow down");
        return false;
    }

    private void broadcast(Room room, Packet packet, Member except) {
        for (String key : room.members) {
            Member member = byName.get(key);
            if (member != null && member != except) {
                send(member, packet);
            }
        }
    }

    private void notice(Room room, String text, Member except) {
        broadcast(room, Packet.of(Type.NOTICE, room.name, text), except);
    }

    private Packet roster(Room room) {
        List<String> names = new ArrayList<>();
        names.add(room.name);
        for (String key : room.members) {
            Member member = byName.get(key);
            if (member != null) {
                names.add(member.name);
            }
        }
        return Packet.of(Type.ROSTER, names.toArray(new String[0]));
    }

    private Packet chatPacket(Entry entry) {
        return Packet.of(Type.CHAT, String.valueOf(entry.seq), entry.room, entry.from, entry.text,
                String.valueOf(entry.ts));
    }

    private void send(Member member, Packet packet) {
        if (member.conn != null) {
            member.conn.peer.send(packet);
        }
    }

    private void error(Member member, String code, String text) {
        if (member.conn != null) {
            error(member.conn.peer, code, text);
        }
    }

    private void error(Peer peer, String code, String text) {
        peer.send(Packet.of(Type.ERROR, code, text));
    }

    private static String cleanRoom(String raw) {
        String room = raw.trim().toLowerCase();
        if (room.length() < 1 || room.length() > 24) {
            return null;
        }
        for (int i = 0; i < room.length(); i++) {
            char ch = room.charAt(i);
            boolean ok = (ch >= 'a' && ch <= 'z') || (ch >= '0' && ch <= '9') || ch == '-' || ch == '_';
            if (!ok) {
                return null;
            }
        }
        return room;
    }
}
