package dev.sourcewarp.rtp;

import dev.sourcewarp.config.Cfg;
import dev.sourcewarp.core.SourceWarpPlugin;
import dev.sourcewarp.model.LocationData;
import dev.sourcewarp.permissions.Perms;
import dev.sourcewarp.teleport.BlockView;
import dev.sourcewarp.teleport.SafeSpot;
import dev.sourcewarp.teleport.SafetyChecker;
import dev.sourcewarp.teleport.TeleportAction;
import dev.sourcewarp.teleport.TeleportRequest;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Random teleport. The search is bounded three ways: a maximum number of attempts, a wall-clock timeout and one chunk
 * loaded (asynchronously) per attempt. Nothing is charged until a spot was found and the teleport actually happens.
 */
public final class RtpService {
    /** Pure geometry: picks a point in the ring between {@code min} and {@code max} blocks, uniformly by area. */
    public static int[] pickPoint(double centerX, double centerZ, int min, int max, double u1, double u2) {
        int lo = Math.min(min, max);
        double r = Math.sqrt(lo * (double) lo + u1 * ((double) max * max - (double) lo * lo));
        double a = u2 * Math.PI * 2;
        return new int[]{(int) Math.floor(centerX + r * Math.cos(a)), (int) Math.floor(centerZ + r * Math.sin(a))};
    }

    private final SourceWarpPlugin plugin;
    private final Set<UUID> searching = new HashSet<>();
    private final Map<UUID, BukkitTask> searchTimeouts = new HashMap<>();
    /** player -> {epochDay, uses}; kept across relogs, reset on restart (documented limitation). */
    private final Map<UUID, long[]> daily = new HashMap<>();

    public RtpService(SourceWarpPlugin plugin) { this.plugin = plugin; }

    public List<String> enabledWorlds() { return plugin.config().teleport().strings("rtp.enabled-worlds"); }

    public boolean isSearching(Player p) { return searching.contains(p.getUniqueId()); }

    public void cancel(Player p) {
        if (searching.contains(p.getUniqueId())) {
            finishSearch(p.getUniqueId());
            plugin.notifier().success(p, "rtp.cancelled");
        } else if (!plugin.teleport().cancel(p.getUniqueId(), "teleport.cancelled-manual")) {
            plugin.notifier().error(p, "rtp.nothing-to-cancel");
        }
    }

    public void onQuit(UUID id) { finishSearch(id); }

    // ---------------------------------------------------------------- limits

    private int dailyLimit(Player p) {
        int def = plugin.config().teleport().integer("rtp.daily-limit-default", 0, 100_000);
        return Perms.limit(p, "sourcewarp.rtp.limit.", def);
    }

    private int usesToday(UUID id) {
        long[] d = daily.get(id);
        return d == null || d[0] != LocalDate.now().toEpochDay() ? 0 : (int) d[1];
    }

    private void addUse(UUID id) {
        long day = LocalDate.now().toEpochDay();
        long[] d = daily.get(id);
        if (d == null || d[0] != day) daily.put(id, new long[]{day, 1});
        else d[1]++;
    }

    public int remainingToday(Player p) {
        int lim = dailyLimit(p);
        return lim <= 0 || lim == Integer.MAX_VALUE ? -1 : Math.max(0, lim - usesToday(p.getUniqueId()));
    }

    public void purge() {
        long day = LocalDate.now().toEpochDay();
        daily.values().removeIf(d -> d[0] != day);
    }

    // ----------------------------------------------------------------- start

