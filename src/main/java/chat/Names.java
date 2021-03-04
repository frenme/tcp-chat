package chat;

final class Names {
    private Names() {
    }

    static String clean(String raw) {
        if (raw == null) {
            return null;
        }
        String name = raw.trim();
        if (name.length() < 1 || name.length() > 16) {
            return null;
        }
        for (int i = 0; i < name.length(); i++) {
            char ch = name.charAt(i);
            boolean letter = (ch >= 'a' && ch <= 'z') || (ch >= 'A' && ch <= 'Z');
            boolean digit = ch >= '0' && ch <= '9';
            if (!letter && !digit) {
                return null;
            }
        }
        return name;
    }
}
