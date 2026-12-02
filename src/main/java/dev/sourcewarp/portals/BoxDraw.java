package dev.sourcewarp.portals;

/** Geometry of a box outline as particle positions. No Bukkit types, so it is unit tested. */
public final class BoxDraw {
    private BoxDraw() { }

    @FunctionalInterface
    public interface Sink { void point(double x, double y, double z); }

    /**
     * Emits points along the 12 edges of the box [x1,x2]x[y1,y2]x[z1,z2] (block-corner coordinates, i.e. max + 1).
     * The spacing grows with the box so the total never exceeds roughly {@code maxPoints}; all 8 corners are always emitted.
     * Returns the number of points emitted.
     */
    public static int edges(double x1, double y1, double z1, double x2, double y2, double z2, int maxPoints, Sink sink) {
        double lx = x2 - x1, ly = y2 - y1, lz = z2 - z1;
        double step = Math.max(0.5, 4 * (lx + ly + lz) / Math.max(12, maxPoints));
        int count = 0;
        double[] xs = {x1, x2}, ys = {y1, y2}, zs = {z1, z2};
        for (double y : ys) for (double z : zs) count += line(x1, y, z, x2, y, z, step, sink);
        for (double x : xs) for (double z : zs) count += line(x, y1, z, x, y2, z, step, sink);
        for (double x : xs) for (double y : ys) count += line(x, y, z1, x, y, z2, step, sink);
        return count;
    }

    private static int line(double ax, double ay, double az, double bx, double by, double bz, double step, Sink sink) {
        double len = Math.abs(bx - ax) + Math.abs(by - ay) + Math.abs(bz - az); // axis aligned
        int n = Math.max(1, (int) Math.ceil(len / step));
        for (int i = 0; i <= n; i++) {
            double t = (double) i / n;
            sink.point(ax + (bx - ax) * t, ay + (by - ay) * t, az + (bz - az) * t);
        }
        return n + 1;
    }

    /** Number of blocks of a selection with the given corner coordinates (inclusive). */
    public static long volume(int[] a, int[] b) {
        return (long) (Math.abs(a[0] - b[0]) + 1) * (Math.abs(a[1] - b[1]) + 1) * (Math.abs(a[2] - b[2]) + 1);
    }
}
