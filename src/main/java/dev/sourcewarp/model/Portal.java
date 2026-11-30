package dev.sourcewarp.model;

public final class Portal {
    public enum DestType { WARP, PLAYER_WARP, SPAWN, WORLD_SPAWN, LOCATION }

    public String name;
    public String world;
    public int minX, minY, minZ, maxX, maxY, maxZ;
    public DestType destType = DestType.SPAWN;
    /** Warp name / player warp id / world name depending on destType. */
    public String destRef = "";
    public LocationData destLocation;
    public boolean enabled = true;
    public int cooldownSeconds = 3;
    public String permission = "";
    public double cost;
    public boolean particles = true;

    public boolean contains(String w, int x, int y, int z) {
        return world.equals(w) && x >= minX && x <= maxX && y >= minY && y <= maxY && z >= minZ && z <= maxZ;
    }

    public Portal copy() {
        Portal p = new Portal();
        p.name = name; p.world = world; p.minX = minX; p.minY = minY; p.minZ = minZ;
        p.maxX = maxX; p.maxY = maxY; p.maxZ = maxZ; p.destType = destType; p.destRef = destRef;
        p.destLocation = destLocation; p.enabled = enabled; p.cooldownSeconds = cooldownSeconds;
        p.permission = permission; p.cost = cost; p.particles = particles;
        return p;
    }
}
