package dev.sourcewarp.teleport;

import dev.sourcewarp.config.ConfigManager;
import dev.sourcewarp.model.LocationData;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

/** Bukkit-facing wrapper of {@link SafeSpot} driven by teleport.yml. Main thread only. */
public final class SafetyChecker {
    private final ConfigManager config;

    public SafetyChecker(ConfigManager config) { this.config = config; }

    public Set<Material> dangerousBlocks() {
        Set<Material> set = EnumSet.noneOf(Material.class);
        set.add(Material.LAVA);
        for (String n : config.teleport().strings("safety.dangerous-blocks")) {
            Material m = Material.matchMaterial(n.trim().toUpperCase(Locale.ROOT));
            if (m != null) set.add(m);
        }
        return set;
    }

    public BlockView view(World w) { return new BukkitBlockView(w, dangerousBlocks()); }

    public boolean enabled() { return config.teleport().bool("safety.enabled"); }

    public boolean isWorldBlocked(String world) {
        return config.teleport().strings("safety.blocked-worlds").stream().anyMatch(s -> s.equalsIgnoreCase(world));
    }

    public boolean isSourceForbidden(String world) {
        return config.teleport().strings("safety.forbidden-source-worlds").stream().anyMatch(s -> s.equalsIgnoreCase(world));
    }

    /**
     * Returns a safe location near {@code target}, the target itself when safety is disabled, or null when no safe
     * spot exists. The chunk of the target must already be loaded (see TeleportService).
     */
    public Location resolve(Location target) {
        if (!enabled()) return target;
        World w = target.getWorld();
        if (w == null) return null;
        int radius = config.teleport().integer("safety.search-radius", 0, 8);
        BlockView v = view(w);
        SafeSpot.Spot s = SafeSpot.find(v, target.getBlockX(), target.getBlockY(), target.getBlockZ(), radius);
        if (s == null) return null;
        // never accept the bedrock roof of the Nether (above the playable height): it is outside the map and deadly
        if (w.hasCeiling() && s.y() >= w.getLogicalHeight() - 1) return null;
        if (s.x() == target.getBlockX() && s.y() == target.getBlockY() && s.z() == target.getBlockZ()) return target;
        return new Location(w, s.x() + 0.5, s.y(), s.z() + 0.5, target.getYaw(), target.getPitch());
    }

    public static Location toLocation(LocationData d, World w) {
        return new Location(w, d.x(), d.y(), d.z(), d.yaw(), d.pitch());
    }

    public static LocationData toData(Location l) {
        return new LocationData(l.getWorld().getName(), l.getX(), l.getY(), l.getZ(), l.getYaw(), l.getPitch());
    }
}
