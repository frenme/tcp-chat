package chat.crypto;

public final class SessionKeys {
    final byte[] send;
    final byte[] recv;

    SessionKeys(byte[] send, byte[] recv) {
        this.send = send;
        this.recv = recv;
    }

    public byte[] sendKey() {
        return send.clone();
    }

    public byte[] recvKey() {
        return recv.clone();
    }
}
