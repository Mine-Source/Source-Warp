package dev.sourcewarp.teleport;

import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;

import java.util.Set;

/** {@link BlockView} over a Bukkit world. Never loads chunks: unloaded columns report UNKNOWN. */
public final class BukkitBlockView implements BlockView {
    private final World world;
    private final Set<Material> dangerous;

    public BukkitBlockView(World world, Set<Material> dangerous) {
        this.world = world;
        this.dangerous = dangerous;
    }

    @Override
    public Kind kindAt(int x, int y, int z) {
        if (y < world.getMinHeight() || y >= world.getMaxHeight()) return Kind.UNKNOWN;
        if (!world.isChunkLoaded(x >> 4, z >> 4)) return Kind.UNKNOWN;
        Block b = world.getBlockAt(x, y, z);
        Material m = b.getType();
        if (m == Material.LAVA) return Kind.LAVA;
        if (dangerous.contains(m)) return Kind.DANGEROUS;
        if (b.isLiquid()) return Kind.WATER;
        if (b.isPassable()) return Kind.PASSABLE;
        return Kind.SOLID;
    }

    @Override public int minY() { return world.getMinHeight(); }
    @Override public int maxY() { return world.getMaxHeight(); }
}
