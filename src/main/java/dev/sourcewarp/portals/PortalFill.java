package dev.sourcewarp.portals;

import dev.sourcewarp.core.SourceWarpPlugin;
import dev.sourcewarp.model.Portal;
import org.bukkit.Axis;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Orientable;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.Map;
import java.util.function.IntConsumer;

/**
 * Fills (and empties) a portal region with water, lava, portal panes, etc. Work is spread over ticks so a big
 * region never freezes the server. Only blocks that are air or another SourceWarp fill material are replaced.
 * Clearing removes every block of the selected material inside the region; it cannot distinguish pre-existing blocks
 * from blocks placed by this portal. Cleanup is therefore opt-in in the shipped configuration.
 */
final class PortalFill {
    private final SourceWarpPlugin plugin;
    private final Map<String, BukkitTask> jobs = new HashMap<>();

    PortalFill(SourceWarpPlugin plugin) { this.plugin = plugin; }

    static Material material(Portal.Fill f) {
        return switch (f) {
            case WATER -> Material.WATER;
            case LAVA -> Material.LAVA;
            case NETHER_PORTAL -> Material.NETHER_PORTAL;
            case END_PORTAL -> Material.END_PORTAL;
            case END_GATEWAY -> Material.END_GATEWAY;
            case COBWEB -> Material.COBWEB;
            case NONE -> Material.AIR;
        };
    }

    boolean busy(String portalKey) { return jobs.containsKey(portalKey); }

    /** Places {@code portal.fill} in the region. {@code done} receives the number of blocks changed. */
    void place(Portal portal, IntConsumer done) {
        run(portal, portal.fill, true, done);
    }

    /** Removes {@code what} (and only that) from the region. */
    void clear(Portal portal, Portal.Fill what, IntConsumer done) {
        if (what == Portal.Fill.NONE) { done.accept(0); return; }
        run(portal, what, false, done);
    }

    private void run(Portal portal, Portal.Fill fill, boolean placing, IntConsumer done) {
        World w = Bukkit.getWorld(portal.world);
        String key = portal.name.toLowerCase(java.util.Locale.ROOT);
        BukkitTask old = jobs.remove(key);
        if (old != null) old.cancel();
        if (w == null || fill == Portal.Fill.NONE && placing) { done.accept(0); return; }
        final Material target = material(fill);
        final BlockData data = placing ? dataFor(portal, target) : null;
        final int perTick = Math.max(64, plugin.config().teleport().integer("portals.fill.blocks-per-tick", 64, 20000));
        final int sx = portal.maxX - portal.minX + 1, sy = portal.maxY - portal.minY + 1, sz = portal.maxZ - portal.minZ + 1;
        final long total = (long) sx * sy * sz;
        final long[] cursor = {0};
        final int[] changed = {0};
        BukkitTask[] self = new BukkitTask[1];
        self[0] = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            int budget = perTick;
            while (budget-- > 0 && cursor[0] < total) {
                long i = cursor[0]++;
                int x = portal.minX + (int) (i % sx);
                int z = portal.minZ + (int) ((i / sx) % sz);
                int y = portal.minY + (int) (i / ((long) sx * sz));
                Block b = w.getBlockAt(x, y, z);
                Material cur = b.getType();
                if (placing) {
                    if (cur == target) { if (data != null && b.getBlockData().matches(data)) continue; }
                    else if (!cur.isAir() && !isOldFill(cur)) continue;
                    b.setBlockData(data, false);
                    changed[0]++;
                } else if (cur == target) {
                    b.setType(Material.AIR, false);
                    changed[0]++;
                }
            }
            if (cursor[0] >= total) {
                self[0].cancel();
                jobs.remove(key, self[0]);
                done.accept(changed[0]);
            }
        }, 1L, 1L);
        jobs.put(key, self[0]);
    }

    /** A previous fill of this plugin that may be replaced when the content changes (never real builds). */
    private static boolean isOldFill(Material m) {
        return m == Material.WATER || m == Material.LAVA || m == Material.NETHER_PORTAL || m == Material.END_PORTAL
                || m == Material.END_GATEWAY || m == Material.COBWEB;
    }

    private static BlockData dataFor(Portal p, Material m) {
        BlockData d = Bukkit.createBlockData(m);
        if (d instanceof Orientable o && m == Material.NETHER_PORTAL) {
            // a portal pane is flat: it lies along X unless the region is thin in X
            boolean thinX = p.maxX == p.minX && p.maxZ > p.minZ;
            o.setAxis(thinX ? Axis.Z : Axis.X);
        }
        return d;
    }

    void cancelAll() {
        jobs.values().forEach(BukkitTask::cancel);
        jobs.clear();
    }
}
