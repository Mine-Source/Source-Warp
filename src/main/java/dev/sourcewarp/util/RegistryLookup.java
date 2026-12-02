package dev.sourcewarp.util;

import org.bukkit.NamespacedKey;
import org.bukkit.Keyed;
import org.bukkit.Registry;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Looks up registry entries (sounds, particles, biomes...) by a legacy-style constant name such as
 * {@code BLOCK_NOTE_BLOCK_HAT} or by namespaced key. Registries stopped being enums across versions, so matching is
 * done on a normalised form (letters and digits only), which also keeps old configs working after updates.
 */
public final class RegistryLookup<T extends Keyed> {
    private final Registry<T> registry;
    private Map<String, T> index;

    public RegistryLookup(Registry<T> registry) { this.registry = registry; }

    private static String norm(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isLetterOrDigit(c)) sb.append(Character.toUpperCase(c));
        }
        return sb.toString();
    }

    public T find(String name) {
        if (name == null || name.isBlank()) return null;
        String trimmed = name.trim();
        if (trimmed.contains(":")) {
            NamespacedKey nk = NamespacedKey.fromString(trimmed.toLowerCase(Locale.ROOT));
            T direct = nk == null ? null : registry.get(nk);
            if (direct != null) return direct;
            trimmed = trimmed.substring(trimmed.indexOf(':') + 1);
        }
        if (index == null) {
            Map<String, T> m = new HashMap<>();
            for (T t : registry) m.put(norm(t.getKey().getKey()), t);
            index = m;
        }
        return index.get(norm(trimmed));
    }
}
