package dev.sourcewarp.integrations;

import dev.sourcewarp.config.ConfigManager;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Detects optional plugins once at startup. Every integration can be switched off in config.yml and none of them is
 * required: when absent the corresponding feature degrades silently (economy refuses, regions are ignored...).
 */
public final class Integrations {
    private final JavaPlugin plugin;
    private final ConfigManager config;
    private boolean vault, papi, multiverse;
    private WorldGuardHook worldGuard;

    public Integrations(JavaPlugin plugin, ConfigManager config) {
        this.plugin = plugin;
        this.config = config;
    }

    public void detect() {
        var c = config.main();
        vault = c.bool("integrations.vault") && present("Vault");
        papi = c.bool("integrations.placeholderapi") && present("PlaceholderAPI");
        multiverse = c.bool("integrations.multiverse") && present("Multiverse-Core");
        worldGuard = null;
        if (c.bool("integrations.worldguard") && present("WorldGuard")) {
            try {
                worldGuard = new WorldGuardHook();
            } catch (LinkageError e) {
                plugin.getLogger().warning("WorldGuard found but its API could not be used: " + e);
            }
        }
    }

    private static boolean present(String name) {
        var p = Bukkit.getPluginManager().getPlugin(name);
        return p != null && p.isEnabled();
    }

    public boolean vault() { return vault; }
    public boolean placeholderApi() { return papi; }
    public boolean multiverse() { return multiverse; }
    public WorldGuardHook worldGuard() { return worldGuard; }

    /** True when the player may enter the location (WorldGuard ENTRY flag), or when WorldGuard is not in use. */
    public boolean canEnter(Player p, Location loc) {
        return worldGuard == null || p.hasPermission("sourcewarp.bypass.region") || worldGuard.canEnter(p, loc);
    }

    /**
     * Multiverse integration: asks Multiverse to load a world that is known to it but currently unloaded.
     * Done through its console command so the same code works with Multiverse 4.x and 5.x.
     * Only called for worlds an administrator configured as a destination.
     */
    public boolean tryLoadWorld(String world) {
        if (!multiverse || world == null || !world.matches("[A-Za-z0-9_.\\-]{1,64}")) return false;
        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "mv load " + world);
        return Bukkit.getWorld(world) != null;
    }

    /** Human readable status lines for /swadmin integrations. */
    public Map<String, String> status() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("Vault", vault ? "enabled" : "not available");
        m.put("PlaceholderAPI", papi ? "enabled" : "not available");
        m.put("WorldGuard", worldGuard != null ? "enabled" : "not available");
        m.put("Multiverse-Core", multiverse ? "enabled (world loading via /mv load)" : "not available");
        return m;
    }
}