    /** @param worldName target world, or null for the player's current world (must be enabled) */
    public void start(Player p, String worldName) {
        if (!p.hasPermission("sourcewarp.rtp.use")) { plugin.notifier().error(p, "general.no-permission"); return; }
        if (searching.contains(p.getUniqueId())) { plugin.notifier().error(p, "rtp.already-searching"); return; }
        if (plugin.teleport().hasPending(p)) { plugin.notifier().error(p, "teleport.already-pending"); return; }
        String name = worldName != null ? worldName : p.getWorld().getName();
        World world = null;
        for (String w : enabledWorlds()) if (w.equalsIgnoreCase(name)) world = Bukkit.getWorld(w);
        if (world == null) {
            plugin.notifier().error(p, "rtp.world-not-allowed", "world", name);
            return;
        }
        if (worldName != null && !p.hasPermission("sourcewarp.rtp.world.*") && !p.hasPermission("sourcewarp.rtp.world." + world.getName().toLowerCase(Locale.ROOT))
                && !p.getWorld().equals(world)) {
            plugin.notifier().error(p, "general.no-permission");
            return;
        }
        long cd = plugin.teleport().cooldownRemainingSeconds(p, TeleportAction.RTP.configKey());
        if (cd > 0 && !p.hasPermission("sourcewarp.bypass.cooldown")) {
            plugin.notifier().error(p, "teleport.cooldown", "time", dev.sourcewarp.util.Text.formatDuration(cd));
            return;
        }
        int lim = dailyLimit(p);
        if (lim > 0 && lim != Integer.MAX_VALUE && usesToday(p.getUniqueId()) >= lim && !p.hasPermission("sourcewarp.bypass.limit")) {
            plugin.notifier().error(p, "rtp.daily-limit", "limit", String.valueOf(lim));
            return;
        }
        double cost = plugin.config().teleport().number("rtp.cost", 0, 1e12);
        if (cost > 0 && !p.hasPermission("sourcewarp.bypass.cost")) {
            if (!plugin.economy().available()) { plugin.notifier().error(p, "economy.unavailable"); return; }
            if (!plugin.economy().canAfford(p.getUniqueId(), cost)) {
                plugin.notifier().error(p, "economy.insufficient", "price", plugin.economy().format(cost));
                return;
            }
        }
        UUID id = p.getUniqueId();
        searching.add(id);
        plugin.messages().send(p, "rtp.searching", "world", world.getName());
        Settings s = settings(world);
        int timeoutSeconds = plugin.config().teleport().integer("rtp.timeout-seconds", 3, 120);
        long deadline = System.currentTimeMillis() + timeoutSeconds * 1000L;
        searchTimeouts.put(id, Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!searching.contains(id)) return;
            finishSearch(id);
            if (p.isOnline()) plugin.notifier().error(p, "rtp.failed");
        }, timeoutSeconds * 20L));
        int maxAttempts = plugin.config().teleport().integer("rtp.max-attempts", 1, 50);
        attempt(p, world, s, 1, maxAttempts, deadline);
    }

    private void finishSearch(UUID id) {
        searching.remove(id);
        BukkitTask timeout = searchTimeouts.remove(id);
        if (timeout != null) timeout.cancel();
    }

    private void attempt(Player p, World world, Settings s, int n, int max, long deadline) {
        UUID id = p.getUniqueId();
        if (!searching.contains(id) || !p.isOnline()) { finishSearch(id); return; }
        if (n > max || System.currentTimeMillis() > deadline) {
            finishSearch(id);
            plugin.notifier().error(p, "rtp.failed");
            return;
        }
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        int[] pt = pickPoint(s.centerX, s.centerZ, s.min, s.max, rnd.nextDouble(), rnd.nextDouble());
        int cx = pt[0] >> 4, cz = pt[1] >> 4;
        world.getChunkAtAsync(cx, cz).whenComplete((chunk, err) -> Bukkit.getScheduler().runTask(plugin, () -> {
            if (!searching.contains(id) || !p.isOnline()) { finishSearch(id); return; }
            Location found = err == null && chunk != null ? evaluate(world, s, pt[0], pt[1], p) : null;
            if (found == null) {
                if (n % 3 == 0) plugin.messages().send(p, "rtp.still-searching", "attempt", String.valueOf(n), "max", String.valueOf(max));
                attempt(p, world, s, n + 1, max, deadline);
                return;
            }
            finishSearch(id);
            go(p, found);
        }));
    }

    /** Checks one column. Main thread, chunk already loaded. */
    private Location evaluate(World world, Settings s, int x, int z, Player p) {
        Location probe = new Location(world, x + 0.5, world.getMinHeight() + 1, z + 0.5);
        if (!world.getWorldBorder().isInside(probe)) return null;
        BlockView view = plugin.safety().view(world);
        int top = Math.min(s.maxY, world.getMaxHeight() - 2);
        int startY = s.maxY == Integer.MAX_VALUE ? world.getHighestBlockYAt(x, z) + 1 : top;
        if (world.hasCeiling()) startY = Math.min(startY, world.getLogicalHeight() - 3); // Nether: search below the roof, never on top of it
        int y = SafeSpot.highestSafeY(view, x, z, startY, s.minY);
        if (y < 0) return null;
        Location loc = new Location(world, x + 0.5, y, z + 0.5);
        String biome = world.getBiome(x, y, z).getKey().getKey().toUpperCase(Locale.ROOT);
        if (s.blockedBiomes.contains(biome)) return null;
        var wg = plugin.integrations().worldGuard();
        if (wg != null && s.avoidRegions && wg.inAnyRegion(loc)) return null;
        if (!plugin.integrations().canEnter(p, loc)) return null;
        return loc;
    }

    private void go(Player p, Location found) {
        LocationData target = SafetyChecker.toData(found);
        double cost = plugin.config().teleport().number("rtp.cost", 0, 1e12);
        plugin.messages().send(p, "rtp.found", "x", String.valueOf(found.getBlockX()), "y", String.valueOf(found.getBlockY()),
                "z", String.valueOf(found.getBlockZ()), "world", found.getWorld().getName());
        plugin.teleport().start(TeleportRequest.of(p, TeleportAction.RTP)
                .name(found.getWorld().getName())
                .to(target)
                .price(cost, null, 0, "RTP", found.getWorld().getName())
                .onSuccess(l -> {
                    addUse(p.getUniqueId());
                    plugin.notifier().notify(p, "rtp-found", "rtp.arrived", Map.of("x", String.valueOf(l.getBlockX()),
                            "y", String.valueOf(l.getBlockY()), "z", String.valueOf(l.getBlockZ())));
                }));
    }

    // -------------------------------------------------------------- settings

    /** Effective per-world settings: world section &rarr; "default" section &rarr; built-in values. */
    public record Settings(int min, int max, double centerX, double centerZ, Set<String> blockedBiomes, boolean avoidRegions, int minY, int maxY) { }

    public Settings settings(World world) {
        Cfg c = plugin.config().teleport();
        String base = "rtp.worlds." + world.getName() + ".";
        String def = "rtp.default.";
        int min = (int) num(c, base + "min-radius", def + "min-radius", 200, 0, 1_000_000);
        int max = (int) num(c, base + "max-radius", def + "max-radius", 3000, 1, 1_000_000);
        if (max <= min) max = min + 1;
        double cx = num(c, base + "center-x", def + "center-x", 0, -3e7, 3e7);
        double cz = num(c, base + "center-z", def + "center-z", 0, -3e7, 3e7);
        Set<String> biomes = new HashSet<>();
        for (String b : (c.has(base + "blocked-biomes") ? c.strings(base + "blocked-biomes") : c.strings(def + "blocked-biomes"))) {
            biomes.add(b.trim().toUpperCase(Locale.ROOT));
        }
        boolean avoid = c.has(base + "avoid-regions") ? c.bool(base + "avoid-regions") : c.bool(def + "avoid-regions");
        boolean nether = world.getEnvironment() == World.Environment.NETHER;
        int minY = (int) num(c, base + "min-y", def + "min-y", nether ? 32 : world.getMinHeight() + 1, world.getMinHeight() + 1, world.getMaxHeight());
        int maxY = c.has(base + "max-y") ? c.integer(base + "max-y", world.getMinHeight() + 1, world.getMaxHeight())
                : nether ? 120 : Integer.MAX_VALUE;
        return new Settings(min, max, cx, cz, biomes, avoid, minY, maxY);
    }

    private static double num(Cfg c, String specific, String general, double fallback, double lo, double hi) {
        if (c.raw().isSet(specific)) return c.number(specific, lo, hi);
        if (c.raw().isSet(general)) return c.number(general, lo, hi);
        return Math.max(lo, Math.min(hi, fallback));
    }
}
