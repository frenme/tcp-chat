package chat;

final class Names {
    private Names() {
    }

    static String clean(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.trim();
    }
}
