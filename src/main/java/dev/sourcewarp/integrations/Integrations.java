package dev.sourcewarp.integrations;

import dev.sourcewarp.config.ConfigManager;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Detects optional plugins once at startup. Every integration can be switched off in config.yml and none of them is
 * required: when absent the corresponding feature degrades silently (economy refuses, regions are ignored...).
 */
public final class Integrations {
    private final JavaPlugin plugin;
    private final ConfigManager config;
    private boolean vault, papi, multiverse, worldEdit, worldGuardPresent;
    private WorldGuardHook worldGuard;
    private record CommandOverride(Command previous, Command replacement) { }
    private final Map<String, CommandOverride> commandOverrides = new LinkedHashMap<>();

    public Integrations(JavaPlugin plugin, ConfigManager config) {
        this.plugin = plugin;
        this.config = config;
    }

    public void detect() {
        var c = config.main();
        vault = c.bool("integrations.vault") && present("Vault");
        papi = c.bool("integrations.placeholderapi") && present("PlaceholderAPI");
        multiverse = c.bool("integrations.multiverse") && present("Multiverse-Core");
        worldEdit = c.bool("integrations.worldedit") && present("WorldEdit");
        worldGuardPresent = present("WorldGuard");
        worldGuard = null;
        if (c.bool("integrations.worldguard") && present("WorldGuard")) {
            try {
                worldGuard = new WorldGuardHook();
            } catch (RuntimeException | LinkageError e) {
                plugin.getLogger().warning("WorldGuard found but its API could not be used; the region hook is disabled: " + e.getClass().getSimpleName());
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
    public boolean worldEdit() { return worldEdit; }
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


    // ------------------------------------------------------------------ region import (reflection: no compile dependency)

    /**
     * The player's WorldEdit cuboid selection as {minX,minY,minZ,maxX,maxY,maxZ} plus the world name in the last slot
     * of the returned holder, or null when WorldEdit is absent / the selection is incomplete.
     * Reflection keeps SourceWarp working with any WorldEdit/FAWE version and without needing it at build time.
     */
    public Region worldEditSelection(Player p) {
        if (!worldEdit) return null;
        try {
            var we = Bukkit.getPluginManager().getPlugin("WorldEdit");
            ClassLoader cl = we.getClass().getClassLoader();
            Object session = we.getClass().getMethod("getSession", Player.class).invoke(we, p);
            Class<?> adapter = cl.loadClass("com.sk89q.worldedit.bukkit.BukkitAdapter");
            Object weWorld = adapter.getMethod("adapt", World.class).invoke(null, p.getWorld());
            Object region = session.getClass().getMethod("getSelection", cl.loadClass("com.sk89q.worldedit.world.World")).invoke(session, weWorld);
            return boundsOf(region, p.getWorld().getName());
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            return null; // no selection (IncompleteRegionException arrives wrapped) or incompatible version
        }
    }

    /** Bounds of a WorldGuard region by id (cuboid or any shape: its bounding box), or null. */
    public Region worldGuardRegion(World world, String id) {
        if (!worldGuardPresent || id == null || !id.matches("[A-Za-z0-9_\\-+,'$]{1,64}")) return null;
        try {
            var wg = Bukkit.getPluginManager().getPlugin("WorldGuard");
            ClassLoader cl = wg.getClass().getClassLoader();
            Object instance = cl.loadClass("com.sk89q.worldguard.WorldGuard").getMethod("getInstance").invoke(null);
            Object platform = instance.getClass().getMethod("getPlatform").invoke(instance);
            Object container = platform.getClass().getMethod("getRegionContainer").invoke(platform);
            Class<?> adapter = cl.loadClass("com.sk89q.worldedit.bukkit.BukkitAdapter");
            Object weWorld = adapter.getMethod("adapt", World.class).invoke(null, world);
            Object manager = container.getClass().getMethod("get", cl.loadClass("com.sk89q.worldedit.world.World")).invoke(container, weWorld);
            if (manager == null) return null;
            Object region = manager.getClass().getMethod("getRegion", String.class).invoke(manager, id);
            return region == null ? null : boundsOf(region, world.getName());
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            return null;
        }
    }

    private static Region boundsOf(Object region, String world) throws ReflectiveOperationException {
        Object min = region.getClass().getMethod("getMinimumPoint").invoke(region);
        Object max = region.getClass().getMethod("getMaximumPoint").invoke(region);
        return new Region(world, coord(min, "getBlockX"), coord(min, "getBlockY"), coord(min, "getBlockZ"),
                coord(max, "getBlockX"), coord(max, "getBlockY"), coord(max, "getBlockZ"));
    }

    private static int coord(Object v, String getter) throws ReflectiveOperationException {
        return ((Number) v.getClass().getMethod(getter).invoke(v)).intValue();
    }

    /** Axis-aligned block bounds in a world. */
    public record Region(String world, int minX, int minY, int minZ, int maxX, int maxY, int maxZ) { }

    // ------------------------------------------------------------------ command conflicts (Essentials, CMI, other warp plugins...)

    /**
     * Finds labels of ours that another plugin also registered and, in {@code takeover} mode, rebinds them to
     * SourceWarp so the player gets one consistent behaviour. Runs after every plugin is enabled (the winner of a
     * shared label otherwise depends on load order). Returns label -> previous owner. Vanilla commands are never touched.
     */
    public Map<String, String> resolveCommandConflicts(String mode) {
        Map<String, String> found = new LinkedHashMap<>();
        if (mode == null || mode.equalsIgnoreCase("off")) {
            restoreCommandConflicts();
            return found;
        }
        boolean takeover = mode.equalsIgnoreCase("takeover");
        var known = Bukkit.getCommandMap().getKnownCommands();
        for (String commandName : ownCommandNames()) {
            PluginCommand mine = plugin.getCommand(commandName);
            if (mine == null) continue;
            List<String> labels = new ArrayList<>();
            labels.add(commandName);
            labels.addAll(mine.getAliases());
            for (String label : labels) {
                Command cur = known.get(label.toLowerCase(java.util.Locale.ROOT));
                if (cur == null || cur == mine) continue;
                if (!(cur instanceof PluginCommand pc)) continue; // vanilla / server commands stay
                if (pc.getPlugin() == plugin) continue;
                found.put(label, pc.getPlugin().getName());
                if (takeover) {
                    String key = label.toLowerCase(java.util.Locale.ROOT);
                    commandOverrides.putIfAbsent(key, new CommandOverride(cur, mine));
                    known.put(key, mine);
                }
            }
        }
        return found;
    }

    /** Reads command labels from the packaged descriptor without using the deprecated PluginDescriptionFile API. */
    private List<String> ownCommandNames() {
        try (var resource = plugin.getResource("plugin.yml")) {
            if (resource == null) {
                plugin.getLogger().warning("Could not read plugin.yml while resolving command conflicts.");
                return List.of();
            }
            var commands = YamlConfiguration.loadConfiguration(
                    new InputStreamReader(resource, StandardCharsets.UTF_8)).getConfigurationSection("commands");
            return commands == null ? List.of() : new ArrayList<>(commands.getKeys(false));
        } catch (IOException e) {
            plugin.getLogger().warning("Could not read plugin.yml while resolving command conflicts: " + e.getMessage());
            return List.of();
        }
    }

    /** Restore command owners displaced by takeover, but never overwrite a later third-party change. */
    public void restoreCommandConflicts() {
        var known = Bukkit.getCommandMap().getKnownCommands();
        for (var entry : commandOverrides.entrySet()) {
            CommandOverride override = entry.getValue();
            if (known.get(entry.getKey()) == override.replacement()) {
                known.put(entry.getKey(), override.previous());
            }
        }
        commandOverrides.clear();
    }

    /** Installed plugins that have their own portals or selection tools and can overlap with SourceWarp portals. */
    public List<String> portalPluginsPresent() {
        List<String> out = new ArrayList<>();
        for (String n : new String[]{"Multiverse-Portals", "AdvancedPortals", "Advanced-Portals", "PortalsPlus", "Portals"}) {
            if (present(n)) out.add(n);
        }
        return out;
    }

    /** True for the plugins that also handle homes/warps/spawn/back/tpa and may fight over join and death events. */
    public List<String> teleportPluginsPresent() {
        List<String> out = new ArrayList<>();
        for (String n : new String[]{"Essentials", "EssentialsSpawn", "CMI", "zEssentials", "SunLight"}) {
            if (present(n)) out.add(n);
        }
        return out;
    }

    /** Human readable status lines for /swadmin integrations. */
    public Map<String, String> status() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("Vault", vault ? "enabled" : "not available");
        m.put("PlaceholderAPI", papi ? "enabled" : "not available");
        m.put("WorldGuard", worldGuard != null ? "enabled" : "not available");
        m.put("WorldEdit", worldEdit ? "enabled (selection import)" : "not available");
        m.put("Multiverse-Core", multiverse ? "enabled (world loading via /mv load)" : "not available");
        return m;
    }
}
