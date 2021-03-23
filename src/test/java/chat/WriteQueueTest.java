package chat;

import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WriteQueueTest {
    @Test
    void keepsOrder() {
        WriteQueue queue = new WriteQueue(100);
        assertTrue(queue.offer(new byte[] {1}));
        assertTrue(queue.offer(new byte[] {2, 2}));
        ByteBuffer first = queue.peek();
        assertSame(first, queue.peek());
        assertEquals(1, first.get(0));
        queue.done();
        assertEquals(2, queue.peek().get(0));
        queue.done();
        assertTrue(queue.isEmpty());
    }

    @Test
    void refusesWhenFull() {
        WriteQueue queue = new WriteQueue(10);
        assertTrue(queue.offer(new byte[6]));
        assertFalse(queue.offer(new byte[5]));
        assertEquals(6, queue.pending());
        assertTrue(queue.offer(new byte[4]));
    }

    @Test
    void freesSpaceWhenWritten() {
        WriteQueue queue = new WriteQueue(10);
        queue.offer(new byte[8]);
        assertFalse(queue.offer(new byte[8]));
        queue.done();
        assertEquals(0, queue.pending());
        assertTrue(queue.offer(new byte[8]));
    }
}
