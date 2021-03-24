package chat;

import chat.proto.Packet;
import chat.proto.Type;

final class Commands {
    enum Action {
        SEND, SWITCH, QUIT, HELP, NONE, ERROR
    }

    static final class Result {
        final Action action;
        final Packet packet;
        final String text;

        private Result(Action action, Packet packet, String text) {
            this.action = action;
            this.packet = packet;
            this.text = text;
        }
    }

    static final String HELP = "/join <room>  /leave [room]  /room <room>  /rooms  /who [room]  /w <name> <text>  "
            + "/stats  /quit";

    private Commands() {
    }

    static Result parse(String raw, String room) {
        String line = raw.trim();
        if (line.isEmpty()) {
            return new Result(Action.NONE, null, null);
        }
        if (!line.startsWith("/")) {
            return send(Packet.of(Type.SAY, room, line), null);
        }
        String[] parts = line.split("\\s+", 3);
        String command = parts[0].toLowerCase();
        switch (command) {
            case "/join":
                if (parts.length < 2) {
                    return error("usage: /join <room>");
                }
                return send(Packet.of(Type.JOIN_ROOM, parts[1]), parts[1].toLowerCase());
            case "/leave":
                return send(Packet.of(Type.LEAVE_ROOM, parts.length > 1 ? parts[1] : room), null);
            case "/room":
                if (parts.length < 2) {
                    return error("usage: /room <room>");
                }
                return new Result(Action.SWITCH, null, parts[1].toLowerCase());
            case "/rooms":
                return send(Packet.of(Type.LIST, "rooms"), null);
            case "/who":
                return send(Packet.of(Type.LIST, "who", parts.length > 1 ? parts[1] : room), null);
            case "/w":
                if (parts.length < 3) {
                    return error("usage: /w <name> <text>");
                }
                return send(Packet.of(Type.WHISPER, parts[1], parts[2]), null);
            case "/stats":
                return send(Packet.of(Type.STATS), null);
            case "/help":
                return new Result(Action.HELP, null, HELP);
            case "/quit":
                return new Result(Action.QUIT, null, null);
            default:
                return error("unknown command " + command + ", try /help");
        }
    }

    private static Result send(Packet packet, String room) {
        return new Result(Action.SEND, packet, room);
    }

    private static Result error(String text) {
        return new Result(Action.ERROR, null, text);
    }
}
