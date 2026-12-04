package dev.sourcewarp.permissions;

import java.util.Collection;
import java.util.Locale;

/** Resolves numeric limits encoded in permission nodes, e.g. {@code sourcewarp.limit.homes.10}. Pure logic. */
public final class Limits {
    private Limits() { }

    /**
     * @param granted     permission nodes the player effectively has (value true)
     * @param prefix      node prefix including trailing dot, e.g. {@code sourcewarp.limit.homes.}
     * @param defaultValue value used when no matching node exists
     * @return the highest number found, or {@code defaultValue}; a node ending in {@code .unlimited} yields {@link Integer#MAX_VALUE}
     */
    public static int resolve(Collection<String> granted, String prefix, int defaultValue) {
        String p = prefix.toLowerCase(Locale.ROOT);
        int best = defaultValue;
        for (String node : granted) {
            String n = node.toLowerCase(Locale.ROOT);
            if (!n.startsWith(p)) continue;
            String tail = n.substring(p.length());
            if (tail.equals("unlimited") || tail.equals("*")) return Integer.MAX_VALUE;
            try {
                int v = Integer.parseInt(tail);
                if (v > best) best = v;
            } catch (NumberFormatException ignored) {
                // not a numeric limit node
            }
        }
        return best;
    }

    /** Largest percentage found under a prefix such as {@code sourcewarp.discount.}; 0 when none, capped to 100. */
    public static int resolvePercent(Collection<String> granted, String prefix) {
        int v = resolve(granted, prefix, 0);
        return Math.max(0, Math.min(100, v == Integer.MAX_VALUE ? 100 : v));
    }
}
