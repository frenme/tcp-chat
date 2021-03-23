package chat;

import java.nio.ByteBuffer;
import java.util.ArrayDeque;

final class WriteQueue {
    private final ArrayDeque<ByteBuffer> queue = new ArrayDeque<>();
    private final int limit;
    private int pending;

    WriteQueue(int limit) {
        this.limit = limit;
    }

    boolean offer(byte[] data) {
        if (pending + data.length > limit) {
            return false;
        }
        pending += data.length;
        queue.addLast(ByteBuffer.wrap(data));
        return true;
    }

    ByteBuffer peek() {
        return queue.peekFirst();
    }

    void done() {
        ByteBuffer head = queue.pollFirst();
        if (head != null) {
            pending -= head.capacity();
        }
    }

    boolean isEmpty() {
        return queue.isEmpty();
    }

    int pending() {
        return pending;
    }
}
