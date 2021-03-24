package chat;

import chat.proto.Packet;
import chat.proto.ProtocolException;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

final class Render {
    private final DateTimeFormatter format;

    Render(ZoneId zone) {
        this.format = DateTimeFormatter.ofPattern("HH:mm:ss").withZone(zone);
    }

    String line(Packet packet) throws ProtocolException {
        switch (packet.type()) {
            case WELCOME:
                return "connected as " + packet.text(0) + " (" + packet.text(3) + ")";
            case CHAT:
                return "[" + time(packet.number(4)) + "] #" + packet.text(1) + " " + packet.text(2) + ": "
                        + packet.text(3);
            case PRIVATE:
                return "[" + time(packet.number(3)) + "] (private) " + packet.text(0) + " -> " + packet.text(1)
                        + ": " + packet.text(2);
            case NOTICE:
                return packet.text(0).equals("*") ? "* " + packet.text(1) : "* #" + packet.text(0) + " "
                        + packet.text(1);
            case ROSTER:
                return "#" + packet.text(0) + " members: " + join(packet, 1);
            case ROOMS:
                return "rooms: " + join(packet, 0);
            case ERROR:
                return "error " + packet.text(0) + ": " + packet.text(1);
            case KICK:
                return "kicked: " + packet.text(0);
            default:
                return null;
        }
    }

    private String time(long millis) {
        return format.format(Instant.ofEpochMilli(millis));
    }

    private static String join(Packet packet, int from) throws ProtocolException {
        StringBuilder sb = new StringBuilder();
        for (int i = from; i < packet.size(); i++) {
            if (i > from) {
                sb.append(", ");
            }
            sb.append(packet.text(i));
        }
        return sb.toString();
    }
}
