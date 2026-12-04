package dev.sourcewarp.core;

import dev.sourcewarp.storage.Storage;
import org.bukkit.Bukkit;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Loads per-player data off the main thread before the player joins, and releases it on quit. */
public final class PlayerDataManager {
    private final Storage storage;
    private final Logger log;
    private final Map<UUID, PlayerData> data = new ConcurrentHashMap<>();

    public PlayerDataManager(Storage storage, Logger log) {
        this.storage = storage;
        this.log = log;
    }

    /** Called from AsyncPlayerPreLoginEvent (already off-thread), so blocking on the DB futures is fine. */
    public void loadBlocking(UUID id, String name) {
        PlayerData d = new PlayerData(id, name);
        try {
            var s = storage.players.load(id, name).join();
            d.language = s.language();
            d.tpEnabled = s.tpEnabled();
            d.ignored.addAll(s.ignored());
            d.homes.addAll(storage.homes.loadFor(id).join());
            d.back.addAll(storage.back.load(id).join());
            d.favorites.addAll(storage.playerWarps.loadFavorites(id).join());
            d.serverFavorites.addAll(storage.serverWarps.loadFavorites(id).join());
        } catch (RuntimeException e) {
            log.log(Level.SEVERE, "Could not load data for " + name + "; starting with defaults", e);
        }
        data.put(id, d);
    }

    /** Fallback for players that were already online (e.g. /reload) or whose pre-login data is missing. */
    public PlayerData get(UUID id) {
        PlayerData d = data.get(id);
        if (d == null) {
            String name = Bukkit.getOfflinePlayer(id).getName();
            d = new PlayerData(id, name == null ? id.toString() : name);
            PlayerData existing = data.putIfAbsent(id, d);
            if (existing != null) return existing;
            final PlayerData fresh = d;
            storage.homes.loadFor(id).thenAccept(h -> Bukkit.getScheduler().runTask(Bukkit.getPluginManager().getPlugin("SourceWarp"), () -> {
                fresh.homes.clear();
                fresh.homes.addAll(h);
            }));
        }
        return d;
    }

    public PlayerData getIfLoaded(UUID id) { return data.get(id); }

    public void unload(UUID id) {
        PlayerData d = data.remove(id);
        if (d != null) storage.back.saveAll(id, d.back);
    }

    /** Persists every online player's /back history (used on disable). */
    public void saveAllBack() {
        for (Map.Entry<UUID, PlayerData> e : data.entrySet()) storage.back.saveAll(e.getKey(), e.getValue().back);
    }

    /** Drops data of players that are not online anymore (login cancelled by another plugin, etc.). */
    public void purgeOffline() {
        data.keySet().removeIf(id -> Bukkit.getPlayer(id) == null);
    }

    public int size() { return data.size(); }
}
