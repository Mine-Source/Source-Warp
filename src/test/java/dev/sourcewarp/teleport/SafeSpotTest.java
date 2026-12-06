package dev.sourcewarp.teleport;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SafeSpotTest {
    private static final class Grid implements BlockView {
        private final Kind[][][] blocks = new Kind[16][16][16];
        Grid() {
            for (int x = 0; x < 16; x++) for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++)
                blocks[x][y][z] = Kind.PASSABLE;
        }
        void set(int x, int y, int z, Kind kind) { blocks[x][y][z] = kind; }
        @Override public Kind kindAt(int x, int y, int z) {
            if (x < 0 || x >= 16 || y < 0 || y >= 16 || z < 0 || z >= 16) return Kind.UNKNOWN;
            return blocks[x][y][z];
        }
        @Override public int minY() { return 0; }
        @Override public int maxY() { return 16; }
    }

    @Test void requiresTwoPassableBlocksAndSolidFloor() {
        Grid g = new Grid();
        g.set(4, 4, 4, BlockView.Kind.SOLID);
        assertTrue(SafeSpot.isSafe(g, 4, 5, 4));
        g.set(4, 6, 4, BlockView.Kind.DANGEROUS);
        assertFalse(SafeSpot.isSafe(g, 4, 5, 4));
        g.set(4, 6, 4, BlockView.Kind.PASSABLE);
        g.set(4, 4, 4, BlockView.Kind.LAVA);
        assertFalse(SafeSpot.isSafe(g, 4, 5, 4));
    }

    @Test void findsNearestSafeSpotAndHonorsZeroRadius() {
        Grid g = new Grid();
        g.set(8, 5, 8, BlockView.Kind.DANGEROUS);
        g.set(7, 4, 8, BlockView.Kind.SOLID);
        assertNull(SafeSpot.find(g, 8, 5, 8, 0));
        assertEquals(new SafeSpot.Spot(7, 5, 8), SafeSpot.find(g, 8, 5, 8, 1));
    }

    @Test void findsHighestSafeYWithinWorldBounds() {
        Grid g = new Grid();
        g.set(2, 12, 2, BlockView.Kind.SOLID);
        assertEquals(13, SafeSpot.highestSafeY(g, 2, 2, 15, 1));
        assertEquals(-1, SafeSpot.highestSafeY(g, 3, 3, 15, 1));
    }
}
