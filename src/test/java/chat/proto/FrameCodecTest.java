package chat.proto;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class FrameCodecTest {
    @Test
    void roundTrip() throws Exception {
        byte[] wire = FrameCodec.frame(new byte[] {1, 2, 3});
        assertEquals(7, wire.length);
        List<byte[]> frames = new FrameCodec.Decoder().feed(wire, 0, wire.length);
        assertEquals(1, frames.size());
        assertArrayEquals(new byte[] {1, 2, 3}, frames.get(0));
    }

    @Test
    void byteByByte() throws Exception {
        byte[] wire = FrameCodec.frame("hello".getBytes());
        FrameCodec.Decoder decoder = new FrameCodec.Decoder();
        List<byte[]> all = new ArrayList<>();
        for (byte b : wire) {
            all.addAll(decoder.feed(new byte[] {b}, 0, 1));
        }
        assertEquals(1, all.size());
        assertArrayEquals("hello".getBytes(), all.get(0));
    }

    @Test
    void severalFramesInOneChunk() throws Exception {
        byte[] a = FrameCodec.frame(new byte[] {1});
        byte[] b = FrameCodec.frame(new byte[] {2, 2});
        byte[] both = new byte[a.length + b.length + 2];
        System.arraycopy(a, 0, both, 0, a.length);
        System.arraycopy(b, 0, both, a.length, b.length);
        both[both.length - 2] = 0;
        both[both.length - 1] = 0;
        FrameCodec.Decoder decoder = new FrameCodec.Decoder();
        List<byte[]> frames = decoder.feed(both, 0, both.length);
        assertEquals(2, frames.size());
        byte[] rest = {0, 1, 9};
        List<byte[]> more = decoder.feed(rest, 0, rest.length);
        assertEquals(1, more.size());
        assertArrayEquals(new byte[] {9}, more.get(0));
    }

    @Test
    void rejectsBadSizes() {
        assertThrows(ProtocolException.class, () -> FrameCodec.frame(new byte[0]));
        assertThrows(ProtocolException.class, () -> FrameCodec.frame(new byte[FrameCodec.MAX_BODY + 1]));
        byte[] zero = {0, 0, 0, 0};
        assertThrows(ProtocolException.class, () -> new FrameCodec.Decoder().feed(zero, 0, 4));
        byte[] huge = {(byte) 0xff, (byte) 0xff, (byte) 0xff, (byte) 0xff};
        assertThrows(ProtocolException.class, () -> new FrameCodec.Decoder().feed(huge, 0, 4));
        byte[] big = {0, 1, 0, 1};
        assertThrows(ProtocolException.class, () -> new FrameCodec.Decoder().feed(big, 0, 4));
    }
}
