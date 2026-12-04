package dev.sourcewarp.util;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Pure string helpers. User-supplied text is sanitised here and later inserted as plain text, never parsed. */
public final class Text {
    private Text() { }

    /** Removes control characters, section signs and angle brackets; collapses whitespace; trims; truncates. */
    public static String sanitize(String input, int maxLength) {
        if (input == null) return "";
        StringBuilder sb = new StringBuilder(input.length());
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if (Character.isISOControl(c) || c == '§' || c == '<' || c == '>') continue;
            sb.append(c);
        }
        String s = sb.toString().replaceAll("\\s+", " ").trim();
        if (s.length() > maxLength) s = s.substring(0, maxLength).trim();
        return s;
    }

    /** Lower-case key used for case-insensitive uniqueness. */
    public static String key(String name) {
        return name == null ? "" : name.toLowerCase(Locale.ROOT).trim();
    }

    /** Keeps only [A-Za-z0-9_.-] so a value is safe to splice into a command string. */
    public static String safeToken(String input) {
        if (input == null) return "";
        return input.replaceAll("[^A-Za-z0-9_.\\-]", "");
    }

    public static boolean containsBlockedWord(String input, List<String> blocked) {
        if (input == null || blocked == null || blocked.isEmpty()) return false;
        String low = input.toLowerCase(Locale.ROOT);
        for (String w : blocked) {
            if (w != null && !w.isBlank() && low.contains(w.toLowerCase(Locale.ROOT))) return true;
        }
        return false;
    }

    /** Replaces {@code <key>} occurrences using the given map (plain text contexts: commands, conditions, sounds). */
    public static String replace(String template, Map<String, String> values) {
        if (template == null || values == null || values.isEmpty() || template.indexOf('<') < 0) return template;
        String out = template;
        for (Map.Entry<String, String> e : values.entrySet()) {
            out = out.replace("<" + e.getKey() + ">", e.getValue() == null ? "" : e.getValue());
        }
        return out;
    }

    public static String formatDuration(long seconds) {
        if (seconds < 0) seconds = 0;
        long d = seconds / 86400, h = (seconds % 86400) / 3600, m = (seconds % 3600) / 60, s = seconds % 60;
        StringBuilder sb = new StringBuilder();
        if (d > 0) sb.append(d).append("d ");
        if (h > 0) sb.append(h).append("h ");
        if (m > 0) sb.append(m).append("m ");
        if (s > 0 || sb.length() == 0) sb.append(s).append("s");
        return sb.toString().trim();
    }

    public static String stars(double rating, int max) {
        int full = (int) Math.round(rating);
        StringBuilder sb = new StringBuilder();
        for (int i = 1; i <= max; i++) sb.append(i <= full ? '★' : '☆');
        return sb.toString();
    }

    public static String formatNumber(double v) {
        if (v == Math.rint(v) && Math.abs(v) < 1e15) return String.format(Locale.ROOT, "%,d", (long) v);
        return String.format(Locale.ROOT, "%,.2f", v);
    }

    public static double parseDouble(String s, double fallback) {
        try { return Double.parseDouble(s.trim().replace(",", ".")); } catch (Exception e) { return fallback; }
    }

    public static int parseInt(String s, int fallback) {
        try { return Integer.parseInt(s.trim()); } catch (Exception e) { return fallback; }
    }

    public static long parseLong(String s, long fallback) {
        try { return Long.parseLong(s.trim()); } catch (Exception e) { return fallback; }
    }
}
