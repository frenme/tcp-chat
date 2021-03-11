package chat.proto;

public enum Type {
    HELLO(1),
    HELLO_REPLY(2),
    LOGIN(10),
    WELCOME(11),
    ERROR(12),
    SAY(20),
    CHAT(21),
    WHISPER(22),
    PRIVATE(23),
    JOIN_ROOM(30),
    LEAVE_ROOM(31),
    LIST(32),
    ROSTER(33),
    ROOMS(34),
    NOTICE(40),
    PING(50),
    PONG(51),
    KICK(60),
    BYE(61),
    STATS(70);

    private final int code;

    Type(int code) {
        this.code = code;
    }

    public int code() {
        return code;
    }

    public static Type of(int code) throws ProtocolException {
        for (Type type : values()) {
            if (type.code == code) {
                return type;
            }
        }
        throw new ProtocolException("unknown type " + code);
    }
}
