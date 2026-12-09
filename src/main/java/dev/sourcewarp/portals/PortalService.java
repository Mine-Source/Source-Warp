package dev.sourcewarp.portals;

import dev.sourcewarp.economy.EconomyService;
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
import dev.sourcewarp.integrations.Integrations;
import dev.sourcewarp.model.PortalCommand;
import dev.sourcewarp.messages.Sounds;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.Particle;
import org.bukkit.Registry;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.HashSet;
import java.util.concurrent.ThreadLocalRandom;
import java.util.TreeMap;
import java.util.UUID;

/** Configurable region portals. Regions come from a wand selection, so WorldEdit is never required. */
public final class PortalService {
    /** Two-corner selection of one player. */
    public static final class Selection {
        public String world;
        public int[] p1, p2;
        public long touched;
        public boolean complete() { return p1 != null && p2 != null; }
        public boolean empty() { return p1 == null && p2 == null; }
    }

    private final SourceWarpPlugin plugin;
    private final Map<String, Portal> portals = new TreeMap<>();
    private final Map<String, List<Portal>> byWorld = new HashMap<>();
    private final Map<UUID, Selection> selections = new HashMap<>();
    private final Map<String, Long> lastTrigger = new HashMap<>();
    private final RegistryLookup<Particle> particles = new RegistryLookup<>(Registry.PARTICLE_TYPE);
    private final Map<String, Particle> particleCache = new HashMap<>();
    private final Map<UUID, Highlight> highlights = new HashMap<>();
    private final PortalFill filler;
    private BukkitTask particleTask, viewTask;
    private int viewTick;

    /** A portal outline shown to one player for a few seconds (/portal show, GUI). */
    private record Highlight(String portal, long until) { }

    public PortalService(SourceWarpPlugin plugin) {
        this.plugin = plugin;
        this.filler = new PortalFill(plugin);
    }

