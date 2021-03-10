package chat.proto;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class FrameCodec {
    public static final int MAX_BODY = 64 * 1024;

    private FrameCodec() {
    }

    public static byte[] frame(byte[] body) throws ProtocolException {
        if (body.length == 0 || body.length > MAX_BODY) {
            throw new ProtocolException("bad frame size");
        }
        byte[] out = new byte[4 + body.length];
        out[0] = (byte) (body.length >>> 24);
        out[1] = (byte) (body.length >>> 16);
        out[2] = (byte) (body.length >>> 8);
        out[3] = (byte) body.length;
        System.arraycopy(body, 0, out, 4, body.length);
        return out;
    }

    public static final class Decoder {
        private byte[] buf = new byte[1024];
        private int size;

        public List<byte[]> feed(byte[] data, int off, int len) throws ProtocolException {
            if (size + len > buf.length) {
                buf = Arrays.copyOf(buf, Math.max(buf.length * 2, size + len));
            }
            System.arraycopy(data, off, buf, size, len);
            size += len;
            List<byte[]> out = new ArrayList<>();
            while (size >= 4) {
                int n = ((buf[0] & 0xff) << 24) | ((buf[1] & 0xff) << 16) | ((buf[2] & 0xff) << 8) | (buf[3] & 0xff);
                if (n <= 0 || n > MAX_BODY) {
                    throw new ProtocolException("bad frame size");
                }
                if (size < 4 + n) {
                    break;
                }
                out.add(Arrays.copyOfRange(buf, 4, 4 + n));
                System.arraycopy(buf, 4 + n, buf, 0, size - 4 - n);
                size -= 4 + n;
            }
            return out;
        }
    }
}
