package dev.sourcewarp.teleport;

/** Minimal read-only view of the blocks around a candidate spot. Implemented over Bukkit and by test fakes. */
public interface BlockView {
    enum Kind {
        /** Entities can occupy it (air, grass, torches...) and it does not hurt. */
        PASSABLE,
        /** Can be stood on and does not hurt. */
        SOLID,
        WATER,
        LAVA,
        /** Passable or solid but harmful (fire, cactus, magma...). */
        DANGEROUS,
        /** Not available (chunk not loaded). */
        UNKNOWN
    }

    Kind kindAt(int x, int y, int z);
    int minY();
    int maxY();
}
