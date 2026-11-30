package dev.sourcewarp.portals;

import dev.sourcewarp.core.SourceWarpPlugin;
import dev.sourcewarp.model.LocationData;
import dev.sourcewarp.model.Portal;
import dev.sourcewarp.model.ServerWarp;
import dev.sourcewarp.model.PlayerWarp;
import dev.sourcewarp.teleport.SafetyChecker;
import dev.sourcewarp.teleport.TeleportAction;
import dev.sourcewarp.teleport.TeleportRequest;
import dev.sourcewarp.util.RegistryLookup;
import dev.sourcewarp.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Registry;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/** Configurable region portals. Regions come from a wand selection, so WorldEdit is never required. */
public final class PortalService {
    /** Two-corner selection of one player. */
    public static final class Selection {
        public String world;
        public int[] p1, p2;
        public boolean complete() { return p1 != null && p2 != null; }
    }

    private final SourceWarpPlugin plugin;
    private final Map<String, Portal> portals = new TreeMap<>();
    private final Map<String, List<Portal>> byWorld = new HashMap<>();
    private final Map<UUID, Selection> selections = new HashMap<>();
    private final Map<String, Long> lastTrigger = new HashMap<>();
    private final RegistryLookup<Particle> particles = new RegistryLookup<>(Registry.PARTICLE_TYPE);
    private BukkitTask particleTask;

    public PortalService(SourceWarpPlugin plugin) { this.plugin = plugin; }

    public void loadBlocking() {
        portals.clear();
        for (Portal p : plugin.storage().portals.loadAll().join()) portals.put(Text.key(p.name), p);
        reindex();
        restartParticles();
        plugin.getLogger().info("Loaded " + portals.size() + " portals.");
    }

    private void reindex() {
        byWorld.clear();
        for (Portal p : portals.values()) byWorld.computeIfAbsent(p.world, k -> new ArrayList<>()).add(p);
    }

    public List<Portal> all() { return new ArrayList<>(portals.values()); }
    public Portal get(String name) { return name == null ? null : portals.get(Text.key(name)); }
    public int count() { return portals.size(); }

    public Selection selection(Player p) { return selections.computeIfAbsent(p.getUniqueId(), k -> new Selection()); }
    public void forget(UUID id) { selections.remove(id); }

    public void select(Player p, boolean first, Location block) {
        Selection s = selection(p);
        if (s.world != null && !s.world.equals(block.getWorld().getName())) { s.p1 = null; s.p2 = null; }
        s.world = block.getWorld().getName();
        int[] pt = {block.getBlockX(), block.getBlockY(), block.getBlockZ()};
        if (first) s.p1 = pt; else s.p2 = pt;
        plugin.messages().send(p, first ? "portal.pos1" : "portal.pos2", "x", String.valueOf(pt[0]), "y", String.valueOf(pt[1]), "z", String.valueOf(pt[2]));
        plugin.notifier().sounds().play(p, "click");
    }

    // -------------------------------------------------------------- admin ops

    public void create(Player p, String rawName) {
        if (!p.hasPermission("sourcewarp.portal.admin")) { plugin.notifier().error(p, "general.no-permission"); return; }
        String name = Text.key(rawName);
        if (!name.matches("[a-z0-9_\\-]{2,32}")) { plugin.notifier().error(p, "portal.name-invalid"); return; }
        if (portals.containsKey(name)) { plugin.notifier().error(p, "portal.exists", "name", name); return; }
        Selection s = selection(p);
        if (!s.complete()) { plugin.notifier().error(p, "portal.no-selection"); return; }
        long vx = Math.abs(s.p1[0] - s.p2[0]) + 1L, vy = Math.abs(s.p1[1] - s.p2[1]) + 1L, vz = Math.abs(s.p1[2] - s.p2[2]) + 1L;
        long max = plugin.config().teleport().integer("portals.max-volume", 1, 100_000_000);
        if (vx * vy * vz > max) { plugin.notifier().error(p, "portal.too-big", "max", String.valueOf(max)); return; }
        Portal portal = new Portal();
        portal.name = name;
        portal.world = s.world;
        portal.minX = Math.min(s.p1[0], s.p2[0]); portal.maxX = Math.max(s.p1[0], s.p2[0]);
        portal.minY = Math.min(s.p1[1], s.p2[1]); portal.maxY = Math.max(s.p1[1], s.p2[1]);
        portal.minZ = Math.min(s.p1[2], s.p2[2]); portal.maxZ = Math.max(s.p1[2], s.p2[2]);
        portal.cooldownSeconds = plugin.config().teleport().integer("portals.trigger-cooldown-seconds", 0, 3600);
        portal.destType = Portal.DestType.SPAWN;
        save(p, portal, "portal.created");
        plugin.audit(p, "PORTAL_CREATE", name);
    }

