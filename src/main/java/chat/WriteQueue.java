package chat;

import java.nio.ByteBuffer;
import java.util.ArrayDeque;

final class WriteQueue {
    private final ArrayDeque<ByteBuffer> queue = new ArrayDeque<>();

    boolean offer(byte[] data) {
        queue.addLast(ByteBuffer.wrap(data));
        return true;
    }

    ByteBuffer peek() {
        return queue.peekFirst();
    }

    void done() {
        queue.pollFirst();
    }

    boolean isEmpty() {
        return queue.isEmpty();
    }
}
