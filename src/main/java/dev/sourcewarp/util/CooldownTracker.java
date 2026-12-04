package dev.sourcewarp.util;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/** Per-player named cooldowns. Main-thread only. Time is injected so it can be tested. */
public final class CooldownTracker {
    private final Map<UUID, Map<String, Long>> expiry = new HashMap<>();

    public void set(UUID player, String key, long durationMillis, long now) {
        if (durationMillis <= 0) return;
        expiry.computeIfAbsent(player, k -> new HashMap<>()).put(key, now + durationMillis);
    }

    /** Remaining milliseconds, 0 when not on cooldown. */
    public long remaining(UUID player, String key, long now) {
        Map<String, Long> m = expiry.get(player);
        if (m == null) return 0;
        Long e = m.get(key);
        if (e == null) return 0;
        if (e <= now) { m.remove(key); return 0; }
        return e - now;
    }

    /** Removes one named cooldown from every player (e.g. when the thing it belongs to is deleted). */
    public void clearKey(String key) {
        for (Map<String, Long> m : expiry.values()) m.remove(key);
    }

    public void clear(UUID player) { expiry.remove(player); }

    public void purge(long now) {
        Iterator<Map.Entry<UUID, Map<String, Long>>> it = expiry.entrySet().iterator();
        while (it.hasNext()) {
            Map<String, Long> m = it.next().getValue();
            m.values().removeIf(v -> v <= now);
            if (m.isEmpty()) it.remove();
        }
    }

    public int size() { return expiry.size(); }
}