    public void save(Player p, Portal portal, String okKey) {
        plugin.storage().portals.save(portal.copy()).whenComplete((v, ex) -> plugin.sync(() -> {
            if (ex != null) { if (p != null) plugin.notifier().error(p, "portal.save-failed"); return; }
            portals.put(Text.key(portal.name), portal);
            reindex();
            restartParticles();
            if (p != null && okKey != null) plugin.notifier().success(p, okKey, "name", portal.name);
        }));
    }

    public void delete(Player p, String name) {
        Portal portal = get(name);
        if (portal == null) { plugin.notifier().error(p, "portal.not-found", "name", name); return; }
        if (!p.hasPermission("sourcewarp.portal.admin")) { plugin.notifier().error(p, "general.no-permission"); return; }
        plugin.storage().portals.delete(portal.name).whenComplete((v, ex) -> plugin.sync(() -> {
            if (ex != null) { plugin.notifier().error(p, "portal.save-failed"); return; }
            portals.remove(Text.key(portal.name));
            reindex();
            plugin.audit(p, "PORTAL_DELETE", portal.name);
            plugin.notifier().success(p, "portal.deleted", "name", portal.name);
        }));
    }

    /** Changes one property on a copy and saves it. Returns false if the value is invalid. */
    public boolean edit(Player p, String name, String property, String value) {
        Portal src = get(name);
        if (src == null) { plugin.notifier().error(p, "portal.not-found", "name", name); return false; }
        if (!p.hasPermission("sourcewarp.portal.admin")) { plugin.notifier().error(p, "general.no-permission"); return false; }
        Portal c = src.copy();
        String v = value == null ? "" : value.trim();
        switch (property.toLowerCase(Locale.ROOT)) {
            case "enabled" -> c.enabled = Boolean.parseBoolean(v);
            case "toggle" -> c.enabled = !c.enabled;
            case "particles" -> c.particles = Boolean.parseBoolean(v);
            case "cooldown" -> c.cooldownSeconds = Math.max(0, Math.min(3600, Text.parseInt(v, 0)));
            case "cost" -> {
                double d = Text.parseDouble(v, -1);
                if (d < 0 || d > 1e12) { plugin.notifier().error(p, "warp.invalid-value", "property", property); return false; }
                c.cost = d;
            }
            case "permission" -> c.permission = v.equalsIgnoreCase("none") ? "" : Text.sanitize(v, 80);
            case "dest-warp" -> { c.destType = Portal.DestType.WARP; c.destRef = Text.key(v); }
            case "dest-playerwarp" -> { c.destType = Portal.DestType.PLAYER_WARP; c.destRef = v; }
            case "dest-spawn" -> { c.destType = Portal.DestType.SPAWN; c.destRef = ""; }
            case "dest-world" -> { c.destType = Portal.DestType.WORLD_SPAWN; c.destRef = v; }
            case "dest-here" -> { c.destType = Portal.DestType.LOCATION; c.destLocation = SafetyChecker.toData(p.getLocation()); c.destRef = ""; }
            default -> { plugin.notifier().error(p, "warp.unknown-property", "property", property); return false; }
        }
        save(p, c, "portal.edited");
        plugin.audit(p, "PORTAL_EDIT", c.name + " " + property);
        return true;
    }

    // -------------------------------------------------------------- triggering

    public List<Portal> inWorld(String world) { return byWorld.getOrDefault(world, List.of()); }

    /** Called when a player enters a new block. */
    public void check(Player p, Location to) {
        List<Portal> list = byWorld.get(to.getWorld().getName());
        if (list == null) return;
        int x = to.getBlockX(), y = to.getBlockY(), z = to.getBlockZ();
        for (Portal portal : list) {
            if (portal.enabled && portal.contains(to.getWorld().getName(), x, y, z)) { trigger(p, portal); return; }
        }
    }

    private void trigger(Player p, Portal portal) {
        long now = System.currentTimeMillis();
        String key = p.getUniqueId() + ":" + Text.key(portal.name);
        Long last = lastTrigger.get(key);
        long gap = Math.max(1, plugin.config().teleport().integer("portals.trigger-cooldown-seconds", 0, 3600)) * 1000L;
        if (last != null && now - last < gap) return; // silent: standing in the region must not spam
        lastTrigger.put(key, now);
        if (!portal.permission.isBlank() && !p.hasPermission(portal.permission)) {
            plugin.notifier().error(p, "portal.no-permission");
            return;
        }
        if (!p.hasPermission("sourcewarp.portal.use")) return;
        if (resolveDestination(p, portal) == null) { plugin.notifier().error(p, "portal.dest-missing"); return; }
        String name = portal.name;
        plugin.teleport().start(TeleportRequest.of(p, TeleportAction.PORTAL)
                .name(name)
                .to(() -> {
                    Portal cur = portals.get(Text.key(name));
                    return cur == null ? null : resolveDestination(p, cur);
                })
                .cooldown("portal:" + Text.key(name), portal.cooldownSeconds)
                .price(portal.cost, null, 0, "PORTAL", name)
                .onSuccess(l -> plugin.notifier().sounds().play(p, "portal")));
    }