    public void loadBlocking() {
        portals.clear();
        for (Portal p : plugin.storage().portals.loadAll().join()) portals.put(Text.key(p.name), p);
        reindex();
        restartParticles();
        startViewTask();
        recoverPendingOps();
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


    /** Drops the wand selection of a player (its particles stop immediately). */
    public void clearSelection(Player p) {
        Selection s = selections.remove(p.getUniqueId());
        if (s != null) p.sendActionBar(Component.empty());
    }

    public void forget(UUID id, boolean alsoHighlight) { selections.remove(id); if (alsoHighlight) highlights.remove(id); }

    public void select(Player p, boolean first, Location block) {
        Selection s = selection(p);
        if (s.world != null && !s.world.equals(block.getWorld().getName())) { s.p1 = null; s.p2 = null; }
        s.world = block.getWorld().getName();
        s.touched = System.currentTimeMillis();
        int[] pt = {block.getBlockX(), block.getBlockY(), block.getBlockZ()};
        // Clicking the very block that is already that corner again = "never mind": clears the selection and its particles.
        int[] current = first ? s.p1 : s.p2;
        if (current != null && java.util.Arrays.equals(current, pt)) {
            clearSelection(p);
            plugin.messages().send(p, "portal.selection-cleared");
            plugin.notifier().sounds().play(p, "click");
            return;
        }
        if (first) s.p1 = pt; else s.p2 = pt;
        plugin.messages().send(p, first ? "portal.pos1" : "portal.pos2", "x", String.valueOf(pt[0]), "y", String.valueOf(pt[1]), "z", String.valueOf(pt[2]));
        if (s.complete()) {
            plugin.messages().send(p, "portal.selection-size", "size", sizeText(s), "blocks", String.valueOf(BoxDraw.volume(s.p1, s.p2)));
        }
        plugin.notifier().sounds().play(p, "click");
        drawSelection(p, s); // immediate feedback, the periodic task keeps it on screen
    }

    private static String sizeText(Selection s) {
        return (Math.abs(s.p1[0] - s.p2[0]) + 1) + "×" + (Math.abs(s.p1[1] - s.p2[1]) + 1) + "×" + (Math.abs(s.p1[2] - s.p2[2]) + 1);
    }

    /** Selection of the wand, or the player's WorldEdit selection when the wand was not used. Null when there is none. */
    public Integrations.Region resolveRegion(Player p) {
        Selection s = selections.get(p.getUniqueId());
        if (s != null && s.complete() && s.world != null) {
            return new Integrations.Region(s.world, Math.min(s.p1[0], s.p2[0]), Math.min(s.p1[1], s.p2[1]), Math.min(s.p1[2], s.p2[2]),
                    Math.max(s.p1[0], s.p2[0]), Math.max(s.p1[1], s.p2[1]), Math.max(s.p1[2], s.p2[2]));
        }
        return plugin.integrations().worldEditSelection(p);
    }

    // -------------------------------------------------------------- admin ops

    public void create(Player p, String rawName) {
        if (!p.hasPermission("sourcewarp.portal.admin")) { plugin.notifier().error(p, "general.no-permission"); return; }
        String name = Text.key(rawName);
        if (!name.matches("[a-z0-9_\\-]{2,32}")) { plugin.notifier().error(p, "portal.name-invalid"); return; }
        if (portals.containsKey(name)) { plugin.notifier().error(p, "portal.exists", "name", name); return; }
        Integrations.Region r = resolveRegion(p);
        if (r == null) { plugin.notifier().error(p, "portal.no-selection"); return; }
        long max = plugin.config().teleport().integer("portals.max-volume", 1, 100_000_000);
        long vol = (long) (r.maxX() - r.minX() + 1) * (r.maxY() - r.minY() + 1) * (r.maxZ() - r.minZ() + 1);
        if (vol > max) { plugin.notifier().error(p, "portal.too-big", "max", String.valueOf(max)); return; }
        // A brand-new portal always starts from the defaults: nothing of a deleted portal with the same name survives.
        forgetState(name);
        Portal portal = new Portal();
        portal.name = name;
        applyRegion(portal, r);
        portal.cooldownSeconds = plugin.config().teleport().integer("portals.trigger-cooldown-seconds", 0, 3600);
        portal.destType = Portal.DestType.SPAWN;
        save(p, portal, "portal.created", () -> { warnOverlap(p, portal); selections.remove(p.getUniqueId()); });
        plugin.audit(p, "PORTAL_CREATE", name);
    }

    private static void applyRegion(Portal portal, Integrations.Region r) {
        portal.world = r.world();
        portal.minX = r.minX(); portal.minY = r.minY(); portal.minZ = r.minZ();
        portal.maxX = r.maxX(); portal.maxY = r.maxY(); portal.maxZ = r.maxZ();
    }

    private void warnOverlap(Player p, Portal portal) {
        if (p == null) return;
        for (Portal o : inWorld(portal.world)) {
            if (o == portal || o.name.equals(portal.name)) continue;
            if (o.minX <= portal.maxX && o.maxX >= portal.minX && o.minY <= portal.maxY && o.maxY >= portal.minY
                    && o.minZ <= portal.maxZ && o.maxZ >= portal.minZ) {
                plugin.messages().send(p, "portal.overlaps", "other", o.name);
            }
        }
        for (String other : plugin.integrations().portalPluginsPresent()) plugin.messages().send(p, "portal.other-plugin", "plugin", other);
    }

    public void save(Player p, Portal portal, String okKey) { save(p, portal, okKey, null); }

    public void save(Player p, Portal portal, String okKey, Runnable after) {
        plugin.storage().portals.save(portal.copy()).whenComplete((v, ex) -> plugin.sync(() -> {
            if (ex != null) { if (p != null) plugin.notifier().error(p, "portal.save-failed"); return; }
            portals.put(Text.key(portal.name), portal);
            reindex();
            restartParticles();
            if (p != null && okKey != null) plugin.notifier().success(p, okKey, "name", portal.name);
            if (after != null) after.run();
        }));
    }

    public void delete(Player p, String name) { delete(p, name, true); }

    /** Deletes a portal; {@code clearFill} also removes the blocks it placed (water, lava, portal panes...). */
    public void delete(Player p, String name, boolean clearFill) {
        Portal portal = get(name);
        if (portal == null) { plugin.notifier().error(p, "portal.not-found", "name", name); return; }
        if (!p.hasPermission("sourcewarp.portal.admin")) { plugin.notifier().error(p, "general.no-permission"); return; }
        plugin.storage().portals.delete(portal.name).whenComplete((v, ex) -> plugin.sync(() -> {
            if (ex != null) { plugin.notifier().error(p, "portal.save-failed"); return; }
            portals.remove(Text.key(portal.name));
            reindex();
            restartParticles();
            forgetState(portal.name);
            if (clearFill && portal.fill != Portal.Fill.NONE && plugin.config().teleport().bool("portals.fill.clear-on-delete")) filler.clear(portal, portal.fill, n -> { });
            plugin.audit(p, "PORTAL_DELETE", portal.name);
            plugin.notifier().success(p, "portal.deleted", "name", portal.name);
        }));
    }

    /** Drops every in-memory trace of a portal name (trigger throttle, teleport cooldowns, highlights). */
    private void forgetState(String name) {
        String k = Text.key(name);
        lastTrigger.keySet().removeIf(key -> key.endsWith(":" + k));
        plugin.teleport().cooldowns().clearKey("portal:" + k);
        highlights.values().removeIf(h -> h.portal().equals(k));
    }

    private boolean needs(Player p, String perm) {
        if (p.hasPermission(perm)) return false;
        plugin.notifier().error(p, "general.no-permission");
        return true;
    }

    /** Strict parsers for admin input: typos must not silently disable a portal or reset a cooldown. */
    private static Boolean strictBoolean(String value) {
        if ("true".equalsIgnoreCase(value)) return Boolean.TRUE;
        if ("false".equalsIgnoreCase(value)) return Boolean.FALSE;
        return null;
    }

    private static Integer boundedInteger(String value, int min, int max) {
        try {
            int parsed = Integer.parseInt(value);
            return parsed >= min && parsed <= max ? parsed : null;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private void invalidPortalValue(Player p, String property) {
        plugin.notifier().error(p, "warp.invalid-value", "property", property);
    }

    /** Changes one property on a copy and saves it. Returns false if the value is invalid. */
    public boolean edit(Player p, String name, String property, String value) { return edit(p, name, property, value, null); }

    /** Same as {@link #edit(Player, String, String, String)}; {@code done} runs once the change is saved (not when it is rejected). */
    public boolean edit(Player p, String name, String property, String value, Runnable done) {
        Portal src = get(name);
        if (src == null) { plugin.notifier().error(p, "portal.not-found", "name", name); return false; }
        if (!p.hasPermission("sourcewarp.portal.admin")) { plugin.notifier().error(p, "general.no-permission"); return false; }
        Portal c = src.copy();
        String v = value == null ? "" : value.trim();
        Runnable after = null;
        String okKey = "portal.edited";
        switch (property.toLowerCase(Locale.ROOT)) {
            case "enabled" -> {
                Boolean parsed = strictBoolean(v);
                if (parsed == null) { invalidPortalValue(p, property); return false; }
                c.enabled = parsed;
            }
            case "toggle" -> c.enabled = !c.enabled;
            case "particles" -> {
                Boolean parsed = strictBoolean(v);
                if (parsed == null) { invalidPortalValue(p, property); return false; }
                c.particles = parsed;
            }
            case "insecure" -> {
                if (v.equalsIgnoreCase("toggle")) c.insecure = !c.insecure;
                else {
                    Boolean parsed = strictBoolean(v);
                    if (parsed == null) { invalidPortalValue(p, property); return false; }
                    c.insecure = parsed;
                }
            }
            case "cooldown" -> {
                Integer parsed = boundedInteger(v, 0, 3600);
                if (parsed == null) { invalidPortalValue(p, property); return false; }
                c.cooldownSeconds = parsed;
            }
            case "cost" -> {
                double d = Text.parseDouble(v, -1);
                if (d < 0 || !Double.isFinite(d) || d > 1e12) { plugin.notifier().error(p, "warp.invalid-value", "property", property); return false; }
                c.cost = EconomyService.round2(d);
            }
            case "permission" -> c.permission = v.equalsIgnoreCase("none") ? "" : Text.sanitize(v, 80);
            case "dest-warp" -> { c.destType = Portal.DestType.WARP; c.destRef = Text.key(v); }
            case "dest-playerwarp" -> { c.destType = Portal.DestType.PLAYER_WARP; c.destRef = v; }
            case "dest-spawn" -> { c.destType = Portal.DestType.SPAWN; c.destRef = ""; }
            case "dest-world" -> { c.destType = Portal.DestType.WORLD_SPAWN; c.destRef = v; }
            case "dest-here" -> { c.destType = Portal.DestType.LOCATION; c.destLocation = SafetyChecker.toData(p.getLocation()); c.destRef = ""; }
            case "dest-none" -> { c.destType = Portal.DestType.NONE; c.destRef = ""; }

            // ---- region
            case "region" -> {
                Integrations.Region r = resolveRegion(p);
                if (r == null) { plugin.notifier().error(p, "portal.no-selection"); return false; }
                if (!changeRegion(p, src, c, r)) return false;
                okKey = "portal.region-set";
                after = () -> warnOverlap(p, c);
            }
            case "region-wg" -> {
                if (v.isEmpty()) { plugin.notifier().error(p, "portal.region-not-found", "region", "?"); return false; }
                Integrations.Region r = plugin.integrations().worldGuardRegion(p.getWorld(), v);
                if (r == null) { plugin.notifier().error(p, "portal.region-not-found", "region", v); return false; }
                if (!changeRegion(p, src, c, r)) return false;
                okKey = "portal.region-set";
                after = () -> warnOverlap(p, c);
            }

            // ---- content
            case "fill" -> {
                Portal.Fill f = Portal.Fill.parse(v, null);
                if (f == null) { plugin.notifier().error(p, "portal.fill-invalid", "fill", v); return false; }
                if (f != Portal.Fill.NONE) {
                    var cfg = plugin.config().teleport();
                    if (!cfg.bool("portals.fill.enabled")) { plugin.notifier().error(p, "portal.fill-disabled"); return false; }
                    int max = cfg.integer("portals.fill.max-blocks", 1, 10_000_000);
                    if (c.volume() > max) { plugin.notifier().error(p, "portal.fill-too-big", "max", String.valueOf(max)); return false; }
                    if (Bukkit.getWorld(c.world) == null) { plugin.notifier().error(p, "teleport.world-missing"); return false; }
                }
                c.fill = f;
                okKey = "portal.fill-set";
                final Portal.Fill previous = src.fill;
                after = () -> {
                    if (c.fill == Portal.Fill.NONE) filler.clear(c, previous, n -> plugin.messages().send(p, "portal.fill-done", "name", c.name, "count", String.valueOf(n)));
                    else filler.place(c, n -> plugin.messages().send(p, "portal.fill-done", "name", c.name, "count", String.valueOf(n)));
                };
            }

            // ---- effects
            case "particle" -> {
                if (v.equalsIgnoreCase("default") || v.equalsIgnoreCase("none") || v.isEmpty()) c.particle = "";
                else {
                    Particle pt = resolveParticle(v);
                    if (pt == null) { plugin.notifier().error(p, "portal.particle-invalid", "particle", v); return false; }
                    c.particle = pt.getKey().getKey();
                }
                c.particles = true;
            }
            case "particle-mode" -> {
                Portal.ParticleMode m = Portal.ParticleMode.parse(v, null);
                if (m == null) { plugin.notifier().error(p, "warp.invalid-value", "property", property); return false; }
                c.particleMode = m;
            }
            case "particle-count" -> c.particleCount = Math.max(1, Math.min(50, Text.parseInt(v, 1)));
            case "sound-enter", "sound-arrive" -> {
                String key = normalizeSound(v);
                if (key == null) { plugin.notifier().error(p, "portal.sound-invalid", "sound", v); return false; }
                if (property.equalsIgnoreCase("sound-enter")) c.soundEnter = key; else c.soundArrive = key;
                final String played = key;
                after = () -> playKey(p, played, c.soundVolume, c.soundPitch); // preview
            }
            case "sound-volume" -> c.soundVolume = (float) Math.max(0.0, Math.min(2.0, Text.parseDouble(v, 1)));
            case "sound-pitch" -> c.soundPitch = (float) Math.max(0.5, Math.min(2.0, Text.parseDouble(v, 1)));

            // ---- commands
            case "cmd-add" -> {
                if (!addCommand(p, c, v)) return false;
                okKey = "portal.cmd.added";
            }
            case "cmd-remove" -> {
                if (needs(p, "sourcewarp.portal.commands")) return false;
                int idx = Text.parseInt(v, -1) - 1;
                if (idx < 0 || idx >= c.commands.size()) { plugin.notifier().error(p, "warp.invalid-value", "property", property); return false; }
                PortalCommand gone = c.commands.get(idx);
                if (!mayEdit(p, gone.type())) { plugin.notifier().error(p, "general.no-permission"); return false; }
                c.commands.remove(idx);
                okKey = "portal.cmd.removed";
            }
            case "cmd-clear" -> {
                if (needs(p, "sourcewarp.portal.commands")) return false;
                for (PortalCommand pc : c.commands) if (!mayEdit(p, pc.type())) { plugin.notifier().error(p, "general.no-permission"); return false; }
                c.commands.clear();
                okKey = "portal.cmd.cleared";
            }
            default -> { plugin.notifier().error(p, "warp.unknown-property", "property", property); return false; }
        }
        final Runnable first = after;
        save(p, c, okKey, done == null ? first : () -> { if (first != null) first.run(); done.run(); });
        plugin.audit(p, "PORTAL_EDIT", c.name + " " + property + (property.startsWith("cmd-") ? " " + v : ""));
        return true;
    }

    private boolean changeRegion(Player p, Portal old, Portal c, Integrations.Region r) {
        long max = plugin.config().teleport().integer("portals.max-volume", 1, 100_000_000);
        long vol = (long) (r.maxX() - r.minX() + 1) * (r.maxY() - r.minY() + 1) * (r.maxZ() - r.minZ() + 1);
        if (vol > max) { plugin.notifier().error(p, "portal.too-big", "max", String.valueOf(max)); return false; }
        if (old.fill != Portal.Fill.NONE && plugin.config().teleport().bool("portals.fill.clear-on-region-change")) filler.clear(old, old.fill, n -> { }); // the old area is emptied first
        applyRegion(c, r);
        c.fill = Portal.Fill.NONE; // the content belongs to the old area; the admin picks it again for the new one
        return true;
    }

    // -------------------------------------------------------------- command gates

    public CommandSafety.Settings commandSettings() {
        var cfg = plugin.config().teleport();
        Set<String> extra = new HashSet<>();
        for (String s : cfg.strings("portals.commands.blocked-commands")) extra.add(s.toLowerCase(Locale.ROOT).replace("/", ""));
        return new CommandSafety.Settings(cfg.bool("portals.commands.enabled"), cfg.bool("portals.commands.allow-console"),
                cfg.bool("portals.commands.allow-op"), extra);
    }

    /** Each type has its own permission; none of them is granted by default (see plugin.yml). */
    private static boolean mayEdit(Player p, PortalCommand.Type t) {
        return switch (t) {
            case PLAYER, MESSAGE -> p.hasPermission("sourcewarp.portal.commands");
            case CONSOLE -> p.hasPermission("sourcewarp.portal.commands.console");
            case OP -> p.hasPermission("sourcewarp.portal.commands.op");
        };
    }

    private boolean addCommand(Player p, Portal c, String input) {
        var settings = commandSettings();
        if (!settings.enabled()) { plugin.notifier().error(p, "portal.cmd.disabled"); return false; }
        PortalCommand cmd = PortalCommand.parseInput(input);
        if (cmd == null) { plugin.notifier().error(p, "portal.cmd.error.empty"); return false; }
        if (!mayEdit(p, cmd.type())) { plugin.notifier().error(p, "portal.cmd.no-permission", "type", cmd.type().name()); return false; }
        if (c.commands.size() >= PortalCommand.MAX_PER_PORTAL) { plugin.notifier().error(p, "portal.cmd.error.too-many", "max", String.valueOf(PortalCommand.MAX_PER_PORTAL)); return false; }
        String why = CommandSafety.check(cmd, settings);
        if (why != null) { plugin.notifier().error(p, "portal.cmd.error." + why, "command", cmd.command()); return false; }
        c.commands.add(cmd);
        return true;
    }

    private void runCommands(Player p, Portal portal) {
        if (portal.commands.isEmpty()) return;
        var settings = commandSettings();
        if (!settings.enabled()) return;
        boolean log = plugin.config().teleport().bool("portals.commands.log-executions");
        Location l = p.getLocation();
        for (PortalCommand pc : portal.commands) {
            if (CommandSafety.check(pc, settings) != null) continue; // config changed since it was stored
            String cmd = CommandSafety.expand(pc.command(), p.getName(), p.getUniqueId().toString(), portal.world, portal.name,
                    l.getBlockX(), l.getBlockY(), l.getBlockZ());
            if (cmd == null) continue;
            if (log) plugin.getLogger().info("[portal:" + portal.name + "] " + pc.type() + " as " + p.getName() + ": " + cmd);
            try {
                switch (pc.type()) {
                    case MESSAGE -> p.sendMessage(LegacyComponentSerializer.legacyAmpersand().deserialize(cmd));
                    case PLAYER -> Bukkit.dispatchCommand(p, cmd);
                    case CONSOLE -> Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd);
                    case OP -> runAsOp(p, cmd);
                }
            } catch (RuntimeException e) {
                plugin.getLogger().warning("Portal '" + portal.name + "' command failed: " + e);
            }
        }
    }

    // ---- temporary operator, made crash-safe: the uuid is written to disk before op is granted and removed after.

    private Path pendingFile() { return plugin.getDataFolder().toPath().resolve("pending-deop.txt"); }

    private void runAsOp(Player p, String cmd) {
        if (p.isOp()) { Bukkit.dispatchCommand(p, cmd); return; }
        Path f = pendingFile();
        try {
            Files.writeString(f, p.getUniqueId() + System.lineSeparator(), java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
        } catch (IOException e) {
            plugin.getLogger().warning("Could not record the temporary op; command skipped: " + e.getMessage());
            return; // never grant op without a recovery record
        }
        p.setOp(true);
        try {
            Bukkit.dispatchCommand(p, cmd);
        } finally {
            p.setOp(false);
            try { Files.deleteIfExists(f); } catch (IOException ignored) { /* recovered on next start */ }
        }
    }

    /** If the server died while a player was temporarily op, take it back on the next start. */
    private void recoverPendingOps() {
        Path f = pendingFile();
        if (!Files.exists(f)) return;
        try {
            for (String line : Files.readAllLines(f)) {
                try {
                    OfflinePlayer off = Bukkit.getOfflinePlayer(UUID.fromString(line.trim()));
                    if (off.isOp()) { off.setOp(false); plugin.getLogger().warning("Removed leftover temporary operator status from " + off.getName()); }
                } catch (IllegalArgumentException ignored) { /* bad line */ }
            }
            Files.deleteIfExists(f);
        } catch (IOException e) {
            plugin.getLogger().warning("Could not read pending-deop.txt: " + e.getMessage());
        }
    }

    // -------------------------------------------------------------- effects helpers

    private static String norm(String s) {
        StringBuilder sb = new StringBuilder();
        for (char ch : s.toCharArray()) if (Character.isLetterOrDigit(ch)) sb.append(Character.toUpperCase(ch));
        return sb.toString();
    }

    /** A particle that needs no extra data and is on the allowed list, or null. */
    public Particle resolveParticle(String name) {
        Particle pt = particles.find(name);
        if (pt == null || pt.getDataType() != Void.class) return null;
        String n = norm(pt.getKey().getKey());
        for (String a : plugin.config().teleport().strings("portals.allowed-particles")) if (norm(a).equals(n)) return pt;
        return null;
    }

    public List<String> allowedParticleKeys() {
        List<String> out = new ArrayList<>();
        for (String a : plugin.config().teleport().strings("portals.allowed-particles")) {
            Particle pt = particles.find(a);
            if (pt != null && pt.getDataType() == Void.class) out.add(pt.getKey().getKey());
        }
        return out;
    }

    public List<String> soundPresetKeys() {
        List<String> out = new ArrayList<>();
        for (String a : plugin.config().teleport().strings("portals.sound-presets")) {
            var s = Sounds.find(a);
            if (s != null) {
                var key = Registry.SOUNDS.getKey(s);
                if (key != null) out.add(key.getKey());
            }
        }
        return out;
    }

    /** "" for none, a vanilla sound key, a resource-pack key (namespace:path) or null when invalid. */
    public String normalizeSound(String raw) {
        if (raw == null || raw.isBlank() || raw.equalsIgnoreCase("none")) return "";
        var s = Sounds.find(raw);
        if (s != null) {
            var key = Registry.SOUNDS.getKey(s);
            return key == null ? null : key.getKey();
        }
        String t = raw.trim().toLowerCase(Locale.ROOT);
        return t.matches("[a-z0-9_.\\-]+:[a-z0-9_./\\-]+") ? t : null;
    }

    public void playKey(Player p, String key, float volume, float pitch) {
        if (p == null || !p.isOnline() || key == null || key.isBlank()) return;
        var s = Sounds.find(key);
        if (s != null) p.playSound(p.getLocation(), s, volume, pitch);
        else p.playSound(p.getLocation(), key, volume, pitch);
    }

    // -------------------------------------------------------------- triggering

    public List<Portal> inWorld(String world) { return byWorld.getOrDefault(world, List.of()); }

    /** The enabled portal with a vanilla-portal fill (nether/end/gateway) containing this block, used to block the vanilla trip. */
    public boolean inVanillaFill(Location l) {
        List<Portal> list = byWorld.get(l.getWorld().getName());
        if (list == null) return false;
        for (Portal x : list) if (x.fill.vanillaPortal() && x.contains(x.world, l.getBlockX(), l.getBlockY(), l.getBlockZ())) return true;
        return false;
    }

    /** True when the block lies inside a portal that holds a fill, so physics and fluid flow must not alter it. */
    public boolean inFill(String world, int x, int y, int z) {
        List<Portal> list = byWorld.get(world);
        if (list == null) return false;
        for (Portal p : list) if (p.fill != Portal.Fill.NONE && p.contains(world, x, y, z)) return true;
        return false;
    }

    /** Called when a player enters a new block. */
    public void check(Player p, Location to) {
        List<Portal> list = byWorld.get(to.getWorld().getName());
        if (list == null || p.getGameMode() == org.bukkit.GameMode.SPECTATOR) return;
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
        String name = portal.name;
        if (portal.destType == Portal.DestType.NONE) { // effects + commands only
            String ck = "portal:" + Text.key(name);
            if (plugin.teleport().cooldowns().remaining(p.getUniqueId(), ck, now) > 0) return;
            plugin.teleport().cooldowns().set(p.getUniqueId(), ck, portal.cooldownSeconds * 1000L, now);
            playKey(p, portal.soundEnter, portal.soundVolume, portal.soundPitch);
            playKey(p, portal.soundArrive, portal.soundVolume, portal.soundPitch);
            runCommands(p, portal);
            return;
        }
        Location destNow = resolveDestination(p, portal);
        if (destNow == null) { plugin.notifier().error(p, "portal.dest-missing"); return; }
        if (destNow.getWorld() != null && portal.contains(destNow.getWorld().getName(), destNow.getBlockX(), destNow.getBlockY(), destNow.getBlockZ())) {
            plugin.notifier().error(p, "portal.dest-inside"); // would teleport the player into the same portal forever
            return;
        }
        playKey(p, portal.soundEnter, portal.soundVolume, portal.soundPitch);
        plugin.teleport().start(TeleportRequest.of(p, TeleportAction.PORTAL)
                .name(name)
                .skipSafety(portal.insecure)
                .to(() -> {
                    Portal cur = portals.get(Text.key(name));
                    return cur == null ? null : resolveDestination(p, cur);
                })
                .cooldown("portal:" + Text.key(name), portal.cooldownSeconds)
                .price(portal.cost, null, 0, "PORTAL", name)
                .onSuccess(l -> {
                    Portal cur = portals.get(Text.key(name));
                    if (cur == null) return;
                    if (cur.soundArrive.isBlank()) plugin.notifier().sounds().play(p, "portal");
                    else playKey(p, cur.soundArrive, cur.soundVolume, cur.soundPitch);
                    runCommands(p, cur);
                }));
    }

    /** Destination as a Bukkit location, or null when it cannot be resolved right now. */
    public Location resolveDestination(Player p, Portal portal) {
        LocationData d = switch (portal.destType) {
            case NONE -> null;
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

    // --------------------------------------------------------------- portal particles (seen by everybody nearby)

    private void restartParticles() {
        if (particleTask != null) { particleTask.cancel(); particleTask = null; }
        particleCache.clear();
        int interval = plugin.config().teleport().integer("portals.particle-interval-ticks", 0, 200);
        if (interval <= 0 || portals.values().stream().noneMatch(p -> p.particles)) return;
        particleTask = Bukkit.getScheduler().runTaskTimer(plugin, this::drawAll, 40L, Math.max(5, interval));
    }

    private Particle particleOf(Portal portal) {
        String key = portal.particle == null || portal.particle.isBlank() ? plugin.config().teleport().string("portals.particle") : portal.particle;
        return particleCache.computeIfAbsent(key, k -> {
            Particle pt = particles.find(k);
            if (pt == null || pt.getDataType() != Void.class) pt = particles.find("PORTAL");
            return pt;
        });
    }

    private void drawAll() {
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
            Particle particle = particleOf(portal);
            if (particle == null) continue;
            if (portal.particleMode == Portal.ParticleMode.FILL) drawFill(w, portal, particle);
            else BoxDraw.edges(portal.minX, portal.minY, portal.minZ, portal.maxX + 1.0, portal.maxY + 1.0, portal.maxZ + 1.0, 160,
                    (x, y, z) -> w.spawnParticle(particle, x, y, z, portal.particleCount, 0, 0, 0, 0));
        }
    }

    /** Random points inside the region: a mist that fills the portal. Bounded by particle-count. */
    private static void drawFill(World w, Portal p, Particle particle) {
        var rnd = ThreadLocalRandom.current();
        int points = Math.min(80, Math.max(4, p.particleCount * 4));
        for (int i = 0; i < points; i++) {
            w.spawnParticle(particle, p.minX + rnd.nextDouble() * (p.maxX - p.minX + 1), p.minY + rnd.nextDouble() * (p.maxY - p.minY + 1),
                    p.minZ + rnd.nextDouble() * (p.maxZ - p.minZ + 1), 1, 0, 0, 0, 0);
        }
    }

    // --------------------------------------------------------------- selection / highlight (seen only by the editor)

    private static final Particle.DustOptions POS1 = new Particle.DustOptions(Color.fromRGB(0x2ECC71), 1.6f);
    private static final Particle.DustOptions POS2 = new Particle.DustOptions(Color.fromRGB(0xE74C3C), 1.6f);
    private static final Particle.DustOptions EDGE = new Particle.DustOptions(Color.fromRGB(0x36D1DC), 1.1f);
    private static final Particle.DustOptions CORNER = new Particle.DustOptions(Color.WHITE, 2.2f);
    private static final Particle.DustOptions SHOW = new Particle.DustOptions(Color.fromRGB(0xF5C542), 1.3f);

    /** Shows the outline of an existing portal to one player for a few seconds. */
    public void highlight(Player p, Portal portal, int seconds) {
        highlights.put(p.getUniqueId(), new Highlight(Text.key(portal.name), System.currentTimeMillis() + seconds * 1000L));
        drawPortalBox(p, portal);
        plugin.messages().send(p, "portal.shown", "name", portal.name, "seconds", String.valueOf(seconds));
    }

    private void startViewTask() {
        if (viewTask != null) viewTask.cancel();
        viewTask = Bukkit.getScheduler().runTaskTimer(plugin, this::viewTick, 20L, 8L);
    }

    private boolean holdingWand(Player p) {
        Material m = Material.matchMaterial(plugin.config().teleport().string("portals.wand-material").toUpperCase(Locale.ROOT));
        return m != null && p.getInventory().getItemInMainHand().getType() == m;
    }

    private void viewTick() {
        if (selections.isEmpty() && highlights.isEmpty()) return;
        viewTick++;
        long now = System.currentTimeMillis();
        long visibleMs = plugin.config().teleport().integer("portals.selection-visible-seconds", 5, 3600) * 1000L;
        for (var e : new ArrayList<>(selections.entrySet())) {
            Player p = Bukkit.getPlayer(e.getKey());
            Selection s = e.getValue();
            if (p == null || !p.isOnline() || s.empty() || s.world == null) continue;
            if (!p.getWorld().getName().equals(s.world)) continue;
            if (!holdingWand(p) && now - s.touched > visibleMs) continue;
            drawSelection(p, s);
            if (viewTick % 3 == 0) p.sendActionBar(selectionBar(p, s));
        }
        for (var e : new ArrayList<>(highlights.entrySet())) {
            Player p = Bukkit.getPlayer(e.getKey());
            Highlight h = e.getValue();
            Portal portal = portals.get(h.portal());
            if (p == null || !p.isOnline() || portal == null || now > h.until()) { highlights.remove(e.getKey()); continue; }
            if (p.getWorld().getName().equals(portal.world)) drawPortalBox(p, portal);
        }
    }

    private Component selectionBar(Player p, Selection s) {
        if (s.complete()) return plugin.messages().render(p, "portal.selection-bar", "size", sizeText(s), "blocks", String.valueOf(BoxDraw.volume(s.p1, s.p2)));
        return plugin.messages().render(p, "portal.selection-partial", "point", s.p1 != null ? "1" : "2");
    }

    private void drawSelection(Player p, Selection s) {
        if (s.world == null || !p.getWorld().getName().equals(s.world)) return;
        if (s.p1 != null) cube(p, s.p1, POS1);
        if (s.p2 != null) cube(p, s.p2, POS2);
        if (!s.complete()) return;
        double x1 = Math.min(s.p1[0], s.p2[0]), y1 = Math.min(s.p1[1], s.p2[1]), z1 = Math.min(s.p1[2], s.p2[2]);
        double x2 = Math.max(s.p1[0], s.p2[0]) + 1.0, y2 = Math.max(s.p1[1], s.p2[1]) + 1.0, z2 = Math.max(s.p1[2], s.p2[2]) + 1.0;
        box(p, x1, y1, z1, x2, y2, z2, EDGE);
    }

    private void drawPortalBox(Player p, Portal portal) {
        box(p, portal.minX, portal.minY, portal.minZ, portal.maxX + 1.0, portal.maxY + 1.0, portal.maxZ + 1.0, SHOW);
    }

    private void cube(Player p, int[] b, Particle.DustOptions o) {
        BoxDraw.edges(b[0], b[1], b[2], b[0] + 1.0, b[1] + 1.0, b[2] + 1.0, 24, (x, y, z) -> dust(p, x, y, z, o));
    }

    /** Outline with spacing that grows with the size, plus bright white corners so the extent is unmistakable. */
    private void box(Player p, double x1, double y1, double z1, double x2, double y2, double z2, Particle.DustOptions o) {
        Location c = p.getLocation();
        if (Math.abs(c.getX() - (x1 + x2) / 2) > 160 + (x2 - x1) / 2 || Math.abs(c.getZ() - (z1 + z2) / 2) > 160 + (z2 - z1) / 2) return;
        BoxDraw.edges(x1, y1, z1, x2, y2, z2, 320, (x, y, z) -> dust(p, x, y, z, o));
        for (double x : new double[]{x1, x2}) for (double y : new double[]{y1, y2}) for (double z : new double[]{z1, z2}) dust(p, x, y, z, CORNER);
    }

    private static void dust(Player p, double x, double y, double z, Particle.DustOptions o) {
        p.spawnParticle(Particle.DUST, x, y, z, 1, 0, 0, 0, 0, o);
    }

    // --------------------------------------------------------------- lifecycle

    public void shutdown() {
        if (particleTask != null) { particleTask.cancel(); particleTask = null; }
        if (viewTask != null) { viewTask.cancel(); viewTask = null; }
        filler.cancelAll();
    }

    public void purge() {
        long cutoff = System.currentTimeMillis() - 60_000;
        lastTrigger.values().removeIf(v -> v < cutoff);
        long now = System.currentTimeMillis();
        highlights.values().removeIf(h -> h.until() < now);
    }
}
