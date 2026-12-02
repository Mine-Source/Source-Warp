package dev.sourcewarp.spawn;

import dev.sourcewarp.core.SourceWarpPlugin;
import dev.sourcewarp.model.LocationData;
import dev.sourcewarp.model.SpawnPoint;
import dev.sourcewarp.teleport.SafetyChecker;
import dev.sourcewarp.teleport.TeleportAction;
import dev.sourcewarp.teleport.TeleportRequest;
import dev.sourcewarp.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Spawns: one global, one per world and optional permission groups ({@code sourcewarp.spawn.group.<name>}).
 * Resolution order: group (by configured priority) &rarr; world &rarr; global &rarr; world spawn of the fallback world.
 */
public final class SpawnService {
    private final SourceWarpPlugin plugin;
    private final Map<String, LocationData> spawns = new HashMap<>();

    public SpawnService(SourceWarpPlugin plugin) { this.plugin = plugin; }

    public void loadBlocking() {
        spawns.clear();
        for (SpawnPoint sp : plugin.storage().spawns.loadAll().join()) spawns.put(sp.key(), sp.location());
    }

    public Map<String, LocationData> all() { return new HashMap<>(spawns); }

    public static String worldKey(String world) { return "world:" + world; }
    public static String groupKey(String group) { return "group:" + Text.key(group); }

    public void set(Player p, String key) {
        if (!p.hasPermission("sourcewarp.spawn.set")) { plugin.notifier().error(p, "general.no-permission"); return; }
        LocationData loc = SafetyChecker.toData(p.getLocation());
        plugin.storage().spawns.save(new SpawnPoint(key, loc)).whenComplete((v, ex) -> plugin.sync(() -> {
            if (ex != null) { plugin.notifier().error(p, "spawn.save-failed"); return; }
            spawns.put(key, loc);
            plugin.audit(p, "SPAWN_SET", key);
            plugin.notifier().success(p, "spawn.set", "key", key);
        }));
    }

    public void remove(Player p, String key) {
        if (!spawns.containsKey(key)) { plugin.notifier().error(p, "spawn.not-set", "key", key); return; }
        plugin.storage().spawns.delete(key).whenComplete((v, ex) -> plugin.sync(() -> {
            if (ex != null) { plugin.notifier().error(p, "spawn.save-failed"); return; }
            spawns.remove(key);
            plugin.audit(p, "SPAWN_DELETE", key);
            plugin.notifier().success(p, "spawn.removed", "key", key);
        }));
    }

    public List<String> groups() {
        List<String> out = new ArrayList<>();
        for (String k : spawns.keySet()) if (k.startsWith("group:")) out.add(k.substring(6));
        return out;
    }

    /** Location where this player should spawn, or null when nothing is configured and the fallback world is missing. */
    public LocationData resolve(Player p) {
        for (String g : plugin.config().teleport().strings("spawn.group-priority")) {
            LocationData l = spawns.get(groupKey(g));
            if (l != null && p.hasPermission("sourcewarp.spawn.group." + Text.key(g))) return l;
        }
        LocationData w = spawns.get(worldKey(p.getWorld().getName()));
        if (w != null) return w;
        LocationData g = spawns.get("global");
        if (g != null) return g;
        World fb = Bukkit.getWorld(plugin.config().teleport().string("spawn.fallback-world"));
        if (fb == null && !Bukkit.getWorlds().isEmpty()) fb = Bukkit.getWorlds().get(0);
        if (fb == null) return null;
        Location s = fb.getSpawnLocation();
        return SafetyChecker.toData(s.clone().add(0.5, 0, 0.5));
    }

    public void teleport(Player p) {
        if (!p.hasPermission("sourcewarp.spawn.use")) { plugin.notifier().error(p, "general.no-permission"); return; }
        LocationData target = resolve(p);
        if (target == null) { plugin.notifier().error(p, "spawn.none"); return; }
        plugin.teleport().start(TeleportRequest.of(p, TeleportAction.SPAWN)
                .name("Spawn")
                .to(target)
                .price(plugin.config().teleport().number("spawn.cost", 0, 1e12), null, 0, "SPAWN", "spawn"));
    }

    /** Instant, free teleport used on join. */
    public void teleportOnJoin(Player p) {
        LocationData target = resolve(p);
        if (target == null) return;
        plugin.teleport().start(TeleportRequest.of(p, TeleportAction.SPAWN).name("Spawn").to(target)
                .skipWarmup().skipCooldown().silent());
    }

    /** Location for respawn events, or null to keep the vanilla respawn point. */
    public Location respawnLocation(Player p) {
        LocationData d = resolve(p);
        if (d == null) return null;
        World w = Bukkit.getWorld(d.world());
        return w == null ? null : SafetyChecker.toLocation(d, w);
    }
}