    /** Destination as a Bukkit location, or null when it cannot be resolved right now. */
    public Location resolveDestination(Player p, Portal portal) {
        LocationData d = switch (portal.destType) {
            case LOCATION -> portal.destLocation;
            case WARP -> {
                ServerWarp w = plugin.warps().get(portal.destRef);
                yield w == null ? null : w.location;
            }
            case PLAYER_WARP -> {
                PlayerWarp w = portal.destRef.matches("\\d+") ? plugin.playerWarps().byId(Long.parseLong(portal.destRef)) : plugin.playerWarps().byName(portal.destRef);
                yield w == null || !w.visible() ? null : w.location;
            }
            case SPAWN -> plugin.spawns().resolve(p);
            case WORLD_SPAWN -> {
                World w = Bukkit.getWorld(portal.destRef);
                if (w == null && plugin.integrations().tryLoadWorld(portal.destRef)) w = Bukkit.getWorld(portal.destRef);
                yield w == null ? null : SafetyChecker.toData(w.getSpawnLocation().add(0.5, 0, 0.5));
            }
        };
        if (d == null) return null;
        World w = Bukkit.getWorld(d.world());
        if (w == null && plugin.integrations().tryLoadWorld(d.world())) w = Bukkit.getWorld(d.world());
        return w == null ? null : SafetyChecker.toLocation(d, w);
    }

    // --------------------------------------------------------------- particles

    private void restartParticles() {
        if (particleTask != null) { particleTask.cancel(); particleTask = null; }
        int interval = plugin.config().teleport().integer("portals.particle-interval-ticks", 0, 200);
        if (interval <= 0 || portals.values().stream().noneMatch(p -> p.particles)) return;
        Particle particle = particles.find(plugin.config().teleport().string("portals.particle"));
        if (particle == null) return;
        particleTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> drawAll(particle), 40L, Math.max(5, interval));
    }

    private void drawAll(Particle particle) {
        for (Portal portal : portals.values()) {
            if (!portal.particles || !portal.enabled) continue;
            World w = Bukkit.getWorld(portal.world);
            if (w == null || w.getPlayers().isEmpty()) continue;
            double cx = (portal.minX + portal.maxX + 1) / 2.0, cy = (portal.minY + portal.maxY + 1) / 2.0, cz = (portal.minZ + portal.maxZ + 1) / 2.0;
            boolean near = false;
            for (Player pl : w.getPlayers()) {
                Location l = pl.getLocation();
                if (Math.abs(l.getX() - cx) < 48 && Math.abs(l.getY() - cy) < 48 && Math.abs(l.getZ() - cz) < 48) { near = true; break; }
            }
            if (!near) continue; // nobody can see it: no work
            drawEdges(w, portal, particle);
        }
    }

    private static void drawEdges(World w, Portal p, Particle particle) {
        double x1 = p.minX, x2 = p.maxX + 1.0, y1 = p.minY, y2 = p.maxY + 1.0, z1 = p.minZ, z2 = p.maxZ + 1.0;
        double step = Math.max(0.5, Math.max(Math.max(x2 - x1, y2 - y1), z2 - z1) / 24.0); // at most ~24 points per edge
        for (double x = x1; x <= x2; x += step) for (double y : new double[]{y1, y2}) for (double z : new double[]{z1, z2}) w.spawnParticle(particle, x, y, z, 1, 0, 0, 0, 0);
        for (double y = y1; y <= y2; y += step) for (double x : new double[]{x1, x2}) for (double z : new double[]{z1, z2}) w.spawnParticle(particle, x, y, z, 1, 0, 0, 0, 0);
        for (double z = z1; z <= z2; z += step) for (double x : new double[]{x1, x2}) for (double y : new double[]{y1, y2}) w.spawnParticle(particle, x, y, z, 1, 0, 0, 0, 0);
    }

    public void shutdown() {
        if (particleTask != null) { particleTask.cancel(); particleTask = null; }
    }

    public void purge() {
        long cutoff = System.currentTimeMillis() - 60_000;
        lastTrigger.values().removeIf(v -> v < cutoff);
    }
}
