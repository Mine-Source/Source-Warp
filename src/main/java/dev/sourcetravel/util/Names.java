package dev.sourcetravel.util;

import java.util.Locale;
import java.util.regex.Pattern;

/** Validación y normalización de nombres de warps y homes. */
public final class Names {
    private static final Pattern VALID = Pattern.compile("[a-z0-9_-]{1,32}");

    private Names() {}

    /** Devuelve el nombre en minúsculas sin espacios. Nunca devuelve null: null se convierte en "". */
    public static String normalize(String raw) {
        return raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
    }

    public static boolean isValid(String normalized) {
        return normalized != null && VALID.matcher(normalized).matches();
    }
}
