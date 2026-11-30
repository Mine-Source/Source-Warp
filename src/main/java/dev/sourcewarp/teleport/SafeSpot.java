package dev.sourcewarp.teleport;

import dev.sourcewarp.teleport.BlockView.Kind;

import java.util.OptionalInt;

/** Pure safe-location algorithm; works on any {@link BlockView}. */
public final class SafeSpot {
    private SafeSpot() { }

    /** A spot is safe when the feet and head blocks are passable and the block below is solid and harmless. */
    public static boolean isSafe(BlockView v, int x, int y, int z) {
        if (y <= v.minY() || y >= v.maxY() - 1) return false;
        return v.kindAt(x, y, z) == Kind.PASSABLE
                && v.kindAt(x, y + 1, z) == Kind.PASSABLE
                && v.kindAt(x, y - 1, z) == Kind.SOLID;
    }

    /** Result of a search: block coordinates. */
    public record Spot(int x, int y, int z) { }

    /**
     * Finds the closest safe spot to (x,y,z). Checks the exact block first, then rings of growing Chebyshev radius up
     * to {@code radius}, scanning each column vertically within {@code radius} of {@code y}. Always terminates:
     * the work is bounded by (2r+1)^3 checks.
     */
    public static Spot find(BlockView v, int x, int y, int z, int radius) {
        if (isSafe(v, x, y, z)) return new Spot(x, y, z);
        int r = Math.max(0, Math.min(radius, 8));
        for (int ring = 0; ring <= r; ring++) {
            Spot best = null;
            int bestDist = Integer.MAX_VALUE;
            for (int dx = -ring; dx <= ring; dx++) {
                for (int dz = -ring; dz <= ring; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) continue;
                    OptionalInt vy = nearestSafeY(v, x + dx, y, z + dz, r);
                    if (vy.isPresent()) {
                        int d = Math.abs(vy.getAsInt() - y) + Math.abs(dx) + Math.abs(dz);
                        if (d < bestDist) { bestDist = d; best = new Spot(x + dx, vy.getAsInt(), z + dz); }
                    }
                }
            }
            if (best != null) return best;
        }
        return null;
    }

    private static OptionalInt nearestSafeY(BlockView v, int x, int y, int z, int range) {
        for (int d = 0; d <= range; d++) {
            if (isSafe(v, x, y + d, z)) return OptionalInt.of(y + d);
            if (d > 0 && isSafe(v, x, y - d, z)) return OptionalInt.of(y - d);
        }
        return OptionalInt.empty();
    }

    /**
     * Highest safe spot in a column scanning downward from {@code startY} (used by /top and RTP). Returns the y of the
     * feet block, or -1 when the column has none.
     */
    public static int highestSafeY(BlockView v, int x, int z, int startY, int floorY) {
        int top = Math.min(startY, v.maxY() - 2);
        int bottom = Math.max(floorY, v.minY() + 1);
        for (int y = top; y >= bottom; y--) {
            if (isSafe(v, x, y, z)) return y;
        }
        return -1;
    }
}
