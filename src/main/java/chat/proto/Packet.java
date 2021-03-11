package chat.proto;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class Packet {
    private static final int MAX_FIELDS = 64;

    private final Type type;
    private final List<byte[]> fields;

    private Packet(Type type, List<byte[]> fields) {
        this.type = type;
        this.fields = fields;
    }

    public static Packet of(Type type, String... values) {
        List<byte[]> list = new ArrayList<>();
        for (String value : values) {
            list.add(value.getBytes(StandardCharsets.UTF_8));
        }
        return new Packet(type, list);
    }

    public static Packet raw(Type type, byte[]... values) {
        return new Packet(type, new ArrayList<>(Arrays.asList(values)));
    }

    public Type type() {
        return type;
    }

    public int size() {
        return fields.size();
    }

    public byte[] bytes(int index) throws ProtocolException {
        if (index < 0 || index >= fields.size()) {
            throw new ProtocolException("missing field " + index);
        }
        return fields.get(index);
    }

    public String text(int index) throws ProtocolException {
        return new String(bytes(index), StandardCharsets.UTF_8);
    }

    public long number(int index) throws ProtocolException {
        try {
            return Long.parseLong(text(index));
        } catch (NumberFormatException e) {
            throw new ProtocolException("bad number in field " + index);
        }
    }

    public byte[] encode() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(type.code());
        for (byte[] field : fields) {
            int len = field.length;
            while (len >= 0x80) {
                out.write((len & 0x7f) | 0x80);
                len >>>= 7;
            }
            out.write(len);
            out.write(field, 0, field.length);
        }
        return out.toByteArray();
    }

    public static Packet decode(byte[] body) throws ProtocolException {
        if (body.length == 0) {
            throw new ProtocolException("empty packet");
        }
        Type type = Type.of(body[0] & 0xff);
        List<byte[]> fields = new ArrayList<>();
        int pos = 1;
        while (pos < body.length) {
            int len = 0;
            int shift = 0;
            int b;
            do {
                if (pos >= body.length || shift > 28) {
                    throw new ProtocolException("bad length");
                }
                b = body[pos++] & 0xff;
                len |= (b & 0x7f) << shift;
                shift += 7;
            } while ((b & 0x80) != 0);
            if (len < 0 || len > body.length - pos) {
                throw new ProtocolException("field overflow");
            }
            fields.add(Arrays.copyOfRange(body, pos, pos + len));
            pos += len;
            if (fields.size() > MAX_FIELDS) {
                throw new ProtocolException("too many fields");
            }
        }
        return new Packet(type, fields);
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof Packet)) {
            return false;
        }
        Packet that = (Packet) other;
        if (type != that.type || fields.size() != that.fields.size()) {
            return false;
        }
        for (int i = 0; i < fields.size(); i++) {
            if (!Arrays.equals(fields.get(i), that.fields.get(i))) {
                return false;
            }
        }
        return true;
    }

    @Override
    public int hashCode() {
        int h = type.hashCode();
        for (byte[] field : fields) {
            h = 31 * h + Arrays.hashCode(field);
        }
        return h;
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder(type.name());
        for (byte[] field : fields) {
            sb.append(' ').append(new String(field, StandardCharsets.UTF_8));
        }
        return sb.toString();
    }
}
