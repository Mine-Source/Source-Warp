package dev.sourcewarp.model;

import java.util.ArrayList;
import java.util.List;

public final class Portal {
    /** NONE: the portal only runs its commands / effects and teleports nowhere. */
    public enum DestType { WARP, PLAYER_WARP, SPAWN, WORLD_SPAWN, LOCATION, NONE }

    /** Block the region is filled with. Only blocks that are air or the previous fill are ever replaced. */
    public enum Fill {
        NONE, WATER, LAVA, NETHER_PORTAL, END_PORTAL, END_GATEWAY, COBWEB;

        public static Fill parse(String s, Fill fallback) {
            if (s == null) return fallback;
            String k = s.trim().toUpperCase(java.util.Locale.ROOT).replace('-', '_').replace(' ', '_');
            if (k.equals("PORTAL") || k.equals("NETHER")) k = "NETHER_PORTAL";
            if (k.equals("END")) k = "END_PORTAL";
            if (k.equals("GATEWAY")) k = "END_GATEWAY";
            if (k.equals("WEB")) k = "COBWEB";
            try { return valueOf(k); } catch (IllegalArgumentException e) { return fallback; }
        }

        /** Fills that vanilla would try to turn into a real dimension trip when touched. */
        public boolean vanillaPortal() { return this == NETHER_PORTAL || this == END_PORTAL || this == END_GATEWAY; }
    }

    public enum ParticleMode {
        EDGES, FILL;

        public static ParticleMode parse(String s, ParticleMode fallback) {
            if (s == null) return fallback;
            try { return valueOf(s.trim().toUpperCase(java.util.Locale.ROOT)); } catch (IllegalArgumentException e) { return fallback; }
        }
    }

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
    /** true = the destination is used exactly as saved, without the safe-spot search. */
    public boolean insecure;

    // ---- content (fill) ----
    public Fill fill = Fill.NONE;

    // ---- effects ----
    public boolean particles = true;
    /** Particle key (e.g. "portal"); empty = the default of teleport.yml. */
    public String particle = "";
    public ParticleMode particleMode = ParticleMode.EDGES;
    public int particleCount = 1;
    /** Sound keys (e.g. "entity.enderman.teleport"); empty = none. */
    public String soundEnter = "";
    public String soundArrive = "";
    public float soundVolume = 1f;
    public float soundPitch = 1f;

    // ---- commands ----
    public List<PortalCommand> commands = new ArrayList<>();

    public boolean contains(String w, int x, int y, int z) {
        return world.equals(w) && x >= minX && x <= maxX && y >= minY && y <= maxY && z >= minZ && z <= maxZ;
    }

    public long volume() { return (long) (maxX - minX + 1) * (maxY - minY + 1) * (maxZ - minZ + 1); }

    public Portal copy() {
        Portal p = new Portal();
        p.name = name; p.world = world; p.minX = minX; p.minY = minY; p.minZ = minZ;
        p.maxX = maxX; p.maxY = maxY; p.maxZ = maxZ; p.destType = destType; p.destRef = destRef;
        p.destLocation = destLocation; p.enabled = enabled; p.cooldownSeconds = cooldownSeconds;
        p.permission = permission; p.cost = cost; p.insecure = insecure; p.particles = particles;
        p.fill = fill; p.particle = particle; p.particleMode = particleMode; p.particleCount = particleCount;
        p.soundEnter = soundEnter; p.soundArrive = soundArrive; p.soundVolume = soundVolume; p.soundPitch = soundPitch;
        p.commands = new ArrayList<>(commands);
        return p;
    }
}
