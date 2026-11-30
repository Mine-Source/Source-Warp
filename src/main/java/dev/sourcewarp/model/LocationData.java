package dev.sourcewarp.model;

/** Immutable, Bukkit-free location snapshot. Safe to pass between threads. */
public record LocationData(String world, double x, double y, double z, float yaw, float pitch) {
    public int blockX() { return (int) Math.floor(x); }
    public int blockY() { return (int) Math.floor(y); }
    public int blockZ() { return (int) Math.floor(z); }
    public String shortText() { return world + " " + blockX() + ", " + blockY() + ", " + blockZ(); }
}
