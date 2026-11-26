package dev.sourcetravel.storage;

import java.util.UUID;

final class Sql {
    private Sql() {}

    static UUID uuid(String raw) {
        return raw == null ? null : UUID.fromString(raw);
    }

    static String str(Object value) {
        return value == null ? null : value.toString();
    }
}
